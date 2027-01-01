<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Correlate Local Logs and Traces

![ADR-0013](https://img.shields.io/badge/ADR--0013-9E1B32?style=flat-square)
![Status](https://img.shields.io/badge/Status-Accepted-238636?style=flat-square)

<div style="display: grid; grid-template-columns: repeat(3, 1fr); gap: 24px; margin: 24px 0;">
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">DATE</span>
    <br>
    2027-01-01
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">AUTHOR</span>
    <br>
    Luan Verdelho
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">CATEGORY</span>
    <br>
    Observability
  </div>
</div>

---

## Context

Metrics identify changes in latency and failure rates. Investigation
requires a way to follow one request across the outbox, retries and
notification processing. The existing application runs on the host,
emits structured console events and propagates W3C context.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Shared Collector with Loki and Tempo</h3>
  <p>Collect opt-in application files and traces independently of metrics.</p>
  <hr>
  <p>Link Grafana Explore views using the existing trace context.</p>
</div>

### Correlation and storage

Reuse the existing Collector HTTP receiver on loopback port 4319 for
OTLP traces. Keep the metrics pipeline and Prometheus translation
unchanged. Send spans to Tempo and application JSON lines to Loki.
Both stores are internal to the Compose network with separate volumes
and 72-hour retention targets.

An optional Spring profile adds a rolling file for application loggers.
The Collector reads only the active file and matching archives through
a read-only directory mount. Offset checkpoints live outside that mount.
The Collector keeps selected fields including traceId and spanId in the
log body. Loki indexes only the fixed service name from OTLP resources.
Grafana extracts trace IDs at query time and builds the reverse query
from a selected span.

### Security and reliability

The Collector runs with the launching user's file permissions. The
Grafana password directory is never mounted into it. The backend APIs
trust the private network. Keep this arrangement on a trusted workstation.
Do not add request headers, payloads or credentials to structured logs.

Sampling can leave correlated logs without a stored trace. Expired files,
checkpoint loss and export failures can cause missing or duplicate entries.
Use durable outbox and inbox state to confirm delivery.

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Direct Log Export</h3>
    <p>Adds another network exporter to the application process.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Host-Wide Collection</h3>
    <p>Would grant access to unrelated logs and broaden the privacy boundary.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Scoped File Collection</h3>
    <p>Reuses structured logging and leaves the console available to developers.</p>
  </div>
</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Shared trace context.</li>
      <li><span style="color: #D4475C;">◆</span> Bounded stream cardinality.</li>
      <li><span style="color: #D4475C;">◆</span> No new published ports.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Local disk and memory use.</li>
      <li><span style="color: #D4475C;">◆</span> Best-effort file delivery.</li>
      <li><span style="color: #D4475C;">◆</span> Sampling and retention gaps.</li>
    </ul>
  </div>
</div>

## Related Decisions

- [ADR-0011 — Distributed tracing](0011-propagate-w3c-trace-context.md)
- [ADR-0012 — Centralized metrics](0012-centralize-metrics-through-otlp.md)
- [Explore workflow](../../operations/monitoring.md#investigate-a-workflow)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
