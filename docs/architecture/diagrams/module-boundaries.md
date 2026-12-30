<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Module Boundaries

## Hexagonal Architecture

Each business module follows a ports and adapters structure.

```mermaid
flowchart TB
    CLIENT["HTTP Client"] --> REST["REST Controller"]

    subgraph MODULE["Business Module"]
        REST --> INPUT["Inbound Port / Use Case Contract"]
        INPUT --> SERVICE["Application Service"]
        SERVICE --> DOMAIN["Domain Model"]
        SERVICE --> OUTPUT["Outbound Port"]
        JDBC["Persistence Adapter"] -.->|Implements| OUTPUT
    end

    JDBC --> PG[(PostgreSQL)]

    classDef domain fill:#32151B,stroke:#9E1B32,color:#F5F5F5
    classDef application fill:#172637,stroke:#7DA6D9,color:#F5F5F5
    classDef adapter fill:#20252D,stroke:#687384,color:#F5F5F5

    class DOMAIN domain
    class INPUT,SERVICE,OUTPUT application
    class REST,JDBC adapter
```

The arrows between application components represent
use case execution. The persistence adapter implements an
application-owned contract.

Transaction management and business observability are composed
in the infrastructure configuration layer.

## Cross-Module Integration

```mermaid
flowchart TB

    subgraph EVENT["Event Module"]
        EC["CancelEventService"]
        EPI["EventParticipationInvalidator"]
        EC --> EPI
    end

    subgraph REG["Registration Module"]
        RS["Registration Services"]
        PS["WaitlistPromotionService"]
        RWR["RegistrationWaitlistRepository"]
        RER["RegistrationEventRepository"]
        RR["RegistrationRepository"]
        RIR["RegistrationInvalidationRepository"]

        RS --> RWR
        PS --> RWR
    end

    subgraph WL["Waitlist Module"]
        WS["Waitlist Services"]
        WPR["WaitlistParticipationRepository"]
        WR["WaitlistRepository"]
        WIR["WaitlistInvalidationRepository"]

        WS --> WPR
    end

    subgraph INTEGRATION["Shared Infrastructure Integration"]
        EPIA["EventParticipationInvalidationAdapter"]
        WRA["WaitlistRegistrationAdapter"]
        RWPA["RegistrationWaitlistParticipationAdapter"]
    end

    EPI --> EPIA
    EPIA --> RIR
    EPIA --> WIR

    RWR --> WRA
    WRA --> WR

    WPR --> RWPA
    RWPA --> RER
    RWPA --> RR

    classDef adapter fill:#172637,stroke:#7DA6D9,color:#F5F5F5
    classDef service fill:#32151B,stroke:#9E1B32,color:#F5F5F5

    class EPIA,WRA,RWPA adapter
    class EC,RS,PS,WS service
```

The diagram represents runtime collaboration through
application-owned ports and their integration adapters.

The shared infrastructure layer connects module contracts
without requiring their business services to depend directly
on other modules' infrastructure implementations.

## Asynchronous Notifications

```mermaid
flowchart LR
    K[Kafka] --> L[NotificationListener]
    L -->|Valid| TX[TransactionTemplate]
    TX --> U[ProcessNotificationUseCase]
    U --> P[NotificationRepository]
    P --> A[PostgresNotificationRepository]
    A --> DB[(Inbox and notifications)]
    L -->|Invalid| D[DeadLetterPublisher]
    D --> T[Kafka dead-letter topic]
```

The listener returns after a successful database commit or dead-letter
acknowledgment. The container then commits the offset. The notifications
module derives recipients exclusively from the incoming payload.

## Event Query Cache

```mermaid
flowchart LR
    GET[GetEventUseCase] -->|Enabled outside transaction| CACHE[RedisEventCache]
    CACHE -->|JSON with TTL| REDIS[(Redis)]
    CACHE -->|Miss or failure| QUERY[GetEventService]
    QUERY --> PG[(PostgreSQL)]
    GET -->|Disabled or transactional| QUERY
    CANCEL[CancelEventUseCase] -->|After commit only| EVICT[Delete cached key]
    EVICT --> REDIS
```

## Transaction Configuration

```mermaid
flowchart LR
    API["REST Controller"] --> OBS["Observability Wrapper"]
    OBS --> TX["TransactionTemplate"]
    TX --> UC["Application Use Case"]
    UC --> PORT["Repository Port"]
    PORT --> ADAPTER["JDBC Adapter"]
    ADAPTER --> DB[(PostgreSQL)]
```

Observability and transaction management remain outside
the domain model.

[Back to Architecture Overview](../overview.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
