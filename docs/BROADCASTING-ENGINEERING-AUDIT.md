# Broadcasting engineering audit / implementation ledger

## Identity and scope

Branch `arena/335c0c6e-mobilegamingstreamer`; original HEAD `a051ead604224dd9ab011d28a726c04d57753033`. Final delivery uses source 4d557b7f13beb917efbd1ee0f641d9e121c52aff; later commits contain CI artwork/publisher/report updates only. Original identity below is preserved for chronology. Inherited dirty work (renderer revision cache, transition/scheduling/status corrections, phone diagnostics and tests) is preserved. No installed APK identity is available. Known-good source: `c89d978374b6d5eb01a917b72a05fe5fa557a606`; Scene comparison: `68ae50e6798ef81dcd89532b50689a0b7ad96749`.

Comparison run 46821152616 artifacts remain unchanged: A APK SHA256 `7d761e02ce096c6b97847eae45431101d6c6ab41c4849524a261a24f61773edb`; B/C same APK SHA256 `b411073967e84b06ca1f5f43ee754e273d40e71902aed3d730640b6eec0054e5`. Neither contains these working-tree edits. They are not candidate delivery artifacts.

This ledger was created before further mission changes. It is updated with implementation/test outcomes, not just recommendations. Classification describes source evidence; status does not imply physical performance acceptance.

## Runtime trace and boundaries

MainActivity startup review/consent -> service start intent -> `RtmpBroadcastService` profile/scene freeze, capture-owner ticket, foreground projection/audio attach -> shared `MultiRtmpStream` or independent `DualOutputEngine` -> codec -> RootEncoder RTMP client enqueue -> library sender/socket -> remote ingest/player. Only remote evidence can establish receiver-rendered FPS.

The requested `MultistreamController` and `PipelineOutputRunner` symbols do **not** exist in this checkout (whole app/scene-engine source searched). `OutputSessionManager` DOES exist in `scene-engine/.../engine/OutputSessions.kt`; its runner factory is an abstract control-plane contract. No concrete PipelineOutputRunner wires it to this service. Actual Android broadcast control is RtmpBroadcastService/DualOutputEngine/OutputPipeline. Do not treat reference manager tests as tests of the active transport/EGL route.

Baseline custom ScreenSource delegates to resize-aware SceneSource -> SceneCompositorGL OES capture. 82a73af replaces selection with ReferenceSceneSource. 411381d is a sibling of 82a73af (same parent e1dc6cb), reconciled through later merges; not a second sequential capture replacement. b06d0c3 adds per-platform reference programmes/independent rendering; 413ef84 adds cadence/exact-setting/keyframe corrections; add02ba/5eeddd0 reduce CPU packing/caching work and preserve channel layout, but do not restore GPU capture. See also BROADCAST-RESTORATION-WORKING-REPORT.md for detailed comparisons.

## Findings (each ID is linked to implementation report)

### B01 — Whole-screen CPU materialization
- Classification: **CONFIRMED ARCHITECTURAL BOTTLENECK** (extra work/data dependency, not measured device saturation).
- Component/evidence: `scene-engine/.../capture/ScreenCaptureService.kt`, `ScreenFrameProducer.drain/copy`; `ProgrammeRenderer.kt`, `ProgrammeCapture.start`; `ReferenceSceneSource.start`.
- Behaviour/why: one VirtualDisplay outputs RGBA ImageReader; admitted frames allocate Bitmap and pack/copy pixels before any output. Moving screen frames are not OES texture leases.
- Consequence/confidence: CPU/memory/GC pressure risk; source work certain, cause of observed stutter unconfirmed.
- Recommendation: one resize-aware OES capture owner shared by ordinary/Scene composition; source texture leases/context lifecycle, not an extra capture or silent raw-screen bypass.
- Safe now?: Not as a drop-in. Current camera/video/screen provider contract returns Bitmap; old GL renderer consumes legacy overlay model, not full SceneRenderPlan. Native parity/resource tests required.
- Proof: crop/rotation/background/transitions/camera/source removal pixel tests and physical cadence/thermal comparisons.
- Status: **NOT FIXED**. No false zero-copy claim.

