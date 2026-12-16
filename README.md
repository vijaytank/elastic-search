# Elastic & OpenSearch Studio

IntelliJ IDEA plugin for **Elasticsearch**, **OpenSearch**, **Amazon OpenSearch Serverless**, and **Kibana**: connect to clusters, browse indices, run queries, edit documents, and manage mappings — without leaving the IDE.

[![CI](https://github.com/vijaytank/elastic-search/actions/workflows/ci.yml/badge.svg)](https://github.com/vijaytank/elastic-search/actions/workflows/ci.yml)

## Features

### Connections
- Multiple connection profiles with environment tags (Dev / Stage / Prod)
- Auth: None, Basic, API Key, Bearer token, AWS SigV4 (`es` and `aoss` services)
- TLS: custom CA certificate or skip-verification for self-signed certs
- **SSH tunnel** via OpenSSH port forwarding
- **Elastic Cloud ID** quick connect
- Engine auto-detection: Elasticsearch 5–9, OpenSearch 1–2, OpenSearch Serverless, Kibana
- **Read-only mode** per connection — allowlist-based, fail-closed; Prod connections default to read-only

### Cluster Explorer
- Tree view: indices, aliases, data streams, templates, nodes (version, heap, CPU, roles)
- Cluster health with color-coded status
- Index details: settings, mappings, stats
- Index operations: create, delete, open, close, refresh, flush, clear cache, reindex (with progress), alias management, copy index

### Query Editor
- `.es` files with REST-style requests (`GET /index/_search { ... }`), multiple requests per file separated by `###`
- Syntax highlighting, JSON validation inspection
- Completion: DSL keywords, endpoints, field names from cached mappings (with field types), Painless script keywords
- Quick Documentation (Ctrl+Q) for endpoints and DSL keywords
- Run via gutter icon or `Ctrl+Enter`, cancellable, per-file connection selector

### Results & Documents
- Response viewer: pretty JSON, tree, raw, headers, status/time/size
- Document browser: paged table with sort, `query_string` and **KQL** filters, `search_after` deep paging beyond 10k docs
- Document CRUD with optimistic concurrency (`if_seq_no`/`if_primary_term`) and inline cell editing
- Export to JSON/CSV; import from NDJSON, CSV, JSON, and NDJSON dump (streamed `_bulk`)
- **ES|QL / SQL console** with tabular results and cursor paging (ES|QL requires ES 8.11+)

### Productivity
- Saved queries & favorites with folders, `{{var}}` environments, JSON import/export
- Query history per connection: searchable, rerun, secrets redacted
- Index templates, component templates, ILM policies, and ingest pipelines viewer/editor

## Supported versions

| Server | Versions |
|---|---|
| Elasticsearch | 7.17, 8.x, 9.x |
| OpenSearch | 1.x, 2.x |
| Amazon OpenSearch Serverless | Supported (SigV4 `aoss`) |
| Kibana | Connection via engine type |
| IntelliJ IDEA | 2024.2 or later (Community & Ultimate) |

## Installation

### From JetBrains Marketplace
1. Open **Settings → Plugins → Marketplace**
2. Search for **Elastic & OpenSearch Studio**
3. Click **Install** and restart the IDE

### From disk
1. Download the latest ZIP from [Releases](https://github.com/vijaytank/elastic-search/releases)
2. **Settings → Plugins → ⚙️ → Install Plugin from Disk**
3. Restart the IDE

## Getting started

1. Open the **Elastic & OpenSearch Studio** tool window (left sidebar)
2. Click **Add** and fill in the connection details (URL, auth, TLS, environment)
3. Click **Test** to verify, then **OK**
4. Browse the cluster tree, or create a `.es` file and run your first request:

```es
GET /products/_search
{
  "query": { "match": { "title": "elasticsearch" } }
}
```

5. Press `Ctrl+Enter` (or click the gutter icon) to run the request at the caret.

See the [User Guide](docs/USER_GUIDE.md) for the full walkthrough, including read-only mode, KQL filters, ES|QL/SQL, import/export, and SSH/AWS connections.

## Security notes

- Credentials are stored in the IDE's [PasswordSafe](https://plugins.jetbrains.com/docs/intellij/passwords.html) — never in plain-text XML state.
- Read-only mode is a **client-side safety net, not a security boundary**. For real enforcement, use a read-only Elasticsearch role or API key. See [ADR-001](docs/DECISIONS.md) for details.

## Development

### Prerequisites
- JDK 17+
- IntelliJ IDEA 2024.2+ (for development)
- Gradle 8.5+ (via wrapper)

### Common tasks

| Command | Description |
|---|---|
| `./gradlew build` | Compile, test, and assemble the plugin |
| `./gradlew test` | Run unit tests (JUnit 5, MockK, MockWebServer) |
| `./gradlew detekt` | Static analysis |
| `./gradlew verifyPlugin` | IntelliJ Plugin Verifier compatibility check |
| `./gradlew runIde` | Launch a sandbox IDE with the plugin installed |

Predefined Run/Debug configurations are in [.run](.run/).

### Project structure

```
src/main/kotlin/app/elastic/esplugin/
├── core/        # Client factory, connection service, version detection, RequestExecutor, RequestGuard
├── service/     # Document, explorer, index ops, bulk, tabular query services
├── ui/          # Tool windows, dialogs, renderers
├── editor/      # .es file type, completion, inspections, response viewer, quick docs
├── actions/     # IDE actions (run request, test connection, select connection)
├── settings/    # Settings configurable, state, PasswordSafe wrapper
└── util/        # JSON, background, notifications
```

Architecture highlights:
- **Single choke point** — all outbound HTTP goes through `RequestExecutor`, which enforces the read-only guard before any network I/O.
- **Secrets** — stored via IntelliJ PasswordSafe; history entries redact auth headers.
- **Threading** — all Elasticsearch calls run off the EDT and honor cancellation.

## Documentation

- [User Guide](docs/USER_GUIDE.md) — features, workflows, troubleshooting
- [Architecture Decisions](docs/DECISIONS.md) — design rationale (ADRs)
- [Changelog](CHANGELOG.md) — release notes

## Contributing

Contributions are welcome! See [CONTRIBUTING.md](CONTRIBUTING.md) for the workflow, code style, and testing guidelines.

## License

This plugin is free software, licensed under the [MIT License](LICENSE). Not an official Elastic or Amazon product.
