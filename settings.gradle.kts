pluginManagement {
    repositories {
        google()
        // Many jobs at once are too much for Maven Central, so the tests on GitHub ask a copy of it first.
        System.getenv("SYNCLINE_MAVEN_MIRROR")?.let { maven(it) }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        // Many jobs at once are too much for Maven Central, so the tests on GitHub ask a copy of it first.
        System.getenv("SYNCLINE_MAVEN_MIRROR")?.let { maven(it) }
        mavenCentral()
    }
}

rootProject.name = "syncline"

// The old app is a separate build in legacy/.
include(":app", ":engine", ":rclone")
