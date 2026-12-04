# Dependencies and native binary investigation

**Status: PARTIAL source graph; BLOCKED exact resolved release and binary closure. No exhaustive CVE clearance.**

## Acquired evidence

All local build declarations read. Retrieved official RootEncoder tag2.8.1 source fixed commit cca548ab7942ab50d34dede272d5da90d46c6b67, indexed5476entries with hashes/sizes+archive hash in evidence/RootEncoder-upstream-tree.json. Source only extracted /tmp, no build/install. Upstream tree contains wrapperJAR but no runtimeSO/AAR/JAR. Important socket source in preserved master bundle; version catalog saved continuation. Reviewed transport headers Apache2; full distribution notices/assets/license closure still absent.

## Expanded declared graph (NOT resolved)

app -> scene-engine, local rtmp-transport, RootEncoder:library:2.8.1 excluding vendor rtmp; gRPC okhttp/stub/protobuf-lite1.75.0, protobuf-javalite4.31.1, Play-auth20.7.0, ComposeBOM2025.10.01, Activity1.11.0, Fragment1.8.0, Lifecycle2.9.4. Scene declares Activity1.10.1/core1.16.0; actual conflict selection not computed. Robolectric/Roborazzi/JUnit/MockWebServer/test Compose are test/debug declarations, not automatically production SDK payload.

local transport api common2.8.1 and coroutines1.10.2. Upstream library api encoder,rtmp,rtsp,srt,udp,whip,common. Excluding vendor rtmp doesn't exclude other transports. common uses Ktor network/networkTLS/annotations/coroutines. whip adds BouncyCastle bcprov/bctls/bcpkix. Minify false means don't assume unused class elimination. evidence/upstream-declared-graph.md records exact module edges/lines/hashes.

Fetched pinned catalog says Ktor3.5.2/coroutines1.11.0/annotation1.10.0/BouncyCastle1.84, upstream AGP9.3.2/Kotlin2.4.10. **These are upstream source declarations now, NOT application's resolved graph or actual historical publication versions.** Their divergence from local versions reinforces comparing publication POM/module/JitPack build/hash, not adopting catalog/assuming tag artifact equivalence. No upgrades made.

## Multimedia/network/runtime conclusions

Independent AVC hardware named; shared video HARDWARE/audio FIRST_COMPATIBLE. Pinned VideoEncoder/AudioEncoder selection confirms intended hardware-video/software-possible AAC distinction. MediaCodec is platform API, not bundled FFmpeg. No direct app external executable loader found. Upstream source runtimeSO absent doesn't clear transitive Compose/gRPC/Play/crypto native libraries. Hardware codec actually opened, actual software fallback absence and conversion/buffering cost require packaged classes+runtime evidence.

Other transports in graph expand review surface, not proof active unsolicited connections. Network report covers local/direct/tunneled/Twitch/REST/gRPC, remaining SDK behavior needs binary/static/dynamic scan. Maintenance: repo reachable/tag exists, not proof release cadence/vulnerability response. No advisory database correlation on actual selected versions performed; no invented CVE or clean bill.

## Exact blockers and method

No local APK/AAB/AAR/JAR/SO/dependency caches; JDK/Gradle/SDK absent; needed GoogleMaven/MavenCentral/Gradle/JitPack hosts unavailable under network allowlist. GitHub source available is not Maven resolution. No dependency task or isolated build authorized/run. Historical CI/releases sourceSHAs differ current dirty fingerprints.

After explicit authorized isolated environment: releaseRuntimeClasspath report + variant/module/POM selection/exclusion reasons; all artifact SHA/URL/license/SBOM; dependencyInsight common/Ktor/coroutines/Kotlin/gRPC/OkHttp/protobuf/Compose/Play. Inspect AAR jni, finalAPK/AAB everyABI/lib/hash, ELF PT_LOAD16KB+ZIPalignment/split install; decompile socket/codec classes compare pin; relevant actual-version advisory applicability and dynamic executable/network code. Complete transitive inventory cannot be fabricated from declarations because BOM/conflicts/variants/publication metadata determine selection. Supplied exact-source binary could be inspected read-only without build; no such artifact here.

