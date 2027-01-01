<p align="center">
  <sub>THE WOLF · ENGINEERING</sub>
</p>

<p align="center">
  <img src=".github/assets/java-events-platform.png"
       alt="Java Events Platform"
       width="200" />
</p>

<h1 align="center">Java Events Platform</h1>

<p align="center">
  Event management platform focused on transactional consistency,
  limited capacity, deterministic waitlists and reliable participant workflows.
</p>

<p align="center">
  <img alt="Java" src="https://img.shields.io/badge/Java-25-9E1B32?style=flat-square&logo=openjdk&logoColor=white" />
  <img alt="Spring Boot" src="https://img.shields.io/badge/Spring%20Boot-6DB33F?style=flat-square&logo=springboot&logoColor=white" />
  <img alt="PostgreSQL" src="https://img.shields.io/badge/PostgreSQL-4169E1?style=flat-square&logo=postgresql&logoColor=white" />
  <img alt="Gradle" src="https://img.shields.io/badge/Gradle-02303A?style=flat-square&logo=gradle&logoColor=white" />
  <img alt="Status" src="https://img.shields.io/badge/Phase%205-In%20Progress-4169E1?style=flat-square" />
</p>

<p align="center">
  <a href="#overview">Overview</a> •
  <a href="#architecture">Architecture</a> •
  <a href="#getting-started">Getting Started</a> •
  <a href="#documentation">Documentation</a> •
  <a href="docs/roadmap.md">Roadmap</a>
</p>

---

## Overview

Java Events Platform explores the design and implementation of a
transactionally consistent event management system.

The project focuses on realistic engineering challenges, including concurrent
operations, capacity constraints, business invariants, modular boundaries,
database consistency and operational observability.

Distributed components are introduced incrementally, when justified by
concrete architectural requirements.

## Current Status

