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
  <img alt="Status" src="https://img.shields.io/badge/Phase%204-Completed-238636?style=flat-square" />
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

Phase 3 — Waitlist & Automatic Promotion has been completed.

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
| 5 | Production Readiness | Planned |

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
- Structured logging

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
| Checkstyle | Static code quality checks |
| Spotless | Source code formatting |

### API & Observability

| Technology | Purpose |
|------------|---------|
| OpenAPI | API contracts |
| Scalar | Interactive API documentation |
| Spring Boot Actuator | Management endpoints |
| Micrometer | Application and business metrics |
| SLF4J | Structured application logging |

### Planned Technologies

- OpenTelemetry
- Prometheus
- Grafana
- Loki
- Tempo

Planned technologies are not required to run the current implementation.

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

```bash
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

### API Documentation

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
| `make check` | Run full Gradle verification |
| `make verify` | Format and verify the project |
| `make up` | Start local infrastructure |
| `make down` | Stop local infrastructure |
| `make ps` | List running containers |
| `make db` | Open the PostgreSQL console |

### Verification

```bash
make verify
```

Docker must be running for PostgreSQL, Redis and Kafka integration tests.
Testcontainers starts isolated instances independently of Docker Compose.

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

Organizer authorization, external notification delivery, distributed tracing,
centralized monitoring and production deployment workflows are not yet
fully implemented.

Management endpoints must be secured before public exposure.

---

<p align="center">
    <sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
</p>