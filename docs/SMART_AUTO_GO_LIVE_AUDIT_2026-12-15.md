# Production Smart Auto Go Live audit

**Audit date:** 2026-12-15

**Scope:** AUTO startup selection, review/navigation, destination routing, service handoff, ASI command evidence/fences, and emulator workflow control.

## Evidence boundary and reported ASI case

The screenshot cited for the reported ASI case is not present in the repository or supplied workspace. The values transcribed in the handoff are therefore **reported, not independently verified**; they are not used here as a source-confirmed diagnosis. In particular, a displayed `CUSTOM` mode, thermal/backpressure labels, codec cadence, acquisition FPS, encoded bitrate, or an unqualified sustainable envelope does not by itself identify a root cause.

On the shared path, `ReferenceSceneSource` samples workload; the independent path samples each encoder group in `DualOutputEngine`. Both pass their evaluated plans through `AsiCoordinator.executeWorkload`. The resulting clock/mailbox changes are local pacing controls, not encoder-target readback or receiver proof. `FpsOutputEffect` requires a continuous post-command cadence window for recovery, while bitrate consistency uses a longer representative local codec-output window. The manual shared bitrate path calls RootEncoder's on-the-fly setter and labels a returned setter as output-unverified. These source facts do not prove or disprove the absent screenshot's measurements.

## AUTO selection and UI changes

- AUTO searches the full advertised `ALL_RUNGS` ladder. Saved resolution/FPS are preferences, not implicit ceilings. The selected profile is separate from the unchanged saved request, and review explains when AUTO exceeds those preferences.
- Explicit bitrate ceilings remain constraints. With an upload estimate, AUTO applies a 75% safety budget, reserves aggregate per-destination audio demand, then allocates the remainder across destinations. This is a budget, not a delivery guarantee. Without an estimate, the production preflight sets the conservative 720p30 / 2,000-kbps-video policy. Network reachability is not described as upload throughput.
- Android safety conditions and exact-context local workload-learning evidence can bound the search. These limits are applied to selection rather than by rewriting the saved request. The learning record is not a device-capacity, uplink, audio, or receiver certification.
- AUTO's guide navigation is the shorter Platforms → Broadcast info → Orientation → Scene layouts → Verify flow. Custom, High Quality, and Performance keep the full tuning sequence. The current guide and quality settings distinguish available encoder evidence from successful preparation, sustained performance, upload capacity, destination delivery, and receiver playback.
- **Inactive UI path:** `NeuLiveQualityCard()` remains unmounted (`AppShell.kt` passes `qualityContent = null`). Its revised copy does not change the live route; the active descriptions are in the startup guide, `StreamControlCentre`, and `StudioPages`.
- Named-codec evidence is scoped to the exact name. Identity-less init/runtime records and other codecs are not borrowed to qualify a named hardware encoder. The shared RootEncoder route refuses named-codec profiles; independent output admission and `OutputPipeline` filter by the exact name and create the codec by name.

## Production selection-to-service trace

1. `MainActivity.selectStartupProfiles()` reads current preflight conditions and local `AdaptiveWorkloadStore` records, then calls `StartupSelectionPipeline.select()`.
2. The same production resolver runs for review and final handoff: `ExperienceDrivenStartup.select()` → `StreamingProfileSelector.selectAll()` → `CapabilityConfirmationPolicy.confirm()`.
3. `StartupSelectionPipeline.route()` applies the selected media to the original requests and calls `DestinationRouting`. Compatible outputs use the shared engine; distinct renderings require independent pipelines and positive route evidence. A named encoder cannot silently flow into the shared RootEncoder path.
4. `StartupSelectionPipeline.handoff()` packages routed profiles and endpoint bindings using `DestinationPlanCodec`. `MainActivity` sends the complete v3 payload with consent; scalar extras are legacy fallbacks.
5. `RtmpBroadcastService` rejects malformed/incomplete v3 plans, validates selected media before capture allocation, and gives v3 precedence over legacy/scalar settings. On the shared route, `EncoderStartupConfiguration.resolve()` supplies the chosen profile and bitrate; a reviewed plan limits preparation to that rung instead of silently walking down another profile. On the independent route, `StartupOutputInputs.independent()` maps each plan entry into its own `DualOutputEngine.PipelineInput`.
6. The added `ProductionIntegrationTest` cases exercise the pure production selection → route → encoded-plan → shared/independent input mapping. They are Kotlin/JVM tests, not Android media tests; they were not runnable in the final environment described below.

