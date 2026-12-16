# Contributing to Elastic & OpenSearch Studio

Thank you for your interest in contributing! This document explains how to set up the project, follow its conventions, and submit changes.

## Getting Started

### Prerequisites

- **JDK 17** or later
- **IntelliJ IDEA 2024.2+** (Community or Ultimate) — for development and testing
- **Gradle 8.5+** (included via the wrapper)

### Building the Plugin

```bash
# Build the plugin (compiles, runs tests, assembles the distribution)
./gradlew build

# Run tests only
./gradlew test

# Run static analysis
./gradlew detekt

# Run the IntelliJ Plugin Verifier
./gradlew verifyPlugin
```

### Running the Plugin in a Development IDE

```bash
# Start a sandbox IntelliJ IDEA with the plugin installed
./gradlew runIde
```

The predefined Run/Debug configurations in [.run](.run/) cover `runIde`, tests, and plugin verification.

## Development Workflow

### Branch Strategy

- `master` — main branch, always deployable
- `develop` — integration branch for ongoing work
- Feature branches — `feature/<name>` or `fix/<name>`
- Pull requests target `develop` (or `master` for release fixes)

### Commit Messages

This project uses [Conventional Commits](https://www.conventionalcommits.org/):

```
<type>: <summary>

Examples:
feat: add KQL filter to document browser
fix: redact bearer tokens in query history
docs: update read-only mode section in user guide
chore: bump IntelliJ Platform Gradle Plugin to 2.20.1
```

Common types: `feat`, `fix`, `docs`, `refactor`, `test`, `chore`, `security`.

### Code Style

- **Kotlin** — standard Kotlin conventions; detekt runs with the config in `config/detekt/detekt.yml` and fails the build on violations.
- **Threading** — never block the EDT. All Elasticsearch calls run on background threads (`Task.Backgroundable` / coroutines) and must honor cancellation via `ProgressIndicator`.
- **Secrets** — credentials belong in IntelliJ `PasswordSafe` (via `PasswordSafeService`), never in XML state, logs, or source code.
- **HTTP** — all outbound requests go through `RequestExecutor`, which enforces the read-only guard (`RequestGuard`). Do not call the REST client directly from UI code.
- **Errors** — surface failures as notifications with friendly messages (`EsErrorKind`), never as swallowed exceptions.

### Testing

- **Unit tests** — JUnit 5 + MockK + MockWebServer (`src/test/kotlin/`)
- **Platform tests** — IntelliJ test framework (`BasePlatformTestCase`) for editor/file-type behavior

Run all tests:

```bash
./gradlew test
```

When fixing a bug, add a failing test that reproduces it first, then the fix.

### Pull Request Process

1. Create a feature branch from `develop`
2. Make your changes with tests
3. Ensure `./gradlew build` passes (includes tests and detekt)
4. Update `CHANGELOG.md` under `[Unreleased]` and the [User Guide](docs/USER_GUIDE.md) if user-facing behavior changed
5. Open a pull request with a clear description of what changed and why
6. CI runs: build, tests, detekt, and the Plugin Verifier
7. Address review comments
8. Merge after approval

## Architecture Overview

```
src/main/kotlin/app/elastic/esplugin/
├── core/          # Client factory, connection service, version detection, RequestExecutor, RequestGuard
├── service/       # DocumentService, ExplorerService, IndexOperationsService, BulkDataService
├── ui/            # Tool windows, dialogs, renderers
├── editor/        # .es file type, completion, inspections, response viewer, quick docs
├── actions/       # IDE actions (RunRequest, TestConnection, SelectConnection)
├── settings/      # Configurable, state, PasswordSafe wrapper
└── util/          # JSON, background, notifications
```

Key architectural decisions and their rationale are documented as ADRs in [docs/DECISIONS.md](docs/DECISIONS.md). If you change public behavior or make a significant design choice, add or update an ADR.

## Reporting Issues

- Use [GitHub Issues](https://github.com/vijaytank/elastic-search/issues)
- Include: IDE version, plugin version, Elasticsearch/OpenSearch version, and steps to reproduce
- Attach relevant log excerpts (**Help → Show Log in Files**, search for "Elasticsearch")

## Security Issues

Please do not report security vulnerabilities through public GitHub issues. Email the maintainers directly or use [GitHub's private vulnerability reporting](https://github.com/vijaytank/elastic-search/security/advisories/new).

## Code of Conduct

Be respectful, inclusive, and constructive. This project follows the [Contributor Covenant](https://www.contributor-covenant.org/).