### B02 — Full-size CPU output composition and upload
- Classification: **CONFIRMED ARCHITECTURAL BOTTLENECK**.
- Evidence: `DestinationSceneGlRenderer.Target` creates Canvas(Bitmap); drawPrepared -> GLUtils.tex(Sub)Image2D. Shared path prefers hardware Canvas, with software fallback, and is not the same CPU composition path.
- Behaviour/why: output-sized rasterization and upload repeat for changing content per independent output.
- Consequence: resolution/output-count dependent CPU/upload demand; no measured throughput claim.
- Recommendation: SceneRenderPlan-compatible GPU nodes; cache source textures, final per-profile passes; fallbacks explicitly scoped to unsupported effects/sources.
- Safe now?: Full replacement requires native pixel/context/lifetime parity; no available Android runtime/dependency set for that gate.
- Proof: source/target GPU work counters, native GL pixels, context-loss/teardown and multi-profile physical tests.
- Status: **PARTIALLY FIXED** by inherited revision caching for unchanged pictures; moving full-screen CPU path remains.

### B03 — Static asset cache and immutable frame snapshot
- Classification: **CONFIRMED DEFECT** (unnecessary redraw/upload for unchanged IMAGE/etc.) / mutable picture ownership is **PERFORMANCE RISK**.
- Evidence: earlier DestinationSceneGlRenderer cache allowed only SCREEN/TEXT. BroadcastSceneHolder async media decode, timer card mutation; ProgrammeRenderer fetched images during draw.
- Why/consequence: unchanged photo forced full-output draw/upload; naive identity-only cache freezes in-place updates or async decode/removal.
- Recommendation/applied inherited change: prepare plans/pictures once; key identity+generation/geometry/transition; draw that snapshot; preserve time-budgeted blur refresh.
- Safe now?: Source change made, native tests still required. No provider bitmaps recycled by renderer.
- Proof: ProgrammePreparedFrameTest native key/pixels/source edits; source guards alone insufficient.
- Status: **NOT VERIFIED** on Android; pure/source checks available.

### B04 — Fade-through-black outgoing drawn twice
- Classification: **CONFIRMED DEFECT**.
- Evidence: old ProgrammeRenderer drew outgoing at 1 then again outgoingAlpha; midpoint could not be black.
- Why/consequence: ignored alpha semantics, extra full-frame pass during transition.
- Recommendation/applied inherited change: outgoing exactly once at specified alpha, incoming once.
- Safe now?: Yes, pending native pixel execution.
- Proof: native through-black midpoint pixel test, ordinary dissolve endpoints.
- Status: **NOT VERIFIED** on Android; implementation retained.

### B05 — Animated/widget scheduling omissions
- Classification: **CONFIRMED DEFECT**.
- Evidence: DualOutputEngine.sceneNeedsContinuousFrames omitted TIMER/CHAT/ALERT; OutputFrameClock repeat-floor gate.
- Why/consequence: static screen activity throttled non-screen content updates.
- Recommendation/applied inherited change: include visible dynamic widget kinds without changing target FPS.
- Safe now?: Yes; do not pretend CHAT/ALERT currently provide remote live content beyond their existing card implementation.
- Proof: scheduling/model tests; native/source-update tests.
- Status: **PARTIALLY FIXED**; source guards pass, physical cadence untested.

### B06 — Shared EGL swap blocking
- Classification: **CONFIRMED ARCHITECTURAL BOTTLENECK**; actual severity **EXTERNAL VALIDATION REQUIRED**.
- Evidence: DualOutputEngine renderLoop iterates due outputs, draws/makes encoder surface current/eglSwapBuffers on one thread. Per-output codec drains do not isolate this wait.
- Why/consequence: slow encoder surface may delay healthy siblings, even with separate RTMP queues.
- Recommendation: bounded per-output latest-frame mailboxes, output-owned EGL contexts/surfaces and explicit texture-lease fences. Never release/reuse shared textures before GPU completion; preserve timestamp semantics.
- Safe now?: Not by moving existing draw calls to executors; current renderer/context/resources are thread-confined. Isolation requires native shared-context/fence/stop tests.
- Proof: blocked-swap injection with real EGL, healthy sibling input FPS, bounded leases, context loss/shutdown.
- Status: **NOT FIXED**. Render wait/swap timing exists; no runtime blocked-swap duration captured.

