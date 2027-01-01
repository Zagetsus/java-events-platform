<p align="center">
  <sub>THE WOLF · ENGINEERING</sub>
</p>

<h1 align="center">Changelog</h1>

<p align="center">
  Notable changes to the Java Events Platform.
</p>

---

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

> **Task 5.2 complete** — Manual Keycloak validation passed alongside the
> existing baseline of 378 passing automated tests.

### Added

- [Local k6 performance testing](docs/operations/performance.md) with authenticated
  smoke, event reads, registration cycles, capacity contention and Redis comparisons.
  The runner checks persisted participation in PostgreSQL. CI runs offline configuration
  tests only.

- Optional local Loki and Tempo storage, scoped JSON file collection and
  bidirectional Grafana Explore links. See the [investigation guide](docs/operations/monitoring.md#investigate-a-workflow).
- OTLP traces now default to the shared receiver on port 4319.
  Explicit endpoints remain supported. Shared IDE launchers now leave
  metrics export off unless enabled locally.

- Optional [local monitoring](docs/operations/monitoring.md) with Micrometer OTLP metrics,
  OpenTelemetry Collector, Prometheus rules and provisioned THE WOLF Grafana dashboards.
- Redis cache outcomes and last successful outbox sample time. CI validates monitoring
  configuration and dashboard queries without starting the monitoring stack.

- Micrometer Tracing with OpenTelemetry, structured log correlation and opt-in OTLP trace export.
- Flyway V8 persists an optional W3C parent alongside each outbox message.
  Publication attempts and notification processing continue the trace through Kafka headers.

- Optional HTTPS Keycloak realm, persistent local identities and Scalar S256 PKCE.
- [Manual security walkthrough](docs/operations/identity-provider.md) and signed JWT regressions.
- **Issuer compatibility** — access tokens must now carry the exact string `token_use=access`.

- Delegated JWT authentication, endpoint roles and security Problem Details.
- OpenAPI bearer documentation and HTTP tests with ephemeral signing keys.
- Organizer and participant ownership checks using the validated JWT subject.
- Signed HTTP tests covering identity mismatches, cross-event references, terminal records and automatic promotion.
- ADR-0010 documents the trusted actor and ownership checks under the event lock.

- ArchUnit tests for production layer boundaries and cross-module integration adapters.
- JaCoCo HTML and XML reports through Gradle verification and `make coverage`.
- GitHub Actions quality gates and report artifacts for pull requests targeting `main` and pushes to `main`.

### Changed

- Identity mismatches and non-owner event cancellations return 403. Missing and inaccessible participation records share the same 404 response.
- Existing organizer and participant UUIDs must match trusted subjects. Legacy data is not remapped.
- Application startup now requires trusted issuer and JWK set URLs. Automated tests supply their own trust configuration.
- Anonymous health returns only overall status. Actuator info and metrics require OPERATOR.
- Set the Phase 5 development version to `1.0.0-SNAPSHOT`.

## [0.2.0] - 2026-12-30

### Added

- Sampled PostgreSQL outbox backlog and oldest pending age gauges.
- Commit-aware publication and inbox counters and timers, dead-letter acknowledgment counters and structured warnings.
- Actuator inspection examples and messaging recovery guidance.


- Distributed workflow tests for participation, scheduled publication recovery and inbox deduplication after redelivery.
- `make e2e` to run the distributed workflow suite independently.


- Optional Redis 7.4 event details cache with JSON, expiry and PostgreSQL fallback.
- Transactional query bypass and post-commit cancellation eviction.


- Optional asynchronous Kafka notification processing for all seven version 1 contracts.
- Flyway V7 inbox and notification tables with atomic message UUID deduplication.
- Record-level offset commits, infrastructure retries and acknowledged dead-letter recovery.
- Notification policy, PostgreSQL concurrency and Kafka redelivery tests.


- Opt-in Kafka outbox relay with per-event ordering, bounded waits and at-least-once delivery.
- Flyway V6 retry metadata and pending event sequence index.
- Relay tests covering broker acknowledgment, retries, redelivery and concurrent workers.


- Apache Kafka infrastructure using KRaft.
- Spring Kafka integration and messaging configuration.
- Kafka integration testing with Testcontainers.
- Messaging infrastructure documentation.
- Versioned integration event envelope.
- Transactional outbox persistence using PostgreSQL and JDBC.
- Atomic business state and outbox persistence guarantees.
- Transactional integration event recording across event, registration and waitlist workflows.
- [Contract catalog](docs/messaging/event-contracts.md) for all seven version 1 integration events.
- PostgreSQL workflow tests for message contents, counts, rejections and concurrent cancellation.
- Outbox failure tests for registration, automatic promotion and event cancellation.
- Scoped outbox cleanup in integration test fixtures.

### Changed

- Registration and waitlist enrollment reject requests at or after the start time with HTTP 409 and `EVENT_ALREADY_STARTED`.
- Coordinated writes require an active transaction. Outer callers must explicitly select writable `READ_COMMITTED`.
- Event creation truncates start times to microseconds before validation and outbox serialization.
- Event titles allow up to 255 Unicode code points after trimming. [V5 migration guidance](docs/architecture/ADR/0002-adopt-postgresql-and-jdbc-persistence.md#title-length-and-migration-v5) covers existing oversized titles.
- All seven version 1 messages use immutable payloads with explicit JSON names and per-type versions.

## [0.1.0] - 2026-12-30

Initial development release, consolidating the platform foundation,
event management, participant registration and transactional waitlist management.

### Added

- Java 25 and Spring Boot application foundation.
- Modular monolith architecture with hexagonal boundaries.
- PostgreSQL persistence using JDBC and Flyway migrations.
- Event creation, retrieval and cancellation.
- Participant registration and cancellation.
- Transactional event capacity management.
- Deterministic FIFO waitlist ordering.
- Automatic waitlist promotion.
- Transactional participation invalidation.
- REST API documentation with OpenAPI and Scalar.
- Business metrics and structured logging.
- Transaction-aware promotion instrumentation.
- Unit, integration and concurrency tests.
- PostgreSQL integration testing with Testcontainers.
- Docker Compose development environment.
- Makefile-based development commands.
- Architectural decision records.
- Business rules and domain glossary.
- Architecture and sequence diagrams using Mermaid.
- Operational documentation and business metrics catalog.
- GitHub issue and pull request templates.
- Release management configuration.

### Known Limitations

- Authentication and authorization are not yet implemented.
- Asynchronous messaging and distributed infrastructure remain planned.
- Centralized monitoring and alerting are not yet configured.
- Production deployment is not yet available.

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>

[Unreleased]: https://github.com/Zagetsus/java-events-platform/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/Zagetsus/java-events-platform/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/Zagetsus/java-events-platform/releases/tag/v0.1.0
