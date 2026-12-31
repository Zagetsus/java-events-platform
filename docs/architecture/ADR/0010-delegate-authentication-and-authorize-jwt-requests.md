<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Delegate Authentication and Authorize JWT Bearer Requests

![ADR-0010](https://img.shields.io/badge/ADR--0010-9E1B32?style=flat-square)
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
    Security
  </div>
</div>

---

## Context

The HTTP API needs a trusted identity before it can enforce ownership.
Clients currently supply organizer and participant IDs in request bodies
or select resources by path. Those values identify business data and
cannot establish the caller's identity.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Delegated Authentication</h3>
  <p>Trust one configured issuer. Validate signed JWT access tokens with Spring Security OAuth2 Resource Server and authorize requests by method and path.</p>
  <hr>
  <p>The validated subject is the actor identity. The application owns business authorization.</p>
</div>

> **Task 5.2 remains open.** [Local Keycloak](../../operations/identity-provider.md)
> provides interactive validation. The manual security run remains pending.
> Automated tests use ephemeral signing keys.

### Trust Boundary

The external identity provider authenticates users, manages credentials,
assigns roles and signs access tokens. The service holds no signing keys
or user credentials. Spring Security stays in shared infrastructure.
The API accepts Bearer credentials through the Authorization header
and does not persist authentication in an HTTP session.

Configure `JWT_ISSUER_URI` and `JWT_JWK_SET_URI` together using trusted
HTTPS URLs. The operator must verify that the key set belongs to that issuer.
Neither location comes from an incoming token. Missing or invalid configuration
prevents startup. Nimbus verifies RS256 signatures against the configured
public keys. Without a usable trusted key the request cannot authenticate.

Local development uses a public Scalar client with Authorization Code
and S256 PKCE. The realm maps the API audience, roles and token purpose
only into access tokens. Production operators must provision their own
trusted issuer and equivalent mappings. The API never accepts an ID token
as proof of API authorization.

### Access Token Contract

| Field | Validation |
|-------|------------|
| `token_use` | Required string `access`, case-sensitive |
| `iss` | Exact configured issuer |
| `aud` | Must include `java-events-platform` |
| `sub` | Required UUID in 8-4-4-4-12 hexadecimal form, used as the trusted actor ID |
| `exp` | Required expiration time |
| `nbf` | When present, the validity window must have started |
| `iat` | When present, issuance cannot be in the future |
| `roles` | Optional JSON array of case-sensitive role names assigned by the trusted issuer |

Time checks use zero clock skew. Keep service and issuer clocks synchronized.
Only `ORGANIZER`, `PARTICIPANT` and `OPERATOR` grant roles. Scopes,
authority strings and unsupported names confer no roles. Authenticated
callers without a recognized role can still retrieve event details.

### Route Policy

| Method and route | Access |
|------------------|--------|
| POST `/api/v1/events` and `/api/v1/events/{eventId}/cancel` | ORGANIZER |
| POST `/api/v1/events/{eventId}/registrations` | PARTICIPANT |
| DELETE `/api/v1/events/{eventId}/registrations/{registrationId}` | PARTICIPANT |
| POST `/api/v1/events/{eventId}/waitlist` | PARTICIPANT |
| DELETE `/api/v1/events/{eventId}/waitlist/{entryId}` | PARTICIPANT |
| GET `/api/v1/events/{eventId}` | Authenticated |
| GET `/actuator/info`, `/actuator/metrics` and individual metrics | OPERATOR |
| GET `/actuator/health` | Anonymous, overall status only |
| GET `/docs`, `/docs/scalar.js`, `/v3/api-docs`, `/v3/api-docs.yaml` | Anonymous when `API_DOCS_ENABLED=true` |
| Other client requests | Denied |

Internal servlet error dispatch preserves the original response. Direct
requests to `/error` remain denied. Authentication failures return HTTP 401
with a Bearer challenge. Insufficient access returns HTTP 403. Both use
Problem Details without validation internals. CSRF protection is explicitly
ignored for the stateless Bearer API under `/api/v1/**`. Introducing
cookie authentication would require reassessing this decision.

### Actor Identity and Ownership

HTTP adapters parse the validated JWT `sub` as a UUID and pass it as
`actorId` in each mutation command. JWT and Spring Security types stay in
infrastructure. The existing `organizerId` and `participantId` fields are
required for compatibility. A mismatch returns HTTP 403 before the
application is invoked. New records use the authenticated UUID.

| Operation | Decision inside the existing transaction |
|-----------|------------------------------------------|
| Event cancellation | Lock the event and compare its organizer UUID with the actor. Reject a mismatch with 403 before state validation, participation invalidation or event recording. |
| Registration cancellation | Lock the event, find the registration by event and registration IDs, then compare its participant UUID with the actor before cancellation or promotion. |
| Waitlist withdrawal | Lock the event, find the entry by event and entry IDs, then compare its participant UUID with the actor before withdrawal. |

For participants, a missing record, a mismatched event and a different
owner all produce the existing 404 Problem Detail. This avoids revealing
whether another participant's record exists or is terminal. Authorized
owners retain existing 409 responses for disallowed transitions. An
OPERATOR or ORGANIZER role never grants access to another participant's
records, even when combined with PARTICIPANT.

These checks preserve the event-first lock order and the existing
READ COMMITTED transaction. Rejections leave capacity, participation and
the outbox unchanged. Automatic promotion still assigns the released
spot to the oldest eligible waiting participant. The cancelling actor
does not become the owner of the promoted registration.

### Existing Identities

Stored organizer and participant UUIDs must already correspond to the
trusted identity provider's subjects. Verify this association before
using legacy data or switching issuers. There is no automatic remapping
or privileged ownership fallback. Historical rows with no corresponding
subject cannot be managed through their owner-only operations.

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Local Login and Passwords</h3>
    <p>Introduces password storage, account recovery and credential lifecycle responsibilities.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Token Introspection</h3>
    <p>Supports centralized revocation checks but adds a remote dependency to request processing.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Delegated JWT Validation</h3>
    <p>Validate issuer signatures locally using managed resource server support and trusted public keys.</p>
  </div>
</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> External credential management.</li>
      <li><span style="color: #D4475C;">◆</span> Stateless API authentication.</li>
      <li><span style="color: #D4475C;">◆</span> Explicit audience and issuer checks.</li>
      <li><span style="color: #D4475C;">◆</span> Bounded role mapping.</li>
      <li><span style="color: #D4475C;">◆</span> Framework-independent business core.</li>
      <li><span style="color: #D4475C;">◆</span> Ephemeral keys for HTTP tests.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Issuer and key-set configuration must match.</li>
      <li><span style="color: #D4475C;">◆</span> Key refresh depends on issuer availability.</li>
      <li><span style="color: #D4475C;">◆</span> Local validation cannot detect immediate revocation.</li>
      <li><span style="color: #D4475C;">◆</span> Strict temporal checks require synchronized clocks.</li>
      <li><span style="color: #D4475C;">◆</span> Token claims remain valid until expiration.</li>
      <li><span style="color: #D4475C;">◆</span> Legacy owner UUIDs must match trusted subjects.</li>
    </ul>
  </div>
</div>

## Related Decisions

- [ADR-0001 — Modular Monolith](0001-adopt-modular-monolith.md)
- [ADR-0003 — Transactional Capacity Consistency](0003-ensure-transactional-capacity-consistency.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