### B07 — Codec output buffer not returned on consumer exception
- Classification: **CONFIRMED DEFECT**.
- Evidence: OutputPipeline.drain: releaseOutputBuffer follows sendVideo/callback processing without finally. An exception branches to outer catch, skipping codec-buffer return.
- Why/consequence: a dequeued codec lease can be retained after network/callback fault, adding starvation to recovery.
- Recommendation: exact once finally release for every nonnegative index, including null buffer/config/error paths; preserve original failure and do not hide release failures.
- Safe now?: Yes; small scoped ownership correction.
- Proof: executable lease tests inject processing/release exceptions and verify release once; Android drain integration pending.
- Status: **PARTIALLY FIXED**: finally-return lease integrated; executable fault/lease tests pass. Android drain integration not compiled/tested.

### B08 — Pipeline cleanup races a live drain thread
- Classification: **CONFIRMED DEFECT**.
- Evidence: OutputPipeline.release joins drain for 1000ms then nulls thread/stops/releases codec regardless of liveness; concurrent release returns immediately when closed=true.
- Why/consequence: codec operations can race freed resources; returning from a second release does not establish completed cleanup.
- Recommendation: single-flight completion result; stop accepting media synchronously; background owner waits for drain exit before codec/surface destruction; failure/completion explicit. Never block main waiting for a hung driver.
- Safe now?: Ownership helper can be tested; full call-site/thread audit required.
- Proof: concurrent release, interrupted wait, long drain, failure result; platform hang remains risk.
- Status: **PARTIALLY FIXED**: Single-flight release and drain-exit barrier implemented; concurrent callers observe the same completion. Pure helper tests pass; Android driver lifecycle remains unverified.

### B09 — Repeated async release and untracked retired outputs
- Classification: **CONFIRMED DEFECT**.
- Evidence: DualOutputEngine.releaseAsync spawns a new thread on every request before releaseInternal CAS. retireTerminalPipelines spawns codec release thread and removes output from maps; full teardown does not await these retired releases.
- Why/consequence: redundant release workers; engine completion/log may precede retired output resource release.
- Recommendation: single-flight release scheduling plus bounded tracked retirements and explicit shutdown-completion contract. Distinguish requested/finished/failed teardown.
- Safe now?: Single-flight/lease tests safe. Joining all cleanup blindly can deadlock if a driver hangs; do not claim bounded native stop.
- Proof: concurrency/retirement tests and platform repeated-stop/blocked-driver tests.
- Status: **PARTIALLY FIXED**: Single-flight engine release and tracked retired-output completions implemented. Cleanup attempts remaining steps after faults and propagates failure. Native EGL/retirement integration remains unverified.

### B10 — Audio partial preparation ownership
- Classification: **CONFIRMED DEFECT**.
- Evidence: DualOutputEngine.startAudio constructs AudioEncoder, prepares it, then assigns audioEncoder/audioOwned. Failed prepare releases source but not locally constructed encoder; prepare exception occurs before owned cleanup can see it.
- Why/consequence: possible partially acquired codec resources leaked on refused start.
- Recommendation: take encoder/source ownership before preparation; one cleanup path for false/throw/start failure; preserve failed-leg diagnosis. No speculative PCM mixing changes.
- Safe now?: Yes, verify source init-failure ownership separately; do not release resources assigned to a fallback path.
- Proof: partial acquisition matrix/cleanup-once tests; Android prepare failure injection.
- Status: **PARTIALLY FIXED**: Source/encoder ownership moved before initialization/preparation; all-step cleanup added. Pure cleanup helper tests pass, not Android partial-codec injection.

