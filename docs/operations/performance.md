<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Performance and Load Testing

Task 5.5A provides local workloads against the real authenticated API.
Use a dedicated development database and test identities. These workloads
create durable history and can generate Kafka and notification traffic.
The runner never starts or stops application infrastructure or monitoring.

## Prerequisites

Use Python 3.10+, Make and a trusted local Docker daemon with Compose v2.
Run from the repository root in Linux or WSL. Both runners use k6 2.4.0.

**Windows 11 with WSL and Docker Desktop** defaults to native execution
inside WSL. Run `make perf-install` once and repeat after a pin change.
It copies the Linux binary from `grafana/k6:2.4.0` into the ignored
`.performance/k6-2.4.0` and checks its version. No system installation
or PATH change is needed. Docker may pull the image on first use.

**Other Linux hosts** default to Docker with host networking and local
bind mounts under your numeric UID/GID. Override any check or workload
with `PERF_K6=native` (after installation) or `PERF_K6=docker`.

```sh
make perf-check
make up
make idp-up
```

The first command runs offline Python checks and inspects the health probe
and all six plans with the selected runner. It needs no tokens or application.
CI runs only the Python checks. Gradle verification does not generate load.

Follow [Keycloak setup](identity-provider.md) to establish browser and JVM
trust. Start the existing **Java Events Platform** IDE configuration.
Keep the application connected to the local Compose database. Registration
and smoke checks use its `postgres` service. Cache comparisons also require
the same local `redis` service. If using the shared IDE telemetry settings,
start [monitoring](monitoring.md) separately or disable the exporters locally.

## Check connectivity before authentication

```sh
make perf-health
# Compare both network paths if troubleshooting in WSL
make perf-health PERF_K6=docker
make perf-health PERF_K6=native
```

Python and the selected k6 runner must both receive HTTP 200 with
`status=UP` from `http://127.0.0.1:8080/actuator/health` or the same path
under `PERF_BASE_URL`. These anonymous checks also run before each workload
reads credentials or creates fixtures. They are outside the measured run.

If Python fails, check the IDE application, port, dependencies and TLS trust.
If only Docker reports connection refused, Docker Desktop host networking
may not reach the same loopback listener as WSL. Use native k6 in the WSL
distribution where Python succeeds. Keep the application on loopback and
leave TLS verification enabled. Docker still serves the Compose dependencies.

On Windows 11 with WSL, Python received HTTP 200 with `UP` from the default
health URL while k6 under Docker Desktop with `--network host` received
connection refused. Running pinned k6 2.4.0 directly in WSL returned HTTP
200 with `UP` at the same URL. This correction leaves Docker Desktop's
loopback issue unresolved. The probe checks anonymous health only. Use
`make perf-smoke` to verify authenticated requests.

## Secure identities

Create an ORGANIZER and two distinct PARTICIPANT users in the local
`java-events` realm. For each user use a separate browser profile or
container, authorize **events-scalar** at http://localhost:8080/docs
with Authorization Code and S256 PKCE, and select `openid`.
Privately copy the raw `access_token` from the token exchange in the
Network panel. Do not copy a Bearer prefix, ID token or refresh token.
Never export a HAR, enable HTTP debug logging or put secrets in command
arguments, environment files, screenshots or reports.

```sh
make perf-auth PERF_VUS=2 PERF_SECONDS=30
make perf-smoke
```

Enter the organizer token at the first hidden prompt, then one participant
token per prompt. Use `PERF_VUS=1` for smoke alone or `PERF_VUS=0` for
reads alone during credential entry. Clear the clipboard and Network
history. The runner replaces the owner-only, ignored `.performance/tokens.json`
only after all inputs pass. Each invocation uses a private temporary plan
mounted read-only for Docker. Remove the credential file
after testing. Do not share it or the temporary directory.

