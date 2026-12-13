plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "io.github.reeltinee.app"
    buildToolsVersion = "37.0.0"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.reeltinee.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 24
        versionName = "0.18.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The release key: only the release workflow has it, as CI secrets. Without it,
    // assembleRelease builds an unsigned APK: sign that with your own key.
    val releaseKeystore = System.getenv("ANDROID_KEYSTORE_FILE")?.takeIf { it.isNotEmpty() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // JaCoCo line coverage of the unit tests (createDebugUnitTestCoverageReport): CI reports
            // it on each commit (tools/coverage-summary.py), with no minimum.
            enableUnitTestCoverage = true
        }
        release {
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // The screenshot tests (ui/screenshots) run the app under Robolectric with its resources.
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        optIn.add("androidx.tv.material3.ExperimentalTvMaterial3Api")
    }
}

// mockk's agent, loaded at the test JVM's start: it can't attach itself later in every
// sandbox, and the screenshot tests stop the clock (Instant.now) with it.
val testAgent: Configuration by configurations.creating { isTransitive = false }
// Robolectric's Android framework jar, resolved by Gradle (cached like any dependency) and used offline.
val robolectricRuntime: Configuration by configurations.creating { isTransitive = false }

dependencies {
    testAgent(libs.byte.buddy.agent)
    robolectricRuntime(libs.robolectric.android.all)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material.icons)
    implementation(libs.tv.material)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.core.ktx)
    implementation(libs.tvprovider)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui.compose)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.zxing.core)
    constraints {
        // Media3 brings Guava 33.3.1, inside GHSA-xxph-c9ww-hj94 (Java deserialization; the app
        // deserializes nothing, but the fixed release costs nothing).
        implementation(libs.guava) { because("GHSA-xxph-c9ww-hj94") }
    }
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    // Screenshots compared with approved baselines (README, Testing): Roborazzi on Robolectric.
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.ext)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.mockk)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.uiautomator)
    // The player's recovery on the device: Media3's fake player and sources against a fake server.
    androidTestImplementation(libs.media3.test.utils)
    androidTestImplementation(libs.okhttp.mockwebserver)
}

tasks.withType<Test>().configureEach {
    val agent: FileCollection = testAgent
    // A failure's message and cause in CI's log, not only its line.
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
    // A JVM agent from the environment (a sandbox's proxy agent) breaks Robolectric's native graphics
    // ("Class not found: java/nio/FloatBuffer"); the tests need no network, so their JVM goes without it.
    System.getenv("JAVA_TOOL_OPTIONS")?.let { environment("JAVA_TOOL_OPTIONS", it.replace(Regex("-javaagent:\\S+"), "").trim()) }
    val android: FileCollection = robolectricRuntime
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "-javaagent:${agent.singleFile.absolutePath}",
            "-Drobolectric.offline=true",
            "-Drobolectric.dependency.dir=${android.singleFile.parentFile.absolutePath}",
        )
    })
}

roborazzi {
    // The approved baselines, committed; a run's comparisons go to build/outputs/roborazzi.
    outputDir.set(file("src/test/screenshots"))
}
