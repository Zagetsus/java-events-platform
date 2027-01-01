"""Prepare an isolated API fixture, run pinned k6 and reconcile PostgreSQL."""
import base64
import getpass
import json
import os
import platform
import re
import shutil
import stat
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
import warnings
from datetime import datetime, timezone
from pathlib import Path

VERSION = "2.4.0"
IMAGE = f"grafana/k6:{VERSION}"
HERE = Path(__file__).resolve().parent
STORE = HERE.parent / ".performance"
TOKENS = STORE / "tokens.json"
NATIVE = STORE / f"k6-{VERSION}"
MODES = ("smoke", "read", "register", "capacity", "cache-on", "cache-off")


class Invalid(Exception):
    pass


def require(condition, message):
    if not condition:
        raise Invalid(message)


def integer(value, low, high, name):
    require(re.fullmatch(r"[0-9]{1,5}", value) and low <= int(value) <= high,
            f"{name} must be an integer from {low} to {high}.")
    return int(value)


def settings(mode, env):
    require(mode in MODES, "Unknown scenario.")
    base = env.get("PERF_BASE_URL", "http://127.0.0.1:8080").rstrip("/")
    require(re.fullmatch(r"https?://[A-Za-z0-9.-]+(?::[0-9]{1,5})?", base),
            "PERF_BASE_URL must be an origin without credentials, query or path.")
    parsed = urllib.parse.urlsplit(base)
    require(parsed.scheme == "https" or parsed.hostname in ("localhost", "127.0.0.1"),
            "Plain HTTP is allowed only on localhost. Use HTTPS elsewhere.")
    try:
        require(parsed.port != 0, "Invalid port.")
    except ValueError:
        raise Invalid("PERF_BASE_URL contains an invalid port.") from None
    seconds = integer(env.get("PERF_SECONDS", "30"), 1, 3600, "PERF_SECONDS")
    vus = 1 if mode == "smoke" else integer(env.get("PERF_VUS", "2"), 1, 256, "PERF_VUS")
    capacity = vus if mode == "register" else 1
    if mode == "capacity":
        require(vus > 1, "Contention requires at least two distinct participants.")
        capacity = integer(env.get("PERF_CAPACITY", "1"), 1, vus - 1, "PERF_CAPACITY")
    return dict(mode=mode, vus=vus, duration=f"{seconds}s", capacity=capacity, base=base)


def actor(token, role, deadline, label=None):
    # Decode hints for preflight only. Spring Security performs all trust checks.
    label = label or role.title()

    def check(condition, message):
        require(condition, f"{label}: {message}")

    check(isinstance(token, str) and token, "Paste the access token, not an empty value.")
    check(not token.lower().startswith("bearer "), "Remove the Bearer prefix and paste only the access token.")
    check(re.fullmatch(r"[\w-]+\.[\w-]+\.[\w-]+", token, re.ASCII),
          "Expected a three-part JWT. Copy the complete raw access_token without quotes.")
    try:
        payload = token.split(".")[1]
        claims = json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))
    except ValueError:
        raise Invalid(f"{label}: Cannot decode JWT claims. Copy the complete access token again.") from None
    check(isinstance(claims, dict), "Invalid JWT claims. Obtain a fresh access token.")
    check(claims.get("token_use") == "access", "Use access_token, not an ID or refresh token.")
    audience = claims.get("aud")
    if isinstance(audience, str):
        audience = [audience]
    check(isinstance(audience, list) and "java-events-platform" in audience,
          "Missing java-events-platform audience. Check the Keycloak client and realm.")
    check(isinstance(claims.get("roles"), list) and role in claims["roles"],
          f"Missing {role} role. Check realm role assignment and sign in again.")
    try:
        subject = str(uuid.UUID(claims["sub"]))
    except (KeyError, AttributeError, TypeError, ValueError):
        raise Invalid(f"{label}: Expected a UUID subject. Check the identity provider.") from None
    check(subject == claims["sub"].lower(), "Expected a hyphenated UUID subject.")
    check(type(claims.get("exp")) is int, "Missing or invalid expiry. Obtain a fresh access token.")
    now = time.time()
    for key in ("nbf", "iat"):
        if key in claims:
            check(type(claims[key]) is int and claims[key] <= now,
                  f"Invalid or future {key}. Check clock synchronization and sign in again.")
    check(claims["exp"] > deadline, "Token expired or expires too soon. Renew it or shorten PERF_SECONDS.")
    return dict(sub=subject, exp=claims["exp"], token=token)


