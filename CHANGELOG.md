<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# Elastic Changelog

## [Unreleased]

### Added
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
- S0-T4 Pending: ktlint/detekt, JaCoCo not configured
- S0-T5 Pending: GitHub Actions workflows not created
- S0-T6 Excluded: Docker/Testcontainers excluded per user request
- S0-T7 Partial: CHANGELOG.md and README.md created; DECISIONS.md and CONTRIBUTING.md missing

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
- S2-T3 Done: `ExplorerCellRenderer` - status color (green/yellow/red) for cluster health and indices
- S2-T4 Done: `IndexDetailsPanel` - Settings, Mappings, Stats tabs with pretty-printed JSON; `ExplorerService.fetchIndexDetails()` fetches `/_settings`, `/_mapping`, `/_stats`
- S2-T5 Done: Refresh action in tool window toolbar
- S2-T6 Done: Context menu on tree nodes (Copy Name, Open in Query Editor, Open Documentation)
- S2-T7 Done: `VersionDetector` - parses ES version, feature gating (ES|QL >= 8.11, data streams >= 7.9, ILM >= 7.0, SQL >= 6.3, security >= 6.8, etc.)


