<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Local Identity Provider

Keycloak runs in development mode in a separate Compose project.
Only the loopback interface exposes HTTPS on port 8443. The embedded
database, temporary admin and local certificate authority are for one
developer workstation. Production requires a managed HTTPS issuer,
protected credentials and signing keys, durable storage, backups and
the [same token contract](../architecture/ADR/0010-delegate-authentication-and-authorize-jwt-requests.md).
Never install the development CA in production.

## Start and trust Keycloak

Use Docker Compose v2 or later, OpenSSL 3 and JDK 25 with keytool on PATH.
Run from the repository root.

```sh
make up
make idp-setup
make idp-up
make idp-ps
curl --cacert .keycloak/ca.crt https://localhost:8443/realms/java-events/.well-known/openid-configuration
```

Wait for discovery to return the exact issuer below. Setup runs automatically
on startup and reuses existing files. It generates random bootstrap and
keystore passwords, a one-year localhost certificate and a public-only
PKCS12 truststore. It discards the temporary CA key. Keep the ignored
`.keycloak/` directory private. Never print its environment file or share
expanded Compose output, browser network captures or tokens.

In a dedicated Firefox profile import **only** `.keycloak/ca.crt` under
Settings → Privacy & Security → Certificates → View Certificates →
Authorities. Trust it for websites. Verify that https://localhost:8443/admin/
opens without warnings. Remove this trust when finished. Never skip TLS checks.

## Configure the application

```sh
export JWT_ISSUER_URI=https://localhost:8443/realms/java-events
export JWT_JWK_SET_URI="$JWT_ISSUER_URI/protocol/openid-connect/certs"
JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=$PWD/.keycloak/truststore.p12 -Djavax.net.ssl.trustStoreType=PKCS12" make run
```

For IntelliJ, copy the existing **Java Events Platform** configuration
locally. Set the two environment variables with fully expanded URLs and
add the two `-D` options above to VM options using an absolute path.
Keep the shared configuration unchanged. The truststore contains public
certificates only and needs no password. It replaces default JVM trust
for that process. If Gradle needs public HTTPS downloads, use IntelliJ
with the options scoped to the application JVM.

## Users and interactive sign-in

1. Open the admin console. Read the generated bootstrap credentials
   privately in a local editor from `.keycloak/bootstrap.env`. Sign in
   to master as `local-admin`. Create a permanent local administrator
   and retire the temporary account after confirming access.
2. Select **java-events** → Users → Add user. Create two organizers O1
   and O2, two participants A and B and one operator. Supply unique
   usernames, names and email addresses. In Credentials set individual
   passwords. Complete any required actions at first login.
3. Under Role mapping → Assign role filter by realm roles. Grant only
   ORGANIZER, PARTICIPANT or OPERATOR respectively. Record each user's
   UUID from the admin details page. It becomes the trusted `sub`.
   Existing business UUIDs are never remapped.
4. With API docs enabled, open http://localhost:8080/docs. Select
   **localKeycloak**, client `events-scalar`, scope `openid`, no secret,
   Authorization Code and PKCE SHA-256. **Select the `openid` scope to
   obtain an ID token.** If you omitted it, select it and sign in again.
   Allow the login popup. The only
   redirect is `http://localhost:8080/docs` and the only web origin is
   `http://localhost:8080`. Use separate browser containers or profiles
   to isolate SSO sessions. Reauthenticate after expiration or role changes.
5. For manual Bearer checks, inspect the successful token exchange in
   the browser Network panel privately. Use only the raw `access_token`
   in Scalar **bearerAuth** with OAuth deselected. Clear clipboard,
   site data and network history afterwards. Never use online token decoders.

Only access tokens receive the API audience, realm role array and
`token_use=access`. Password, implicit, device, CIBA and service account
flows are disabled. The API validates issuer, signature, audience, purpose,
UUID subject and timestamps independently of the client.

## Manual security E2E

**Task 5.2C passed with local Keycloak.** The manual run confirmed Scalar
sign-in and event creation, rejection of cross-user operations and identity
mismatches, registration, waitlist enrollment, automatic promotion and
event cancellation. The completed workflow produced **six inbox records
and five notifications**. Event creation is recorded in the inbox without
generating a notification.

### Reproduce the workflow

Use a fresh event. Paths below are relative to http://localhost:8080.
For operations outside Scalar use this Bash helper with a hidden prompt.
It passes the header over stdin and prints only the HTTP status.

```bash
check_status() {
    local token
    read -rs -p 'Token: ' token || return
    printf '\n'
    printf 'Authorization: Bearer %s\n' "$token" |
        curl -sS -o /dev/null -w '%{http_code}\n' -H @- "http://localhost:8080$1"
}
curl -i http://localhost:8080/actuator/health
curl -i http://localhost:8080/api/v1/events/00000000-0000-0000-0000-000000000001
```

Expect anonymous health **200** with status only and anonymous details
**401**. In Scalar replace placeholders with the actual UUIDs and a future
UTC instant. Use `E` for `/api/v1/events/{eventId}`.

| Actor | Request | Expected |
|---|---|---|
| O1 | POST /api/v1/events with `{"organizerId":"<O1>","title":"Security E2E","capacity":1,"startsAt":"<future ISO instant>"}` | 201, save event ID |
| A | POST E/registrations with `{"participantId":"<A>"}` | 201, save R |
| B | POST E/waitlist with `{"participantId":"<B>"}` | 201, save W |
| O2 | POST E/cancel | 403 |
| A | POST E/registrations with B's UUID | 403 |
| B | DELETE E/registrations/R | 404 |
| A | DELETE E/waitlist/W | 404 |
| A | DELETE E/registrations/R | 204, B promoted |
| O1 | POST E/cancel after verifying promotion | 204 |

Before and after A's authorized DELETE, use `make db` and replace the event
UUID below. Confirm A moves from CONFIRMED to CANCELLED, B gains the only
CONFIRMED registration and W moves from WAITING to PROMOTED. Denials must
leave the original three outbox rows intact. The DELETE adds only
`registration.cancelled` and `waitlist.promoted`.

```sql
SELECT participant_id, status FROM registrations WHERE event_id = '<eventId>';
SELECT participant_id, status FROM waitlist_entries WHERE event_id = '<eventId>';
SELECT event_type FROM outbox_messages WHERE event_id = '<eventId>' ORDER BY outbox_sequence;
```

### Metrics access

Run `curl -i http://localhost:8080/actuator/metrics` anonymously, then
use `check_status /actuator/metrics` for each authenticated check.
Use the operator's access and ID tokens from the same `openid` exchange.

| Request | Observed HTTP status |
|---|---|
| Anonymous | 401 |
| Organizer access token | 403 |
| Operator access token | 200 |
| Operator ID token | 401 |

Record only statuses and outcomes. This manual walkthrough is separate
from the 378 passing automated tests. Gradle and CI use ephemeral keys
and a mock JWKS endpoint.

## Lifecycle and troubleshooting

- `make idp-down` preserves the named volume and leaves application
  infrastructure running. `make down` leaves Keycloak running.
  Startup import skips existing realms. Apply changes manually or
  deliberately recreate the realm in disposable environments only.
  Recreating users changes their subjects.
- For TLS errors check the CA, JVM path and hostname. To renew, stop
  Keycloak, retain bootstrap.env, move both PKCS12 files and both CRT
  files to private backup, rerun setup and replace browser trust.
- For redirect errors confirm the exact localhost URL and PKCE S256.
  For 401 check discovery, clocks, token purpose and audience. For 403
  check role assignment and actor UUID. Foreign participation returns 404.
