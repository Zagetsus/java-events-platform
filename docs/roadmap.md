# Roadmap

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

- [ ] Add participants to a waitlist when capacity is reached
- [ ] Define deterministic FIFO ordering
- [ ] Allow participants to withdraw from the waitlist
- [ ] Automatically promote participants when capacity becomes available
- [ ] Prevent conflicting registrations and waitlist entries
- [ ] Handle event cancellation across participation models
- [ ] Ensure transactional consistency under concurrent operations
- [ ] Add waitlist integration and concurrency tests
- [ ] Add waitlist and promotion observability

## Phase 4 — Distributed workflows

- [ ] Introduce Kafka for domain events
- [ ] Add asynchronous notifications
- [ ] Introduce Redis where caching or coordination is justified

## Phase 5 — Production readiness

- [x] Establish application observability foundation
- [x] Establish integration testing infrastructure
- [x] Establish concurrency and overbooking prevention
- [x] Establish automated code quality checks
- [x] Enforce Conventional Commits and Git hooks
- [ ] Introduce distributed tracing
- [ ] Configure monitoring dashboards and alerting
- [ ] Implement CI/CD pipeline
- [ ] Perform load and stress testing
- [ ] Define service-level objectives (SLOs)