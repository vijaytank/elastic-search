# Contributing to Elasticsearch Plugin

Thank you for your interest in contributing! This document outlines the process and guidelines for contributing to the Elasticsearch Plugin for IntelliJ IDEA.

## Getting Started

### Prerequisites

- **JDK 17** or later
- **IntelliJ IDEA 2024.2+** (Community or Ultimate)
- **Gradle 8.5+** (included via wrapper)

### Building the Plugin

```bash
# Build the plugin
./gradlew build

# Run tests
./gradlew test

# Run static analysis
./gradlew detekt

# Run Plugin Verifier
./gradlew verifyPlugin
```

### Running the Plugin in a Development IDE

```bash
# Start IntelliJ IDEA with the plugin installed (sandbox)
./gradlew runIde
```

## Development Workflow

### Branch Strategy

- `master` — Main branch, always deployable
- Feature branches — `feature/<name>` or `fix/<name>`
- PRs target `master`

### Commit Messages

Follow the sprint convention:
```
S<sprint>-T<task>: <summary>

Examples:
S4-T1: Document table UI with paging
S3-T5: RequestExecutor with cancel + timeout
RO-T3: RequestGuard allowlist with path normalization
```

### Code Style

- **Kotlin** — Follows standard Kotlin conventions (detekt config in `config/detekt/detekt.yml`)
- **Architecture** — See [DEVELOPMENT_PLAN.md](Document/DEVELOPMENT_PLAN.md) §4
- **Threading** — All ES calls off EDT via `ProgressManager.Task.Backgroundable` (Rule 7)

### Testing

- **Unit tests** — JUnit 5 + MockK (`src/test/`)
- **Integration tests** — Testcontainers (`src/integrationTest/`, requires Docker)
- **Platform tests** — IntelliJ test framework (`BasePlatformTestCase`)

Run all tests:
```bash
./gradlew test
```

### Pull Request Process

1. Create a feature branch from `master`
2. Make your changes with tests
3. Ensure `./gradlew build check` passes
4. Update `CHANGELOG.md` and `Document/DEVELOPMENT_PLAN.md` if needed
5. Open a PR against `master`
6. CI runs: build, test, detekt, verifyPlugin
7. Address review comments
8. Merge after approval

## Architecture Overview

```
src/main/kotlin/app/elastic/esplugin/
├── core/          # Client factory, connection mgr, version detection, DTOs, RequestExecutor, RequestGuard
├── service/       # DocumentService, ExplorerService, ClusterData
├── ui/            # Tool windows, dialogs, renderers (Connections, Documents, QueryHistory, Explorer)
├── editor/        # File type, language, completion, highlighting, response viewer
├── actions/       # IDE actions (RunRequest, TestConnection, SelectConnection)
├── settings/      # Configurable, state, PasswordSafe wrapper
└── util/          # JSON, background, notifications
```

Key architectural decisions:
- **Single choke point**: All HTTP goes through `RequestExecutor` (enforces read-only guard)
- **PasswordSafe**: Secrets never in XML state
- **Read-only mode**: Allowlist-based, fail-closed (F30)

## Reporting Issues

- Use GitHub Issues
- Include: IDE version, plugin version, ES version, steps to reproduce
- For security issues, email maintainers directly

## Code of Conduct

Be respectful, inclusive, and constructive. This project follows the [Contributor Covenant](https://www.contributor-covenant.org/).
