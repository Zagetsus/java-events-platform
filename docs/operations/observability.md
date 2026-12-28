<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Observability

The platform uses Spring Boot Actuator and Micrometer to expose
application health, operational metrics and structured logs.

## Management Endpoints

| Endpoint | Purpose |
|----------|---------|
| `/actuator/health` | Application and dependency health |
| `/actuator/info` | Application information |
| `/actuator/metrics` | Available metrics |

## Business Metrics

| Metric | Description |
|--------|-------------|
| `events.registration.operation.duration` | Registration and cancellation latency and outcomes |
| `events.registration.event.lock.duration` | Event lock acquisition query duration |

### Metric Dimensions

- `operation`: register or cancel.
- `outcome`: success, rejected or error.
- `reason`: bounded business rejection or failure reason.

Entity identifiers must not be used as metric tags.

## Structured Logging

Registration operations produce structured JSON logs containing
the operation, outcome, reason and duration.

Business rule rejections are distinguished from unexpected errors.

## Operational Constraints

Metrics are collected in memory at this stage.

Management endpoints must be protected before public deployment.

Prometheus, Grafana and distributed tracing will be introduced
when the corresponding infrastructure is established.

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>