### B11 — Capture stop request versus completion
- Classification: **CONFIRMED DEFECT** (completion semantics) / overlap **PERFORMANCE RISK**.
- Evidence: ScreenFrameProducer.stop posts cleanup and returns; ProgrammeCapture.stop unregisters/publishes ended immediately. Repeated stop removes all handler callbacks and can replace pending cleanup. Service clears engine reference/requested async cleanup, ends programmes and releases capture ticket before an engine completion acknowledgement.
- Why/consequence: STOPPED/control-plane ownership can precede actual native release. An epoch suppresses callbacks but does not stop old producers.
- Recommendation: single-flight producer teardown/completion and service retiring-session barrier. Must not synchronously join producer while holding ProgrammeCapture monitor needed by callback.
- Safe now?: Requires coordinated capture/service lifecycle changes and Android tests, not a timed join masquerading as completion.
- Proof: queued/inflight callback, repeated stop/restart, projection revoke, producer completion and ticket tests.
- Status: **PARTIALLY FIXED**: Producer/ProgrammeCapture acknowledge native cleanup; shared ReferenceSceneSource exposes combined capture/renderer completion; service retains capture ticket until completion. Repeated stop preserves pending completion. Failures retain ownership (process restart may be needed). Android callback/restart/revocation races remain unverified.

### B12 — Audio/frame timing and bounded backlogs
- Classification: **NOT A DEFECT** for sample clock/bounded FIFO design; **EXTERNAL VALIDATION REQUIRED** for lip-sync.
- Evidence: ProcessedMixAudioSource bounded ArrayBlockingQueues + PCM reservoirs, fixed 10ms sample clock, skip-late policy; SessionMediaClock common epoch; OutputPipeline backlog/keyframe gates and sender cache cap.
- Risk: mixer drains poll-until-empty queues and synchronous AAC transport fan-out can be delayed by callbacks; no observed starvation trace. Do not change mixer based only on speculation. Shared MultiRtmpStream fan-out has different guards than independent pipeline.
- Recommendation: maintain clocks/quality; expose discontinuities, timestamps and stage-specific rates; compare receiver A/V markers. Audit library sender queue overflow rather than inventing audio queues.
- Proof: PCM/timing/backlog model tests plus receiver drift/reconnect/rotation runs.
- Status: **NOT VERIFIED** physically; existing pure tests passed previously.

### B13 — Independent destination reporting / capacity
- Classification: **CONFIRMED DEFECT** for default-zero bitrate/reconnect fields; two-pipeline ceiling **NOT A DEFECT** without hardware proof.
- Evidence: dualOutputStatuses originally omitted measured bitrate and reconnect attempts; DualOutputPlan.MAX_INDEPENDENT_PIPELINES=2; shared fan-out supports compatible multiple destinations.
- Recommendation/applied inherited fix: populate actual numeric fields, retain independent identity/profile and explicit refusal. Never change constant alone to claim three independent encoders.
- Proof: status wiring, profile/pacing and per-output reconnect tests; hardware capacity/soak.
- Status: **PARTIALLY FIXED** reporting in source; capacity remains explicit, physical verification absent.

### B14 — Diagnostics gaps/privacy/overhead
- Classification: **CONFIRMED DEFECT** for PC-only collection previously; metrics coverage/perturbation **EXTERNAL VALIDATION REQUIRED**.
- Evidence: inherited PipelineRecording/PipelineDiagnosticsCard extends bounded probe with phone Start/Stop/status/JSON/save/share; missing internal VirtualDisplay/RootEncoder input/wire/receiver measurements.
- Recommendation: fixed-schema numeric/enum exports, installed APK identity, NOT MEASURED labels, explicit recorder ownership/epoch, bounded lifecycle events/structured errors, never infer receiver FPS. Sampling overhead must be physically compared on/off.
- Safe now?: Yes for source/schema tests. No claim recorder overhead immaterial before device measurement.
- Proof: limits/start-stop/privacy/serialization/share UI and overhead comparison.
- Status: **PARTIALLY FIXED** inherited source; Android/runtime verification pending.

### B15 — Thermal, memory and long-duration stability
- Classification: **EXTERNAL VALIDATION REQUIRED**.
- Evidence: no physical sessions, receiver logs or soak dataset in workspace. Cumulative allocation counts and successful old CI do not establish no leaks/throttling.
- Recommendation: phone-only functional/30-minute/longer runs, export bounded segments with matching session identities; compare receiver playback, thermal status, CPU/PSS/GC/resource counts.
- Safe now?: Runbook/report improvements safe; cannot synthesize measurements.
- Proof: actual A–J phone checks, repeated stop/restart and receiver evidence.
- Status: **NOT VERIFIED**.

## Build/verification boundary

