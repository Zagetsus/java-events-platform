
# Architecture Overview

## Architectural Approach

The platform follows a modular monolith architecture, organized around
business capabilities and guided by Domain-Driven Design (DDD) and
Hexagonal Architecture principles.

The application will evolve incrementally, introducing distributed
components only when justified by concrete requirements.

## Architectural Layers

- Domain: Business entities, value objects, domain services and invariants.
- Application: Use cases, business workflow orchestration and ports.
- Infrastructure: Persistence, messaging and external service adapters.
- Interfaces: REST controllers and inbound adapters.

## Business Capabilities

- Event Management
- Registration Management
- Waitlist Management
- Notifications

## Technology Stack

| Technology | Purpose |
| --- | --- |
| Java 25 LTS | Programming language |
| Spring Boot | Application framework |
| Gradle (Kotlin DSL) | Build automation |
| PostgreSQL | Transactional persistence |
| Apache Kafka | Asynchronous event processing |
| Redis | Optional caching and coordination |
| JUnit | Automated testing |
| Mockito | Test doubles |
| Testcontainers | Integration testing |
| Docker | Containerization |

## Architectural Principles

- Business rules must remain independent of infrastructure.
- Modules must expose explicit boundaries.
- Dependencies must point toward the application core.
- Strong consistency must be guaranteed for critical domain invariants.
- Asynchronous communication must tolerate duplicate messages and failures.
- Infrastructure complexity must be introduced incrementally.
- PostgreSQL is the authoritative source of transactional state.

## Evolution Strategy

The initial implementation will focus on core domain behavior and
transactional consistency.

Messaging, caching, observability and resilience mechanisms will be
introduced as the platform evolves.

