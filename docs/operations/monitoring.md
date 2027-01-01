<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Local Metrics, Logs and Traces

The optional local monitoring project is independent of the application,
business infrastructure and Keycloak. Starting it leaves application export
disabled. Metrics and traces share the OTLP/HTTP receiver. Logs come
only from application JSON files. Loki and Tempo have no published ports.

## Local setup

Use Docker Compose v2 with BuildKit, Make and OpenSSL. From the project root run

```sh
make monitoring-up
make monitoring-ps
```

1. Launch the application with the [local options](#ide-and-command-line-options)
   below. Keep the existing issuer, truststore and business service settings.
2. Open [Grafana](http://127.0.0.1:3000). Sign in as `admin`. Read the generated
   password privately from `.monitoring/grafana_password`. The parent directory
   is owner-only. Keep it private. The container reads the file as a Compose
   secret on first initialization. Changing the file does not reset an existing
   Grafana database password.
3. Open **Dashboards → THE WOLF**. All three data sources and both dashboards
   load from read-only files. Edit the source JSON to persist changes.
4. Check [Prometheus targets](http://127.0.0.1:9090/targets) and
   [alerts](http://127.0.0.1:9090/alerts). Query
   `process_uptime{application="java-events-platform"}` to confirm application
   samples. A healthy scrape alone only confirms Collector reachability.
5. Use `make monitoring-down` to stop monitoring. All storage volumes and file checkpoints persist. Disable export before the next application launch if monitoring
   stays offline. Treat diagnostic data as private.

## IDE and command-line options

Run `make monitoring-up` as the same non-root user who runs the application.
Use the repository root as working directory. In IntelliJ duplicate **Java
Events Platform** and add environment variables. In VS Code add the values
to the Java launcher's local `env` map or inherit them from the environment
that starts VS Code. Keep the shared launchers free of export settings.
Restart the application after changing options.

| Setting | Effect |
|---|---|
| `OTLP_METRICS_ENABLED=true` | Push metrics to the existing Collector pipeline |
| `OTLP_TRACES_ENABLED=true` | Push sampled spans to `http://127.0.0.1:4319/v1/traces` |
| `OTLP_TRACES_ENDPOINT` | Override the complete trace URL, independently of metrics |
| `SPRING_PROFILES_INCLUDE=local-logs` | Add the rotating application file alongside console JSON |
| `TRACING_SAMPLING_PROBABILITY=1` | Sample all local roots during diagnosis. Default 0.1. Upstream sampling still applies. |

Each signal is optional. For a short session with the usual application
environment already configured, run

```sh
SPRING_PROFILES_INCLUDE=local-logs OTLP_METRICS_ENABLED=true \
  OTLP_TRACES_ENABLED=true TRACING_SAMPLING_PROBABILITY=1 make run
```

## Investigate a workflow

1. Enable traces and file logging. Enable the scheduled publisher and
   notifications, then register a participant in an open event. Record
   the approximate request time. Start with the last 15 minutes in Grafana.
2. In **Explore → THE WOLF · Loki**, find the registration operation.

   ```logql
   {service_name="java-events-platform"} | json | operation="register"
   ```

3. Expand a matching line and select **Open trace**. Compare the HTTP
   server span with each `outbox.publish` attempt and its
   `notifications.process` child. Retries have distinct span IDs. Check
   the inbox and outbox when investigating delivery guarantees.
4. From **Explore → THE WOLF · Tempo**, look up the trace ID directly
   or search for traces containing a publication attempt.

   ```traceql
   { resource.service.name = "java-events-platform" && name = "outbox.publish" }
   ```

5. Select a span and open its logs. The reverse link searches by trace
   ID with five minutes on either side of the span. Widen the time
   range for delayed retries. For one attempt, filter the parsed JSON.

   ```logql
   {service_name="java-events-platform"} | json | traceId="<trace-id>" | spanId="<span-id>"
   ```

The IDs are query-time fields. Only the fixed service name becomes an
OTLP index label. Successful sends and inbox processing need not produce
log lines. Check spans and metrics too. A log can have a trace ID even
when sampling, expiration or export failure leaves no stored trace.

## Local files and retention

- The profile logs `io.github.zagetsus.events` to
  `.monitoring/logs/events.json`. Console logging stays enabled. Files roll
  daily or at 10 MB. Logback retains three days of archives with a 100 MB
  archive cap. Keep this directory dedicated to one application process.
- Make creates owner-only log and offset directories. The Collector uses
  your numeric UID/GID, reads only the log directory through a read-only
  mount and writes file checkpoints to `.monitoring/offsets`. If startup
  fails, check ownership and Docker file sharing. Avoid world-writable
  mounts. Keep credentials outside both directories.
- The reader follows uncompressed, renamed archives by fingerprint. It
  starts new files at the beginning and resumes saved offsets after restart.
  Removing checkpoints can replay retained logs. Old files can be collected
  even after the profile is disabled. Malformed JSON is dropped. Rotation,
  backend outages, old timestamps and crashes can cause gaps or duplicates.
- Loki and Tempo use separate local volumes with 72-hour retention targets.
  Deletion is asynchronous. These time limits do not cap volume sizes.
  Check available disk and avoid recording tokens, credentials or payloads.

## Pipeline and interpretation

| Boundary | Local setting |
|---|---|
| Micrometer → Collector | `OTLP_METRICS_URL=http://127.0.0.1:4319/v1/metrics`, cumulative OTLP/HTTP every 15 seconds |
| Collector → Tempo | Internal OTLP/HTTP at `tempo:4318` |
| Collector → Loki | Internal native OTLP at `loki:3100/otlp` |
| Prometheus → Collector | Internal `collector:8889/metrics` every 15 seconds, inactive series expire after one minute |
| Grafana → Prometheus | Server-side `http://prometheus:9090`, provisioned UID `wolf-prometheus` |
| Management API | Existing JWT rules, including OPERATOR access to metrics |

The Collector uses `UnderscoreEscapingWithoutSuffixes`. Dots become underscores.
Micrometer exports timers in seconds. Panels divide five-minute rates of
timer sums by rates of counts to show weighted means. Wait for at least
two samples and generate traffic. Idle timers, unobserved outcomes and
disabled components can show no data. A missing series is not a zero.

- **HTTP, JVM & Participation** shows throughput, response errors, latency,
  memory, CPU, GC pauses, JDBC connections, registration outcomes, lock
  query latency and committed promotions.
- **Messaging & Cache** shows backlog, oldest pending age, sampling lag,
  publication retries and latency, notification processing, dead letters,
  Redis reads, writes, failures and after-commit evictions. Enable the
  publisher, consumer and cache independently to populate their panels.

For several application processes give each a stable distinct resource
attribute, for example `OTEL_RESOURCE_ATTRIBUTES=service.instance.id=worker-1`.
Never use a user ID, message ID, UUID or token as a label. All publishers
here observe one database. The maximum backlog avoids counting it twice.
A stale high sample can dominate that maximum. Compare per-instance sample
age and check clock synchronization. Separate independent databases before
aggregating them. See [metric semantics](observability.md#messaging-metrics).

## Initial alert rules

These starting thresholds are operational defaults. They have not been
calibrated against production traffic or adopted as SLOs. Prometheus
evaluates every 15 seconds. There is no external notification service.

| Alert | Condition | Hold | First check |
|---|---|---|---|
| EventsHttpErrors | 5xx ratio above 5% over 5 min | 5 min | Traffic volume and error logs |
| EventsOutboxGrowing | Maximum pending count increases by more than 100 over 10 min | 5 min | Arrival rate, broker and retries |
| EventsOutboxAging | Oldest pending age above 300 s | 5 min | Deferred or blocked predecessors |
| EventsOutboxSampleStale | Latest successful sample older than 90 s | 2 min | Publisher cycles and database access |
| EventsNotificationFailures | Observed increase in processing or dead-letter failures over 5 min | 2 min | Inbox transactions and broker acknowledgments |
| EventsTelemetryMissing | No application uptime series after expiry or scrape loss | 2 min | Application, export settings and Collector |

Starting monitoring with export disabled will eventually trigger missing
telemetry. That rule checks the application as a whole. Freshness needs a
successful initial sample. A disabled scheduler produces no backlog series.
Counter-based rules need a previous sample to observe an increase.

## Security and validation

Only loopback ports 3000, 9090 and 4319 are published. The Collector
receiver and Prometheus trust local processes. Avoid untrusted shared
hosts. Production deployments require separate authentication, TLS,
isolation, retention and operational policies. The optional stack has no
access to protected Actuator endpoints. Monitoring errors do not participate
in business transactions.

With Docker Compose, Python 3, PyYAML and Prometheus 3.17.0 `promtool` on
PATH, run `python3 config/monitoring/validate.py`. CI uses the same command
to check the five-service Compose model, pipeline routing, mounts, retention,
index labels, Grafana provisioning, correlation links and Prometheus rules
and expressions without starting monitoring containers. These static checks
do not exercise ingestion or the application workflow.

- [ADR-0012 — Centralized metrics](../architecture/ADR/0012-centralize-metrics-through-otlp.md)
- [ADR-0013 — Local logs and traces](../architecture/ADR/0013-correlate-local-logs-and-traces.md)
- [Observability flow](../architecture/diagrams/observability-flow.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
