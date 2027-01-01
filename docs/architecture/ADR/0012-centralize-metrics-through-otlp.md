<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Centralize Metrics Through OTLP

![ADR-0012](https://img.shields.io/badge/ADR--0012-9E1B32?style=flat-square)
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

Operators need to compare HTTP, JVM, participation and messaging signals
over time. The application runs on the host and already protects its
Actuator endpoints with JWT authorization. A metrics store should require
neither an operator identity nor changes to public API routes.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Opt-in Micrometer OTLP Export</h3>
  <p>Push to a local Collector and keep the Prometheus scrape inside the monitoring network.</p>
  <hr>
  <p>Provision Grafana and initial Prometheus rules from version-controlled files.</p>
</div>

### Data flow and security

Micrometer sends cumulative metrics over OTLP/HTTP every 15 seconds when
explicitly enabled. A metrics-only Collector translates names and serves
a private Prometheus endpoint. Grafana queries Prometheus through a
provisioned server-side data source. Prometheus evaluates local rules.

Keep the collector, storage and dashboards in an independent Compose
project. Publish only loopback ports. The Collector receiver and Prometheus
UI assume a trusted workstation. Grafana reads its initial password from
a local secret file. None of these services has application credentials.
Actuator authorization and optional trace export remain independent.

Production requires network isolation, authenticated encrypted transport,
access controls, a retention policy and locally calibrated thresholds.
Never tag measurements with credentials, identifiers from business data
or request bodies. Use a stable, bounded instance name for each replica.

### Interpretation

Use rates for cumulative counters, weighted means for timers and the
maximum sampled backlog across publishers sharing a single database.
Inspect the last successful sample timestamp alongside queue depth.
Collection reads the existing snapshot and adds no database queries.
Transaction completion still controls publication, promotion and inbox
metrics. No alert or dashboard serves as a delivery guarantee.

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Direct Application Scraping</h3>
    <p>Requires a new scrape endpoint and a machine authentication policy.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Actuator Inspection Only</h3>
    <p>Useful for diagnosis but lacks historical queries and shared dashboards.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Collector Bridge</h3>
    <p>Keeps the application independent of monitoring storage and dashboard availability.</p>
  </div>
</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Existing authorization preserved.</li>
      <li><span style="color: #D4475C;">◆</span> Independent local lifecycle.</li>
      <li><span style="color: #D4475C;">◆</span> Reproducible dashboards and rules.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Additional process and sampling lag.</li>
      <li><span style="color: #D4475C;">◆</span> Transient samples can be lost.</li>
      <li><span style="color: #D4475C;">◆</span> Query names depend on translation settings.</li>
    </ul>
  </div>
</div>

## Related Decisions

- [ADR-0010 — Authentication](0010-delegate-authentication-and-authorize-jwt-requests.md)
- [ADR-0011 — Distributed tracing](0011-propagate-w3c-trace-context.md)
- [Monitoring operations](../../operations/monitoring.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
