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
        versionCode = 88
        versionName = "0.5.77"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("debug-signing/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // Keep a stable signing identity for this installable development release.
            // This uses the repository's existing debug key, not a production Play key.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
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

dependencies {
    implementation("io.grpc:grpc-okhttp:1.75.0")
    implementation("io.grpc:grpc-stub:1.75.0")
    implementation("io.grpc:grpc-protobuf-lite:1.75.0")
    implementation("com.google.protobuf:protobuf-javalite:4.31.1")
    implementation(project(":scene-engine"))
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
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
    implementation("com.github.pedroSG94.RootEncoder:library:2.8.1") {
        exclude(group = "com.github.pedroSG94.RootEncoder", module = "rtmp")
    }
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
