<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Propagate W3C Trace Context Across Messaging

![ADR-0011](https://img.shields.io/badge/ADR--0011-9E1B32?style=flat-square)
![Status](https://img.shields.io/badge/Status-Accepted-238636?style=flat-square)

<div style="display: grid; grid-template-columns: repeat(3, 1fr); gap: 24px; margin: 24px 0;">
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">DATE</span>
    <br>
    2026-12-31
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

HTTP handling ends before the polling relay sends a committed message.
A process restart, queue delay or transaction rollback can separate the
request, multiple publication attempts and notification processing.
Thread-local correlation alone ends at the first asynchronous boundary.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Micrometer Tracing with OpenTelemetry</h3>
  <p>Persist the request parent atomically and continue the trace through Kafka headers.</p>
  <hr>
  <p>Keep trace export optional and all propagation in infrastructure.</p>
</div>

### Propagation strategy

1. Spring Boot instruments HTTP with Micrometer Tracing and the OpenTelemetry
   bridge. The active request context covers the synchronous business transaction.
2. Flyway V8 adds nullable `outbox_messages.traceparent`. The JDBC adapter
   writes the current W3C version 00 parent in the same INSERT as the event.
   A rollback removes both. Existing rows need no backfill.
3. The locking query passes the stored parent to the current transaction's
   publication observer. Each attempt creates its own producer span. The
   Kafka header carries this attempt's parent reference. Retry updates leave
   the persisted parent untouched. The span ends on database completion.
4. Each listener invocation extracts one bounded header into an empty
   context. Its consumer span covers decoding and the inbox transaction or
   dead-letter routing. Offset commit occurs outside the span.
5. Missing or malformed parents start new roots. Closing scopes restores
   prior context and log correlation. Only `traceparent` crosses the durable
   boundary. We discard baggage and vendor `tracestate` to limit disclosure.

Trace data is untrusted diagnostic input. Authorization uses validated JWT
claims. Ordering and deduplication continue to use business and message IDs.
Traces may be incomplete under sampling, collector failures or long delays.

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Thread Context Only</h3>
    <p>Polling on another thread or process loses the request context.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Envelope Fields</h3>
    <p>Would couple versioned event contracts to diagnostics.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Outbox Column and Header</h3>
    <p>Survives restarts and supports distinct spans for repeated sends.</p>
  </div>
</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Correlation across delayed delivery.</li>
      <li><span style="color: #D4475C;">◆</span> Distinct retry attempts.</li>
      <li><span style="color: #D4475C;">◆</span> Unchanged business contracts.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Additional storage per message.</li>
      <li><span style="color: #D4475C;">◆</span> Partial traces under sampling.</li>
      <li><span style="color: #D4475C;">◆</span> Explicit scope management.</li>
    </ul>
  </div>
</div>

## Related Decisions

- [ADR-0007 — Polling relay](0007-poll-transactional-outbox.md)
- [ADR-0008 — Transactional inbox](0008-adopt-transactional-inbox.md)
- [Tracing operations](../../operations/observability.md#distributed-tracing)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
