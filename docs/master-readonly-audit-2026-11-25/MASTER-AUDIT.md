# Mobile Gaming Streamer — consolidated master read-only audit

**Audit date: 2026-11-25 UTC. Public-release verdict: NOT READY. Evidence completeness: BLOCKED in several mandatory areas.**

This report delivers the source findings, path reconciliation, evidence gaps and remediation roadmap. It does **not** assert that inaccessible dependency binaries, merged manifests, all changes' author intent or physical behavior have been verified. A fully proven end-to-end audit cannot be completed without those inputs. No implementation follows this handoff.

Evidence labels throughout: **S** source inspection; **U** upstream pinned-source corroboration (not resolved binary); **A** automated execution with current identity; **P** physical measurement; **L** provided incident report; **H** hypothesis; **?** not verified; **O** owner/Console action. No physical trials occurred. No Android build/lint/instrumentation ran against this current dirty baseline. Earlier117 source checks do not certify release behavior.

## 1. Executive summary

1. Capture/independent-output architecture has sound elements: one acquisition producer, separate rendering/AVC codecs for differing outputs, shared encoding for all-identical profiles, common AAC and explicit output lifecycle/recovery. **S**
2. Initial and post-minimize capture incidents remain **unresolved L/?**; no logs identify their exact producer/resize/EGL/codec cause. Post-resize failure was previously mislabeled first-frame; current source distinguishes it. That is attribution, not recovery. **S**
3. Thermal control is observational only. Short wake deadlines, broad continuous composition, output-sized blur/transitions and attached preview add measurable-work candidates, not measured degrees/watts. **S/H**
4. Production release signing still points to development/debug config. Current dirty source lacks release APK/AAB, merged manifest, resolved dependency graph and current-source verification. **S/?**
5. New security finding: RTMPS hostname verification disabled by default in local RtmpClient; pinned upstream Java path gates endpoint identification on that flag. **S/U**
6. New product truthfulness finding: dashboard message total is locally received count, not provider total. **S**
7. Current five-minute automatic stats default and manual-quota retry conflict with owner's explicit-only API objective. APIs preserved; no scraping proposed. **S**
8. Accessibility mic bridge receives window-state events but ignores their contents; it creates the same microphone-manager class without proving additional capture rights/concurrency. Non-tool service use is not automatically prohibited; purpose/benefit/declarations must be substantiated. **S/?**
9. No source evidence of arbitrary external executable loading or production WebView instantiation in reviewed modules; dependency closure not certified. **S/?**

**Consolidated register: 21 findings — 7 BLOCKER, 7 HIGH, 6 MEDIUM, 1 LOW.** Counts classify engineering/evidence gates, not21 proven software defects or policy violations. No independently demonstrated CRITICAL hardware-safety event is claimed. Heating/capture incidents remain serious despite incomplete attribution.

## 2. Exact repository identity / preservation

Repository JUBERSALEEM/MobileGamingStreamer. Branch `arena/335c0c6e-mobilegamingstreamer`. HEAD `e1dc6cb372e28c9e91da9b5d046bc623487db47f`.

Before new master report files: default status475; expanded `git status --porcelain=v1 -uall`: **768 individual paths =184 modified +5 deleted +579 untracked,0 renamed**. No staged changes. Creating this report directory changes default count to476. It is an audit-doc addition, not189→768 application changes. Historical initial474 default entries became475 after the prior audit directory was added; default status collapses untracked directories, whereas768 expands them. Original tracked modified/deleted path sets remain identical to earlier BASELINE.md. The initial BASELINE.json extraction counts one blank line in `previous_default_count=475`; its corrected historical entry count is474 (not a source change).

Original fingerprint set:844 files, **0 mismatches** at start. Extended start fingerprint:863 existing source/config/tool files (including additional root/tools/signing-file hashes; no credential contents reproduced). See BASELINE.json, START-STATUS.txt, START-FINGERPRINTS.json. These are evidence records, not a backup. All old reports preserved.

Declared version0.5.77/code88, compile/target36, min29. Owner-confirmed known-good0.5.75/code86; prior0.5.77 engineering artifact is not this worktree's verified release. Current HEAD is not the previously narrated4d22dc6 delivery source; do not reset to it or attach its CI results to current tree.

## 3. Complete change-path reconciliation, with evidence limits

[CHANGE-RECONCILIATION.csv](CHANGE-RECONCILIATION.csv) accounts for **every one of the768 individual paths at start**, with change type, subsystem tags, limited diff/declaration summary, inferred purpose, reference evidence, required/obsolete uncertainty, risk and verification need. No path silently dropped. [CHANGE-RECONCILIATION.md](CHANGE-RECONCILIATION.md) explains historical counting.

Classification/reference extraction is systematic static accounting, **not exhaustive semantic approval of every diff**. Exact author intent/necessity cannot be proven from a filename, token references or a syntactically available replacement. Required/obsolete remain unverified rather than fabricated. Large UI/generated-evidence changes are inventoried, not declared disposable.

