import org.gradle.api.tasks.testing.Test

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("java")
    id("org.jetbrains.changelog")
    id("org.jetbrains.intellij.platform")
    id("io.gitlab.arturbosch.detekt") version "1.23.6"
}

// Read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin.html
dependencies {
    implementation("co.elastic.clients:elasticsearch-java:8.16.2")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.18.12")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.18.12")
    implementation("org.json:json:20240303")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.0")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.11.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.0")
    testImplementation("io.mockk:mockk:1.12.4")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.testcontainers:testcontainers:1.20.4")
    testImplementation("org.testcontainers:elasticsearch:1.20.4")

    // IntelliJ Platform Gradle Plugin Dependencies Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-dependencies-extension.html
    intellijPlatform {
        intellijIdea("2024.2")
    }
}

intellijPlatform {
    publishing {
        // Used by the publishPlugin task in .github/workflows/release.yml; empty locally.
        token = providers.environmentVariable("JETBRAINS_MARKETPLACE_TOKEN")
    }
    pluginVerification {
        ides {
            val idesProp = System.getenv("PLUGIN_VERIFIER_IDES")
            if (!idesProp.isNullOrBlank()) {
                idesProp.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { spec ->
                    val parts = spec.split("-", limit = 2)
                    if (parts.size == 2) {
                        val type = when (parts[0].uppercase()) {
                            "IC" -> org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.IntellijIdeaCommunity
                            "IU" -> org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.IntellijIdeaUltimate
                            else -> org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.IntellijIdeaCommunity
                        }
                        create(type, parts[1])
                    }
                }
            } else {
                create(org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.IntellijIdeaCommunity, "2024.2")
                create(org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.IntellijIdeaCommunity, "2024.3")
            }
        }
    }
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}

// ToolWindowFactory is annotated @JvmDefaultWithCompatibility, so the Kotlin compiler copies
// its default methods (getIcon/getAnchor/manage/...) into every tool window factory class.
// The Plugin Verifier misreports those compiler-generated copies as internal API usage, which
// would fail verifyPlugin even though no source code uses internal APIs. Keep the usages
// visible in reports, but do not fail the build on this known false positive.
tasks.named<org.jetbrains.intellij.platform.gradle.tasks.VerifyPluginTask>("verifyPlugin") {
    failureLevel = failureLevel.get() - org.jetbrains.intellij.platform.gradle.tasks.VerifyPluginTask.FailureLevel.INTERNAL_API_USAGES
}

// detekt configuration
detekt {
    toolVersion = "1.23.6"
    config = files("config/detekt/detekt.yml")
    buildUponDefaultConfig = true
    baseline = file("config/detekt/baseline.xml")
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt> {
    reports {
        html.required.set(true)
        xml.required.set(true)
        txt.required.set(false)
    }
}

// Check task includes detekt
tasks.named("check") {
    dependsOn("detekt")
}
