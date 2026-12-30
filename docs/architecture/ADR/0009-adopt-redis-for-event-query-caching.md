<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Adopt Redis for Event Query Caching

![ADR-0009](https://img.shields.io/badge/ADR--0009-9E1B32?style=flat-square)
![Status](https://img.shields.io/badge/Status-Accepted-238636?style=flat-square)

<div style="display: grid; grid-template-columns: repeat(3, 1fr); gap: 24px; margin: 24px 0;">
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">DATE</span>
    <br>
    2026-12-30
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">AUTHOR</span>
    <br>
    Luan Verdelho
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">CATEGORY</span>
    <br>
    Query Caching
  </div>
</div>

---

## Context

Event details can tolerate temporary staleness when explicitly enabled.
Participation decisions require current PostgreSQL state.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Cache-Aside for Event Details</h3>
  <p>Wrap only GetEventUseCase with optional Redis caching. PostgreSQL remains authoritative.</p>
  <hr>
  <p>Read through the existing query on a miss and evict after cancellation commits.</p>
</div>

### Query and Invalidation Protocol

1. When disabled or inside an active transaction, read PostgreSQL directly.
2. Otherwise read `events:details:v1:{eventId}`, substituting the UUID.
   Return a valid matching JSON projection on a hit.
3. On a miss or corrupt value, load the event through the original query.
   Store successful results with a 30-second default TTL. Missing events
   retain their 404 behavior. Redis read failures skip the cache fill
   to avoid a second timeout.
4. Register eviction inside the cancellation transaction. The outer commit
   triggers best-effort deletion. Rollback leaves the key intact. Redis
   errors are logged and never change business transaction outcomes.

### Consistency and Operations

A reader may load OPEN before cancellation and populate Redis after
eviction. An outage, a crash after commit or a writer with caching disabled
can also leave a stale key. The TTL starts at the last fill. Hits do not
renew it. Expiry cannot guarantee freshness within 30 seconds of commit.
Configure instances consistently and disable caching for fresh queries.

Redis never provides capacity checks, locks, deduplication or event delivery.
A cache failure can add latency and shift load to PostgreSQL. Concurrent
misses may repeat the same query. No performance improvement was measured.

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>PostgreSQL Only</h3>
    <p>Retained as the default and fallback. Every request reaches the database.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Write Through</h3>
    <p>Coordinating Redis writes with business transactions adds failure paths without guaranteeing atomicity.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Optional Cache-Aside</h3>
    <p>Keeps projections disposable and confines caching to one query.</p>
  </div>
</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Opt-in configuration.</li>
      <li><span style="color: #D4475C;">◆</span> Disposable JSON projections.</li>
      <li><span style="color: #D4475C;">◆</span> PostgreSQL fallback.</li>
      <li><span style="color: #D4475C;">◆</span> Transactional read isolation.</li>
      <li><span style="color: #D4475C;">◆</span> No eviction on rollback.</li>
      <li><span style="color: #D4475C;">◆</span> Independent of messaging workflows.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Eventual query consistency.</li>
      <li><span style="color: #D4475C;">◆</span> Stale repopulation races.</li>
      <li><span style="color: #D4475C;">◆</span> Added network calls.</li>
      <li><span style="color: #D4475C;">◆</span> Cache fill contention.</li>
      <li><span style="color: #D4475C;">◆</span> Best-effort eviction.</li>
      <li><span style="color: #D4475C;">◆</span> Operational Redis dependency when enabled.</li>
    </ul>
  </div>
</div>

## Related Decisions

- [ADR-0002 — PostgreSQL and JDBC](0002-adopt-postgresql-and-jdbc-persistence.md)
- [ADR-0003 — Transactional Capacity Consistency](0003-ensure-transactional-capacity-consistency.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
