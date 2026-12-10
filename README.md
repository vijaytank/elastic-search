# Elasticsearch Plugin

IntelliJ IDEA plugin for Elasticsearch: connect to clusters, browse indices, run queries, edit documents, and manage mappings without leaving the IDE.

Built per [DEVELOPMENT_PLAN.md](./Document/DEVELOPMENT_PLAN.md).

## Overview

This repository implements an IntelliJ Platform plugin for Elasticsearch 7.17, 8.x, and 9.x.

## Plugin structure

```
.
├── .run/                   Predefined Run/Debug Configurations
├── gradle
│   ├── wrapper/            Gradle Wrapper
│   └── libs.versions.toml  Version catalog
├── src                     Plugin sources
│   ├── main
│   │   ├── kotlin/         Kotlin production sources
│   │   │   └── app/elastic/esplugin/
│   │   │       ├── core/        # client factory, connection mgr, version detection, DTOs
│   │   │       ├── service/     # project/app services
│   │   │       ├── ui/          # tool window, dialogs, renderers
│   │   │       ├── editor/      # file type, language, completion, run config
│   │   │       ├── actions/     # IDE actions, gutter, intentions
│   │   │       ├── settings/    # configurable, state, PasswordSafe wrapper
│   │   │       └── util/        # JSON, background, notifications
│   │   └── resources/      Plugin resources
│   │       └── META-INF/   Plugin configuration file and logo
│   └── test/               Unit tests (JUnit 5, MockK, MockWebServer)
├── .gitignore              Git ignoring rules
├── build.gradle.kts        Gradle build configuration
├── gradle.properties       Gradle configuration properties
├── gradlew                 *nix Gradle Wrapper script
├── gradlew.bat             Windows Gradle Wrapper script
├── README.md               This file
└── settings.gradle.kts     Gradle project settings
```

## Plugin metadata

| Field | Value |
|---|---|
| Plugin ID | `io.github.elasticsearch-plugin` |
| Name | Elasticsearch Client |
| Vendor | Community |
| Minimum IDE build | 2024.2 |
| Group | `app.elastic` |
| Version | 1.0.0-SNAPSHOT |

See `plugin.xml` for the full manifest.

## Build script

The `build.gradle.kts` applies three Gradle plugins:

| Plugin | Description |
|---|---|
| `org.jetbrains.kotlin.jvm` | Adds Kotlin support |
| `org.jetbrains.changelog` | Simplifies patching CHANGELOG.md |
| `org.jetbrains.intellij.platform` | IntelliJ Platform Gradle Plugin |

The `intellijPlatform` dependencies block selects the IDE to compile against:

```kotlin
intellijIdea("2024.2")
```

Dependencies include `elasticsearch-java`, `jackson-databind`, `kotlinx-coroutines-core`, plus test libraries.

## Building and running

| Task | Description |
|---|---|
| `./gradlew build` | Compile, test, and assemble the plugin |
| `./gradlew runIde` | Launch sandbox IDE with the plugin |
| `./gradlew check` | Run ktlint, detekt, and tests |
| `./gradlew verifyPlugin` | Plugin compatibility verification |

## Plugin configuration file

The plugin configuration file is `plugin.xml` located in `src/main/resources/META-INF`. It provides the plugin ID, name, vendor, dependencies, and extensions.

## Predefined Run/Debug configurations

Within the `.run` directory:

| Configuration name | Description |
|---|---|
| Run IDE with Plugin | Runs `:runIde` — launches sandbox IDE with the plugin |
| Run Tests | Runs `:check` — lints and runs tests |
| Run Verifications | Runs `:verifyPlugin` — compatibility check |

## License

Free plugin. Not an official Elastic product.

## Useful links

- [IntelliJ Platform SDK Plugin SDK](https://plugins.jetbrains.com/docs/intellij)
- [IntelliJ Platform Gradle Plugin Documentation](https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin.html)
- [Development Plan](./Document/DEVELOPMENT_PLAN.md)
- [JetBrains Marketplace Quality Guidelines](https://plugins.jetbrains.com/docs/marketplace/quality-guidelines.html)
