<p align="center">
  <sub>THE WOLF · JAVA EVENTS PLATFORM</sub>
</p>

<p align="center">
  <img src="../.github/assets/java-events-platform.png"
       alt="Java Events Platform"
       width="180" />
</p>

<h1 align="center">Development Roadmap</h1>

<p align="center">
  Architectural evolution, engineering milestones and future capabilities.
</p>

<p align="center">
  <img alt="Progress" src="https://img.shields.io/badge/Progress-4%20of%205%20phases%20completed-238636?style=flat-square" />
  <img alt="Current Phase" src="https://img.shields.io/badge/Current-Phase%205-4169E1?style=flat-square" />
</p>

<p align="center">
  <a href="../README.md">Project Overview</a> •
  <a href="architecture/overview.md">Architecture</a> •
  <a href="domain/business-rules.md">Business Rules</a>
</p>

---

## Phase 1 — Foundation

- [x] Define the core domain and business rules
- [x] Initialize the Spring Boot application
- [x] Configure the project structure
- [x] Implement event creation
- [x] Add unit tests

## Phase 2 — Registration

- [x] Register participants in events
- [x] Prevent duplicate registrations
- [x] Enforce event capacity
- [x] Handle registration cancellation
- [x] Ensure transactional capacity consistency
- [x] Add registration integration and concurrency tests

## Phase 3 — Waitlist

- [x] Add participants to a waitlist when capacity is reached
- [x] Define deterministic FIFO ordering
- [x] Allow participants to withdraw from the waitlist
- [x] Automatically promote participants when capacity becomes available
- [x] Prevent conflicting registrations and waitlist entries
- [x] Handle event cancellation across participation models
- [x] Ensure transactional consistency under concurrent operations
- [x] Add waitlist integration and concurrency tests
- [x] Expose waitlist management and event cancellation through REST APIs
- [x] Extend OpenAPI contracts
- [x] Add waitlist, promotion and event cancellation observability

## Phase 4 — Distributed Workflows

- [x] 4.1 — Configure [Kafka infrastructure](operations/messaging.md) and verify broker connectivity
- [x] 4.2A — Implement transactional outbox persistence in PostgreSQL
- [x] 4.2B — Record [versioned integration events](messaging/event-contracts.md) and verify workflow rollback
- [x] 4.2C — Harden participation eligibility, transaction boundaries and integration event contracts
- [x] 4.3 — Publish committed outbox messages to Kafka with acknowledgment and retry
- [x] 4.4 — Persist asynchronous notifications with a [transactional inbox](architecture/ADR/0008-adopt-transactional-inbox.md)
- [x] 4.5 — Add optional Redis caching for event details
- [x] 4.6 — Verify [distributed workflows](operations/messaging.md#distributed-workflow-testing) from HTTP through notification persistence
- [x] 4.7 — Add [messaging observability](operations/observability.md#messaging-metrics) for the outbox, inbox and dead letters

## Phase 5 — Production Readiness

- [x] Establish application observability foundation
- [x] Establish integration testing infrastructure
- [x] Establish concurrency and overbooking prevention
- [x] Establish automated code quality checks
- [x] Enforce Conventional Commits and Git hooks
- [x] 5.1 — Establish [quality gates and continuous integration](../README.md#quality-gates) with ArchUnit, JaCoCo and GitHub Actions
- [x] 5.2 — Authentication and resource authorization
  - [x] 5.2A — [JWT authentication and endpoint roles](architecture/ADR/0010-delegate-authentication-and-authorize-jwt-requests.md).
  - [x] 5.2B — Bind operations to the authenticated subject and enforce [resource ownership](../README.md#resource-ownership)
  - [x] 5.2C — [Local Keycloak integration and manual security E2E](operations/identity-provider.md#manual-security-e2e)
- [x] 5.3 — [Distributed tracing](architecture/ADR/0011-propagate-w3c-trace-context.md) across HTTP, the outbox, Kafka and notifications
- [x] 5.4 — Centralized observability
  - [x] 5.4A — [Centralized metrics, dashboards and initial alert rules](operations/monitoring.md)
  - [x] 5.4B — [Centralized logs, trace storage and correlation](operations/monitoring.md#investigate-a-workflow)
- [ ] Implement continuous delivery
- [ ] 5.5 — Performance and resilience testing
  - [x] 5.5A — [Authenticated k6 workloads and persisted capacity checks](operations/performance.md)
  - [ ] 5.5B — Resilience and dependency outage testing
- [ ] Define service-level objectives (SLOs)

---

<p align="center">
    <sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
</p>