Each prompt checks the raw token immediately. An error names the organizer
or participant number and stops before asking for more input. Correct the
reported issue and rerun `perf-auth` with the intended workload duration.
Earlier tokens are checked again before saving. The runner checks claims
for readiness and derives request UUIDs from
`sub`. Spring Security remains responsible for verifying signatures,
issuer, audience, token use, expiry, roles and ownership. The runner
rejects duplicate participant subjects. Every selected token must have
more than the requested duration plus 60 seconds left, including after
fixture preparation. Renew via interactive login and rerun `perf-auth`
if necessary. k6 aborts near expiration or on 401/403. Split long tests
into separately authenticated runs if the issuer lifetime is shorter.
There is no password grant, automatic refresh or authentication bypass.

## Workloads

| Command | Measured work |
|---|---|
| `make perf-smoke` | One VU, one authenticated event read and one registration. Expect 200, 201 and one confirmed seat. |
| `make perf-read PERF_VUS=4 PERF_SECONDS=30` | Four virtual users repeatedly read one warm event as the organizer. |
| `make perf-register PERF_VUS=2 PERF_SECONDS=30` | Two participant identities repeatedly register and cancel their own registration on one event with two seats. |
| `make perf-capacity PERF_VUS=2 PERF_CAPACITY=1` | Each participant attempts one registration against the same event. Exactly one succeeds in this example. |
| `make perf-cache-off PERF_VUS=4 PERF_SECONDS=30` | Read workload with caching disabled. Check the warmed key is absent. |
| `make perf-cache-on PERF_VUS=4 PERF_SECONDS=30` | Equivalent reads with caching enabled. Check the warmed key exists. |

- `PERF_BASE_URL` defaults to `http://127.0.0.1:8080`. Supply an origin only,
  for example `make perf-read PERF_BASE_URL=http://localhost:8081`.
  Plain HTTP is limited to loopback. Only target a trusted test application.
  HTTPS requires a valid chain trusted by the host and k6. Redirects are disabled.
- `PERF_VUS` defaults to 2 and accepts 1–256 for load runs. Smoke always
  uses one VU. Supply at least one distinct participant per registration or
  contention VU. Reads use only the organizer.
- `PERF_SECONDS` defaults to 30 and accepts 1–3600. It bounds one-shot
  scenarios and sets the active duration for closed-loop load. Requests
  time out after 10 seconds. In-flight iterations have 25 seconds to finish.
- `PERF_CAPACITY` defaults to 1 for contention. Set it strictly below
  the VU count. Concurrent dispatch does not guarantee simultaneous arrival.
  Repeat bursts on fresh events to exercise different lock acquisition orders.

## Fixture isolation and correctness

Each invocation creates a uniquely titled event via the organizer API,
starting two hours ahead. Setup verifies the returned event with authenticated
GETs and warms the read path outside the timed workload. The runner prints
the event ID and UTC run window. Setup still appears in application telemetry.

A registration cycle releases only the registration ID returned to that
participant. The cancellation allows the same actor to register again.
A failed cycle aborts the run. Contention accepts only HTTP 409 with the
exact Problem Details reason `CAPACITY_REACHED`. Duplicate registrations,
waitlist priority, other conflicts and authorization failures fail the run.

After registration workloads, a scoped PostgreSQL query checks the open
event's capacity, confirmed count, distinct confirmed participants,
cancellations and waitlist. Smoke and contention must fill exactly the
configured capacity with distinct people and no other participation.
Throughput cycles must leave no active registrations, retain cancellation
history and have no waitlist. The final snapshot cannot detect a transient
violation that was later reversed. Keep the existing concurrency tests.

The runner never truncates tables, flushes Redis or deletes business history.
Even an interrupted run can leave fixtures. Use disposable local data for
repeatable studies and let normal retention policies apply. Do not retry
a failed run against a previous event.

## Reading the results

Capture the terminal summary in an owner-only directory if needed.

```bash
set -o pipefail
umask 077
make perf-register PERF_VUS=2 PERF_SECONDS=30 | tee ".performance/register-$(date -u +%Y%m%dT%H%M%SZ).txt"
```

