<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Adopt Modular Monolith Architecture

![ADR-0001](https://img.shields.io/badge/ADR--0001-9E1B32?style=flat-square)
![Status: Accepted](https://img.shields.io/badge/Status-Accepted-238636?style=flat-square)

<div style="display: grid; grid-template-columns: repeat(3, 1fr); gap: 24px; margin: 24px 0; font-size: 14px;">
  <div>
    <span style="color: #D4475C; font-weight: bold; letter-spacing: 1.5px;">DATE</span>
    <br>
    2026-12-27
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold;letter-spacing: 1.5px;">AUTHOR</span>
    <br>
    Luan Verdelho
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; letter-spacing: 1.5px;">CATEGORY</span>
    <br>
    Software Architecture
  </div>
</div>

---

## Context

The platform requires well-defined business boundaries,
transactional consistency and support for future
asynchronous workflows.

Starting with distributed services would introduce
operational complexity before the domain and its
boundaries are sufficiently understood.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Modular Monolith Architecture</h3>
  <p>Guided by <strong>Domain-Driven Design</strong> and <strong>Hexagonal Architecture</strong>.</p>
  <hr>
  <p>Business capabilities will be organized into modules with explicit responsibilities and controlled dependencies.</p>
</div>

## Considered Alternatives


<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">

  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Traditional Layered Monolith</h3>
    <p>Simple to implement, but does not inherently enforce business module boundaries.</p>
  </div>

  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Microservices Architecture</h3>
    <p>Provides independent deployment and scaling at the cost of additional operational complexity.</p>
  </div>

  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Modular Monolith</h3>
    <p>Balances modularity, transactional consistency and operational simplicity.</p>
  </div>

</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 16px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Reduced operational complexity. </li>
      <li><span style="color: #D4475C;">◆</span> Simplified transactional consistency. </li>
      <li><span style="color: #D4475C;">◆</span> Faster initial development. </li>
      <li><span style="color: #D4475C;">◆</span> Explicit business boundaries. </li>
      <li><span style="color: #D4475C;">◆</span> Potential for future service extraction. </li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 16px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Shared deployment lifecycle.. </li>
      <li><span style="color: #D4475C;">◆</span> Limited independent module scaling. </li>
      <li><span style="color: #D4475C;">◆</span> Module boundaries require deliberate enforcement. </li>
    </ul>
  </div>
</div>

---

## High-Level Architecture

```mermaid
flowchart TB
    API[REST API] --> APP

    subgraph APP[Modular Monolith]
        EVT[Event Management]
        REG[Registration Management]
        WLT[Waitlist Management]
        NTF[Notifications]
    end

    APP --> PG[(PostgreSQL)]
    APP -.-> KFK[Apache Kafka]
    APP -.-> RDS[(Redis)]
```

Dashed connections represent components planned for future phases.

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>