At entry: inherited local results 113 Python tests and 158 focused JVM tests. Old Android CI applies only to old committed sources. This workspace has no Gradle executable, ANDROID_HOME/SDK, Android build tools or Google/Maven dependency cache. An API-35 jar/standalone Kotlin compiler can check a subset of APIs, not assemble/sign/validate this application. Outbound networking is restricted to GitHub/npm/PyPI hosts, not Google/Maven distributions. No permission to commit/push means remote workflows cannot consume this candidate. Reusing old APK bytes would violate candidate identity. These constraints block the APK gate, not all source corrections.

## Latest verification update

117 Python checks PASS; 171 focused JVM tests / 18 classes PASS, including nine ownership regressions and four bounded/privacy-safe lifecycle-history tests. Upstream integrity: 60 exact + 5 documented adaptations PASS. Recorder + event history + probe compiled against API 35 using standalone Kotlin compiler; this is a narrow API/type check, NOT application compilation. Capture/service/renderer native integration, full Android build and physical gates remain unverified/blocked. See BROADCASTING-IMPLEMENTATION-REPORT.md for exact scope and phone protocol. No candidate APK exists.

## Critical overlay/capture follow-up (0.5.68 / 79)

Baseline rechecked: original a051ead; preserved changes pushed with authorization as 9fc39eb. User now authorizes prompt commits/pushes on the current branch (AGENTS.md). Pre-change Python 117 PASS; interrupted baseline JVM invocation has no claimed new result. Prior 171-test result remains historical.

### B16 — Uncontained overlay attach after configuration/permission change
- CONFIRMED DEFECT; supplied BadTokenException stack matches actual unguarded `FloatingControlService.createCompact` → WindowManager.addView, called by queued configuration refresh. Only onStartCommand checked permission. References were assigned before attachment; stale queued refresh had no stopping guard.
- Both FloatingControlService and RtmpBroadcastService have no `android:process` override: unhandled main-thread exception terminates their common process and thus capture. This proves a process-fatal mechanism, not temporal attribution of every reported screen stoppage. Permission revocation vs Android authorization race cannot be distinguished from the supplied stack alone.
- FIX IMPLEMENTED: permission-at-use, classified token/security/window exceptions, identity attachment ownership, idempotent detach, coalesced guarded configuration refresh, shutdown invalidation and AppOps revocation callback. UI-only failure removes floating views/stops only overlay service, never issues broadcast STOP. Chat-card attachment also checks permission (already caught attachment failures).
- Tests: eight executable OverlayWindowOwner regressions cover permitted/denied/revoked, token/security race, duplicate/remove, rapid recreation, shutdown, unrelated fault propagation. Main-thread Android adapter/device execution pending.

### B17 — Frame-age heuristic terminates an otherwise authorized Scene broadcast
- CONFIRMED DEFECT in policy: `ReferenceSceneSource` stopped drawing whenever frame age exceeded 1500ms, then invoked onCaptureError once session age exceeded 5000ms. That callback is wired to capture failure/stop, despite no MediaProjection onStop. A static display or temporary acquisition interruption is not proof authorization ended. ProgrammeRenderer also discarded the last valid bitmap solely by age.
- FIX IMPLEMENTED: retain valid latest pixels until registry teardown, continue Scene render clock/animations during frame gaps; actual projection/error callbacks still govern termination. Frame age/rate must be inspected separately; output frames do not imply fresh captured content. No automatic token reuse or duplicate VirtualDisplay is introduced.
- Test added: actual prepared renderer retains a 20-second-old valid frame and removes it after registry ended. Native Robolectric execution pending CI; no claim this was the sole observed device cause.

### B18 — Old callback acts on replacement capture
- CONFIRMED DEFECT: ProgrammeCapture used one callback across starts; a queued old onStop/onCapturedContentResize could act on the current producer. Reader drain also did not verify reader identity after a queued callback from replacement.
- FIX IMPLEMENTED: per-start callback captures generation/epoch and rejects stale callbacks; drain rejects source !== reader; orientation replacement detaches previous listener before releasing its reader (after successful replacement attachment; failed attachment must not orphan the original listener). Stop remains completion-aware. Native orientation/fault testing pending.

Latest local checks: 117 Python PASS, 179 focused JVM /19 classes PASS, duplicate imports 638 files/0, upstream 60 exact+5 adaptations PASS, diff check PASS. Native, APK and physical statuses remain separate until CI/device evidence exists.

