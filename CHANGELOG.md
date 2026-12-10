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