Deleted source/CI:
- `.github/workflows/android-emulator.yml`, `android-ui-screenshots.yml`, `dev-ci.yml`: worktree deletions. Current android-build.yml includes test/probe/emulator/render functions; archives under docs/workflow-archive may document consolidation, but owner intent and exact former trigger/coverage parity not independently established. Do not restore/delete/enable.
- `app/.../OutputLayoutPage.kt`: old page removed; output-profile UI exists in StudioPages/product/scene-engine. No remaining direct symbol caller found by limited source search. Exact UX parity and intentional deletion require tests/history/owner confirmation.
- `app/.../studio/editor/SceneEditorScreen.kt`: old implementation deleted; scene-engine SceneEngineEditor imports `com.arcstream.studio.ui.components.SceneEditorScreen` and invokes it, with new module implementation. Replacement path **S**; full behavior parity **?**. No restoration or cleanup performed.

## 4. System architecture / ownership diagram

```mermaid
flowchart TD
 User[User explicit start / consent summary] --> Main[MainActivity / scene host]
 Main --> Permissions[Audio/camera/overlay runtime/special consent]
 Main --> Picker[Android screen/app picker]
 Picker --> Service[RtmpBroadcastService user-visible FGS]
 Service --> Projection[MediaProjection callback + session ownership]
 Projection --> VD[ONE owning VirtualDisplay]
 VD --> OES[SurfaceTexture OES / EGL render owner]
 OES --> Route{Compatible output profiles?}
 Route -->|all identical| Shared[One video encode / MultiRtmpStream fanout]
 Route -->|different| Scene[Per-output scene, crop, orientation, GPU effects]
 Scene --> Codec[Per-output hardware AVC surface encoder]
 Mic[Mic AudioRecord] --> Mix[PCM reservoirs / mixer / sample clock]
 Game[Eligible playback AudioRecord + projection] --> Mix
 Mix --> AAC[Shared AAC in native independent path]
 Codec --> Queue[Per-destination transport generation / queue / backlog]
 Shared --> Queue
 AAC --> Queue
 Queue --> Destination[RTMP/RTMPS endpoints]
 Queue --> Health[Per-output lifecycle, recovery, measured delivery]
 Service --> YT[Optional OAuth / exact YouTube lifecycle confirmation]
 OES --> Preview[Optional attached native preview on same GL owner]
 Health --> HUD[Floating dashboard / app status]
 YT --> HUD
 Service --> Diag[Bounded diagnostics / OS thermal status]
 Diag -. no workload controller found .-> Missing[Capability/thermal coordinator missing]
 Stop[Stop / revocation / failure / teardown] --> Service
 Service --> Cleanup[Session gates, join workers, retire GL/codecs, release projection/audio]
```

Entry/Android declarations are in prior [INVENTORY](../play-readiness-2026-11-25/INVENTORY.md). MainActivity and MgsApplication coordinate state/DI-like holder objects; no independent DI framework found in direct Gradle declarations. YouTubeAuthActivity handles provider authorization; AudioStudioActivity audio controls. Three projection-service implementations exist across app/scene-engine; production reachability differs by routing. CaptureOwnership gate/epochs guard concurrent local/broadcast ownership, not a proof of every race being closed.

Threading: service/UI main Handler; capture callback HandlerThread; one native dual GL owner; one drain worker per video codec; shared audio recorders/mixer/AAC; per-destination transport coroutines/reconnect scheduling; optional report worker. Sources: DualOutputEngine.start/setupGlOnRenderThread/renderLoop/releaseInternal; OutputPipeline.startEncoder/drain/release; ProcessedMixAudioSource.start/mixLoop/stop; RtmpBroadcastService lifecycle, DualCallbacks and Direct workers. Exact source locations in inventories/register.

Confirmed coupling: shared-source termination affects all consumers; shared PCM/AAC failure may affect all outputs; synchronous EGL owner/preview/encoder swap can delay sibling even with isolated socket lifecycles. Shared encoding mandates identical rendered content, so per-destination publication status must remain separate. These are specific ownership boundaries, not an argument to rewrite large classes.

Persistence: preferences for scene/profile/settings/API mode; StreamKeyVault AES-GCM/AndroidKeyStore for remembered secrets; Twitch token vault; Google access token memory in reviewed wiring; FileProvider for explicit report export; private bounded diagnostic/crash files and source fingerprints. Resolved SDK storage/telemetry behavior remains open.

## 5. Capture lifecycle and first-frame/CSD ordering

```mermaid
stateDiagram-v2
 [*] --> Idle
 Idle --> Review: deliberate GO LIVE
 Review --> AudioPermission: applicable selected audio
 AudioPermission --> ProjectionConsent: granted
 ProjectionConsent --> FGS: fresh OS consent
 FGS --> InitEGL: correct active service types
 InitEGL --> AttachVD: OES surface and callback
 AttachVD --> PrepareOutputs: start hardware codecs and drains
 PrepareOutputs --> AwaitFirstBuffer: start render loop
 AwaitFirstBuffer --> Publishing: real callback + updateTexImage
 Publishing --> YouTubeStarting: exact bound ingest active / legal transition
 YouTubeStarting --> ConfirmedLIVE: API lifecycle live
 Publishing --> ResizeWait: content size changes
 ConfirmedLIVE --> ResizeWait: content size changes
 ResizeWait --> Publishing: fresh producer buffer
 AwaitFirstBuffer --> Failed: initial frame deadline
 ResizeWait --> Failed: post-resize frame deadline
 Publishing --> ReconnectingOutput: one transport fails
 ReconnectingOutput --> Publishing: same encoder / new transport generation
 Publishing --> Interrupted: Android projection onStop
 ConfirmedLIVE --> Interrupted: Android projection onStop
 Interrupted --> Stopped: explicit teardown / fresh consent path
 Publishing --> Stopped: user stop
 Failed --> Stopped: scoped cleanup
 Stopped --> Idle
```

