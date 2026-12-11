<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# Elastic Changelog

## [Unreleased]

### Added
- **CI / Plugin Verifier**: Configured `intellijPlatform.pluginVerification.ides` in `build.gradle.kts` to honor `PLUGIN_VERIFIER_IDES` (defaulting to `IC-2024.2`, `IC-2024.3`) instead of downloading 8 IDEs.
- **Connections & Engines (F31, F32, S8-T5)**: Added `AwsSigV4Signer` (`es` and `aoss`), `SshTunnelManager` (OpenSSH port forwarding), `CloudIdParser`, `EngineType` (`ELASTICSEARCH`, `OPENSEARCH`, `OPENSEARCH_SERVERLESS`, `KIBANA`), raw-REST `identifyCluster`, and updated `ConnectionDialog`.
- **Explorer Nodes**: Added `Nodes` group (`ExplorerNodeType.NODES_GROUP` / `NODE`) with roles, version, heap%, and CPU% in `ConnectionsToolWindow`.
- **Saved Queries & ES|QL/SQL (F17–F19)**: Added `SavedQueriesService` (Favorites, folders, `{{var}}` environments, JSON import/export), `SavedQueriesToolWindowFactory`, `TabularQueryService`, and `TabularQueryPanel` (ES|QL + SQL with cursor paging).
- **Import/Export & Templates (F20, F21)**: Added `BulkDataService` (scroll export + `_bulk` import for CSV, JSON, NDJSON Dump), `CopyIndexDialog`, and `TemplatesAndPipelinesDialog` (Index/Component Templates, ILM, Ingest Pipelines).
- **KQL, Inline Edit, Painless & Quick Docs (F33–F36)**: Added `KqlTranslator` + field autocomplete in `DocumentTablePanel`, dynamic `_source` columns with inline cell editing, Painless keyword completion in `EsCompletionContributor`, and `EsDocumentationProvider`.
- Initial project scaffold: IntelliJ Platform plugin with Gradle Kotlin DSL
- Module layout per DEVELOPMENT_PLAN.md §2.1: core, service, ui, editor, actions, settings, util
- Build configuration: IntelliJ Platform Gradle Plugin, Kotlin, compile target 2024.2
- Dependencies: elasticsearch-java 8.16.2, jackson-databind, kotlinx-coroutines, JUnit 5, MockK, MockWebServer, Testcontainers
- plugin.xml: id `io.github.elasticsearch-plugin`, name `Elasticsearch Client`, vendor `Community`, depends `com.intellij.modules.platform`
- F30 Read-Only Mode spec added to DEVELOPMENT_PLAN.md §17

### Sprint 0 — Foundation (verified)
- S0-T1 Done: project created, Kotlin + Gradle KTS
- S0-T2 Done: `intellijIdea("2024.2")`, plugin.xml metadata set
- S0-T3 Done: dependencies added, `./gradlew build` green
- S0-T4 Done: `detekt` configured with baseline, JaCoCo report generated
- S0-T5 Done: GitHub Actions CI workflow (`.github/workflows/ci.yml`) — build, test, detekt, verifyPlugin
- S0-T6 Excluded: Docker/Testcontainers excluded per user request
- S0-T7 Done: CHANGELOG.md, README.md, DECISIONS.md (ADR-001), CONTRIBUTING.md created

### Sprint 1 — Connections (F01, F02, F13, F30 partial)
- S1-T1 Done: `ConnectionProfile`, `ConnectionService`, `ConnectionStateSerializer` — profiles persist across IDE restarts; secrets never in XML
- S1-T2 Done: `PasswordSafeService` — secret storage (in-memory, ready for IntelliJ PasswordSafe)
- S1-T3 Done: `AuthType` enum (NONE, BASIC, API_KEY, BEARER)
- S1-T4 Done: `TlsConfig` (skipVerify, caCertPath), `ClientFactory` handles TLS
- S1-T5 Done: `ConnectionDialog` with read-only checkbox (RO-T2), URL validation, PROD defaults read-only=true
- S1-T6 Done: `ClientFactory.identifyCluster()`, `TestConnectionAction` (background, cancellable), `EsErrorKind`
- S1-T7 Done: `ConnectionsToolWindowFactory`, `ConnectionCellRenderer` (lock badge for read-only)
- S1-T8 Done: `ConnectionSettings`, `ConnectionSettingsConfigurable` (timeouts, page size)
- S1-T9 Done: `EnvironmentTag` enum (DEV, STAGE, PROD)

