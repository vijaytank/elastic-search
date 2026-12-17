# Architecture Decision Records

Significant design decisions for the Elastic & OpenSearch Studio plugin are recorded here as short ADRs. When a change alters public behavior or a core design choice, add or update an ADR.

---

## ADR-001: Read-Only Mode — Allowlist, Fail-Closed, Enforced in the Executor

**Status:** Accepted
**Feature:** Read-only mode per connection

### Context

Connections tagged `prod` should default to read-only to prevent accidental destructive operations. Any connection can also be manually set to read-only. The enforcement must be a client-side safety net that blocks all non-allowlisted requests before they reach the network.

### Decision

- **Allowlist, not blocklist.** Anything not explicitly known to be safe is blocked. This is fail-closed.
- **Enforcement layer:** `RequestGuard`, invoked inside `RequestExecutor` — the single choke point for all outbound HTTP. No UI path can skip it.
- **Blocked requests never reach the network.** The user sees a notification: `Blocked: connection '<name>' is read-only.`
- **Path normalization** before matching: strip query string, URL-decode, collapse `//`, lowercase method. Defeats bypass tricks like `//_bulk`, `/%5Fsearch`, `/idx/_doc/1?x=_search`.
- **History entries record `blocked: true`.** Rerunning a blocked request is guarded again.

### Allowlist rules

| Request | Allowed |
|---|---|
| GET, HEAD on any path | Yes |
| POST or GET to `_search`, `_count`, `_msearch`, `_mget`, `_validate/query`, `_explain`, `_field_caps`, `_analyze`, `_sql`, `_sql/translate`, `_query`, `_terms_enum`, `_rank_eval`, `_mtermvectors`, `_termvectors` | Yes |
| POST `_pit` (open or close) and `_search/scroll` | Yes |
| PUT, DELETE, other POST | No |
| `_bulk`, `_update`, `_delete_by_query`, `_update_by_query`, `_reindex`, `_doc` writes | No |
| Index, template, alias and settings changes | No |
| Unparseable request or unknown path | No (fail closed) |

### Consequences

- **Positive:** Accidental destructive ops on prod connections are blocked at the plugin level.
- **Negative:** Client-side only — not a security boundary. A determined user can still modify data with another tool. For real enforcement, use a read-only Elasticsearch role or API key.
- **Trade-off:** Some legitimately safe endpoints (e.g. `_mapping`, `_settings` via GET) are covered by the any-GET/HEAD rule; new write-shaped endpoints are blocked until reviewed and added.

### Alternatives considered

- **Blocklist approach:** Rejected — new ES endpoints could be missed, fail-open risk.
- **Credentials-provider challenge-response (401 WWW-Authenticate):** Rejected — ES 9.x may not send proper 401 challenges; preemptive BASIC header used instead.

---

## ADR-002: Raw REST Through a Single Executor, Not the Typed Java Client

**Status:** Accepted

### Context

The plugin supports Elasticsearch 7.17–9.x, OpenSearch 1–2.x, OpenSearch Serverless, and Kibana. The official `elasticsearch-java` client is forward-compatible only (client minor version must not exceed the server's) and does not cover OpenSearch or Kibana at all.

### Decision

- All plugin HTTP goes through `RequestExecutor` using the low-level REST transport with raw JSON bodies and responses.
- The typed `elasticsearch-java` client is not used for request execution; DTOs are parsed from JSON so any engine/version can be handled.
- Feature differences are gated by `VersionDetector` (e.g. ES|QL requires 8.11+, data streams 7.9+).

### Consequences

- **Positive:** One code path for all engines and versions; no client/server version coupling; easy to add endpoints the typed client lacks.
- **Negative:** No compile-time type safety on request/response shapes; the plugin owns JSON parsing and error mapping (`EsErrorKind`).

---

## ADR-003: Secrets Live in IntelliJ PasswordSafe, Never in XML State

**Status:** Accepted

### Context

Connection profiles (URLs, auth configuration) persist via `PersistentStateComponent`, which writes plain XML to disk. Passwords, API keys, bearer tokens, and SSH secrets must not appear there.

### Decision

- `ConnectionProfile` state contains only non-secret fields; secrets are read/written through `PasswordSafeService`, which wraps the IDE's `PasswordSafe` (with an in-memory fallback for headless tests).
- Query history and logs redact `Authorization` headers and other credential-bearing fields.

### Consequences

- **Positive:** No secrets on disk in plugin state; redaction covers history and logs.
- **Negative:** PasswordSafe availability varies by OS backend; the fallback keeps tests deterministic.

---

## ADR-004: Destructive Operations Always Confirm, with Stronger Checks for Prod

**Status:** Accepted

### Context

Index deletion, closing, reindex, document deletion, and bulk imports can destroy data. Users work against shared clusters.

### Decision

- Every destructive operation shows a confirmation dialog naming the target cluster and index.
- On `prod`-tagged connections, disabling read-only mode requires a typed confirmation of the connection name.
- On read-only connections, destructive UI actions are disabled entirely rather than confirmed.

### Consequences

- **Positive:** Consistent safety UX; the most dangerous action (unlocking prod) has the highest friction.
- **Negative:** Extra clicks for legitimate bulk work; acceptable for a client-side tool.