Minimize is NOT inherently an authorized termination or guaranteed resize. Selected-app visibility, Android stop/revoke and content-resize are separate signals. Device lock can terminate a projection on newer Android behavior; must report legitimate termination and not promise secret auto-resumption.

**S:** OutputPipeline.startEncoder:176–236 configures codec, creates input surface, starts codec/drain worker and returns surface without waiting for SPS/PPS. DualOutputEngine.bringUp:575–614 creates EGL window and calls connect; start ready latch has5s bound. renderLoop:850+ latches actual capture; initial deadline10s. OutputPipeline.drain:551–584 obtains CSD from INFO_OUTPUT_FORMAT_CHANGED; actual video frames pass keyframe/backlog gates. No source-level explicit wait cycle “CSD required to render first frame; render required to generate CSD” found. **Not proof deadlock impossible:** RTMP connect/send internals, driver calls, main-thread setup stall and endpoint gating require exact dependency trace and instrumentation.

Current first-frame gate applies again after resize invalidation, now distinct CAPTURE_RESIZE_NO_FRAMES. This predates the reported scene-default changes; current source attribution does not repair buffer loss. Prior baseline engine byte equality was documented for earlier commit pair, but those objects/artifacts are not current-tree proof.

Incident startup+10s: first-frame gate is a compatible symptom, root cause **UNKNOWN**. Post-LIVE+75s after minimize: resize invalidation could explain error wording, but no supplied resize trace proves that path occurred. Shared source is a hypothesis supported by joint failure, not proof against shared-audio/main-thread or other shared component failures. YouTube missing confirmation may follow capture failure; independent API failure cannot be assigned without logs.

Required evidence: source epoch, consent/FGS times, projection callback/visible/resize, VD attach/surface validity, capture arrivals/latches/PTS, EGL failures, per-output first submit/codec-format/CSD/encoded keyframe/enqueue/socket/receiver, teardown owner. Never include credentials or screen pixels.

## 6. Audio architecture / supported limitations

```mermaid
flowchart LR
 Explicit[Selected audio mode + disclosure + RECORD_AUDIO] --> Mic[Physical AudioRecord / device routing]
 Explicit --> Playback[AudioPlaybackCapture: MEDIA GAME UNKNOWN / source allows]
 Mic --> Voice[Voice DSP + optional AEC/NS]
 Playback --> GameDSP[Game DSP]
 Voice --> PCM[Bounded PCM queues + sample reservoirs]
 GameDSP --> PCM
 PCM --> Mix[10ms PCM mixer / sample clock / master DSP]
 Mix --> AAC[AAC encode once in independent engine]
 AAC --> OutA[Destination A transport]
 AAC --> OutB[Destination B transport]
 Accessibility[Optional AccessibilityService manager creation] -. benefit/concurrency unproved .-> Mic
```

ProcessedMixAudioSource.create:79–125 configures matching sample rate/channels and source-specific AudioRecord. mixLoop:162–200 uses10ms sample cadence, bounded reservoirs/timeline skips rather than stale burst accumulation. Voice/game/master DSP allocations and CPU costs need profiling. Audio is not guaranteed drift-free merely because common clock code exists. Speaker acoustic pickup is physically different from digital playback, may duplicate game audio/nearby speech and conflict with AEC choices. Bluetooth SCO/routing/focus, resampling/dependency behavior and revocation need physical validation.

Playback prerequisites: RECORD_AUDIO + OS projection consent, eligible usages and source capture policy. USAGE_VOICE_COMMUNICATION not an eligible general-purpose playback-capture source. Preserve mic where possible but do not promise concurrent access while another game owns recording. Audio-only/game-only/mixed permission explanations must match actual recording, including game-only RECORD_AUDIO prerequisite without activating physical mic.

Accessibility: MgsMicAccessibilityService.onServiceConnected:19 subscribes typeWindowStateChanged, retrieves no window content, ignores events; createMicrophoneManager:32 returns SafeMicrophoneManager. ProcessedMixAudioSource.create:86 selects it if service instance exists. No demonstrated grant/bypass is implemented in that method; runtime permission still needed. Non-tool declaration and separate in-app opt-in exist. Technical concurrency benefit, user necessity and Play defensibility **?**; no deletion authorized.

## 7. THERMAL, PERFORMANCE & DEVICE-SAFETY CRITICAL FINDINGS

The prior [thermal report](../play-readiness-2026-11-25/THERMAL-AUDIT.md) supplies detailed stage costs, methods, state proposal, device tiers,30/60min checkpoint design and per-sensor units. Revalidated against unchanged source fingerprints:

