<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Adopt PostgreSQL and JDBC Persistence

![ADR-0002](https://img.shields.io/badge/ADR--0002-9E1B32?style=flat-square)
![Status](https://img.shields.io/badge/Status-Accepted-238636?style=flat-square)

<div style="display: grid; grid-template-columns: repeat(3, 1fr); gap: 24px; margin: 24px 0;">
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">DATE</span>
    <br>
    2026-12-27
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">AUTHOR</span>
    <br>
    Luan Verdelho
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">CATEGORY</span>
    <br>
    Data Architecture
  </div>
</div>

---

## Context

The platform requires reliable transactional persistence to enforce
business invariants, prevent duplicate registrations and maintain
consistency under concurrent operations.

The persistence strategy must provide explicit control over SQL queries,
database constraints and transaction boundaries while preserving the
independence of the domain model.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>PostgreSQL with Explicit JDBC Persistence</h3>
  <p>Adopt <strong>PostgreSQL</strong> as the authoritative transactional database and <strong>Spring JdbcClient</strong> as the persistence mechanism.</p>
  <hr>
  <p>Database schema evolution will be managed through Flyway migrations, and persistence behavior will be validated against real PostgreSQL instances using Testcontainers.</p>
</div>

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>PostgreSQL + JPA</h3>
    <p>Reduces persistence boilerplate but introduces ORM behavior that requires additional care when managing SQL execution and concurrency.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Document Database</h3>
    <p>Provides flexible document modeling, but offers fewer advantages for the relational constraints and access patterns currently identified.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>PostgreSQL + JDBC</h3>
    <p>Provides relational consistency, explicit SQL execution and direct control over persistence behavior.</p>
  </div>
</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Explicit control over SQL queries.</li>
      <li><span style="color: #D4475C;">◆</span> Strong transactional guarantees.</li>
      <li><span style="color: #D4475C;">◆</span> Versioned database schema.</li>
      <li><span style="color: #D4475C;">◆</span> Domain independence from ORM frameworks.</li>
      <li><span style="color: #D4475C;">◆</span> Integration testing against real PostgreSQL.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Manual SQL query maintenance.</li>
      <li><span style="color: #D4475C;">◆</span> Explicit result-set mapping.</li>
      <li><span style="color: #D4475C;">◆</span> Greater responsibility for query optimization.</li>
      <li><span style="color: #D4475C;">◆</span> Database infrastructure maintenance.</li>
    </ul>
  </div>
</div>

## Implementation Notes — Task 4.2C

### Timestamp Precision

PostgreSQL stores event starts at microsecond precision. Event creation
discards sub-microsecond digits before comparing the start with the
application clock at its full precision. The database and `event.created`
use that same normalized instant. For example, `.123456789Z` becomes
`.123456Z`. A start that becomes equal to the current time is rejected.

### Title Length and Migration V5

The API and domain retain Java `String.trim()` semantics. They count
Unicode code points after trimming. A supplementary character counts
once even though it occupies two UTF-16 units. Combining marks count
separately. PostgreSQL `char_length(title)` applies the equivalent
limit to stored text in a UTF-8 database.

Before deploying V5 to an existing database, check for incompatible rows.

```sql
SELECT id, char_length(title) AS title_length
FROM events
WHERE char_length(title) > 255;
```

V5 adds `ck_events_title_length` and validates all existing rows.
Allow for a table scan and an exclusive table lock during migration.
If any stored title exceeds the limit, PostgreSQL rejects the constraint,
Flyway rolls back V5 and application startup fails. The migration leaves
titles and historical outbox payloads unchanged. Review and explicitly
correct incompatible titles before retrying startup.

## Related Decisions

- [ADR-0001 — Adopt Modular Monolith Architecture](0001-adopt-modular-monolith.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>