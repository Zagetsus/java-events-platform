<p align="center">
  <sub>THE WOLF · JAVA EVENTS PLATFORM</sub>
</p>

<p align="center">
  <img src="../../.github/assets/java-events-platform.png"
       alt="Java Events Platform"
       width="180" />
</p>

<h1 align="center">Architecture Overview</h1>

<p align="center">
  Architectural foundations, module boundaries and transactional workflows.
</p>

<p align="center">
  <img alt="Architecture" src="https://img.shields.io/badge/Architecture-Modular%20Monolith-9E1B32?style=flat-square" />
  <img alt="Design" src="https://img.shields.io/badge/Design-Hexagonal%20Architecture-4169E1?style=flat-square" />
</p>

<p align="center">
  <a href="../../README.md">Project Overview</a> •
  <a href="../roadmap.md">Roadmap</a> •
  <a href="../domain/business-rules.md">Business Rules</a>
</p>

---

## Architectural Approach

The platform follows a modular monolith architecture organized
around business capabilities and guided by Domain-Driven Design
and Hexagonal Architecture principles.

Modules maintain independent domain models and explicit
application contracts while sharing a transactional PostgreSQL
database.

Distributed components are introduced incrementally when
justified by concrete architectural requirements.

## Architectural Layers

| Layer | Responsibility |
|-------|----------------|
| Domain | Business entities, lifecycle transitions and invariants |
| Application | Use cases, workflow orchestration and ports |
| Infrastructure | Inbound and outbound adapters, persistence, transaction management and observability |
| Shared Integration Infrastructure | Coordination between business modules through explicit application ports |

Domain and application code remain independent of Spring MVC,
Micrometer and JDBC implementation details.

## Business Capabilities

| Module | Responsibility | Status |
|--------|----------------|--------|
| Event | Event creation, retrieval and lifecycle management | Implemented |
| Registration | Participant registration, cancellation and capacity enforcement | Implemented |
| Waitlist | Enrollment, withdrawal and FIFO promotion | Implemented |
| Messaging | Transactional outbox and optional Kafka relay | Implemented |
| Notifications | Idempotent inbox and durable notification records | Implemented |

## Consistency Model

PostgreSQL is the authoritative source of transactional state.

Operations affecting event capacity and active participation are
coordinated through a pessimistic row-level lock on the event.

Transactions use READ COMMITTED isolation and encompass complete
business workflows.

Registration cancellation and participant promotion execute atomically.
Event cancellation invalidates active participation within the same
transaction without triggering promotion.

## Diagram Catalog

| Diagram | Description |
|---------|-------------|
| [System Context](diagrams/system-context.md) | Current system boundaries and planned external integrations |
| [Module Boundaries](diagrams/module-boundaries.md) | Hexagonal architecture and inter-module coordination |
| [Domain Lifecycles](diagrams/domain-lifecycles.md) | Event, registration and waitlist state transitions |
| [Participation Workflows](diagrams/participation-workflows.md) | Registration, enrollment, withdrawal, promotion and cancellation sequences |
| [Concurrency & Transactions](diagrams/concurrency-and-transactions.md) | FIFO ordering, event locking, capacity consistency and rollback |
| [Observability Flow](diagrams/observability-flow.md) | Business instrumentation, commit-aware metrics and optional local monitoring |

## Architectural Principles

- Business rules must remain independent of infrastructure.
- Modules must expose explicit boundaries.
- Dependencies must point toward the application core.
- Critical business invariants require strong transactional consistency.
- Cross-module workflows must follow explicit application contracts.
- Operational telemetry must not leak infrastructure concerns into the domain.
- Asynchronous communication must account for duplicate messages and failures.
- Infrastructure complexity must be introduced incrementally.

## Architecture Decision Records

| ADR | Decision |
|-----|----------|
| [ADR-0001](ADR/0001-adopt-modular-monolith.md) | Adopt Modular Monolith Architecture |
| [ADR-0002](ADR/0002-adopt-postgresql-and-jdbc-persistence.md) | Adopt PostgreSQL and JDBC Persistence |
| [ADR-0003](ADR/0003-ensure-transactional-capacity-consistency.md) | Ensure Transactional Capacity Consistency |
| [ADR-0004](ADR/0004-adopt-transactional-waitlist-promotion.md) | Adopt Transactional Waitlist Promotion |
| [ADR-0005](ADR/0005-adopt-apache-kafka-for-asynchronous-workflows.md) | Kafka for asynchronous workflows |
| [ADR-0006](ADR/0006-adopt-transactional-outbox-pattern.md) | Transactional outbox |
| [ADR-0007](ADR/0007-poll-transactional-outbox.md) | Polling outbox relay |
| [ADR-0008](ADR/0008-adopt-transactional-inbox.md) | Transactional inbox |
| [ADR-0009](ADR/0009-adopt-redis-for-event-query-caching.md) | Optional Redis event details cache |
| [ADR-0010](ADR/0010-delegate-authentication-and-authorize-jwt-requests.md) | Delegated authentication and JWT authorization |
| [ADR-0011](ADR/0011-propagate-w3c-trace-context.md) | Distributed tracing across messaging |
| [ADR-0012](ADR/0012-centralize-metrics-through-otlp.md) | Centralized metrics through OTLP |
| [ADR-0013](ADR/0013-correlate-local-logs-and-traces.md) | Local log and trace correlation |

## Evolution Strategy

The relay and notification consumer operate independently. PostgreSQL
remains authoritative for business state and notification records.
External delivery is outside the current notification workflow.

Event details may be cached in Redis outside transactions.
Micrometer Tracing and OpenTelemetry connect HTTP requests to Kafka
deliveries through the outbox. The optional [monitoring stack](../operations/monitoring.md) stores metrics, logs and traces and provisions Grafana.

---

<p align="center">
 <sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
</p>