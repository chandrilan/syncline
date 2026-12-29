plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.roborazzi)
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
        // The single source of the version. A release is the tag v<versionName>.
        versionName = "0.8.1"
        // (major * 10000 + minor * 100 + patch) * 10.
        versionCode = versionName!!.split('.').map(String::toInt).let { (a, b, c) -> (a * 10_000 + b * 100 + c) * 10 }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // rclone makes up most of the APK, so a release has one for each processor. Tests want a single one that runs anywhere.
    // Either way libraries must not add 32 bit code that rclone is not built for.
    if (providers.gradleProperty("syncline.split").isPresent) {
        splits.abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
        }
    } else {
        defaultConfig.ndk.abiFilters += setOf("arm64-v8a", "x86_64")
    }

    // Only CI has the key, see release.yml.
    val keystore = providers.environmentVariable("KEYSTORE_FILE").orNull
    if (keystore != null) {
        signingConfigs.create("release") {
            storeFile = file(keystore)
            storePassword = providers.environmentVariable("KEYSTORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("KEY_ALIAS").get()
            keyPassword = storePassword
        }
    }

    buildTypes {
        debug {
            // Installs next to the released app.
            applicationIdSuffix = ".next"
            versionNameSuffix = "-dev"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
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

    testOptions {
        // Screens are drawn on the computer, see ScreenshotTest.
        unitTests.isIncludeAndroidResources = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

/** Whoever has the app can read its licenses without a network. */
abstract class CollectLicenses : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val texts: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val target: DirectoryProperty

    @TaskAction
    fun collect() {
        val folder = target.get().asFile.resolve("licenses")
        folder.deleteRecursively()
        folder.mkdirs()
        for (text in texts) text.copyTo(folder.resolve(text.name.removeSuffix(".txt") + ".txt"))
    }
}

val collectLicenses = tasks.register<CollectLicenses>("collectLicenses") {
    texts.from(rootDir.resolve("LICENSE"), rootDir.resolve("NOTICE"), fileTree(rootDir.resolve("LICENSES")))
}

androidComponents {
    onVariants { it.sources.assets?.addGeneratedSourceDirectory(collectLicenses, CollectLicenses::target) }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Or JUnit silently leaves out a test that returns something, which is easy to write by accident in Kotlin.
    systemProperty("junit.platform.discovery.issue.severity.critical", "WARNING")
}

// rclone is only needed for an APK, not for lint and unit tests.
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach {
    dependsOn(":rclone:android")
}

dependencies {
    implementation(project(":engine"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.room.runtime)
    implementation(libs.work.runtime)
    ksp(libs.room.compiler)

    testImplementation(testFixtures(project(":engine")))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.accessibility)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testRuntimeOnly(libs.junit.launcher)
    testRuntimeOnly(libs.junit.vintage)
    debugImplementation(libs.compose.ui.test.manifest)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