def validate_tokens(organizer_token, participants, deadline):
    # The interactive generator prompts only after validation of the preceding token.
    organizer = actor(organizer_token, "ORGANIZER", deadline())
    users = []
    seen = {}
    for index, token in enumerate(participants, 1):
        user = actor(token, "PARTICIPANT", deadline(), f"Participant {index}")
        previous = seen.get(user["sub"])
        require(previous is None, f"Participant {index}: Same subject as participant {previous}. "
                                  "Sign in with a different participant account.")
        seen[user["sub"]] = index
        users.append(user)
    return organizer, users


def credentials(data, count, deadline):
    require(isinstance(data, dict) and isinstance(data.get("participants"), list),
            "Invalid credential file. Run make perf-auth.")
    require(len(data["participants"]) >= count, f"Supply at least {count} participants via make perf-auth.")
    return validate_tokens(data.get("organizer"), data["participants"][:count], lambda: deadline)


def private_store():
    STORE.mkdir(mode=0o700, exist_ok=True)
    require(not STORE.is_symlink() and STORE.stat().st_uid == os.getuid(), "Use a private performance directory.")
    STORE.chmod(0o700)


def save_tokens():
    count = integer(os.getenv("PERF_VUS", "2"), 0, 256, "PERF_VUS")
    seconds = integer(os.getenv("PERF_SECONDS", "30"), 1, 3600, "PERF_SECONDS")
    require(sys.stdin.isatty(), "Use a private interactive terminal for perf-auth.")
    warnings.simplefilter("error", getpass.GetPassWarning)
    organizer = getpass.getpass("Organizer access token: ").strip()
    participants = (getpass.getpass(f"Participant {i + 1} access token: ").strip() for i in range(count))
    _, users = validate_tokens(organizer, participants, lambda: time.time() + seconds + 60)
    data = {"organizer": organizer, "participants": [u["token"] for u in users]}
    # Earlier inputs may have expired while the remaining users signed in.
    credentials(data, count, time.time() + seconds + 60)
    private_store()
    with tempfile.TemporaryDirectory(dir=STORE) as tmp:
        path = Path(tmp) / "tokens.json"
        path.write_text(json.dumps(data))
        path.chmod(0o600)
        os.replace(path, TOKENS)
    print("Saved private access tokens. Remove .performance/tokens.json after use.")


def load_tokens(plan):
    require(TOKENS.is_file(), "Missing credentials. Run make perf-auth first.")
    for path in (STORE, TOKENS):
        info = path.lstat()
        require(not stat.S_ISLNK(info.st_mode) and info.st_uid == os.getuid() and not info.st_mode & 0o077,
                "Credentials must be owner-only. Run make perf-auth again.")
    count = plan["vus"] if plan["mode"] in ("smoke", "register", "capacity") else 0
    return credentials(json.loads(TOKENS.read_text()), count, time.time() + int(plan["duration"][:-1]) + 60)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def api(url, user, body=None):
    request = urllib.request.Request(url, data=json.dumps(body).encode() if body else None,
                                     headers={"Content-Type": "application/json",
                                              "Authorization": "Bearer " + user["token"]})
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
    try:
        with opener.open(request, timeout=10) as response:
            require(response.status == (201 if body else 200), "Unexpected fixture HTTP status.")
            return json.load(response)
    except urllib.error.HTTPError as error:
        raise Invalid(f"Fixture HTTP {error.code}. Check endpoint, roles, identity and token lifetime.") from None
    except (urllib.error.URLError, TimeoutError):
        raise Invalid("API unavailable. Check PERF_BASE_URL, TLS and the running application.") from None


def command(args, message):
    result = subprocess.run(args, capture_output=True, text=True, timeout=20)
    require(result.returncode == 0, message)
    return result.stdout.strip()


