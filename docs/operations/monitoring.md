<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Centralized Metrics and Dashboards

The optional local monitoring project is independent of the application,
business infrastructure and Keycloak. Starting it leaves application export
disabled. It accepts OTLP metrics only. [Trace export](observability.md#distributed-tracing)
has a separate endpoint and switch.

## Local setup

Use Docker Compose v2 with BuildKit, Make and OpenSSL. From the project root run

```sh
make monitoring-up
make monitoring-ps
```

1. Start the existing business services and application as usual. Set
   `OTLP_METRICS_ENABLED=true` in a private copy of the IntelliJ or VS Code
   run configuration, or run `OTLP_METRICS_ENABLED=true make run` with your
   existing issuer and truststore settings. Restart the application after changes.
2. Open [Grafana](http://127.0.0.1:3000). Sign in as `admin`. Read the generated
   password privately from `.monitoring/grafana_password`. The parent directory
   is owner-only. Keep it private. The container reads the file as a Compose
   secret on first initialization. Changing the file does not reset an existing
   Grafana database password.
3. Open **Dashboards → THE WOLF**. The Prometheus data source and both dashboards
   load from read-only files. Edit the source JSON to persist changes.
4. Check [Prometheus targets](http://127.0.0.1:9090/targets) and
   [alerts](http://127.0.0.1:9090/alerts). Query
   `process_uptime{application="java-events-platform"}` to confirm application
   samples. A healthy scrape alone only confirms Collector reachability.
5. Use `make monitoring-down` to stop monitoring. The Prometheus and Grafana
   volumes persist. Disable export before the next application launch if monitoring
   stays offline. No business data or application credentials are shared.

## Pipeline and interpretation

| Boundary | Local setting |
|---|---|
| Micrometer → Collector | `OTLP_METRICS_URL=http://127.0.0.1:4319/v1/metrics`, cumulative OTLP/HTTP every 15 seconds |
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
to render Compose, check provisioning paths, validate Prometheus rules and
parse all dashboard expressions without starting monitoring containers.

- [ADR-0012 — Centralized metrics](../architecture/ADR/0012-centralize-metrics-through-otlp.md)
- [Observability flow](../architecture/diagrams/observability-flow.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
