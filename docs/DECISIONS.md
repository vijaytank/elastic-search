# Architecture Decision Records

## ADR-001: Read-Only Mode — Allowlist, Fail-Closed, Enforced in Executor

**Status:** Accepted  
**Date:** 2026-12-11  
**Feature:** F30 — Read-Only Mode per connection (MVP)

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
- **Trade-off:** Some legitimately safe endpoints (e.g. `_mapping`, `_settings` via GET) are not in the initial allowlist and will be blocked on read-only connections. They can be added after review.

### Alternatives considered

- Blocklist approach: Rejected — new ES endpoints could be missed, fail-open risk.
- Credentials-provider challenge-response (401 WWW-Authenticate): Rejected — ES 9.x may not send proper 401 challenges; preemptive BASIC header used instead (see connection fixes).