def sql(statement):
    return command(["docker", "compose", "exec", "-T", "postgres", "psql", "-XAt", "-v", "ON_ERROR_STOP=1",
                    "-U", "events", "-d", "events", "-c", statement],
                   "PostgreSQL check failed. Verify make up and the local events database.")


def verify_state(plan):
    event = uuid.UUID(plan["event"])
    row = sql(f"""
        SELECT e.capacity, count(r.id) FILTER (WHERE r.status='CONFIRMED'),
               count(DISTINCT r.participant_id) FILTER (WHERE r.status='CONFIRMED'),
               count(r.id) FILTER (WHERE r.status='CANCELLED'),
               (SELECT count(*) FROM waitlist_entries WHERE event_id=e.id)
        FROM events e LEFT JOIN registrations r ON r.event_id=e.id
        WHERE e.id='{event}' AND e.status='OPEN' GROUP BY e.id
    """)
    require(row, "Fixture missing from the local PostgreSQL database.")
    capacity, active, distinct, cancelled, waiting = map(int, row.split("|"))
    print(f"PostgreSQL capacity={capacity} confirmed={active} distinct={distinct} "
          f"cancelled={cancelled} waitlist={waiting}")
    cycling = plan["mode"] == "register"
    require(capacity == plan["capacity"] and active == distinct == (0 if cycling else capacity)
            and (cancelled > 0 if cycling else cancelled == 0) and waiting == 0,
            "Persisted participation invariant failed.")


def runner(env):
    default = "native" if "microsoft" in platform.release().lower() else "docker"
    engine = env.get("PERF_K6", default)
    require(engine in ("native", "docker"), "PERF_K6 must be native or docker.")
    return engine


def native_environment(directory):
    # Avoid inherited debug, proxy, TLS bypass and k6 configuration flags.
    return {"HOME": str(directory), "K6_NO_USAGE_REPORT": "true",
            **{key: os.environ[key] for key in ("SSL_CERT_FILE", "SSL_CERT_DIR") if key in os.environ}}


def check_native(binary):
    require(binary.is_file() and os.access(binary, os.X_OK), "Run make perf-install to install pinned native k6.")
    with tempfile.TemporaryDirectory() as tmp:
        result = subprocess.run([str(binary), "version"], env=native_environment(tmp),
                                timeout=10, capture_output=True, text=True)
    require(result.returncode == 0 and result.stdout.split()[1:2] == [f"v{VERSION}"],
            f"Expected native k6 v{VERSION}. Run make perf-install.")


def install_native():
    require(sys.platform == "linux", "Install the native Linux binary from inside WSL or Linux.")
    private_store()
    with tempfile.TemporaryDirectory(dir=STORE) as tmp:
        binary = Path(tmp) / "k6"
        with binary.open("wb") as output:
            subprocess.run(["docker", "run", "--rm", "--network", "none", "--entrypoint", "/bin/cat",
                            IMAGE, "/usr/bin/k6"], stdout=output, check=True)
        binary.chmod(0o700)
        check_native(binary)
        os.replace(binary, NATIVE)
    print(f"Installed k6 v{VERSION} at {NATIVE.relative_to(HERE.parent)}")


def k6(plan, engine, inspect=False, probe=False):
    script = "health.js" if probe else "workload.js"
    with tempfile.TemporaryDirectory(prefix="events-k6-") as tmp:
        path = Path(tmp) / "plan.json"
        path.write_text(json.dumps(plan))
        path.chmod(0o600)
        shutil.copyfile(HERE / script, Path(tmp) / script)
        if engine == "native":
            args = [str(NATIVE)]
            env = native_environment(tmp)
            filename = str(Path(tmp) / script)
        else:
            args = ["docker", "run", "--rm", "--network", "none" if inspect else "host",
                    "--user", f"{os.getuid()}:{os.getgid()}", "-e", "K6_NO_USAGE_REPORT=true",
                    "-v", f"{tmp}:/input:ro", IMAGE]
            env = None
            filename = f"/input/{script}"
        if inspect:
            subprocess.run(args + ["inspect", "--execution-requirements", filename],
                           env=env, stdout=subprocess.DEVNULL, check=True)
            return
        flags = ["--summary-mode", "disabled"] if probe else ["--summary-mode", "full", "--summary-time-unit", "ms"]
        return subprocess.run(args + ["run", "--quiet", *flags, filename], env=env).returncode