> **Task 5.2 complete** — [Manual security E2E with local Keycloak](docs/operations/identity-provider.md#manual-security-e2e)
> passed for Scalar sign-in, resource ownership, participation and metrics access.
> The Task 5.2 automated baseline was **378 passing tests**.

Phase 5 — Production Readiness is in progress. The development target is
`1.0.0-SNAPSHOT`. The latest release is [v0.2.0](CHANGELOG.md#020---2026-12-30).

Phase 4 — Distributed Workflows is complete. Kafka infrastructure
and transactional outbox recording are implemented. Business operations
commit independently of broker availability. An
[optional polling relay](docs/operations/messaging.md) publishes committed
messages to Kafka. An independently enabled consumer records notifications
in PostgreSQL. These records represent notification intent only. The
platform does not send email, SMS or push notifications.

| Phase | Scope | Status |
|-------|-------|--------|
| 1 | Foundation | Completed |
| 2 | Registration | Completed |
| 3 | Waitlist & Automatic Promotion | Completed |
| 4 | Distributed Workflows | Completed |
| 5 | Production Readiness | In progress |

See the [project roadmap](docs/roadmap.md) for detailed milestones.

## Features

### Event Management

- Event creation and retrieval
- Event lifecycle management
- Limited event capacity
- Transactional event cancellation

### Registration Management

- Participant registration and cancellation
- Duplicate registration prevention
- Capacity enforcement
- Concurrent registration coordination
- Waitlist priority enforcement

### Waitlist Management

- Explicit participant enrollment
- Deterministic FIFO ordering
- Participant withdrawal
- Automatic transactional promotion
- Independent participation lifecycles
- Consistent invalidation during event cancellation

### Messaging

- Local Apache Kafka broker in KRaft mode
- Seven versioned integration event contracts
- Atomic PostgreSQL outbox writes for event, registration and waitlist workflows
- Idempotent notification persistence with a transactional inbox
- Acknowledged dead-letter publication for invalid integration records

### Observability

- Spring Boot Actuator management endpoints
- Application health information
- Business operation metrics
- [Messaging metrics](docs/operations/observability.md#messaging-metrics) for backlog, publication, inbox processing and dead letters
- Event lock acquisition metrics
- Transaction-aware promotion counter
- Structured logs correlated by `traceId` and `spanId`
- [Distributed tracing](docs/operations/observability.md#distributed-tracing) across HTTP, PostgreSQL outbox, Kafka and notifications. OTLP export defaults to off.

### Optional local monitoring

Run `make monitoring-up` before starting the application. Enable each
signal independently in your local IDE configuration.

| Signal | Environment variable |
|---|---|
| Metrics | `OTLP_METRICS_ENABLED=true` |
| Traces | `OTLP_TRACES_ENABLED=true` |
| Application JSON logs | `SPRING_PROFILES_INCLUDE=local-logs` |

Sign in to
[Grafana](http://localhost:3000) as `admin` using the password in
`.monitoring/grafana_password`. Open **Dashboards → THE WOLF**.
Use `make monitoring-ps` and `make monitoring-down` independently of
the business services. Export is disabled by default.
Use [Grafana Explore](docs/operations/monitoring.md#investigate-a-workflow)
to follow a log into Tempo or find related Loki records from a span.

## Architecture

The platform follows a modular monolith architecture, guided by
Domain-Driven Design and Hexagonal Architecture principles.

Core modules maintain explicit business responsibilities, while
cross-module workflows are coordinated through application ports
and infrastructure integration adapters.

PostgreSQL is the authoritative source of transactional state.

Operations affecting event capacity are coordinated through
event-level pessimistic locking, database constraints and shared
transactional boundaries.

See the [architecture overview](docs/architecture/overview.md)
and the Architecture Decision Records for further details.

## Technology Stack

### Application & Persistence

| Technology | Purpose |
|------------|---------|
| Java 25 | Programming language |
| Spring Boot | Application framework |
| PostgreSQL | Transactional database |
| Spring JdbcClient | Explicit JDBC persistence |
| Flyway | Database schema migrations |
| Spring Data Redis | Optional event details cache |
| Apache Kafka & Spring Kafka | Local broker and client infrastructure |

### Development & Quality

| Technology | Purpose |
|------------|---------|
| Gradle Kotlin DSL | Build automation |
| GNU Make | Development workflow |
| Docker | Local infrastructure |
| JUnit | Automated testing |
| Mockito | Test doubles |
| Testcontainers | PostgreSQL, Redis and Kafka integration testing |
| ArchUnit | Hexagonal architecture and module boundaries |
| JaCoCo | Instruction, line and branch coverage |
| GitHub Actions | Continuous integration |
| Checkstyle | Static code quality checks |
| Spotless | Source code formatting |

### API & Observability

| Technology | Purpose |
|------------|---------|
| OpenAPI | API contracts |
| Scalar | Interactive API documentation |
| Spring Security OAuth2 Resource Server | JWT authentication and role authorization |
| Spring Boot Actuator | Management endpoints |
| Micrometer | Application and business metrics |
| Micrometer Tracing + OpenTelemetry | W3C trace propagation and optional OTLP export |
| SLF4J | Structured application logging |
| OpenTelemetry Collector | OTLP metrics and traces, application file collection |
| Prometheus and Grafana | Local metrics storage, rules and dashboards |
| Loki and Tempo | Local log and trace storage with Grafana correlation |

## Getting Started

### Prerequisites

- Java 25
- Docker with Docker Compose
- GNU Make

### Start Infrastructure

```bash
make up
```

### Run the Application

Configure the trusted identity provider before starting the service.
For optional local HTTPS identity, run `make idp-up` and follow the
[Keycloak setup](docs/operations/identity-provider.md) for browser trust,
IntelliJ, users and Scalar Authorization Code with S256 PKCE.
`make up` and CI remain independent of Keycloak.

Replace the example URLs with the exact issuer and its HTTPS public
signing-key endpoint. Missing trust configuration prevents startup.

```bash
export JWT_ISSUER_URI=https://issuer.example.com
export JWT_JWK_SET_URI=https://issuer.example.com/.well-known/jwks.json
make run
```

Flyway applies the database migrations during application startup.

### Optional Event Query Cache

Compose starts Redis 7.4 Alpine on `127.0.0.1:6379`. The cache is disabled
by default. After `make up`, enable it with the following command.

```bash
EVENT_CACHE_ENABLED=true EVENT_CACHE_TTL=30s make run
```

Set `REDIS_HOST` and `REDIS_PORT` to override localhost and 6379.
Connection and command timeouts default to 500 ms each
(`spring.data.redis.connect-timeout` and `spring.data.redis.timeout`).
Redis is excluded from application health because it is optional.

Only `GET /api/v1/events/{eventId}` uses cached details. Transactional
reads bypass Redis. Misses, corrupt JSON and Redis outages fall back to
PostgreSQL. Missing events are never cached. Cancellation evicts after
commit. A failed eviction or a concurrent stale fill may temporarily
return OPEN after cancellation. TTL runs from the last fill.
See [ADR-0009](docs/architecture/ADR/0009-adopt-redis-for-event-query-caching.md) for limitations.

### Authentication and Authorization

Obtain an RS256 access token from the configured issuer. Send it in the
`Authorization: Bearer <token>` header or use Scalar's bearer authentication.
Only `token_use=access` is accepted. ID tokens are rejected.
The audience must include `java-events-platform`. The validated UUID `sub`
identifies the actor. Expiration is mandatory. The service checks `nbf` and
`iat` when present, with zero clock skew.

The issuer assigns a case-sensitive `roles` array such as
`["ORGANIZER", "PARTICIPANT"]`. Only the three documented roles grant access.
No role implies another. Client-supplied IDs do not establish actor identity.
See [ADR-0010](docs/architecture/ADR/0010-delegate-authentication-and-authorize-jwt-requests.md) for the trust boundary.

| Access | Operations |
|--------|------------|
| Authenticated | Retrieve event details |
| `ORGANIZER` | Create events and cancel owned events |
| `PARTICIPANT` | Register, join waitlists and cancel or withdraw own participation |
| `OPERATOR` | Read Actuator info, metrics and individual metric measurements |
| Anonymous | Basic health and enabled development documentation |

### Resource Ownership

Use the UUID from the validated token's `sub` for `organizerId` when creating
an event and for `participantId` when registering or joining a waitlist.
Both request fields remain required on their respective endpoints.
Additional roles never override ownership.

| HTTP status | Meaning |
|-------------|---------|
| 401 | Missing or invalid bearer credentials |
| 403 | Missing role, body identity mismatch or cancellation by another organizer |
| 404 | Event missing, or a registration or waitlist entry is missing, belongs to another event or belongs to another participant |
| 409 | An authorized owner attempted a disallowed state transition |

These errors use `application/problem+json`. Ownership is checked before
terminal state, including for cancelled registrations and promoted entries.
Other routes are denied by default. The service has no login or token endpoint.

**Existing data** — Stored organizer and participant UUIDs must correspond to
trusted identity provider subjects. The platform does not remap legacy IDs.
Check those associations before enabling access to existing records.

### API Documentation

Scalar and OpenAPI are public in development by default. Set
`API_DOCS_ENABLED=false` to disable both. API operations still require authentication.


| Resource | URL |
|----------|-----|
| Scalar API Reference | http://localhost:8080/docs |
| OpenAPI Specification | http://localhost:8080/v3/api-docs |
| Application Health | http://localhost:8080/actuator/health |
| Application Information | http://localhost:8080/actuator/info |
| Application Metrics | http://localhost:8080/actuator/metrics |

### API Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/v1/events` | Create an event |
| GET | `/api/v1/events/{eventId}` | Retrieve an event |
| POST | `/api/v1/events/{eventId}/cancel` | Cancel an event |
| POST | `/api/v1/events/{eventId}/registrations` | Register a participant |
| DELETE | `/api/v1/events/{eventId}/registrations/{registrationId}` | Cancel a registration |
| POST | `/api/v1/events/{eventId}/waitlist` | Join an event waitlist |
| DELETE | `/api/v1/events/{eventId}/waitlist/{entryId}` | Withdraw from a waitlist |

## Development Workflow

The Makefile provides a consistent interface for common development tasks.

| Command | Description |
|---------|-------------|
| `make help` | Display available commands |
| `make run` | Start the application |
| `make format` | Format source code |
| `make lint` | Run code quality checks |
| `make test` | Execute automated tests |
| `make e2e` | Run [distributed workflow tests](docs/operations/messaging.md#distributed-workflow-testing) |
| `make coverage` | Generate JaCoCo HTML and XML reports |
| `make check` | Run full Gradle verification |
| `make verify` | Format and verify the project |
| `make up` | Start local infrastructure |
| `make down` | Stop local infrastructure |
| `make ps` | List running containers |
| `make db` | Open the PostgreSQL console |

### Local performance testing

On WSL, run `make perf-install` once for native k6. With the API running,
`make perf-health` checks host and runner connectivity. Run `make perf-check` to validate the pinned k6 plans without accessing
the application. Use [Performance and load testing](docs/operations/performance.md)
for secure token entry, authenticated smoke, read and registration load,
limited-capacity contention and matched Redis comparisons. Only offline
configuration tests run in CI. The existing IDE launchers are sufficient.

### Quality Gates

Use Java 25 and a running Docker engine. Testcontainers starts isolated
PostgreSQL, Redis and Kafka instances independently of Docker Compose.
Tests provide ephemeral RSA signing keys and a local mock of the issuer's
public key response. No identity provider or JWT environment variables
are required for Gradle verification or CI.

```bash
make check       # Same verification lifecycle as CI, without rewriting sources
make verify      # Apply formatting locally, then run the checks
make coverage    # Run tests as needed and generate both JaCoCo reports
```

`./gradlew check` runs Checkstyle, Spotless checks and the automated tests,
including the distributed workflows. JaCoCo uses the same Gradle test task.
Coverage is measured across production classes without a minimum threshold.

| Report | Local path |
|--------|------------|
| Test results | `build/reports/tests/test/index.html` |
| JUnit XML | `build/test-results/test/TEST-*.xml` |
| JaCoCo HTML | `build/reports/jacoco/test/html/index.html` |
| JaCoCo XML | `build/reports/jacoco/test/jacocoTestReport.xml` |

The Task 5.1 baseline covers 331 passing tests on Java 25 with JaCoCo 0.8.16.

| Measurement | Covered | Total | Coverage |
|-------------|--------:|------:|---------:|
| Instructions | 5,378 | 5,498 | 97.82% |
| Lines | 1,258 | 1,289 | 97.60% |
| Branches | 290 | 333 | 87.09% |

### Architecture Tests

[ArchitectureTest](src/test/java/io/github/zagetsus/events/ArchitectureTest.java)
uses ArchUnit to inspect production bytecode. Run the rules independently
with `./gradlew test --tests '*ArchitectureTest'`.

- Domain code can use its own domain and the JDK. Application code can also
  use its own application packages. Both layers exclude JDBC and external
  frameworks, including Spring, Kafka, Redis, Jackson and Micrometer.
- Module infrastructure can use its own module, external libraries and
  shared observability. Other modules' implementations remain private.
- Shared participation and messaging adapters connect the
  [module contracts](docs/architecture/diagrams/module-boundaries.md)
  through outbound ports and their models. Only `WaitlistRegistrationAdapter`
  can call `WaitlistObservability` across this boundary for committed promotion metrics.

### Continuous Integration

The [quality gates workflow](.github/workflows/ci.yml) runs on pull requests
targeting `main` and pushes to `main`. It uses Ubuntu 24.04, Temurin 25,
the Gradle wrapper, cached dependencies and the runner's Docker engine.
A new run supersedes older runs for the same pull request. Jobs time out
after 30 minutes.

Open the run in GitHub Actions to inspect failed steps and download
`verification-reports` (tests and Checkstyle) and `jacoco-coverage`
(HTML and XML). Artifacts are retained for 14 days. Failed runs upload
available reports even when a later task could not run.

## Documentation

### Architecture

- [Architecture Overview](docs/architecture/overview.md)
- [Architecture Diagram Catalog](docs/architecture/overview.md#diagram-catalog)
- [ADR-0001 — Adopt Modular Monolith Architecture](docs/architecture/ADR/0001-adopt-modular-monolith.md)
- [ADR-0002 — Adopt PostgreSQL and JDBC Persistence](docs/architecture/ADR/0002-adopt-postgresql-and-jdbc-persistence.md)
- [ADR-0003 — Ensure Transactional Capacity Consistency](docs/architecture/ADR/0003-ensure-transactional-capacity-consistency.md)
- [ADR-0004 — Adopt Transactional Waitlist Promotion](docs/architecture/ADR/0004-adopt-transactional-waitlist-promotion.md)
- [ADR-0005 — Adopt Apache Kafka for Asynchronous Workflows](docs/architecture/ADR/0005-adopt-apache-kafka-for-asynchronous-workflows.md)
- [ADR-0006 — Adopt Transactional Outbox Pattern](docs/architecture/ADR/0006-adopt-transactional-outbox-pattern.md)
- [ADR-0007 — Polling Outbox Relay](docs/architecture/ADR/0007-poll-transactional-outbox.md)
- [ADR-0008 — Transactional Inbox](docs/architecture/ADR/0008-adopt-transactional-inbox.md)
- [ADR-0009 — Redis Event Query Cache](docs/architecture/ADR/0009-adopt-redis-for-event-query-caching.md)
- [ADR-0010 — Delegated authentication and JWT authorization](docs/architecture/ADR/0010-delegate-authentication-and-authorize-jwt-requests.md)
- [ADR-0011 — W3C trace propagation](docs/architecture/ADR/0011-propagate-w3c-trace-context.md)
- [ADR-0012 — Centralized metrics](docs/architecture/ADR/0012-centralize-metrics-through-otlp.md)
- [ADR-0013 — Local logs and traces](docs/architecture/ADR/0013-correlate-local-logs-and-traces.md)

### Domain

- [Business Rules](docs/domain/business-rules.md)
- [Domain Glossary](docs/domain/glossary.md)

### Messaging

- [Integration Event Contracts](docs/messaging/event-contracts.md)
- [Messaging Infrastructure](docs/operations/messaging.md)

### Operations

- [Observability](docs/operations/observability.md)

### Project

- [Roadmap](docs/roadmap.md)
- [Contributing Guidelines](.github/CONTRIBUTING.md)

## Current Limitations

The platform is under active development and is not yet intended
for production deployment.

Production identity provider provisioning, external notification delivery,
external alert delivery and production deployment workflows are not yet
fully implemented.

Keep management endpoints on a restricted network and use HTTPS for bearer requests.

---

<p align="center">
    <sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
</p>