| Metric | Interpretation |
|---|---|
| `http_reqs`, `workload_requests` | All measured HTTP calls per second, including cancellation traffic |
| `http_req_failed` | Transport and status failures. Only contention treats 409 as an allowed status. |
| `unexpected_responses` | Semantic failures, including a wrong 409 reason, wrong read identity or missing registration ID |
| `workload_latency`, `registration_latency` | Mean, median, p95 and p99 HTTP duration in milliseconds for all requests and registration POSTs respectively |
| `registration_successes`, `capacity_rejections` | Counts and per-second rates |
| `registration_success_rate`, `expected_rejection_rate` | Fractions of registration attempts |

The provisional local latency target is p95 below 1,000 ms across requests
and separately for registration POSTs in the sustained write scenario.
Zero unexpected responses and exact capacity counts are correctness gates.
No throughput target or production SLO is established. Small smoke and
contention samples do not support meaningful percentile estimates.
A nonzero exit requires investigation before using a result.

## Task 5.5A · Local measurements · 2027-01-01

Each measured workload ran for 30 seconds. Each cache configuration had
a separate 10-second warm-up. All four workloads recorded zero unexpected
failures.

| Scenario | VUs | Requests | Requests/s | Mean (ms) | p95 (ms) | p99 (ms) |
|---|---:|---:|---:|---:|---:|---:|
| Read | 4 | 13,369 | 444.09 | 8.67 | 16.72 | 55.86 |
| Registration | 2 | 2,428 | 80.61 | 24.43 | 41.79 | 245.59 |
| Cache enabled | 4 | 24,141 | 801.97 | 4.60 | 5.90 | 12.25 |
| Cache disabled | 4 | 25,095 | 833.77 | 4.46 | 6.58 | 11.00 |

The registration workload completed 1,214 registration and cancellation
cycles, leaving zero confirmed registrations. Its request count and rate
include both operations.

The authenticated smoke and capacity scenarios both passed. For one
available seat, one registration succeeded and the other received the
expected capacity rejection.

These exploratory local measurements establish no production SLO. With
caching enabled, p95 was lower, while p99 was higher and throughput was
lower. This single pair cannot establish a statistically reliable cache
effect. Repeat matched runs before drawing conclusions.

## Matched Redis comparison

1. Set `EVENT_CACHE_ENABLED=false` in the existing application launcher.
   Restart the application and keep Redis running. Run an unrecorded
   `make perf-read` warm-up followed by `make perf-cache-off PERF_VUS=4 PERF_SECONDS=30`.
2. Change only `EVENT_CACHE_ENABLED` to `true`, restart and repeat the
   same warm-up and `make perf-cache-on PERF_VUS=4 PERF_SECONDS=30`.
3. Alternate the order across repeated pairs. Keep the same build, machine,
   JVM, database size, identity, traffic, monitoring flags, TTL and network
   path. Compare median throughput and tail latency across runs and record
   variability. Each run uses a fresh equivalent event. The key check alone
   cannot distinguish a disabled cache from failed writes. Confirm hits,
   misses and failures in Grafana. TTL expiry can cause additional misses.

## Grafana investigation

Enable metrics as described in [monitoring operations](monitoring.md).
Match the printed UTC interval to **THE WOLF · HTTP, JVM & Participation**.
Compare HTTP rates, registration operations by outcome, event lock query
duration, JDBC utilization, CPU and GC. The lock timer includes retrieval.
Use **THE WOLF · Messaging & Cache** for Redis outcomes, backlog freshness,
retries and notification processing. For sampled requests follow
[correlated logs and traces](monitoring.md#investigate-a-workflow).

Grafana uses 15-second samples and five-minute rates or weighted means.
Short bursts may fall between samples. Client percentiles and server means
measure different populations. Registration cycles include reset requests.
The closed-loop driver slows down as responses slow down. Sharing the
host with k6, Kafka and monitoring can distort results. Record the build,
resource limits, settings, UTC window and raw summaries.

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