| Prior claim | Current evidence / production reachability |
|---|---|
| Shared capture | DualOutputEngine.createVirtualDisplay + renderLoop: one surface/VD/native source for native independent route; S |
| Identical outputs share encoder | DualOutputPlan.decide:143–157 allIdentical branch; differing output route has per-output codecs; S |
| Hardware AVC independent | OutputPipeline.startEncoder:198–203 named hardware probe; S. Shared route forceCodecType HARDWARE at RtmpBroadcastService:2136; actual resolved encoder proof missing |
| <=8ms waits | DualOutputEngine.renderLoop:870–874 whenever referenceContext != null or active video; S, while running, not unbounded busy-spin |
| Image/timer/chat/alert continuous | sceneNeedsContinuousFrames:996+ visible kinds; S, reachable in reference-scene independent path |
| Blur two full-sized passes | DirectSceneGlRenderer.render:103–115; S conditional on BLUR |
| Transition additional targets | DirectSceneGlRenderer.draw:63–76; S while transition active |
| Preview extra composition | NativeScenePreview.draw:58–96; S only attached consumer; caller runs after due outputs on shared GL owner |
| Thermal observation no controller/headroom | DeviceVitals.readThermal/PipelineRecording.sampleNow; source search no workload policy listener/headroom use; S |
| Per-frame scene/audio allocation | DirectSceneGlRenderer.draw finally:83–90 + nativeScenePlan; ProcessedMixAudioSource callbacks/mixLoop; S, GC impact H |

No S25 readings, Android/OneUI version, ambient conditions, configured streams or charging trace available. **Why incident heats / dominant component: NOT MEASURED.** Gaming+encoding+GPU+network are real cost sources; relative ranking is a profiling hypothesis. Battery broadcast tenths°C converted to battery°C, not CPU/GPU/SoC temperature. OS thermal status not CPU utilization or exact throttle frequency. No public universal GPU/encoder-utilization sensor exists; permitted OEM/Perfetto counters only if available, otherwise missing.

Static reuse can be quality-preserving when source/scene/time/revision/transform are unchanged. Not every identical size means identical scene; cache invalidation includes animations, timer granularity, producer matrix and source PTS. Preview result reuse requires matching selected draft/programme/crop/time and safe GL ownership. Never substitute stale frames, hide provider freshness or lower blur fidelity while calling it identical output.

Thermal proposal: one session-scoped observer/controller, NORMAL/ELEVATED/SERIOUS/CRITICAL/RECOVERING plus UNKNOWN, supported OS status and conservative headroom cadence, explicit hysteresis/dwell calibrated from physical baseline; remove redundant work before visible pre-authorized per-output adaptation. Emergency respects OS action, no silent restarts. No actual controller implemented. Network ABR is not thermal control.

## 8. Multi-stream / queues / cleanup

DualOutputPlan.MAX_INDEPENDENT_PIPELINES=2; all-identical fanout and different-output capacity are distinct. Do not claim maximum destinations numerically from this constant alone; total configured fanout/YouTube feeds and admission rules need end-to-end test. Identical fanout saves encode, not separate upload costs.

OutputPipeline.connect/supersedeTransport/closeTransport uses per-output generations; engine stateLock/scheduler isolates transport lifecycle decisions. VideoBacklogPolicy per-output highWaterFor=fps+47, low-water quarter and queueCapacityFor=2×highWaterFor; packet-count bounds are not byte/age guarantees. Explicit drop/request-keyframe counters exist, not a no-drop guarantee.

New upstream evidence: RootEncoder tag2.8.1 resolves to commit `cca548ab7942ab50d34dede272d5da90d46c6b67`. Inspected BaseSender.sendMediaFrame:57–58 clones into pooled storage and trySends; consumeFrame:78 suspends/returns buffers after consumer. This supports enqueue/lease isolation at that upstream commit. **Not evidence exact JitPack resolved artifact matches**; no Gradle resolution/verification metadata/JAR hash or dependency closure available. Supply-chain boundary remains open.

Shared GL owner can still stall on codec/preview swap, shared AAC and producer can fail both; healthy-sibling delivery under injected failure must be receiver-verified. Per-output retirement releases renderer targets/codec/EGL surfaces on owner; release joins workers before context destruction. Resource source safeguards ≠ measured absence of leaks. Reconnect budget5/outage with backoff2/4/8/16/30sec; resets after real recovery. No unbounded tight retry identified; repeated partial success can legitimately create repeated episodes requiring long-soak accounting.

## 9. Dashboard and authoritative metrics

FloatingControlService.currentMessageCount:1317–1323 uses ChatBus.receivedCounts/totalReceived, not capped message list. ChatBus.ingest counts received distinct messages subject to implementation dedup/reset. This is a local session observation; it is **not provider-wide totalChatCount**, can omit disconnected history and cannot assert all-stream totals. Owner requirement not satisfied by relabeling it provider-authoritative. Documented YouTube broadcast statistics.totalChatCount can be absent, is live-only and requires applicable visibility/chat conditions. Provider total vs locally received count must be separate, with missing not0.

FloatingMetrics.duration accepts nullable live start. LiveDashboardModel.liveSinceMs:51 comments distinguish YouTube actualStartTime from custom destination local confirmation. Custom RTMP cannot provide YouTube-style authoritative publication timestamp; show transport/media uptime explicitly, not platform confirmation. Aggregate LIVE must distinguish feed media delivery vs YouTube publication. Sources contain gating, but all providers/state-restore paths need tests.

