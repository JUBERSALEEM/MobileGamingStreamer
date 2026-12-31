plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.pedro.library"
    compileSdk = 36
    defaultConfig { minSdk = 21 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    api(project(":rootencoder-encoder"))
    api(project(":rtmp-transport"))
    // StreamBase/DisplayBase owner-scoped diagnostic codec evidence resolves
    // VideoPipelineProbe from :scene-engine.
    api(project(":scene-engine"))
    api("com.github.pedroSG94.RootEncoder:rtsp:2.8.1")
    api("com.github.pedroSG94.RootEncoder:srt:2.8.1")
    api("com.github.pedroSG94.RootEncoder:udp:2.8.1")
    api("com.github.pedroSG94.RootEncoder:whip:2.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
