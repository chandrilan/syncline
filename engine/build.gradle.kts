import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin. No Android dependency may ever appear here.
plugins {
    `java-test-fixtures`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    explicitApi()
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        // Only JDK 17 classes, which Android 13 also has for the most part.
        freeCompilerArgs.add("-Xjdk-release=17")
        allWarningsAsErrors = true
    }
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
}

tasks.withType<Test>().configureEach {
    // Or Java cannot handle file names with umlauts.
    environment("LC_ALL", "C.UTF-8")
    // Or JUnit silently leaves out a test that returns something, which is easy to write by accident in Kotlin.
    systemProperty("junit.platform.discovery.issue.severity.critical", "WARNING")
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

testing {
    suites {
        named<JvmTestSuite>("test") {
            useJUnitJupiter(libs.versions.junit)
            dependencies {
                implementation(testFixtures(project()))
                implementation(libs.kotlinx.coroutines.test)
            }
        }

        // Against a real rclone and real servers, see src/integrationTest/servers/start.sh.
        register<JvmTestSuite>("integrationTest") {
            useJUnitJupiter(libs.versions.junit)
            dependencies {
                implementation(project())
            }
            targets.configureEach {
                testTask.configure {
                    // Another rclone, for example the newest one, can be tested with SYNCLINE_RCLONE.
                    if (providers.environmentVariable("SYNCLINE_RCLONE").orNull == null) {
                        dependsOn(":rclone:host")
                        environment("SYNCLINE_RCLONE", rootDir.resolve("rclone/build/host/rclone").path)
                    }
                    // Read here, or the configuration cache would keep the values of an earlier build.
                    for (name in listOf("RCLONE", "RCLONE_CONF", "SEED", "RANDOM_CASES", "MANY_FILES").map { "SYNCLINE_$it" }) {
                        providers.environmentVariable(name).orNull?.let { environment(name, it) }
                    }
                    // The servers are not an input Gradle could compare.
                    outputs.upToDateWhen { false }
                    outputs.doNotCacheIf("depends on servers") { true }
                    maxHeapSize = "2g"
                    // Most of the time is spent waiting for the servers.
                    systemProperty("junit.jupiter.execution.parallel.enabled", "true")
                    systemProperty("junit.jupiter.execution.parallel.mode.default", "concurrent")
                    systemProperty("junit.jupiter.execution.parallel.config.strategy", "fixed")
                    systemProperty("junit.jupiter.execution.parallel.config.fixed.parallelism", "6")
                    systemProperty("junit.jupiter.execution.timeout.default", "5m")
                    testLogging {
                        events("passed", "failed", "skipped")
                        showStandardStreams = true
                    }
                }
            }
        }
    }
}
