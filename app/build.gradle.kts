plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "io.github.chandrilan.syncline"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.chandrilan.syncline"
        minSdk = 33
        targetSdk = 37
        // Not released before stage 4 of docs/PLAN.md. Until then releases come from legacy/.
        versionName = "0.5.0"
        // (major * 10000 + minor * 100 + patch) * 10, as in the old app, so updates install over it.
        versionCode = versionName!!.split('.').map(String::toInt).let { (a, b, c) -> (a * 10_000 + b * 100 + c) * 10 }
        // Libraries must not add 32 bit code that rclone is not built for.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += setOf("arm64-v8a", "x86_64") }
    }

    buildTypes {
        debug {
            // Installs next to the old app and its debug build.
            applicationIdSuffix = ".next"
            versionNameSuffix = "-dev"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    sourceSets {
        named("main") { jniLibs.directories.add(rootDir.resolve("rclone/build/jniLibs").path) }
    }

    packaging {
        // Android only starts programs that lie as real files in the library folder.
        jniLibs.useLegacyPackaging = true
        // Already stripped.
        jniLibs.keepDebugSymbols += "**/librclone.so"
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        generateLocaleConfig = true
    }

    lint {
        warningsAsErrors = true
        // Versions are raised on purpose, not because a new one appeared overnight.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }

// rclone is only needed for an APK, not for lint and unit tests.
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach {
    dependsOn(":rclone:android")
}

dependencies {
    implementation(project(":engine"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.room.runtime)
    implementation(libs.work.runtime)
    ksp(libs.room.compiler)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