FPS fed as lastFps in overlay:1260; meaning must be traced per active route, not inferred as encoded/delivered. Dual render FPS callback is per loop with any output presented, not per-output receiver FPS. UI game/title/resolution strings can be selected/configured values; expose measured vs requested labels and provenance. API values require source timestamp (if provider gives one), request/receipt/validation times, last-known/stale/unavailable; complete end-to-end timestamp coverage not verified.

HUD tickers1s/visibility guards and system notifications exist. No finding proves UI is the dominant heat source. Profile rebuilds/formatting/main-thread latency with preview on/off; cap truly nonessential invisible work without removing on-air animation.

## 10. YouTube/API/quotas and explicit activation

YouTubeDirectApi/YouTubeLiveStartup: exact bound stream status and legal transitions, only authoritative broadcast lifecycle live confirms publication; in-progress poll7.5s, ready/testing15s, transition write30s bounded. This is protocol source, not measured API latency or guaranteed time-to-LIVE.

YouTubeSessionTelemetry:32–80 defaults NORMAL5min; saver10min; manual normally null interval **but quotaExhausted returns retry5min even MANUAL**. FIRST_POLL_DELAY_MS=0. Default/API behavior does not meet the owner's new desired explicit opt-in/no automatic unwanted calls. Separate control-plane actions explicitly required by user-managed YouTube GO LIVE from optional statistics/chat polling; manual RTMP should not silently activate metadata or API fallback. Code preserved pending approved policy. Quota ledgers are device estimates, not Cloud project-wide enforcement or billing totals; do not equate quota units to currency. Need owner project quotas/monetization clarification, not arbitrary “paid fallback” claim.

Official documented chat streamList exists; gRPC implementation files exist. Correctness of endpoints/proto/API compatibility/authorized failure transitions and exact dependency gRPC binary are unverified here. No WebView DOM/OCR/accessibility scraping found; future unofficial extraction excluded. OAuth scopes include youtube.readonly/youtube, owner Cloud verification/cert/client configuration pending. Verify API data refresh/deletion, attribution, revocation and account linking across final Play signing identity. No API implementation deletion or live user API requests performed.

## 11. Transport security / privacy

**New HIGH security finding S/U:** local RtmpClient.kt:110–111 selects SocketType.JAVA and `tlsHostVerification=false`; :361 passes this to TcpSocket. TcpSocket:37 delegates to common StreamSocket factory. Pinned upstream TcpStreamSocketJava.kt:34–38 configures HTTPS endpoint identification only when flag true. No local production assignment to true found. This can undermine endpoint authentication even if certificate-chain validation is performed. No attacker interception test executed; exact resolved artifact remains unverified. Fix plan: explicit verified hostname, correct chain/SNI and negative certificate tests across RTMPs transports including tunneled variant, fail closed; no trust-all workaround.

Plain RTMP intentionally remains available with warning: audiovisual data/stream keys can be exposed in transit. RTMPS compatibility depends provider support; warning is not encryption and no invisible RTMPS upgrade guaranteed. Twitch socket source explicitly sets endpointIdentificationAlgorithm HTTPS and handshake; that's one source safeguard, not all TLS verified.

StreamKeyVault uses AES-GCM/AndroidKeyStore, allowBackup=false, signature/NOT_EXPORTED receivers and narrow cache FileProvider are positive source safeguards. No credential contents included in this report. Redaction regexes and exception paths need canary tests for URLs/tokens/provider messages, including underlying RtmpSender error logs; app-local redaction does not automatically sanitize all library logcat.

Existing in-app privacy text and pre-broadcast consent identify content/destinations/audio. Policy hosting/legal/private contact/retention/SDK attestations still missing. Public GitHub issue link is not a good channel for sensitive privacy requests. Data Safety cannot truthfully declare no transmissions merely because user selects endpoint; apply exact form exemptions and final SDK practices.

No developer account creation found; OAuth/provider linking is not automatically app account creation, but external directed signup must be reviewed before account-deletion applicability decision. No ads/billing direct SDK observed; transitive closure and business model O/?. Permission/accessibility/FGS matrix in prior AUDIT.md is retained by reference with same unchanged source evidence.

## 12. Dependencies / native / dynamic code / resolved-artifact limits

Full direct dependency declarations and test inventory: TESTS-AND-DEPENDENCIES.md. Modules app/scene-engine/rtmp-transport are locally packaged, not downloadable plugins. App target36/min29, AGP8.13.2/Kotlin2.2.20/JDK17; CI Gradle8.13, no wrapper. Version declarations do not prove compatibility or reproducibility.

