"""Offline preflight checks. No issuer, application, Docker or database required."""
import base64
import io
import json
import unittest
import uuid
from unittest.mock import patch

import run


def sample(role, **overrides):
    claims = dict(sub=str(uuid.uuid4()), token_use="access", exp=200,
                  roles=[role], aud=["java-events-platform"])
    claims.update(overrides)
    encoded = base64.urlsafe_b64encode(json.dumps(claims).encode()).decode().rstrip("=")
    return f"test.{encoded}.unsigned"


class LoadPlanTest(unittest.TestCase):
    def test_smoke_is_bounded_and_registration_has_one_seat_per_actor(self):
        self.assertEqual(1, run.settings("smoke", {"PERF_VUS": "100"})["vus"])
        plan = run.settings("register", {"PERF_VUS": "5", "PERF_SECONDS": "45"})
        self.assertEqual((5, "45s"), (plan["capacity"], plan["duration"]))

    def test_invalid_limits_and_unsafe_origins_are_rejected(self):
        for config in [{"PERF_VUS": "1"}, {"PERF_CAPACITY": "2"}, {"PERF_CAPACITY": "-1"},
                       {"PERF_SECONDS": "0"}, {"PERF_SECONDS": "3601"}, {"PERF_VUS": "257"},
                       {"PERF_BASE_URL": "http://example.org"}, {"PERF_BASE_URL": "https://user@example.org"},
                       {"PERF_BASE_URL": "http://localhost/path"}]:
            with self.subTest(config=config), self.assertRaises(run.Invalid):
                run.settings("capacity", config)

    def test_identity_comes_from_subject_and_duplicate_subjects_are_rejected(self):
        subject = str(uuid.uuid4())
        users = [sample("PARTICIPANT", sub=subject), sample("PARTICIPANT", sub=subject, exp=300)]
        data = {"organizer": sample("ORGANIZER"), "participants": users}
        self.assertEqual(subject, run.credentials(data, 1, 100)[1][0]["sub"])
        with self.assertRaises(run.Invalid):
            run.credentials(data, 2, 100)
        with self.assertRaises(run.Invalid):
            run.credentials(data, 3, 100)

    def test_expiry_budget_and_access_contract(self):
        for override in [{"exp": 150}, {"exp": 99}, {"roles": ["OPERATOR"]}, {"token_use": "id"},
                         {"aud": "other"}, {"sub": "invalid"}]:
            with self.subTest(override=override), self.assertRaises(run.Invalid):
                run.actor(sample("PARTICIPANT", **override), "PARTICIPANT", 150)

    @patch("run.platform.release", return_value="6.18-microsoft-standard-WSL2")
    def test_wsl_prefers_native_and_accepts_explicit_docker(self, release):
        self.assertEqual("native", run.runner({}))
        self.assertEqual("docker", run.runner({"PERF_K6": "docker"}))
        release.return_value = "6.18-generic"
        self.assertEqual("docker", run.runner({}))
        self.assertEqual("native", run.runner({"PERF_K6": "native"}))
        with self.assertRaises(run.Invalid):
            run.runner({"PERF_K6": "other"})

    @patch.dict(run.os.environ, {"K6_HTTP_DEBUG": "full", "K6_INSECURE_SKIP_TLS_VERIFY": "true"})
    @patch("run.subprocess.run")
    def test_native_pin_checks_reported_version_independently_of_filename(self, process):
        process.return_value.returncode = 0
        process.return_value.stdout = f"k6-{run.VERSION} v{run.VERSION} (linux/amd64)"
        run.check_native(run.Path(run.sys.executable))
        env = process.call_args.kwargs["env"]
        self.assertNotIn("K6_HTTP_DEBUG", env)
        self.assertNotIn("K6_INSECURE_SKIP_TLS_VERIFY", env)
        process.return_value.stdout = f"k6-{run.VERSION} v0.0.1"
        with self.assertRaises(run.Invalid):
            run.check_native(run.Path(run.sys.executable))

    @patch.dict(run.os.environ, {"PERF_K6": "docker"}, clear=True)
    @patch("run.load_tokens")
    @patch("run.api")
    @patch("run.k6", return_value=1)
    @patch("run.urllib.request.build_opener")
    def test_unreachable_runner_stops_before_credentials_or_fixtures(self, opener, k6, api, tokens):
        response = io.BytesIO(b'{"status":"UP"}')
        response.status = 200
        opener.return_value.open.return_value.__enter__.return_value = response
        with self.assertRaisesRegex(run.Invalid, "No fixture created"):
            run.run("smoke")
        k6.assert_called_once_with({"url": "http://127.0.0.1:8080/actuator/health"}, "docker", probe=True)
        tokens.assert_not_called()
        api.assert_not_called()

    @patch.dict(run.os.environ, {"PERF_VUS": "3"}, clear=True)
    @patch("run.sys.stdin.isatty", return_value=True)
    @patch("run.private_store")
    @patch("run.getpass.getpass")
    def test_auth_stops_at_first_invalid_input_without_echoing_it(self, prompt, store, tty):
        organizer = sample("ORGANIZER", exp=2**31)
        first = sample("PARTICIPANT", exp=2**31)
        for inputs, reason in [
            (["Bearer sensitive"], "Organizer: Remove the Bearer prefix"),
            ([organizer, sample("PARTICIPANT")], "Participant 1: Token expired"),
            ([organizer, first, organizer], "Participant 2: Missing PARTICIPANT"),
            ([organizer, first, first], "Participant 2: Same subject as participant 1"),
        ]:
            prompt.reset_mock()
            prompt.side_effect = inputs
            with self.assertRaisesRegex(run.Invalid, reason) as error:
                run.save_tokens()
            self.assertEqual(len(inputs), prompt.call_count)
            self.assertNotIn(inputs[-1], str(error.exception))
            store.assert_not_called()

    @patch("run.sql")
    @patch("builtins.print")
    def test_capacity_reconciliation_checks_database_and_scope(self, output, sql):
        plan = dict(run.settings("capacity", {"PERF_CAPACITY": "2", "PERF_VUS": "3"}), event=str(uuid.uuid4()))
        sql.return_value = "2|2|2|0|0"
        run.verify_state(plan)
        self.assertIn(plan["event"], sql.call_args.args[0])
        for row in ["", "2|3|3|0|0", "2|2|1|0|0", "2|1|1|0|0", "2|2|2|0|1", "3|3|3|0|0"]:
            sql.return_value = row
            with self.subTest(row=row), self.assertRaises(run.Invalid):
                run.verify_state(plan)

    @patch("run.subprocess.run")
    def test_docker_arguments_do_not_contain_tokens_and_mount_is_temporary(self, docker):
        token = sample("ORGANIZER")
        plan = dict(run.settings("read", {}), reader=run.actor(token, "ORGANIZER", 100))
        run.k6(plan, "docker")
        args = docker.call_args.args[0]
        self.assertNotIn(token, str(args))
        self.assertIn(run.IMAGE, args)
        source = next(arg for arg in args if arg.endswith(":/input:ro"))
        self.assertFalse(run.Path(source.split(":")[0]).exists())
