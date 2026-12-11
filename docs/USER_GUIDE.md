# Elasticsearch Client Plugin — User Guide

## Overview

The Elasticsearch Client plugin for IntelliJ IDEA lets you connect to Elasticsearch clusters, browse indices, run queries, edit documents, and manage mappings — all without leaving the IDE.

## Getting Started

### Installation

1. Build the plugin: `./gradlew buildPlugin`
2. Install the generated ZIP from `build/distributions/` via **Settings → Plugins → ⚙️ → Install Plugin from Disk**
3. Restart IntelliJ IDEA

### First Connection

1. Open the **Elasticsearch Connections** tool window (left sidebar)
2. Click **Add** to create a new connection profile
3. Fill in:
   - **Name**: e.g., "Production Cluster"
   - **URL(s)**: One per line (e.g., `https://localhost:9200`)
   - **Auth Type**: None / Basic / API Key / Bearer
   - **TLS**: Skip verification (for self-signed certs) or provide CA cert path
   - **Environment**: Dev / Stage / Prod (Prod defaults to Read-Only)
4. Click **Test** to verify, then **OK**

## Tool Windows

| Window | Location | Purpose |
|--------|----------|---------|
| **Elasticsearch Connections** | Left | Manage connections, browse cluster |
| **Elasticsearch Documents** | Right | Browse, search, edit, export documents |
| **Elasticsearch Query History** | Right | View, search, rerun past queries |
| **Elasticsearch Response Viewer** | Right | View formatted response bodies |

---

## Connections Tool Window

### Connection Profiles
- **Add/Edit/Delete** — Toolbar buttons
- **Test** — Verifies connectivity, shows cluster name/version
- **Environment tag** — Dev (green), Stage (yellow), Prod (red with lock badge)

### Explorer Tree
Select a connection to load the cluster tree:
```
Cluster: my-cluster (green) 🔒
├── Indices
│   ├── products
│   ├── logs-2024
│   └── users
├── Aliases
├── Data Streams
└── Templates
```
- **Refresh** — Reloads tree
- **Right-click index** → Copy name, Open in Query Editor
- **Lock badge (🔒)** — Indicates read-only connection

### Cluster Health
Shows at bottom: status (green/yellow/red), node count, shard info

---

## Query Editor

Create `.es` files with REST-style requests:

```es
GET /products/_search
{
  "query": { "match": { "title": "elasticsearch" } }
}

###

POST /products/_doc
{
  "title": "New Document",
  "status": "draft"
}
```

### Running Requests
- **Ctrl+Enter** — Execute request at caret
- **Gutter icon** — Click to run
- **Connection selector** — Top-right dropdown (persisted per file)

### Response Viewer
Opens automatically after execution. Shows:
- Status code, duration, response size
- JSON tree view (expandable)
- Raw JSON (copy/export)
- **Read-only badge** — Shows when connection is read-only

---

## Documents Tool Window

### Search & Filter
1. Select connection in Connections window
2. Enter index name (e.g., `products`)
3. Click **Refresh**
4. Use filters:
   - **Query**: `status:published AND level:info` (query_string syntax)
   - **Sort**: `@timestamp:desc`
   - **Page size**: 25 (default)

### Paging
- **Previous/Next** — Navigate pages
- **search_after** — Automatically used for deep paging beyond 10k docs

### View & Edit
- Click a row → JSON appears in right panel
- Edit JSON → **Save** (uses optimistic concurrency: `if_seq_no`/`if_primary_term`)
- **Delete** — With confirmation dialog

### Export
- **Export JSON** — All visible documents
- **Export CSV** — All visible documents

---

## Query History Tool Window

Shows all executed requests for the active connection:
- **Search** — Filter by method, path, body
- **Profile filter** — Switch between connections
- **Rerun** — Execute the request again
- **Copy** — Copy request line to clipboard
- **Clear Selected / Clear All**

Entries show: timestamp, method, path, status code, body preview
**Blocked requests** are marked with status `0` and show "blocked" in history

---

## Read-Only Mode (Safety Feature)

### How It Works
- **Allowlist-based** — Only known-safe operations permitted
- **Fail-closed** — Unknown operations blocked before reaching server
- **Client-side only** — Not a security boundary; use ES read-only roles for real enforcement

### Allowed Operations (Read-Only Connections)
| Category | Endpoints |
|----------|-----------|
| Cluster | GET `/`, GET `/_cluster/health`, GET `/_cluster/stats`, GET `/_cluster/settings`, GET `/_cluster/nodes`, GET `/_nodes`, GET `/_cat/*` |
| Search | GET/POST `/_search`, `/_count`, `/_msearch`, `/_mget`, `/_validate/query`, `/_explain`, `/_field_caps`, `/_analyze` |
| SQL/ESQL | GET/POST `/_sql`, `/_sql/translate`, POST `/_query` |
| Advanced | POST `/_terms_enum`, `/_rank_eval`, `/_mtermvectors`, `/_termvectors` |
| PIT/Scroll | POST `/_pit`, POST `/_search/scroll` |
| Any GET/HEAD | All paths |

### Blocked Operations
- All `PUT`, `DELETE`
- `POST` to `_bulk`, `_update`, `_delete_by_query`, `_update_by_query`, `_reindex`, `/index/_doc`
- Index/template/alias/settings modifications
- Unknown/unparseable paths

### UI Indicators
- **Connections tree** — Lock badge on cluster root
- **Document editor** — Save/Delete disabled, JSON read-only, "READ-ONLY" badge
- **Response viewer** — "READ-ONLY" badge
- **Query editor** — Gutter icon greyed out, notification on blocked request

### Configuration
- **Prod connections** — Default to read-only
- **Toggle** — Connection dialog checkbox (Prod requires typed confirmation to disable)

---

## Settings

**Settings → Tools → Elasticsearch**
- **Connection timeout** — Default: 30s
- **Socket timeout** — Default: 30s
- **Default page size** — Default: 25

---

## Keyboard Shortcuts

| Action | Shortcut |
|--------|----------|
| Run ES request | `Ctrl+Enter` |
| Test connection | (click Test button) |
| Refresh explorer | (click Refresh button) |

---

## Troubleshooting

### Connection Fails
- **401 Unauthorized** — Check credentials, try preemptive Basic auth (auto-enabled)
- **SSL/TLS errors** — Enable "Skip certificate verification" for self-signed certs
- **Host not found** — Verify URL format: `http://host:port` or `https://host:port`

### Request Blocked
- **Read-only connection** — Check lock badge, toggle in connection dialog if needed
- **Destructive guard** — Confirm dialog for DELETE/_delete_by_query

### Large Responses
- Response viewer handles 10MB+ without freezing
- History truncates response bodies at 10k chars

---

## Architecture Notes

- **Single choke point** — All HTTP via `RequestExecutor` (off EDT, cancellable)
- **PasswordSafe** — Secrets never in XML state
- **Reactive tool windows** — Documents/History update when connection changes
- **Optimistic concurrency** — Document saves use `if_seq_no`/`if_primary_term`

---

## Version Compatibility

| ES Version | Status |
|------------|--------|
| 7.17 | ✅ Supported |
| 8.x | ✅ Supported |
| 9.x | ✅ Supported |

Feature gating via `VersionDetector` (e.g., ES|QL requires 8.11+)

---

## Support

- **Issues**: GitHub Issues
- **Logs**: Help → Show Log in Files (search for "Elasticsearch")