**Codec-selection limitation:** the shared path requests hardware from RootEncoder, whose `VideoEncoder.chooseEncoder()` selects a compatible hardware codec rather than propagating a named codec from AUTO. Size/rate configure occurs later in `prepareVideo`. The independent path filters by exact name and calls `MediaCodec.createByCodecName`. Source review does not establish the exact codec chosen on a physical device, successful device configure, RTMP delivery, or receiver playback.

## ASI command, session, generation, and transaction fences

- **Session ownership:** `ThermalWorkloadMonitor.beginSession()` retires the previous `AsiCoordinator` and creates a new session-scoped coordinator. `RtmpBroadcastService` separately renews its callback-router session token. Retired coordinators clear pending commands and cannot publish actionable work for a replacement session.
- **Render pacing:** `executeWorkload()` checks coordinator retirement, session id, plan sequence, single-application status, and a 15-second freshness bound. It checks current safety evidence, invokes the render owner's validation, then rechecks the sequence, freshness, and safety before applying. After the callback it detects retirement, re-entry/supersession, or expiry and rolls back/marks local effect uncertain. The production owners additionally validate their active session/capture/output objects. A successful callback means only that local pacing controls returned.
- **Bitrate commands:** issuing a new decision supersedes the prior pending command for that encoder group. Execution checks the pending command id, session retirement, age, safety evidence, and owner validation; it rechecks state after validation and detects stale completion. The setter result is not codec readback. Post-command output observations are separate and still do not verify a receiver.
- **Profile transactions:** `MediaGraphTransaction` rejects overlap per group and fences the selected destination membership, ASI session, capture generation, group encoder generation, and per-destination transport generations. It rechecks the fence after prepare and switch, requires exact local applied-spec readback, and records a switched candidate as awaiting downstream verification. Commit requires fresh codec/output consistency plus current lineage for every active destination before the deadline. A failure/timeout rolls back and remains unverified until fresh codec and destination evidence requalify it.
- **Quality-step gate:** one in-flight gate fences the ASI session, group, encoder generation, config key, and transaction id; only matching terminal transaction records advance it. Local lineage verification is not receiver playback verification.

These are source-traced fences, not device evidence. Exact device admission-to-engine codec identity, successful Android `MediaCodec` configure, and receiver-side media remain unverified.

## Emulator workflow control

`.github/workflows/android-build.yml` has a manual `skip_emulator` boolean, default `false`. It gates only the independent `install-verify` job. Release-build conditions and their build, lint, signing, and source-contract gates are unchanged. A default manual dispatch still requires emulator verification; explicit skip does not convert a failed emulator run into success or use `continue-on-error`. Structural tests passed; the workflow was not dispatched.

## Validation and remaining limitations

**Current source-only checks passed:**

- `verify_streaming_wiring.py`: all nine required wiring entrypoints passed.
- Workflow Python gates: release readiness; permission disclosures (5); Go Live feedback (3); capture startup handoff (10); multistream setup (9); startup pipeline (17); YouTube ingest reservation (8); Play privacy boundaries (9); multistream hardening (19); audio-noise hardening (10); native pages (5).
- Direct source contracts: CI streaming contracts (4), ASI product wiring (21), independent Smart Auto wiring (3), and multistream cadence (6).
- Release/source audits: release-verification workflow (1), image artifact policy (4), 949 Kotlin files checked with 0 duplicate imports, 48 scene-engine upstream files plus 17 documented adaptations verified, RTMP 2.8.1 integrity verified (74 exact files plus 2 adaptations), release-readiness audit passed, and 39 reference-editor callbacks verified.
- `git diff --check` passed after the latest source/UI edits.

**Kotlin/JVM and device limits:** earlier cache-present validation recorded a passing `test_media_configuration.py` run (4 tests) and a passing grouped run of `test_asi_adaptive_learning.py`, `test_multistream_cadence.py`, and `test_verify_candidate_instrumentation.py`. Those are historical results, not verification of the latest edits. In the final workspace, both `test_media_configuration.py` and `test_asi_adaptive_learning.py` were rerun and stopped before checks with `Missing local JVM/Kotlin compiler. No checks executed.` The ignored `.cache/kotlin-tools` directory is absent; Java/Javac, Gradle, Kotlin tools, Android SDK, ADB, and `gradlew` are unavailable. No Android build, APK validation, emulator/device run, or receiver-side check is claimed.

Emulator validation is **SKIPPED — ENVIRONMENT UNAVAILABLE**. Physical-device validation and receiver-side video/audio/playback checks remain **PENDING**. No GitHub workflow was dispatched and no APK was produced or downloaded.
