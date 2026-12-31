import org.gradle.api.Action
import org.gradle.api.execution.TaskExecutionGraph
import java.io.File

plugins {
    id("com.google.protobuf")
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}

android {
    namespace = "com.jubersaleem.mobilegamingstreamer"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.jubersaleem.mobilegamingstreamer"
        minSdk = 29
        targetSdk = 36
        versionCode = 102
        versionName = "0.5.91"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Unchanged development/debug identity (public repository key).
        getByName("debug") {
            storeFile = rootProject.file("debug-signing/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // Phase 06: owner-controlled Play upload key. Supplied only through
        // protected environment variables; never hardcoded, never committed,
        // never falling back to signingConfigs["debug"].
        create("production") {
            storeFile = System.getenv("MGS_PRODUCTION_KEYSTORE")
                ?.takeIf { it.isNotBlank() }
                ?.let { File(it) }
            storePassword = System.getenv("MGS_PRODUCTION_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("MGS_PRODUCTION_KEY_ALIAS")
            keyPassword = System.getenv("MGS_PRODUCTION_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // Existing installable development release APK: pinned repository
            // development key, NOT a Google Play production identity. Existing
            // development APK workflows and certificate checks are preserved.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("playRelease") {
            // Google Play upload-signed variant for AAB/APK production builds.
            // Same applicationId and release version metadata, no .debug suffix,
            // non-debuggable, no development-key fallback.
            signingConfig = signingConfigs.getByName("production")
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += listOf("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true // About reads the packaged version/code, not hand-maintained metadata.
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // R1-R3: failure messages + short traces land in the
                // task log so the CI failure excerpt can surface them.
                // (Property access, not the testLogging(Action/Closure)
                // overloads — those are ambiguous from Kotlin.)
                val testLog = it.testLogging
                testLog.events(org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED)
                testLog.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                testLog.showCauses = false
                testLog.showStackTraces = false
            }
            all {
                // Roborazzi README: hardware pixel-copy for accurate
                // shadows and elevation in screenshots.
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                // Resolve the same instrumented Android runtimes from Maven
                // Central's canonical endpoint, not the repo1 alias. No tests
                // or runtime-artifact checks are disabled on download failure.
                it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
                // R1-R3: screenshot tests record PNG artifacts for
                // human review (R10 introduces golden verify).
                // Compose assertions in the same tests still gate.
                it.systemProperty("roborazzi.test.record", "true")
                // Robolectric getting-started: reflective access on JDK 17+.
                it.jvmArgs(
                    "--add-opens", "java.base/java.lang=ALL-UNNAMED",
                    "--add-opens", "java.base/java.lang.reflect=ALL-UNNAMED",
                    "--add-opens", "java.base/java.io=ALL-UNNAMED",
                    "--add-opens", "java.base/java.util=ALL-UNNAMED"
                )
            }
        }
    }
}

// Phase 06 fail-closed signing guard. Runs before any packaging task and
// reports only variable names / generic path requirements — never values.
val productionSigningVars = listOf(
    "MGS_PRODUCTION_KEYSTORE",
    "MGS_PRODUCTION_KEYSTORE_PASSWORD",
    "MGS_PRODUCTION_KEY_ALIAS",
    "MGS_PRODUCTION_KEY_PASSWORD",
)
gradle.taskGraph.whenReady(Action<TaskExecutionGraph> {
    val paths = allTasks.map { task -> task.path }
    if (":app:bundleRelease" in paths) {
        throw org.gradle.api.GradleException(
            "Refusing to build a development-signed AAB (:app:bundleRelease). " +
                "Use :app:bundlePlayRelease with ${productionSigningVars.joinToString(", ")}; " +
                "production signing has no fallback to the development key."
        )
    }
    if (paths.any { path -> ":app:" in path && "playrelease" in path.lowercase() }) {
        val missing = productionSigningVars.filter { name -> System.getenv(name).isNullOrBlank() }
        if (missing.isNotEmpty()) {
            throw org.gradle.api.GradleException(
                "Production signing requires these environment variables: ${missing.joinToString(", ")}. " +
                    "No development-key fallback is permitted. No credential values are logged."
            )
        }
        val keystore = File(System.getenv("MGS_PRODUCTION_KEYSTORE"))
        val repoRoot = rootProject.projectDir.canonicalPath
        val insideRepo = keystore.canonicalPath == repoRoot ||
            keystore.canonicalPath.startsWith(repoRoot + File.separator)
        if (!keystore.isAbsolute || !keystore.isFile || keystore.length() == 0L || insideRepo) {
            throw org.gradle.api.GradleException(
                "MGS_PRODUCTION_KEYSTORE must be an absolute path to a non-empty keystore " +
                    "outside this repository. The path and credentials are never logged."
            )
        }
    }
})

dependencies {
    implementation("io.grpc:grpc-okhttp:1.75.0")
    implementation("io.grpc:grpc-stub:1.75.0")
    implementation("io.grpc:grpc-protobuf-lite:1.75.0")
    implementation("com.google.protobuf:protobuf-javalite:4.31.1")
    implementation(project(":scene-engine"))
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    // 16 KB page-size compliance: the Compose BOM transitively resolves
    // androidx.graphics:graphics-path:1.0.1, whose libandroidx.graphics.path.so
    // has non-compliant GNU_RELRO on arm64-v8a and x86_64 (CI packaging attestation
    // failure). 1.1.0 is API-compatible and satisfies the 16 KB RELRO rule.
    implementation("androidx.graphics:graphics-path:1.1.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    // Lint gate (InvalidFragmentVersionForActivityResult): pin fragment
    // above the 1.3.0 floor the Activity-Result APIs require. Runtime-inert
    // (the app uses no fragments); present for the GMS/auth graph + lint.
    implementation("androidx.fragment:fragment:1.8.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation(project(":rootencoder-library"))
    implementation(project(":rootencoder-encoder"))
    implementation(project(":rtmp-transport"))
    // YouTube chat: Play-services authorization (AuthorizationClient).
    // No secret — the Android OAuth client binds package + SHA-1.
    implementation("com.google.android.gms:play-services-auth:20.7.0")

    testImplementation("io.grpc:grpc-inprocess:1.75.0")
    testImplementation("junit:junit:4.13.2")
    // R1-R3 Scene Studio UI tests (JVM via Robolectric; screenshots
    // via Roborazzi — no emulator needed). Excluded from the kotlinc
    // harness by the uitest/ convention; Gradle CI runs them.
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.79.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.79.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    androidTestImplementation(platform("androidx.compose:compose-bom:2025.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    // Inline mock maker (API 28+) mocks final framework classes such as MediaCodec
    // so BaseEncoder lifecycle instrumentation runs against deterministic codec doubles.
    androidTestImplementation("org.mockito:mockito-android:5.25.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

// Only the documented YouTube server-streaming chat schema needs protobuf codegen.
protobuf {
    protoc { artifact = "com.google.protobuf:protoc:4.31.1" }
    generateProtoTasks {
        all().configureEach {
            builtins { create("java") { option("lite") } }
        }
    }
}
