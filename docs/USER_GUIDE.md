# Elastic & OpenSearch Studio — User Guide

Connect to Elasticsearch, OpenSearch, OpenSearch Serverless, and Kibana clusters from IntelliJ IDEA: browse indices, run queries, edit documents, and manage mappings without leaving the IDE.

## Installation

1. Open **Settings → Plugins → Marketplace**, search for **Elastic & OpenSearch Studio**, click **Install**, and restart the IDE.
   - Or install a downloaded ZIP via **Settings → Plugins → ⚙️ → Install Plugin from Disk**.
2. Open the **Elastic & OpenSearch Studio** tool window (left sidebar).

## Your First Connection

1. Click **Add** in the Connections tool window.
2. Fill in the dialog:
   - **Name** — e.g. `Production Cluster`
   - **Engine** — Elasticsearch, OpenSearch, OpenSearch Serverless, or Kibana
   - **URL(s)** — one per line, e.g. `https://localhost:9200`
   - **Auth type** — None, Basic, API Key, Bearer, or AWS SigV4
   - **TLS** — custom CA certificate path, or *Skip verification* for self-signed certs
   - **Environment** — Dev / Stage / Prod (Prod defaults to read-only)
3. Click **Test** to verify connectivity (shows cluster name and version), then **OK**.

Credentials are stored in the IDE's PasswordSafe — never in plain-text files.

### Connection options

| Option | What it does |
|---|---|
| **Elastic Cloud ID** | Paste a Cloud ID to auto-fill the cluster URL |
| **SSH Tunnel** | Connect through a bastion via OpenSSH port forwarding (host, port, user, password/key) |
| **AWS SigV4** | Sign requests with an AWS Access Key / Secret Key / Region; service `es` (Managed) or `aoss` (Serverless) |
| **Read-only** | Blocks all non-read operations on this connection (see below) |

---

## Connections Tool Window

### Explorer tree

Select a connection to load the cluster tree:

```
Cluster: my-cluster (green) 🔒
├── Indices
│   ├── products
│   ├── logs-2024
│   └── users
├── Aliases
├── Data Streams
├── Templates
└── Nodes
```

- **Refresh** — reloads the tree; the filter box narrows indices; a toggle hides system indices
- **Cluster health** — status (green/yellow/red), node count, shard info at the bottom
- **Nodes** — version, heap %, CPU %, roles
- **Lock badge (🔒)** — the connection is read-only
- **Right-click an index** — copy name, open in Query Editor, open documentation, and index operations

### Index operations

Right-click an index for: create, delete, open, close, refresh, flush, clear cache, reindex (with task progress), alias add/remove, and **Copy Index** (clone settings/mappings via reindex). Destructive operations always ask for confirmation.

### Index details

Click an index to see **Settings**, **Mappings**, and **Stats** tabs.

### Templates & pipelines

Manage index templates, component templates, ILM policies, and ingest pipelines from the Templates node.

---

## Query Editor

Create `.es` files with REST-style requests. Separate multiple requests with `###`:

```es
GET /products/_search
{
  "query": { "match": { "title": "elasticsearch" } }
}

###

POST /products/_count
{
  "query": { "term": { "status": "published" } }
}
```

### Running requests

- **Ctrl+Enter** — run the request at the caret
- **Gutter icon** — click to run
- **Connection selector** — top of the editor, persisted per file

### Editor assistance

- Syntax highlighting and JSON validation (invalid JSON is flagged inline)
- Completion for methods, endpoints, and DSL keywords
- **Field-name completion** from the index mapping, with field types shown (`keyword`, `text`, `date`, ...)
- **Painless** script keyword completion inside script blocks
- **Quick Documentation** (Ctrl+Q) on endpoints and DSL keywords

### Response viewer

Opens automatically after execution: status code, duration, response size, and **Pretty JSON / Tree / Raw** tabs. Handles 10 MB+ responses without freezing. Shows a READ-ONLY badge when the connection is read-only.

---

## Documents Tool Window

1. Select a connection, enter an index name (or pick it from the dropdown), click **Refresh**.
2. Filter and navigate:
   - **Query** — `query_string` syntax (`status:published AND level:info`) or **KQL** (`status:published and level:info`)
   - **Sort** — e.g. `@timestamp:desc`
   - **Page size** — 25 by default; **Previous/Next** pages; `search_after` is used automatically for deep paging beyond 10k documents

### View and edit

- Click a row to see its JSON in the editor panel
- Edit JSON → **Save** (uses optimistic concurrency: `if_seq_no`/`if_primary_term`; a 409 conflict is reported so you can reload)
- **Create** and **Delete** documents (delete asks for confirmation)
- **Inline cell editing** — edit values directly in the table

