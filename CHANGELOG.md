<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# Changelog

All notable changes to Elastic & OpenSearch Studio are documented here. These notes double as the JetBrains Marketplace release notes: write them for users, describing what's new, not how it was built.

## [Unreleased]

### Added

- Nothing yet.

## [1.0.0] — 2026-12-17

Initial public release.

### Connections

- Multiple connection profiles with Dev / Stage / Prod environment tags
- Auth: None, Basic, API Key, Bearer token, and AWS SigV4 (`es` and `aoss` services)
- TLS with custom CA certificates or skip-verification for self-signed certs
- SSH tunneling via OpenSSH port forwarding
- Elastic Cloud ID quick connect
- Engine auto-detection for Elasticsearch 5–9, OpenSearch 1–2, Amazon OpenSearch Serverless, and Kibana
- **Read-only mode** per connection: allowlist-based and fail-closed; Prod connections default to read-only, and destructive requests are blocked before they reach the server

### Cluster Explorer

- Tree view of indices, aliases, data streams, templates, and nodes (version, heap, CPU, roles)
- Color-coded cluster health with node and shard details
- Index details: settings, mappings, and stats
- Index operations: create, delete, open, close, refresh, flush, clear cache, reindex with progress, and alias management
- Copy Index dialog to clone an index's settings and mappings via reindex
- Index templates, component templates, ILM policies, and ingest pipelines viewer/editor

### Query Editor

- `.es` files with REST-style requests and multiple requests per file (`###` separator)
- Syntax highlighting with inline JSON validation
- Completion for DSL keywords, endpoints, field names from cached mappings (with field types), and Painless script keywords
- Quick Documentation (Ctrl+Q) for endpoints and DSL keywords
- Run requests via gutter icon or Ctrl+Enter, cancellable, with a per-file connection selector
- Response viewer with Pretty JSON / Tree / Raw tabs, headers, status, duration, and size; stable on 10 MB+ responses

### Documents

- Paged document table with sorting, page size, and `search_after` deep paging beyond 10k documents
- Filtering with `query_string` and Kibana Query Language (KQL) syntax
- Document create, edit, and delete with optimistic concurrency (`if_seq_no`/`if_primary_term`) and conflict reporting
- Inline cell editing directly in the document table
- Export to JSON/CSV (visible documents or full index via scroll)
- Streamed import from NDJSON, CSV, JSON, and NDJSON dump via `_bulk`, with progress and error reporting

### Queries & Productivity

- ES|QL and SQL console with tabular results and cursor paging (ES|QL requires Elasticsearch 8.11+)
- Saved queries and favorites with folders, `{{var}}` variables, per-environment values, and JSON import/export
- Per-connection query history: searchable, rerunnable, bounded, with auth headers redacted and blocked requests marked

### Platform

- Compatible with IntelliJ IDEA 2024.2+ (Community and Ultimate)
- Credentials stored in the IDE PasswordSafe — never in plain-text state
