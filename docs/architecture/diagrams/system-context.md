<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# System Context

## Current System

The application is deployed as a single Spring Boot modular monolith.
Clients interact with REST endpoints, while developers and operators
use the API documentation and management endpoints.

```mermaid
flowchart LR
    USER["Participant / Organizer"] -->|Bearer JWT| API
    DEV["Developer / Operator"] --> DOCS
    DEV --> ACT
    DOCS -->|Local authorization code + S256 PKCE| IDP["Trusted issuer · local Keycloak"]
    API -->|HTTPS signing key lookup| IDP

    subgraph APP["Java Events Platform"]
        DOCS["Scalar / OpenAPI"] --> API["REST API"]
        API -->|Validated actor UUID on writes| CFG["Use Case Configuration"]
        CFG --> CORE["Business Modules"]
        CORE --> JDBC["JDBC Adapters"]
        CFG --> OBS["Business Observability"]
        OBS --> ACT["Actuator"]
    end

    OBS -->|OTLP metrics and traces| COL["OpenTelemetry Collector"]
    PROM["Prometheus"] -->|Scrape| COL
    GF["Grafana"] -->|Query| PROM
    OBS -->|Optional JSON files| COL
    COL --> LOKI["Loki"]
    COL --> TEMPO["Tempo"]
    GF --> LOKI
    GF --> TEMPO
    DEV --> GF

    CFG -->|Non-transactional event queries| CACHE[Optional event details cache]
    CACHE --> REDIS[(Redis)]
    CACHE -->|Miss or failure| JDBC
    JDBC --> PG[(PostgreSQL)]
    PG -->|Committed outbox| RELAY[Optional polling relay]
    RELAY -->|Integration events| KAFKA[Apache Kafka]
    RELAY -->|Publication outcome| PG
    KAFKA -->|Integration events| INBOX[Optional notification consumer]
    INBOX -->|Atomic inbox and notification writes| PG
    INBOX -->|Invalid records| DLT[Kafka dead-letter topic]

    classDef core fill:#32151B,stroke:#9E1B32,color:#F5F5F5
    classDef infra fill:#172637,stroke:#7DA6D9,color:#F5F5F5

    class CORE,API core
    class JDBC,PG,ACT,OBS,DOCS,CFG infra
```

Spring Security checks the token and endpoint role. Application services
verify the owner under the event lock before cancellation or withdrawal.
Only access tokens with `token_use=access` qualify. See the [security walkthrough](../../operations/identity-provider.md).

## Planned Evolution

```mermaid
flowchart LR
    APP["Java Events Platform"] --> PG[(PostgreSQL)]

    APP -->|Optional integration relay| KAFKA["Apache Kafka"]
    KAFKA --> NOTIFICATIONS["Notification Persistence"]
    APP -->|Optional event details| REDIS[(Redis)]

    classDef current fill:#163628,stroke:#238636,color:#F5F5F5
    classDef planned fill:#32151B,stroke:#9E1B32,color:#F5F5F5

    class APP,PG,KAFKA,NOTIFICATIONS current
    class REDIS current
```

PostgreSQL remains authoritative. Redis never coordinates participation.

The distributed workflow design will be refined during Phase 4.

[Back to Architecture Overview](../overview.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
