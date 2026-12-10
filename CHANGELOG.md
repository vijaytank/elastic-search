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