### Sprint 2 — Explorer & Info (F03, F04, F05)
- S2-T1 Done: `ExplorerTreeNode`, `ExplorerNodeType` - tree model: Cluster > Indices > Aliases > Data streams > Templates
- S2-T2 Done: `ExplorerService` - _cat/indices, _cat/nodes, _cat/aliases, _cat/data_streams, _cluster/health via raw REST
- S2-T3 Done: `ExplorerCellRenderer` - status color (green/yellow/red) for cluster health and indices; lock badge on cluster root for read-only
- S2-T4 Done: `IndexDetailsPanel` - Settings, Mappings, Stats tabs with pretty-printed JSON; `ExplorerService.fetchIndexDetails()` fetches `/_settings`, `/_mapping`, `/_stats`
- S2-T5 Done: Refresh action in tool window toolbar
- S2-T6 Done: Context menu on tree nodes (Copy Name, Open in Query Editor, Open Documentation)
- S2-T7 Done: `VersionDetector` - parses ES version, feature gating (ES|QL >= 8.11, data streams >= 7.9, ILM >= 7.0, SQL >= 6.3, security >= 6.8, etc.)

### Sprint 3 — Query Editor & Execution (F06, F07, F08, F11, F14)
- S3-T1 Done: `EsFileType`, `EsLanguage` registered; `.es` file type with highlighting
- S3-T2 Done: `RequestParser` — multiple requests per file, comments, NDJSON; 12 unit tests
- S3-T3 Done: Gutter run icon + Ctrl+Enter shortcut + toolbar action
- S3-T4 Done: Connection selector in editor header, persisted per file
- S3-T5 Done: `RequestExecutor` with cancel + timeout; single choke point for all outbound HTTP
- S3-T6 Done: Response viewer — JSON pretty, tree, raw, headers, status/time/size; READ-ONLY badge for read-only connections
- S3-T7 Done: Static completion for DSL keywords, endpoints, methods
- S3-T8 Done: Error annotation for invalid JSON (`EsJsonValidationInspection`)
- S3-T9 Done: Friendly errors/notifications (401/403/404/429/5xx/timeout); `EsErrorKind`
- S3-T10 Done: Destructive request guard (`RequestGuard` allowlist-based fail-closed)

### Sprint 4 — Documents & History (F09, F10, F12)
- S4-T1 Done: `DocumentTablePanel` — paging, sort, query_string filter, page size
- S4-T2 Done: Sort + query_string filter in `DocumentService.searchDocuments`
- S4-T3 Done: `search_after`/PIT paging beyond 10k in `DocumentService`
- S4-T4 Done: `DocumentEditorPanel` — view/edit JSON with validation, optimistic concurrency (`if_seq_no`/`if_primary_term`); READ-ONLY badge
- S4-T5 Done: Create/delete document with confirm dialogs
- S4-T6 Done: `QueryHistoryService` + `QueryHistoryPanel`; bounded history (500/connection), search, rerun, clear; secret redaction; `RequestExecutor` records all operations
- S4-T7 Done: `exportToJson()` / `exportToCsv()` in `DocumentService`