### Export and import

- **Export** — visible documents to JSON or CSV; full-index export via scroll
- **Import** — NDJSON, CSV, JSON, or NDJSON dump, streamed to `_bulk` with progress and an error report

---

## ES|QL / SQL Console

In the **Elastic & OpenSearch Studio** tool window, the **ES|QL / SQL Console** tab runs ES|QL and SQL queries with tabular results and cursor paging.

- **ES|QL** requires Elasticsearch 8.11+ (the tab is disabled on older versions)
- **SQL** uses the `_sql` endpoint with cursor-based paging

---

## Saved Queries & Favorites

The **Saved Queries & Favorites** tab stores reusable requests:

- Organize into folders, mark favorites
- **`{{var}}` variables** with per-environment values — switch environments to swap values
- Import/export collections as JSON

---

## Query History Tool Window

Shows all executed requests for the active connection:

- **Search** by method, path, or body; switch between connections
- **Rerun** a past request (blocked requests are guarded again)
- **Copy** the request line; **Clear Selected / Clear All**
- Entries show timestamp, method, path, status code, and body preview; auth headers are redacted
- Blocked requests show status `0` with a "blocked" marker

---

## Read-Only Mode (Safety Feature)

### How it works

- **Allowlist-based** — only known-safe operations are permitted; everything else is blocked before reaching the server (fail-closed)
- **Prod connections default to read-only**
- Turning read-only off requires confirmation; for prod connections you must type the connection name

### Allowed on read-only connections

| Category | Operations |
|----------|-----------|
| Any GET / HEAD | All paths |
| Search | `_search`, `_count`, `_msearch`, `_mget`, `_validate/query`, `_explain`, `_field_caps`, `_analyze` |
| SQL / ES|QL | `_sql`, `_sql/translate`, `_query` |
| Advanced | `_terms_enum`, `_rank_eval`, `_mtermvectors`, `_termvectors` |
| Search state | `_pit` (open/close), `_search/scroll` |

### Blocked

All writes: `PUT`, `DELETE`, `_bulk`, `_update`, `_delete_by_query`, `_update_by_query`, `_reindex`, document writes, and index/template/alias/settings changes.

### UI indicators

- Lock badge on the cluster in the explorer tree
- READ-ONLY badge in the document editor and response viewer
- Document Save/Delete disabled; JSON read-only
- Blocked requests show a notification: `Blocked: connection '<name>' is read-only.`

> **Note:** Read-only mode is a client-side safety net, not a security boundary. For real enforcement, use a read-only Elasticsearch role or API key. See [ADR-001](DECISIONS.md).

---

## Settings

**Settings → Tools → Elasticsearch**

| Setting | Default |
|---|---|
| Connection timeout | 30s |
| Socket timeout | 30s |
| Default page size | 25 |

---

## Keyboard Shortcuts

| Action | Shortcut |
|--------|----------|
| Run ES request | `Ctrl+Enter` |
| Quick Documentation | `Ctrl+Q` |

---

## Troubleshooting

| Symptom | Fix |
|---|---|
| **401 Unauthorized** | Check credentials; the plugin sends preemptive Basic auth automatically |
| **SSL/TLS errors** | Enable *Skip certificate verification* for self-signed certs, or provide a CA cert path |
| **Host not found** | Verify URL format: `http://host:port` or `https://host:port` |
| **Request blocked** | The connection is read-only — check the lock badge; toggle it in the connection dialog if needed |
| **ES|QL tab disabled** | ES|QL requires Elasticsearch 8.11+ |
| **Large responses** | The response viewer handles 10 MB+ without freezing; history truncates bodies at 10k chars |

Logs: **Help → Show Log in Files**, search for "Elasticsearch".

---

## Version Compatibility

| Server | Status |
|------------|--------|
| Elasticsearch 7.17 | ✅ Supported |
| Elasticsearch 8.x | ✅ Supported |
| Elasticsearch 9.x | ✅ Supported |
| OpenSearch 1.x / 2.x | ✅ Supported |
| OpenSearch Serverless | ✅ Supported (SigV4 `aoss`) |
| Kibana | ✅ Connection supported |

Feature gating via server version detection (e.g. ES|QL requires 8.11+, data streams 7.9+).

## Support

- **Issues**: [GitHub Issues](https://github.com/vijaytank/elastic-search/issues)
- **Contributing**: see [CONTRIBUTING.md](../CONTRIBUTING.md)
