<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Observability Flow

## Current Business Instrumentation

```mermaid
flowchart TB

    REG["RegistrationObservability"]
    WL["WaitlistObservability"]
    EVT["EventCancellationObservability"]

    REG --> OBS["BusinessOperationObserver"]
    WL --> OBS
    EVT --> OBS

    OBS --> METRICS["Micrometer MeterRegistry"]
    OBS --> LOGS["SLF4J Structured Logs"]

    REG -->|Event lock timer| METRICS
    WL -->|Committed promotion counter| METRICS

    METRICS --> ACT["Spring Boot Actuator"]
    LOGS --> OUTPUT["Application Log Output"]

    classDef module fill:#32151B,stroke:#9E1B32,color:#F5F5F5
    classDef infra fill:#172637,stroke:#7DA6D9,color:#F5F5F5
    classDef output fill:#163628,stroke:#238636,color:#F5F5F5

    class REG,WL,EVT module
    class OBS,METRICS,LOGS infra
    class ACT,OUTPUT output
```

The infrastructure observability components instrument business
operations without introducing Micrometer dependencies into the
domain model.

## Commit-Aware Promotion Metrics

```mermaid
flowchart TB

    PROMOTE["Persist promoted waitlist entry"]
    UPDATED{"Status updated successfully?"}
    SYNC["Register TransactionSynchronization"]
    COMPLETE["Transaction completion"]
    COMMITTED{"STATUS_COMMITTED?"}
    COUNT["Increment promotion counter"]
    LOG["Write promotion success log"]
    SKIP["Counter remains unchanged"]

    PROMOTE --> UPDATED

    UPDATED -->|Yes| SYNC
    UPDATED -->|No| SKIP

    SYNC --> COMPLETE --> COMMITTED

    COMMITTED -->|Yes| COUNT --> LOG
    COMMITTED -->|Rollback or other status| SKIP

    classDef success fill:#163628,stroke:#238636,color:#F5F5F5
    classDef failure fill:#451A1A,stroke:#9E1B32,color:#F5F5F5

    class COUNT,LOG success
    class SKIP failure
```

A successful persistence update is not sufficient to count a
promotion as committed. The enclosing transaction must finish
successfully.

Promotion metrics are operational telemetry rather than a durable
business audit record.

## Messaging Instrumentation

```mermaid
flowchart LR
    POLL["Scheduled publisher"] -->|At most every 15 seconds| SQL["PostgreSQL aggregate"]
    SQL -->|Successful sample| CACHE["Cached backlog and age"]
    CACHE --> M["Micrometer"]
    RELAY["Relay transaction"] --> TX["Transaction completion"]
    INBOX["Inbox transaction"] --> TX
    TX -->|Outcome and duration| M
    DLT["Dead-letter send"] -->|Acknowledged or failed| M
    M --> ACT["Actuator"]
    TX -->|Retries and failures| LOG["Structured warnings"]
    DLT -->|Source coordinates| LOG
    SQL -->|Sampling failure| LOG

    classDef module fill:#32151B,stroke:#9E1B32,color:#F5F5F5
    classDef infra fill:#172637,stroke:#7DA6D9,color:#F5F5F5
    classDef output fill:#163628,stroke:#238636,color:#F5F5F5
    class POLL,RELAY,INBOX,DLT module
    class SQL,CACHE,TX,M infra
    class ACT,LOG output
```

The [messaging metrics](../../operations/observability.md#messaging-metrics)
separate PostgreSQL completion from Kafka acknowledgment. Consumer offset
commits happen after listener processing.

## Distributed Tracing

```mermaid
flowchart LR
    HTTP["HTTP server span"] --> TX["Business transaction"]
    TX -->|Atomic INSERT| DB["Outbox traceparent"]
    DB --> SEND["Producer attempt"]
    DB --> RETRY["Retry span"]
    RETRY -->|Kafka traceparent| PROCESS["Notification consumer span"]
    PROCESS --> INBOX["Inbox transaction"]
    classDef trace fill:#32151B,stroke:#9E1B32,color:#F5F5F5
    class HTTP,SEND,RETRY,PROCESS trace
```

This example shows a failed first attempt and a successful retry.
Both attempts share the original request parent.

## Planned Observability Stack

```mermaid
flowchart LR

    APP["Java Events Platform"] --> MIC["Micrometer"]
    APP --> LOG["Structured Logs"]
    MIC --> ACT["Actuator Metrics"]

    subgraph PLANNED["Future Observability Infrastructure"]
        ENDPOINT["Prometheus Export Endpoint"]
        PROM["Prometheus"]
        COL["Log Collector"]
        LOKI["Loki"]
        TEMPO["Tempo"]
        GF["Grafana"]
        ALERT["Alerting"]
    end

    MIC -.-> ENDPOINT
    PROM -.->|Scrape| ENDPOINT

    LOG -.-> COL
    COL -.-> LOKI

    APP --> OTEL["OpenTelemetry"]
    OTEL -.-> TEMPO

    GF -.->|Query| PROM
    GF -.->|Query| LOKI
    GF -.->|Query| TEMPO
    GF -.-> ALERT

    classDef current fill:#163628,stroke:#238636,color:#F5F5F5
    classDef planned fill:#32151B,stroke:#9E1B32,color:#F5F5F5

    class APP,MIC,LOG,ACT,OTEL current
    class ENDPOINT,PROM,COL,LOKI,TEMPO,GF,ALERT planned
```

Green components are currently implemented.
Red components and dashed connections represent planned infrastructure.

The current application exposes metrics through Actuator, but
does not yet expose a configured Prometheus scrape endpoint.

The final telemetry pipeline and deployment configuration will
be established during the production readiness phase.

## Related Documentation

- [Observability and Metrics](../../operations/observability.md)
- [Back to Architecture Overview](../overview.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>