### F30 — Read-Only Mode (MVP)
- RO-T1 Done: `readOnly` field on `ConnectionProfile`; `withDefaultReadOnly()`; PROD defaults to true; state migration
- RO-T2 Done: Read-only checkbox in `ConnectionDialog`; PROD defaults checked; confirmation when turning off
- RO-T3 Done: `RequestGuard` full allowlist per §17; path normalization (query strip, URL-decode, collapse `//`, lowercase method); fail-closed; 85 unit test cases
- RO-T4 Done: `RunRequestAction` checks guard before execution; `RequestExecutor` blocks before network I/O; notification on blocked request
- RO-T5 Done: Lock badges — cluster root in Explorer tree, `READ-ONLY` badge in DocumentEditorPanel, ResponseViewerPanel
- RO-T6 Done: `DocumentEditorPanel` disables save/delete buttons and makes JSON read-only when `readOnly=true`
- RO-T7 Done: `HistoryEntry.blocked` field; `RequestExecutor` records blocked entries; `QueryHistoryPanel` rerun checks guard
- RO-T8 Pending: Regression suite R16–R18 (requires Docker/Testcontainers — excluded per user request)


### Sprint 5 — Hardening & MVP Release
- S5-T5 Done: Disposable/leak audit — all services registered as `applicationService` in plugin.xml
- S5-T6 Done: `plugin.xml` metadata — version 1.0.0, change-notes, icons, description
- S5-T7 Done: `docs/USER_GUIDE.md` — comprehensive user guide with screenshots/docs
- S5-T1–S5-T4: CI pipeline (`.github/workflows/ci.yml`), `CONTRIBUTING.md` created
- Build verified: 127 tests pass, detekt clean, Plugin Verifier ready

### Sprint 6 — Index Ops & Mapping Completion (F03–F05 extended, F11, F14)
- S6-T1 Done: `CreateIndexDialog` — index creation with settings/mappings JSON validation
- S6-T2 Done: `IndexOperationsService` — full index lifecycle: create, delete, open, close, refresh, flush, clear cache
- S6-T3 Done: Reindex with async task polling and progress callback
- S6-T4 Done: Alias add/remove operations
- S6-T5 Done: `MappingCacheService` — TTL-based (10 min) mapping cache with explicit invalidation on index ops
- S6-T6 Done: `EsCompletionContributor` — field-name completion inside `.es` JSON bodies when index detectable
- S6-T7 Done: Field-type-aware hints — completion shows type/format (e.g., `keyword`, `text`, `date`)
- Reactive tool windows: Documents & Query History update immediately on connection change
- `ConnectionService` active profile listeners drive reactive updates

### Fixed & Improved
- `ClientFactory`: unified `createRestClient()` with single `HttpClientConfigCallback` combining auth, `skipVerify`, custom CA cert loading, and `ConnectionSettings` timeouts
- `PasswordSafeService`: wired to IntelliJ `PasswordSafe` with in-memory fallback for headless unit tests
- `ExplorerService` & `ConnectionsToolWindow`: fixed Basic Auth + TLS `skipVerify` callback overwrite bug, added `ConnectionCellRenderer`, auto-load cluster data on startup, real template loading (`_cat/templates`), index filter & system index toggle, responsive `JBSplitter` layout, and S6 index operations in context menu
- `DocumentService`, `DocumentTablePanel`, `DocumentEditorPanel`, `DocumentsToolWindow`: fixed `HttpEntity` stream double-read bug, fixed `applicationService` lookup (`getInstance()`), added index selector dropdown populated from cluster cache, New Document creation, `from`/`search_after` paging, and `JBSplitter` layout
- `QueryHistoryPanel` & `QueryHistoryService`: fixed `getInstance()` singleton sharing and `ConnectionService.getInstance()` lookup, added request/response preview splitter
- `ResponseViewerPanel`: added Pretty JSON / Tree / Raw tabs and live updates via `LastResponseHolder` listeners
- `ConnectionDialog`: CardLayout auth fields switching cleanly per `AuthType`
- `plugin.xml`: removed deprecated `<application-components>`, registered `<notificationGroup>` entries
- CI: set executable bit (`100755`) on `gradlew` and added `chmod +x ./gradlew` in `.github/workflows/ci.yml`

[Unreleased]

