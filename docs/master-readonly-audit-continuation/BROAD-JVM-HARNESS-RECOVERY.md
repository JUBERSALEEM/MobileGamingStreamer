# Broad JVM runner recovery

## Starting evidence

Starting branch: `arena/5d8f3871-mobilegamingstreamer`, source `449bf132daee6bb5ef8c964bdb8a1aae42735e5c`. The prior hand-rolled runner reported 151 Kotlin diagnostics in 11 files after discovering only `app/src/main` and `app/src/test` sources. It supplied only the Kotlin stdlib classpath, excluded several imports by grep, and passed a second `DirectLifecycle` object as a harness stub. No broad-runner test class executed.

## Exact missing source/dependency map

| Failing consumer/category | Real source or dependency | Why the old census failed | New broad-runner resolution |
|---|---|---|---|
| `StudioThemeResolver.kt` (`MgsPalette`, palette factories, `withMaterial`) | `AppTheme.kt`, `StudioPalettes.kt`, `MgsMaterialTokens.kt`, `ClayReferencePalette.kt`, `NeuReferencePalette.kt`, `GlassReferencePalette.kt`; Compose runtime/graphics and Kotlin Compose compiler plugin | The census admitted the resolver but excluded its palette/Compose dependency sources; only stdlib was on the compiler classpath. | Android Gradle app source set, Compose plugin and resolved app dependencies compile the actual sources. |
| `EncoderEvidenceReader.kt`, `EncoderWorkloadReader.kt` (`EncoderCapabilityProbe`, MediaCodec facts/performance points) | Actual `capture/EncoderCapabilityProbe.kt`, `EncoderInitResultLedger.kt`, `android.media.*` and `android.os.Build` from Android SDK platform 36 | Probe requires Android APIs beyond the old harness's minimal `android.media` stand-ins; the import census excluded its production file when it saw `android.os`. | `:app:compileDebugKotlin` uses SDK 36 and actual production sources; no replacement probe implementation or codec behavior is invented. |
| `SharedAudioEvidence.kt` (`AudioDeliveryHealth`) | `capture/AudioDeliveryHealth.kt` plus real `com.pedro.rtmp.rtmp.DeliveryStats` from `rtmp-transport` | `AudioDeliveryHealth.kt` imports `com.pedro`, so the old census filtered it while compiling its caller. | App/project dependency graph compiles the app and `:rtmp-transport` module source together. |
| `ProfileTransactionLineage.kt`, `SharedMediaEvidence.kt`, `VideoLineageHealth.kt` (`VideoFrameLineage`, `SharedCodecSocketLineage`) | `capture/VideoFrameLineage.kt`, `SharedCodecSocketLineage.kt`; real `DeliveryStats` API from `rtmp-transport` | Both actual lineage files import `com.pedro.rtmp.rtmp.DeliveryStats`, which the old source filter excluded. | Actual app + RTMP Gradle source sets and project API dependency. |
| `SceneRenderStrategy.kt` (`com.arcstream.studio.ui.model.*`) | `scene-engine/src/main/java/com/arcstream/studio/ui/model/StudioModels.kt`, `SceneBackground.kt`, `SceneGeometry.kt` and related module types | The runner scanned only app source roots and did not compile the `:scene-engine` module. | `:scene-engine` compiles as a real Android library dependency of `:app`. |
| `GrpcYouTubeChatStream.kt` and its integration tests | Existing `io.grpc:grpc-okhttp`, `grpc-stub`, `grpc-protobuf-lite` 1.75.0; `protobuf-javalite` 4.31.1; `app/src/main/proto/youtube_chat_stream.proto` generated as Java-lite by the configured protobuf plugin/protoc 4.31.1 | The old runner had neither resolved third-party jars nor Gradle's generated-source task; the generated `YouTubeChatWire` was absent. | The app Gradle project resolves the declared dependencies and generates/compiles the checked-in schema's real source. No gRPC/protobuf stand-ins are added. |
| Pedro `com.pedro.*` source/API | Actual `rtmp-transport`, `rootencoder-encoder`, and `rootencoder-library` project sources plus declared RootEncoder Common 2.8.1 / module dependencies | The regex excluded every `com.pedro` importing file and no dependency outputs/classpath were supplied. | The broad task explicitly compiles all three project modules and Gradle resolves transitive APIs. |
| Duplicate `DirectLifecycle` | Production `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectLifecycle.kt`; source-contract-only `tools/jvm-harness/stubs/OverlayDirectLifecycleStub.kt` | Both objects were passed into one Kotlin compilation. | The Gradle broad runner passes no harness stubs; production source is authoritative. The isolated stub remains only for `test_android_structure_contracts.py`. |
| Incorrect source census/classpath, missing module edges | Gradle Android source sets, Kotlin/Compose plugins, generated protobuf source, app → scene-engine/rootencoder/rtmp project edges | Old `run.sh` scanned app-only folders, filtered framework imports, and used stdlib only. | `tools/jvm-harness/run.sh` now delegates to Gradle tasks, not another manual census. It compiles app/scene-engine/RTMP and both RootEncoder project modules through real Gradle configurations and executes every JVM unit test task in the three test-bearing modules. |

## Runner commands

`tools/jvm-harness/run.sh [repo-dir]` runs:

- `:scene-engine:compileDebugKotlin`
- `:rootencoder-encoder:compileDebugKotlin`
- `:rootencoder-library:compileDebugKotlin`
- `:rtmp-transport:compileDebugKotlin`
- `:app:compileDebugKotlin`
- app and scene-engine `compileDebugAndroidTestKotlin`
- `:app:testDebugUnitTest`, `:scene-engine:testDebugUnitTest`, `:rtmp-transport:testDebugUnitTest`

It uses `./gradlew` when available, otherwise a configured/system Gradle; it refuses to run tasks unless the executable reports the repository CI-pinned Gradle 8.13 and both Java and javac report JDK 17. All tasks use `--continue --no-daemon --no-parallel --rerun-tasks`; the shell captures the Gradle exit code and reports results even when Gradle fails. It never copies replacement production classes or passes harness stubs into the broad Gradle compilation. Detailed XML counts and the exact Gradle test class inventory are written under `tools/jvm-harness/out/broad-gradle/` (ignored build output). `scripts/report_gradle_test_results.py` rejects missing/stale module reports, zero-test modules, all-skipped modules, and failures/errors while counting passed, failed, errored and skipped cases from JUnit XML.

The narrow `tools/jvm-harness/run-pipeline.py` remains a fast, pinned Kotlin/JVM subset, not full Android source/test coverage. The broad runner is not considered repaired/passing until an exact-source hosted Android Gradle run completes this script and records all three module results. Baseline verification-only GitHub Actions run `50507108599` targeted the starting commit and failed at `Execute application and reference tests`; fetching its log archive failed with an Actions result-receiver EOF, so the underlying test failure is not yet known. This is baseline evidence, separate from any post-change result.