def preflight(base, engine):
    url = base + "/actuator/health"
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
    try:
        with opener.open(url, timeout=5) as response:
            require(response.status == 200 and json.load(response).get("status") == "UP",
                    "Host health is not UP. Check application dependencies.")
    except (OSError, ValueError, AttributeError):
        raise Invalid("Host health failed. Check the application, PERF_BASE_URL and TLS trust.") from None
    print(f"Host GET {url} returned 200 UP", flush=True)
    status = k6({"url": url}, engine, probe=True)
    hint = ("On WSL run make perf-install and select PERF_K6=native."
            if engine == "docker" else "Check native k6 connectivity and TLS trust.")
    require(status == 0, f"{engine} k6 health failed. No fixture created. {hint}")
    print(f"{engine} k6 health returned 200 UP", flush=True)


def run(mode):
    if mode == "auth":
        return save_tokens()
    if mode == "install":
        return install_native()
    engine = runner(os.environ)
    if engine == "native":
        check_native(NATIVE)
    if mode == "check":
        k6({"url": "http://127.0.0.1:8080/actuator/health"}, engine, inspect=True, probe=True)
        for name in MODES:
            k6(settings(name, {}), engine, inspect=True)
            print(f"Validated {name} ({engine})")
        return

    plan = settings("read" if mode == "health" else mode, os.environ)
    preflight(plan["base"], engine)
    if mode == "health":
        return
    organizer, users = load_tokens(plan)
    if users:
        sql("SELECT 1")
    if mode.startswith("cache-"):
        require(command(["docker", "compose", "exec", "-T", "redis", "redis-cli", "PING"],
                        "Cache comparison requires local Redis.") == "PONG", "Redis is not ready.")
    fixture = "read" if mode.startswith("cache-") else mode
    title = f"THE WOLF k6 {fixture} {uuid.uuid4()}"
    api_root = plan["base"] + "/api/v1/events"
    body = {"organizerId": organizer["sub"], "capacity": plan["capacity"], "title": title,
            "startsAt": datetime.fromtimestamp(time.time() + 7200, timezone.utc).isoformat()}
    event = str(uuid.UUID(api(api_root, organizer, body)["id"]))
    print(f"Fixture {event} | {mode} | {plan['vus']} VUs | {plan['duration']}", flush=True)
    url = f"{api_root}/{event}"
    for user in [organizer, *users]:
        details = api(url, user)
        require(details["id"] == event and details["title"] == title, "Unexpected fixture response.")
    if users:
        require(sql(f"SELECT capacity FROM events WHERE id='{event}'") == str(plan["capacity"]),
                "API and local PostgreSQL must use the same fixture database.")
    if mode.startswith("cache-"):
        exists = command(["docker", "compose", "exec", "-T", "redis", "redis-cli", "EXISTS",
                          f"events:details:v1:{event}"], "Cache comparison requires local Redis.")
        require(exists == ("1" if mode == "cache-on" else "0"), "Unexpected cache state. Check EVENT_CACHE_ENABLED.")
    deadline = time.time() + int(plan["duration"][:-1]) + 60
    require(all(u["exp"] > deadline for u in [organizer, *users]), "Renew access tokens after fixture setup.")
    plan.update(event=event, url=url, participants=users)
    if not users or mode == "smoke":
        plan["reader"] = organizer
    print("Measurement start", datetime.now(timezone.utc).isoformat(), flush=True)
    status = k6(plan, engine)
    print("Measurement end", datetime.now(timezone.utc).isoformat())
    if users:
        verify_state(plan)
    require(status == 0, f"k6 exited with status {status}. Review thresholds and failures.")


if __name__ == "__main__":
    try:
        require(len(sys.argv) == 2, "Use make perf-check, perf-auth or a workload target.")
        run(sys.argv[1])
    except Invalid as error:
        sys.exit(str(error))
    except (ValueError, KeyError, TypeError, AttributeError):
        sys.exit("Invalid configuration, credential file or API response.")
    except (OSError, subprocess.SubprocessError, EOFError, getpass.GetPassWarning):
        sys.exit("Check Docker, image availability, permissions and terminal access.")