Upstream-evidence/*.kt files were retrieved read-only from GitHub official RootEncoder repo at fixed commit above. They retain upstream licenses and are **audit evidence**, not replacements/dependencies added to application. URLs: `https://github.com/pedroSG94/RootEncoder/blob/cca548ab7942ab50d34dede272d5da90d46c6b67/` + original path (mapping in UPSTREAM-PROVENANCE.md).

**Unavailable:** resolved release dependency tree, downloaded AAR/JAR/SO inventory/hashes, merged manifest, exact SDK telemetry, vulnerability database correlation, license closure, actual FFmpeg/software codec absence, native ABI/ELF/ZIP16KB validation and release secret scan. No Gradle/Android SDK/cache in inspected environment; running Gradle/CI would also violate this read-only/no-upload instruction. Do not substitute declared versions or upstream source for resolved graph. No known vulnerability can responsibly be assigned or cleared from version list alone.

No direct production DexClassLoader/InMemoryDexClassLoader/downloaded-library loader/self-updater/installer/WebView constructor/JS bridge found in reviewed textual sources. Search absence does not clear transitive binaries. Native-library search found no checked-in .so/.aar/.jar; bundled dependencies unknown. Internal downloaded media/images/configuration are not executable plugins. No removal recommended solely for modularity.

## 13. Google Play / Android policy matrix

Official references and access date2026-11-25; prior audit retrieved primary pages. This extension reuses those findings and newly checks official YouTube counters. Mutable pages with future update dates do not establish a new effective deadline. Only Play can approve.

| Requirement | Classification | Evidence / reference |
|---|---|---|
| Target36 current source | Appears compliant, artifact evidence required | app/build.gradle.kts; https://developer.android.com/google/play/requirements/target-sdk |
| Permissions/FGS types | Appears justified; runtime/merged proof missing | manifest and startForeground; https://developer.android.com/develop/background-work/services/fgs/service-types |
| Projection consent/stop | Appears implemented; reliability unverified | MainActivity picker + callbacks; https://developer.android.com/media/grow/media-projection |
| Playback/mic eligibility | Appears limited correctly; device evidence needed | eligible usages; https://developer.android.com/media/platform/av-capture |
| Non-tool Accessibility | Requires justification + Console review | https://support.google.com/googleplay/android-developer/answer/10964491?hl=en |
| Sensitive data transmission | Security remediation/evidence required | RTMP and TLS findings; https://support.google.com/googleplay/android-developer/answer/10144311?hl=en |
| Hosted privacy/contact | Missing evidence / owner action | in-app draft not hosted policy; User Data above |
| Data Safety | Requires owner/Console verification | final SDK+transmission data map incomplete; https://support.google.com/googleplay/android-developer/answer/10787469?hl=en (reference for final form review, not fully re-read) |
| Account deletion | Applicability unverified | no app-owned signup found; https://support.google.com/googleplay/android-developer/answer/13327111?hl=en |
| YouTube API/OAuth | Appears documented integration; verification/data retention review open | https://developers.google.com/youtube/terms/developer-policies ; https://developers.google.com/youtube/data/live/reference/rest/v3/liveBroadcasts |
| Dynamic external code | No direct source mechanism found; SDK scan required | User Data/device network abuse policies need dedicated full closure; FGS policy is NOT a dynamic-code policy reference |
| WebView | Not applicable in direct implementation scan; dependency evidence needed | no instance/JS bridge found |
| Ads/monetization | Owner confirmation + dependency closure | no direct billing/ads declaration found |
| Production signing/AAB | Not ready | https://developer.android.com/studio/publish/app-signing |
|64bit/16KB/native | Unverified | https://developer.android.com/guide/practices/page-sizes |
| Android15/16 behavior | Required device/emulator review, not source-certified | https://developer.android.com/about/versions/16/summary |
| FGS declaration/demo | Owner/Console pending | https://support.google.com/googleplay/android-developer/answer/16559646?hl=en |
| Rating/target audience/app access/assets/regional | Owner/Console pending | reviewer plan in prior audit; exact Console requirements not all independently retrieved |
| Stability/thermal/performance claims | Not verified; public-release blockers | reported capture failures + no sustained tier tests |

No category is marked “compliant and verified” at whole-app level from compilation or text searches. Exact endpoint counts/quotas and OAuth review need owner project context without exposing secrets.

## 14. Build/signing/release

app/build.gradle.kts:21–43 debug key and release signingConfig debug, no production upload identity. Release minify false, placeholder ProGuard, no resource shrink; obfuscation not itself mandatory policy. ApplicationId base vs .debug suffix distinguish installed/test package. No generated/changed keys. No key passwords reproduced.

CI workflow modifies evidence on branch in normal operation, uses repository-pinned development signing and assembles APK, not a validated Play AAB pipeline. Do NOT trigger during read-only stage. Existing support bundle ZIP is not AAB. Exact-source APK/AAB/merged manifest/native/dependency/secret checks required before release. Future owner-controlled upload credential injection through secure environment/CI secrets, fail-closed release signing (not debug fallback), Play App Signing plan and update lineage/certificate OAuth registration must be explicitly approved. Preserve old known-good artifact/hash for rollback; no production lineage change inferred from debug candidate installs.

## 15. Tests / physical compatibility

TESTS-AND-DEPENDENCIES.md lists test files and parsed test method names;336 `*Test.kt` paths found across inspected app/scene/transport test roots. File counts ≠ tests executed. Named available suites include IndependentProjectionStartupTest, ProjectionCapturePixelTest, DirectSceneGpuTest/DestinationSceneGpuTest, SceneCompositorPixelTest, CaptureFrameGateTest, YouTubeLiveStartupTest and pure audio/reservoir/lifecycle/backlog/reconnect tests. No claim each assertion covers complete behavior.

Current-source execution in THIS master audit: none, to avoid writes/CI uploads. Prior initial audit recorded117 source Python passes and669-file import check on unchanged application files; raw output not regenerated as exact master execution, no Android result adopted. No physical devices available to tools. All30 mandatory end-to-end scenarios listed in TEST-MATRIX.csv are NOT VERIFIED for current exact release source, with relevant source tests and evidence type indicated. No APK/AAB generated or uploaded.

Device tiers: minSdk29 is OS compatibility floor, **not validated minimum hardware**. Entry single720p30 is only proposed first experiment; lower/upper mid and flagship capability profiles need actual encoder/session/game/thermal/receiver tests. No tested model/RAM/chipset/Android/game/etc row can be populated except owner model report S25 Ultra (other fields UNKNOWN). Do not advertise all-tier support from emulator or codec capability.

30min and60min matched controlled sessions mandatory; charging vs battery separately, three initial repeated matched trials/configuration suggested, not executed. Required data fields and observer limitations in prior thermal report. Game FPS cannot be inferred from app presentation counters; receiver audio markers/frame timestamps required for real delivered FPS and A/V drift. No arbitrary temperature/battery/frame-time PASS threshold adopted before baseline and user UX criteria.

## 16. Consolidated findings register

[CRITICAL-FINDINGS.csv](CRITICAL-FINDINGS.csv) contains19 required fields per finding, including root cause/evidence, version/tier, user/stream/thermal/policy impact, reproducer, tests and approval. IDs mapping:

- R01 BLOCKER current release source/artifact/merged-manifest identity unverified.
- R02 BLOCKER production signing plan missing / debug release signer.
- R03 BLOCKER reported capture startup/first-frame failure unresolved.
- R04 BLOCKER reported minimize/restore shared failure unresolved.
- R05 BLOCKER sustained thermal/gameplay/60FPS envelope absent.
- R06 BLOCKER hosted privacy/owner identity and Console declarations incomplete.
- R07 BLOCKER resolved supply-chain/native/secret/TLS binary verification incomplete.
- R08 HIGH disabled RTMPS hostname verification default S/U.
- R09 HIGH cleartext sensitive audiovisual RTMP option S.
- R10 HIGH shared render owner/preview swap deadline coupling S/H.
- R11 HIGH broad continuous composition / <=8ms wakeups S/H.
- R12 HIGH missing thermal workload policy S.
- R13 HIGH accessibility mic compatibility/justification unproved S/?.
- R14 HIGH message metric not authoritative provider total S.
- R15 MEDIUM default API polling/manual retry contrary explicit activation objective S.
- R16 MEDIUM PCM/scene allocations and GC cost not profiled S/H.
- R17 MEDIUM sustained codec admission/grouping/tiers unknown S/?.
- R18 MEDIUM A/V sync, audio loss/concurrent capture/route reliability unproved ?.
- R19 MEDIUM long-run leak/reconnect/backpressure isolation unproved ?, not a proven runaway.
- R20 MEDIUM metric provenance/time/FPS semantics incomplete ?.
- R21 LOW wrapper/reproducibility/R8 evidence gaps S/?.

No source evidence proves software-video fallback, memory leak or unbounded reconnect. These are explicitly tracked under R07/R17/R19 for verification rather than invented confirmed defects. Encoder stalls, gameplay stutter and battery impact unmeasured, under R03/R05/R10/R17. Full-register absence of a specific numerical sensor value means NOT MEASURED, never0.

## 17. Remediation architecture and roadmap — approval REQUIRED

| Phase | Dependencies / root causes | Likely files / architectural changes | Risks / regression / tests | Acceptance / rollback |
|---|---|---|---|---|
| A Release blockers/security | preserve reconciled baseline; owner signing/privacy/API/security choices | RtmpClient TLS config, transport tests, StreamKeyVault/log redaction if needed, consent/privacy pages, manifest only for approved scope | TLS provider incompatibility, account/OAuth lineage, mic function; negative cert/hostname tests, privacy/UI/permission denial tests + physical stream | Strict host/chain verification, no credential leaks; owner-approved policy/signing. Separate scoped commits later; preserve old development builds, never silently revert to insecure transport |
| B Capture/reliability | actual failing source APK/trace + exact dependency evidence | DualOutputEngine.start/renderLoop/resize, OutputPipeline codec/CSD/transport, CaptureOwnership/RtmpBroadcastService/scene capture callbacks | first-frame ordering, EGL affinity, source/sibling lifetime, ANR; unit race/fake-clock + real projection, codec CSD and deliberate invalidation tests; physical minimize/restore/lock/network/sibling stop | Explain reproduced root cause, fix without timeout suppression; real both-output receiver proof. Feature-scoped revert only after approval, no wholesale reset |
| C Thermal/performance | B stable telemetry + S25 matched game baseline | OutputFrameClock/scene invalidation, DirectSceneGlRenderer caches, NativeScenePreview, PCM pooling; session resource/thermal coordinator | stale cache, broken animation/blur/matrix, buffer ownership, codec renegotiation; pixel parity/scheduler/resource tests +30/60min game/receiver/charging A/B | Remove redundant work first; gradual visible approved adaptation, measured sustained envelopes and no runaway resources. Rollback by scoped opt-in/feature control, never OS-thermal bypass |
| D Audio | A consent + B shared clock/capture stable | ProcessedMixAudioSource/SafeMicrophoneManager/PCM/DSP/audio routing; supported non-accessibility path or justified bridge per evidence | tails/silence/echo/concurrent mic/BT, unauthorized restart; sample-clock/reservoir tests + speaker/wired/BT/game mic contention/AAC receiver drift | Supported sources honest, mic/game controls independent, no false teammate guarantee; preserve known-good mix and timestamps via narrow changes |
| E Capability/tier | C/D sustained resource data, actual codec sessions | EncoderEvidenceReader/CapabilityGate/DualOutputPlan/DestinationRouting/profile admission | reject valid device or over-admit; UNKNOWN semantics, strict scene/render/audio-compatible grouping, prepare rollback; real devices per tier | Only supported sustained presets advertised; requested/active/measured visible, no global downgrade. Profile migration reversible/owner-approved |
| F Build/release | all blockers resolved + owner keys/Console | wrapper pinned/verified, app build signing, CI AAB artifact checks, SBOM/licenses/native/secret/manifest gates | signing/update loss, R8 reflection/media behavior; exact-source full suite/lint/instrumentation, bundletool validation/split install/upgrade | Signed production APK+AAB/hash/package/cert/commit, all physical claims evidenced; retained rollback-compatible release, controlled staged rollout with owner approval |

Numerical quality/thermal limits and adaptation dwell require baselines. No blanket global reduction, no feature deletion or architecture rewrite justified from class size. Reconnect policies remain per output; shared producer stop correctly affects all. API code stays present; later activation policy must be explicit and quota-aware.

## 18. Owner decisions / unavailable inputs

- Authorize later implementation scope only after reviewing audit; current instruction authorizes none.
- Supply private/redacted failing-session reports, exact installed APK identity and real S25 configuration/environment/charging conditions; no tokens/stream keys or credentials in chat.
- Decide public Play transport/security scope and optional Accessibility bridge justification after technical validation; core standard mic/game/mix retained.
- Decide explicit API activation behavior and what provider-authoritative metrics to fetch, with honest unavailable state when off; no zero placeholders or secret paid fallback.
- Choose fixed requested quality vs explicit adaptive mode/priority rules and agree UX budgets based on sustained measurements.
- Provide owner identity, private support/privacy channel, policy hosting, distribution/age/monetization and content/brand rights; finish Console declarations/required reviewer access and OAuth verification privately.
- Choose owner-controlled signing/upload/Play App Signing plan without sending keys/passwords here. Confirm existing Play package/lineage before any change.
- Exact resolved artifacts/dependency graph, merged release manifest and actual physical-device test evidence remain prerequisites; this environment cannot invent them.

## 19. Final separate verdicts / stop

- Code/build ready: **NOT VERIFIED for current worktree**.
- Capture/minimize reliability: **UNRESOLVED**.
- Thermal efficiency/sustained gameplay: **NOT VERIFIED**.
- Android technical compliance: **PARTIAL SOURCE EVIDENCE, NOT VERIFIED**.
- Policy review prepared: **INITIAL+CONSOLIDATED SOURCE FINDINGS; remaining external evidence OPEN**.
- Physical compatibility tests complete: **NO**.
- Console declarations complete: **NOT VERIFIED / OWNER ACTION**.
- Production APK/AAB verified: **NO**.
- Submitted/approved: **NO action performed / NO approval claimed**.

**STOP: no implementation, commit, push, merge, publication or signing action is authorized or performed.** Final preservation results are recorded separately after audit-document generation. All uncertainty remains visible; source findings are not physical proof, and this report does not falsely close inaccessible audit gates.


---

## Read-only continuation — OPEN checkpoint (2026-11-25)

Original report above preserved verbatim. The audit is **not complete**:29 source full-content reviews,21 partial,718 not reviewed from768 paths;20 subsystem drafts do not certify coverage.

[Continuation checkpoint and20 report links](../master-readonly-audit-continuation/CHECKPOINT.md) · [768-path semantic ledger](../master-readonly-audit-continuation/PATH-COVERAGE.csv) · [Explicit incomplete paths](../master-readonly-audit-continuation/UNREVIEWED-PATHS.md) · [Requirement gates](../master-readonly-audit-continuation/COVERAGE-MATRIX.csv) · [Supplemental findings](../master-readonly-audit-continuation/CONTINUATION-FINDINGS.csv).

### Controlled source continuation through B06 (2026-11-25)

Current exact-path coverage and next unread work: [live continuation index](../master-readonly-audit-continuation/LIVE-CONTINUATION-STATUS.md). Original768: **102 FULL REVIEW / 16 PARTIAL REVIEW / 650 NOT REVIEWED**, **666 not fully reviewed**. Latest source bodies reviewed: [destination persistence/wire plan](../master-readonly-audit-continuation/batches/B05-DESTINATION-PERSISTENCE-AND-WIRE-PLAN.md) and [audio DSP/OS-observability boundary](../master-readonly-audit-continuation/batches/B06-AUDIO-DSP-AND-OBSERVABILITY.md). Audit OPEN, remediation unauthorized. Preservation verified1095entries with original masterprefix preserved; zero mismatches. No runtime, artifact, thermal or Play completion inferred.
