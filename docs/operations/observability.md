<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Observability

The platform uses Spring Boot Actuator, Micrometer and structured
logging to expose application health, operational behavior and
business workflow outcomes.

Observability is implemented within the infrastructure layer,
preserving the independence of domain models and application
use cases.

## Centralized metrics

[Local monitoring](monitoring.md) is optional. Metrics push to the shared
Collector receiver when `OTLP_METRICS_ENABLED=true`. Trace export has its
own switch and endpoint. The shared IDE launchers enable neither exporter.

The optional `local-logs` profile adds rolling Logstash JSON files for Loki.
See [Explore](monitoring.md#investigate-a-workflow) for correlation with Tempo.

## Distributed tracing

Spring Boot connects Micrometer Tracing to OpenTelemetry. Local startup,
CI and `make e2e` require no collector. Configure the application process
with these environment variables.

| Variable | Default | Meaning |
|---|---|---|
| `TRACING_SAMPLING_PROBABILITY` | `0.1` | Fraction of locally rooted traces sampled, from 0 to 1 |
| `OTLP_TRACES_ENABLED` | `false` | Enable batched OTLP/HTTP trace export |
| `OTLP_TRACES_ENDPOINT` | `http://127.0.0.1:4319/v1/traces` | Full HTTP protobuf traces endpoint |

For a short local session with an existing collector, set
`OTLP_TRACES_ENABLED=true` and `TRACING_SAMPLING_PROBABILITY=1` before
starting the application. Use trusted HTTPS endpoints outside local
development. Parent-based sampling follows upstream decisions. Strip
untrusted sampling directives at the ingress when enforcing a sampling budget.

Logstash JSON includes MDC fields `traceId` and `spanId` inside active
scopes. Filter by trace ID to follow work across threads. Each
`outbox.publish` attempt has a distinct span ID. A send failure or database
rollback marks the attempt as an error. Each `notifications.process` span
uses the received producer as parent. Inactive scopes may lack these fields.
Trace identifiers never serve as metric labels or authorization inputs.

Export is best effort. Unsampled traces still propagate context. If spans
are missing, check the sampling decision, exporter switch, endpoint path
and collector availability. Delayed delivery can exceed backend retention.
Use commit-aware metrics and database state to verify delivery outcomes.
See [ADR-0011](../architecture/ADR/0011-propagate-w3c-trace-context.md).

## Management Endpoints

| Endpoint | Purpose |
|----------|---------|
| `/actuator/health` | Anonymous overall status only |
| `/actuator/info` | Application information |
| `/actuator/metrics` | Available metrics |
| `/actuator/metrics/{metricName}` | Metric measurements and available dimensions |

Info and metrics require a bearer token with the `OPERATOR` role.
Set `OPERATOR_TOKEN` to an access token from the trusted issuer before
running the local examples. Keep tokens out of logs and source control.
See [ADR-0010](../architecture/ADR/0010-delegate-authentication-and-authorize-jwt-requests.md) for the token contract.

Sensitive operational endpoints, such as `/actuator/env`, are
not exposed by the current configuration.

## Business Metrics

| Metric | Type | Description |
|--------|------|-------------|
| `events.registration.operation.duration` | Timer | Registration and cancellation duration and outcomes |
| `events.registration.event.lock.duration` | Timer | Duration of the instrumented event retrieval and locking query |
| `events.waitlist.operation.duration` | Timer | Waitlist enrollment and withdrawal duration and outcomes |
| `events.waitlist.promotion.total` | Counter | Number of successfully committed waitlist promotions |
| `events.event.cancellation.duration` | Timer | Event cancellation duration and outcomes |

The event lock timer includes database query execution and
lock acquisition. It is not an isolated measurement of
database lock contention.

## Metric Dimensions

| Dimension | Purpose |
|-----------|---------|
| `application` | Application identifier |
| `operation` | Business operation being executed |
| `outcome` | Execution result |
| `reason` | Bounded rejection or failure classification |

The current application identifier is `java-events-platform`.

Not every dimension applies to every metric.

### Registration Operations

Metric: `events.registration.operation.duration`

| Dimension | Values |
|-----------|--------|
| `operation` | `register`, `cancel` |
| `outcome` | `success`, `rejected`, `error` |
| `reason` | `none`, `event_not_found`, `event_not_open`, `event_already_started`, `duplicate_registration`, `capacity_reached`, `registration_not_found`, `cancellation_not_allowed`, `waitlist_priority`, `invalid_registration`, `internal_error` |

### Event Lock Acquisition

Metric: `events.registration.event.lock.duration`

| Dimension | Values |
|-----------|--------|
| `outcome` | `acquired`, `not_found`, `error` |

This metric applies to the instrumented registration event
lookup and locking operation.

### Waitlist Operations

Metric: `events.waitlist.operation.duration`

| Dimension | Values |
|-----------|--------|
| `operation` | `join`, `withdraw` |
| `outcome` | `success`, `rejected`, `error` |
| `reason` | `none`, `event_not_found`, `event_not_open`, `event_already_started`, `capacity_available`, `duplicate_registration`, `duplicate_waitlist_entry`, `waitlist_entry_not_found`, `withdrawal_not_allowed`, `invalid_waitlist_entry`, `internal_error` |

### Waitlist Promotions

Metric: `events.waitlist.promotion.total`

This counter records successful promotions after confirmation
of the enclosing database transaction.

It does not introduce additional operation, outcome or reason
dimensions. Only the common application tag is present.

The counter is initialized when the application starts.

### Event Cancellation

Metric: `events.event.cancellation.duration`

| Dimension | Values |
|-----------|--------|
| `operation` | `cancel` |
| `outcome` | `success`, `rejected`, `error` |
| `reason` | `none`, `event_not_found`, `not_owner`, `cancellation_not_allowed`, `invalid_event`, `internal_error` |

## Redis event cache

`events.cache.operations.total` counts cache actions with bounded operation
and outcome labels. Transactional read bypasses never contact Redis and
produce no cache measurements.

| Operation | Outcomes | Semantics |
|---|---|---|
| `read` | `hit`, `miss`, `corrupt`, `failed` | Valid entry, absent key, unusable value or failed lookup |
| `write` | `stored`, `failed` | Cache fill after successful PostgreSQL lookup |
| `evict` | `removed`, `absent`, `failed` | Delete result after successful outer commit only |

A failed read falls back to PostgreSQL without a fill attempt. A missing
business event is never cached. A failed eviction cannot undo a commit.

## Messaging Metrics

| Metric | Type | Unit | `outcome` values |
|--------|------|------|------------------|
| `events.outbox.pending` | Gauge | Messages | None |
| `events.outbox.sample.timestamp` | Gauge | Unix seconds at the start of the last successful sample | None |
| `events.outbox.oldest.pending.age` | Gauge | Seconds | None |
| `events.outbox.publication.total` | Counter | Attempts | `published`, `retry_scheduled`, `transaction_failed` |
| `events.outbox.publication.duration` | Timer | Seconds | Same as publication counter |
| `events.notifications.processing.total` | Counter | Attempts | `created`, `duplicate`, `ignored`, `failed` |
| `events.notifications.processing.duration` | Timer | Seconds | Same as processing counter |
| `events.notifications.deadletter.total` | Counter | Send attempts | `published`, `failed` |

All meters carry the common `application` tag. Counters and timers appear
on first use for each outcome. Timers expose count, total time and maximum
through Actuator. Compare deltas within the same process lifetime.

### Backlog freshness

Only an enabled, scheduled publisher registers the gauges. At the start
of a polling cycle, at most once every 15 seconds per instance, one
PostgreSQL aggregate counts every row with `published_at IS NULL` and
calculates the age of the earliest `created_at` using database time.
Deferred retries and blocked successors count toward the backlog.
An empty outbox returns zero for both gauges.

Actuator and OTLP read the cached snapshot without SQL. All three values stay fixed until
the next successful sample. Long cycles, slow queries and polling intervals
above 15 seconds can extend the delay. A failed query logs `sampling_failed`
and preserves the last successful sample. Before the first successful
measurement all three values are unavailable (`NaN`). Check the logs and
[outbox rows](messaging.md#outbox-inspection) before trusting a flat graph.
Multiple publishers observe the same database backlog. Do not sum their gauges.

### Transaction and delivery outcomes

- **Publication** measures the relay transaction including selection, bounded
  Kafka I/O and database completion. Empty successful polls are excluded.
  `published` requires an acknowledged send and a committed publication marker.
  `retry_scheduled` requires committed retry metadata. A failed transaction,
  including startup failure, interruption or rollback after acknowledgment,
  counts as `transaction_failed`. A retry may reuse the same UUID.
- **Processing** measures a decoded message from use case entry through
  transaction completion, including an enclosing transaction when joined.
  `created` records a committed notification. A first claim of `event.created`
  records `ignored`. An existing claim records `duplicate` for any type.
  Processing errors or unsuccessful transaction completion count as `failed`.
  These metrics exclude decoding, dead-letter handling and offset commits.
- **Dead letters** count acknowledged sends as `published` and unconfirmed
  sends as `failed`. Timeouts can hide broker acceptance. Acknowledgment
  does not confirm the source offset commit. Redelivery can repeat a send.

Warnings use bounded reasons and include `messageId` and `eventId` when
available. Dead-letter logs identify the source partition and offset
because invalid records may lack trustworthy IDs. The instrumentation
omits record bodies and participant identifiers.

### Inspecting messaging metrics

Start the [messaging components](messaging.md#notification-consumer)
and exercise the relevant workflows before filtering by outcome.

```bash
metrics=http://localhost:8080/actuator/metrics
curl -H "Authorization: Bearer $OPERATOR_TOKEN" "$metrics/events.outbox.pending"
curl -H "Authorization: Bearer $OPERATOR_TOKEN" "$metrics/events.outbox.oldest.pending.age"
curl -H "Authorization: Bearer $OPERATOR_TOKEN" "$metrics/events.outbox.publication.total?tag=outcome:retry_scheduled"
curl -H "Authorization: Bearer $OPERATOR_TOKEN" "$metrics/events.outbox.publication.duration?tag=outcome:published"
curl -H "Authorization: Bearer $OPERATOR_TOKEN" "$metrics/events.notifications.processing.total?tag=outcome:duplicate"
curl -H "Authorization: Bearer $OPERATOR_TOKEN" "$metrics/events.notifications.processing.duration?tag=outcome:created"
curl -H "Authorization: Bearer $OPERATOR_TOKEN" "$metrics/events.notifications.deadletter.total?tag=outcome:failed"
```

## Metric Cardinality

Metric dimensions must contain bounded sets of values.

The following values must not be used as metric tags:

- Event and integration message identifiers.
- Registration identifiers.
- Participant identifiers.
- Waitlist entry identifiers.
- Raw exception messages.
- Other unbounded or user-generated values.

Business identifiers may be included in appropriately designed
structured logs when necessary for investigation, subject to
privacy and security requirements.

## Outcome Classification

| Outcome | Meaning |
|---------|---------|
| `success` | The instrumented operation completed successfully |
| `rejected` | The operation was rejected because of a business rule or domain validation |
| `error` | An unexpected technical failure occurred |

Business rule rejections are not classified as unexpected
technical errors.

For example, registration rejection due to exhausted capacity is
expected system behavior and does not indicate an application outage.

HTTP validation failures that occur before an instrumented use case
is invoked are not included in these custom business operation timers.

## Transactional Observability

Business operation timers measure the duration and outcome of
instrumented use case execution.

The transaction boundary is included in the measurement when
the use case owns the transaction, as in the current REST workflows.

If an operation participates in a transaction initiated by an
external caller, successful use case completion does not guarantee
that the enclosing transaction has committed.

### Commit-Aware Promotion Counter

Successful waitlist persistence alone is not sufficient to
record a committed promotion.

The implementation registers a transaction synchronization
and increments the promotion counter only when the enclosing
transaction completes with STATUS_COMMITTED.

| Scenario | Counter delta |
|----------|---------------|
| Promotion committed | +1 |
| Promotion rolled back | 0 |
| No eligible promotion | 0 |
| No active transaction synchronization | 0 |

This prevents rolled-back promotions from inflating successful
business operation counts.

The counter is operational telemetry, not a durable audit log
or an authoritative representation of persisted business state.

## Structured Logging

Registration, waitlist and event cancellation workflows produce
structured JSON logs.

### Common Fields

| Field | Description |
|-------|-------------|
| `operation` | Executed business operation |
| `outcome` | Execution result |
| `reason` | Bounded outcome reason |
| `duration_ms` | Operation duration in milliseconds |

Unexpected technical errors also include exception information.

### Log Levels

| Level | Usage |
|-------|-------|
| INFO | Successful business operations and expected business rejections |
| WARN | Promotion metric registration skipped due to missing active transaction synchronization |
| ERROR | Unexpected technical failures |

### Successful Waitlist Enrollment

Illustrative structured log fields:

```json
{
  "message": "Waitlist operation completed",
  "level": "INFO",
  "operation": "join",
  "outcome": "success",
  "reason": "none",
  "duration_ms": 13
}
```

### Rejected Registration

```json
{
  "message": "Registration operation completed",
  "level": "INFO",
  "operation": "register",
  "outcome": "rejected",
  "reason": "capacity_reached",
  "duration_ms": 5
}
```

### Committed Waitlist Promotion

```json
{
  "message": "Waitlist promotion committed",
  "level": "INFO",
  "operation": "promote",
  "outcome": "success",
  "reason": "none"
}
```

Promotion completion logs are emitted only after a successful
transaction commit.

The displayed examples omit standard logging metadata such as
timestamps, logger names and thread information.

## Querying Metrics

Start the application and make sure the corresponding business
operations have been executed.

Timers are registered when operations are first observed.
The promotion counter is registered during application initialization.

### Available Metrics

```bash
curl -H "Authorization: Bearer $OPERATOR_TOKEN" -s http://localhost:8080/actuator/metrics
```

### Successful Registrations

```bash
curl -H "Authorization: Bearer $OPERATOR_TOKEN" -sG \
  --data-urlencode 'tag=operation:register' \
  --data-urlencode 'tag=outcome:success' \
  http://localhost:8080/actuator/metrics/events.registration.operation.duration
```

### Acquired Event Locks

```bash
curl -H "Authorization: Bearer $OPERATOR_TOKEN" -sG \
  --data-urlencode 'tag=outcome:acquired' \
  http://localhost:8080/actuator/metrics/events.registration.event.lock.duration
```

### Successful Waitlist Enrollment

```bash
curl -H "Authorization: Bearer $OPERATOR_TOKEN" -sG \
  --data-urlencode 'tag=operation:join' \
  --data-urlencode 'tag=outcome:success' \
  http://localhost:8080/actuator/metrics/events.waitlist.operation.duration
```

### Committed Waitlist Promotions

```bash
curl -H "Authorization: Bearer $OPERATOR_TOKEN" -s \
  http://localhost:8080/actuator/metrics/events.waitlist.promotion.total
```

### Successful Event Cancellations

```bash
curl -H "Authorization: Bearer $OPERATOR_TOKEN" -sG \
  --data-urlencode 'tag=outcome:success' \
  http://localhost:8080/actuator/metrics/events.event.cancellation.duration
```

## Interpreting Measurements

| Statistic | Description |
|-----------|-------------|
| COUNT | Number of recorded observations or counter increments |
| TOTAL_TIME | Accumulated duration of recorded timer observations |
| MAX | Maximum duration tracked by the timer within its configured time window |

Actuator reports the base unit of timer metrics in seconds.

Average operation duration can be calculated by dividing
TOTAL_TIME by COUNT when COUNT is greater than zero.

Structured logs report operation duration in milliseconds.

Percentile-based latency analysis and production SLOs are not
configured at this stage.

## Validation Strategy

Observability behavior is validated through unit and
PostgreSQL and Kafka integration tests.

| Test Suite | Responsibility |
|------------|----------------|
| RegistrationObservabilityTest | Registration outcomes, rejection reasons and lock measurements |
| WaitlistObservabilityTest | Enrollment, withdrawal and rejection metrics |
| EventCancellationObservabilityTest | Event cancellation outcomes |
| WaitlistPromotionObservabilityIntegrationTest | Commit and rollback behavior of the promotion counter |
| OutboxPublisherIntegrationTest | Sampling, retry scheduling and rollback after acknowledgment |
| NotificationInboxIntegrationTest | Committed processing outcomes and outer rollback |
| NotificationKafkaIntegrationTest | Dead-letter sends and offset recovery |
| DistributedWorkflowE2ETest | Scheduled gauges and bounded metric dimensions |
| ObservabilityConfigurationTest | Actuator endpoint exposure |

For manual validation in Scalar, use an ORGANIZER token and separate
PARTICIPANT tokens for the two participants. Match request IDs to each
token's subject. Switch back to the registration owner to cancel the
registration and the event owner to cancel the event. Use OPERATOR for metrics.

1. Create an event with capacity for one participant.
2. Register the first participant.
3. Add a second participant to the waitlist.
4. Cancel the first registration to trigger automatic promotion.
5. Cancel the event.
6. Inspect the resulting business metrics and application logs.

## Operational Constraints

The current metrics registry is in-memory.

Metric values are local to the running application instance and
are reset when the application restarts.

Metrics are not durable business records and must not be used
as the authoritative source for participant registration counts.

Restrict management network access and use HTTPS outside local development.

Prometheus retains exported samples in a local volume. Loki and Tempo retain local logs and traces. External alert delivery remains out of scope.

## Planned Evolution

| Component | Responsibility |
|-----------|----------------|
| Alert delivery | Routing incident notifications to external providers |

The future observability architecture will be established
during the production readiness phase.

## Related Documentation

- [Observability Flow](../architecture/diagrams/observability-flow.md)
- [Architecture Overview](../architecture/overview.md)
- [Business Rules](../domain/business-rules.md)
- [Roadmap](../roadmap.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>