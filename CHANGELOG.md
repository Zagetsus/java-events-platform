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

### Added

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

[Unreleased]: https://github.com/Zagetsus/java-events-platform/compare/v0.1.0...HEAD
[0.1.0]: https://github.com/Zagetsus/java-events-platform/releases/tag/v0.1.0