## Final verification and delivery update (supersedes pending/blocker statements above)

- Source4d557b7f13beb917efbd1ee0f641d9e121c52aff; CI46833456144 SUCCESS, publisher46835105805 SUCCESS. Full app2674 + scene219 JVM/Robolectric cases PASS with zero failures/errors/skips; Android production/unit/instrumentation compilation, lint, debug build and 20 API34 emulator instrumentation cases PASS. Local185focusedJVM/117Python and source-integrity/import/readiness checks PASS.
- B03/B04 prepared snapshot/fade pixel tests and B14 recorder tests passed in full Robolectric suite. B07–B11 ownership corrections Android compiled/helper-tested; hardware driver fault injection remains NOT VERIFIED. B16 real service denied/revoked-permission test and render test passed. B17 native prepared Scene retains valid old pixels until registry stop; no sustained capture recovery claim. B18 three executable CaptureEpoch tests prove stale/teardown rejection and serialized inflight publication/reset; Android orientation on user's device remains NOT TESTED.
- APK MobileGamingStreamer-0.5.68-debug.apk, version79, debug package, SHA256fc235b21af596c02e93e4637c2ad2c5cf9b8e928a3693e4d2d8fd478b30ffd72. Signature/alignment/metadata/native packaging/emulator install PASS. Direct download and source attestation in implementation report and verification/BROADCASTING-0.5.68-BUILD803.md.
- INVESTIGATED / scoped ROOT CAUSE PROVEN / FIX IMPLEMENTED / UNIT TESTED / ANDROID COMPILED / APK BUILT / APK VERIFIED; PHYSICALLY TESTED=NOT TESTED. Specific supplied overlay crash cannot be conclusively timestamp-correlated with the screen-feed incident; other stalls remain diagnosable, not automatically fixed. Full GPU-native rendering, shared-EGL swap isolation, retry after uncertain native close and sustained receiver A/V/thermal/soak remain outside verified acceptance.

## FPS / YouTube follow-up audit (before implementation)

Baseline385819c, APKsource4d557b7. Workspace snapshot was represented as changes over e1dc6cb; staged tree was identical to fetched385819c, then non-destructively fast-forwarded. No files discarded.

F01 CONFIRMED DEFECT: RootEncoder2.8.1 RtmpClient defaults shouldFailOnRead=false; read-loop non-timeout exceptions cancel reader scope without notifying ConnectChecker. EOF can leave app's confirmed LIVE latch set. Its onStatus handles Publish.Start, Connect.Rejected/Closed, Publish.BadName/Failed but ignores Unpublish.Success and other terminal status codes. Source tag2.8.1 pinned cca548ab7942ab50d34dede272d5da90d46c6b67 inspected. Sender write failures do notify ConnectChecker, but frame counters increment before socket writes; they cannot prove transmission. ACK/ping handling exists; no YouTube-specific insufficient-video warning can be inferred from RTMP silence.

F02 CONFIRMED DEFECT: primary/secondary/extra UI status selects confirmed LIVE before RECONNECTING; confirmation retained from prior successful episode can mask an actual failure/retry. Primary onDisconnect tears down shared capture even with healthy siblings. StreamHealthMonitor merges audio/video sender movement, and byte watchdog can be kept alive by audio. Independent video-starvation health is required, not aggressive reconnect on bandwidth warnings.

F03 MEASUREMENT REQUIRED: cannot infer first FPS loss from user's perceived30fps. Shared Scene scheduling is CPU/composition-time dependent; capture requests60 and phase-preserving admission already exists. No source proof of Qualcomm forcing30. Existing ring1024 cannot retain30s at60fps and exports only5s. Add bounded explicit5/30 windows, intervals/jitter, successful-write counters and unavailable-boundary labels; do not change quality or claim measured hardware60fps. Android producer FPS and acquireLatestImage replacement count remain unobservable at public app boundary.

Safety: patch pinned RTMP transport only, retaining protocol/packetizers/queues/library APIs and license; do not upgrade toolchain/dependencies or replace Scene/encoder architecture. Tests must cover actual transport status/write accounting helpers and app UI/recovery wiring; physical FPS/YouTube acceptance remains external.
