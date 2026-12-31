# Development roadmap

## Product objective

Build a reliable Android-first livestreaming app for mobile gamers. The first reference device is the Samsung Galaxy S25 Ultra; public distribution comes only after stability, privacy, compatibility, and licensing checks.

## Milestones

### M0 — Project foundation
- [x] Native Kotlin + Jetpack Compose project
- [x] GitHub Actions debug build workflow
- [x] User-approved MediaProjection permission flow
- [x] Foreground capture service and persistent notification
- [x] Confirm CI build succeeds and debug APK artifact is uploaded
- [x] Install and test initial screen capture on the reference device
- [ ] Validate H.264 encoder stability and output metrics on the reference device

### M1 — Capture validation
- [x] Consume ImageReader frames safely and close every acquired frame
- [x] Log capture dimensions, average frame rate, and latest frame interval
- [x] Handle projection revocation and release capture resources
- [ ] Validate rotation and display-size changes on a physical device
- [ ] Validate app backgrounding, screen lock, and notification Stop action
- [ ] Confirm sustained capture without memory growth or thermal instability

### M2 — Audio
- [x] Microphone capture with explicit runtime permission
- [x] Android AudioPlaybackCapture source integration for eligible apps (RECORD_AUDIO permission and app capture policy still apply)
- [x] Separate microphone and playback AudioRecord sessions; attach AEC/NS only to microphone capture.
- [x] Add 80 Hz microphone high-pass, PCM mix headroom protection and JVM DSP/mixer tests.
- [ ] Verify teammate voice routing, echo/noise suppression, headset/Bluetooth paths and long-session synchronization on Galaxy S25 Ultra.
- [ ] Document apps/content that disallow playback capture

### M3 — Encoding and streaming
- [x] Surface-input H.264 hardware encoder selection with device capability checks
- [x] Initial adaptive 60/30 FPS selection and bounded 1920-pixel capture output
- [x] Encoded output drain and encoder FPS/bitrate diagnostics (encoded data is currently discarded)
- [x] Add initial 720p/1080p/1440p, 30/60 FPS and orientation selections
- [ ] Validate each profile against real device codec capabilities (fallback ladder added; physical matrix still pending)
- [x] Add RootEncoder RTMP video-only transport foundation
- [ ] Verify RTMP/RTMPS connection and YouTube ingest on physical device
- [x] Add opt-in Android Keystore-backed encrypted stream-key storage; connection recovery remains manual and requires fresh MediaProjection consent
- [x] Live-output stall detection with a user-visible recovery message; automatic reconnect remains disabled because a fresh MediaProjection consent is required for a new capture session
- [ ] True dropped-frame telemetry (outgoing FPS is not a dropped-frame counter)

### M4 — Streamer experience
- [x] Floating controls with user-granted overlay permission
- [ ] Overlay editor and animated assets
- [x] Basic live output FPS and bitrate telemetry (full stream-health dashboard remains pending)
- [ ] Optional alerts and platform integrations

### M5 — Accessibility and compatibility
- [ ] Define a legitimate, user-visible accessibility use case before reintroducing any AccessibilityService
- [ ] Implement only necessary AccessibilityService capabilities (no service currently registered)
- [ ] Do not use accessibility to bypass game, OS, or platform protections
- [ ] Test coexistence with screen capture and audio on supported devices

### M6 — Release readiness
- [x] Source-level privacy/data-flow review and privacy policy aligned with the current manifest and Keystore implementation
- [ ] Open-source notices and licence compliance
- [ ] Device/Android-version compatibility matrix
- [ ] Battery, thermal, crash, and long-session testing
- [ ] Closed beta before public release
- [x] JVM unit tests for RTMP/RTMPS destination validation
- [x] CI runs unit tests, Android lint, and a release-readiness source audit before packaging
- [ ] Play Console policy review, signed release bundle, and store Data safety declaration

## Engineering guardrails

- MediaProjection consent is requested for each capture session as required by Android.
- Never capture or transmit without clear user action and persistent foreground notification.
- Audio capture is subject to Android policy, app opt-outs, and user permissions.
- Accessibility is optional and must be narrowly scoped and transparently disclosed.
- Do not promise 1440p60 until encoder capability and sustained thermal tests confirm it.
- Keep secrets, RTMP stream keys, and signing keys out of source control.


## Phase 3 — Studio experience (0.5.17-dev)
- [x] Animate live-status changes and broadcast workspace layout transitions.
- [x] Apply the claymorphism theme to the floating control panel surface and status controls.
- [x] Preserve the floating bubble, drag-to-dismiss, stream stop, bitrate presets, local speaker mute, stream-audio mute, and YouTube chat.
- [ ] Validate layout, touch targets, overlay behaviour, and the clay-only surfaces on the Galaxy S25 Ultra.

## Phase K — Custom Scene Studio (PLANNED — NOT STARTED)

Recorded during J3, expanded in K0 (audit: docs/K0_ARCHITECTURE_AUDIT.md).
Phase K builds a direct-manipulation canvas editor on the Phase J
rendering engine. It is complete ONLY when every subphase below meets
its acceptance criteria; shipping more fixed controls NEVER satisfies
Phase K. No Phase K implementation has begun.

### K1 — Scene and collection management
- [x] Collections CRUD + scene membership; default/active scene semantics (COMPLETE — doc: docs/K1_SCENE_COLLECTIONS.md)
- [x] Flat-store migration opens existing data unchanged (tested)

### K2 — Source and layer management
- [x] Reusable sources: one asset placed in N scenes, single identity (COMPLETE — doc: docs/K2_SOURCE_REGISTRY.md)
- [x] Scene-local overrides; no accidental cross-scene mutation (tested: 64 registry tests, 787/787 dual gates)

### K3 — Direct-manipulation canvas (incl. free-transform model)
- [x] Free transform (position/size/rotation) in layer/spec/resolve/codec v8 (COMPLETE — doc: docs/K3_FREE_TRANSFORM.md)
- [x] Tap-to-select (topmost), drag-to-move, canvas zoom + pan
- [x] Editor navigation unaffected; preview↔GL derived from one shared core (parity pinned; ≤ 1 px)

### K4 — Transform and property inspector
- [x] Corner/edge handles, rotation, numeric inspector, aspect per kind (COMPLETE — doc: docs/K4_INSPECTOR.md)
- [x] Rotation renders identically in preview and GL; immediate updates

### K5 — Layer organization
- [x] Order / duplicate / delete / lock / visibility, persisted (COMPLETE — doc: docs/K5_LAYER_ORG.md)
- [x] Locked layers reject canvas edits; groups deferred (flat z-list is the shared ordering truth)

### K6 — Independent portrait and landscape layouts (COMPLETE)
- [x] Per-orientation placements survive switches; sources shared (doc: docs/R4_PER_ORIENTATION_PLACEMENTS.md)
- [x] Both Phase I canvas profiles correct in preview and output (delivery bakes the output orientation's placements; canvas hint is stash-aware)

### K7 — Themes, templates and presets
- [x] Templates instantiate real-model scenes (no hardcoded art)
- [x] User themes persist; template duplication and editing

### K8 — Safe live editing and scene switching
- [x] Explicit push-live policy; invalid edits keep last-good stream
- [x] J5 isolation pins green; controls never in output

### K9 — Widgets and stream interactions
- [x] Widget/source architecture: VIEWERS/STATUS data widgets beside clock/timer; provider-independent metrics bus (loading/unavailable/disconnected/zero viewer states); session timer latched once per broadcast; provider half persisted, live truth never from disk; no per-tick allocs (lastContent guard)
- [x] Chat → Phase L SHIPPED (L1 core contracts/bus/backoff/quota/limiter/device-auth; L2 YouTube Data API v3 provider: Play-services AuthorizationClient auth per Google's Android guide — first-grant picker + consent, silent hourly renewal, nothing persisted (6caaaae replaced the incorrect TV/device flow) — quota ledger, reconnect; no YouTube viewer-count call; L3 Twitch provider: TLS IRC, device OAuth, Helix viewers→ChatBus notes (status-panel display); L4a session manager; L4b native overlay chat + Compose status panel + vault/prefs wiring, WebView popout removed); budgets unchanged
- [ ] L-device — On-device chat acceptance: YouTube Play-services link (account picker + consent) + live message round-trip, Twitch device-code link + round-trip, overlay send/retry, quota-exhaustion + reconnect drills (needs device/CI: local SDK absent, CI trigger unauthorized)

### K10 — Persistence, import/export and regression
- [x] Import/export round-trips (mgs-exchange:v1 envelope; strict envelope, tolerant sections, unsafe-URI strip, id remap + ref rewrite, caps with counted overflow, confirm-before-merge preview); corrupt-data recovery
- [x] Full suite green (harness 1285/0 + CI unit/lint/release green — see below)
- [ ] Parity on all encoder profiles (device-gated: preview↔GL ≤1px pinned on JVM; encoder-output parity needs the S25 matrix)

## Phase 4 — Release-readiness engineering (0.5.17-dev)
- [x] Add JVM tests for RTMP/RTMPS URL validation and malformed/unsupported destination rejection.
- [x] Run Android unit tests and lint in CI before APK packaging.
- [x] Add a source-level manifest/privacy/version/changelog audit to CI.
- [x] Correct the privacy policy for opt-in Android Keystore-backed stream-key persistence and remove stale AccessibilityService claims (no AccessibilityService is declared in this build).
- [x] Add a closed-beta and pre-release checklist.
- [ ] Complete physical-device, privacy/legal, SDK licence, signing, and Play policy review before public release.

## P0-C — Dual capture modes + BGMI stream continuity (COMPLETE)
- [x] User-choice consent on API 34+ (Share One App / Share Entire Screen); legacy pre-34 flow kept
- [x] Capture/broadcast state split: projection loss interrupts video, RTMP/audio survive, explicit reauthorization reattaches (docs: docs/DUAL_CAPTURE_MODE_INVESTIGATION.md, docs/P0_DUAL_CAPTURE_CONTINUITY.md)
- [ ] Physical-device validation on the S25 Ultra (explicit after-7PM permission required)

## Scene Studio redesign (R-track; UX over the K engine)

- [x] R1 — Navigation and screen separation (COMPLETE — doc: docs/R1_R3_NAV_HOME_EDITOR.md)
- [x] R2 — Scenes Home (COMPLETE — same doc)
- [x] R3 — Scene Editor shell (COMPLETE — same doc)
- [x] R4 — Independent orientation layouts (COMPLETE — audit: docs/SCENE_STUDIO_R4_ORIENTATION_AUDIT.md, doc: docs/R4_PER_ORIENTATION_PLACEMENTS.md)
- [x] R5 — Canvas manipulation completion (COMPLETE — `studio/canvas/SceneCanvasGestures.kt`: K4 handle hit/move/rotate gestures wired to `SceneInspector`; 34 `SceneInspectorTest` + editor/interaction tests green)
- [x] R6 — Layer Manager (COMPLETE — `studio/layers/LayerManagerSheet.kt`, wired in `SceneEditorScreen`; interim panels removed)
- [x] R7 — Source Picker and configuration (COMPLETE — `studio/sources/SourcePickerSheet.kt`, wired in `SceneEditorScreen`; interim panel removed)
- [x] R8 — Contextual Property Inspector (COMPLETE — `studio/inspector/LayerInspectorSheet.kt`, wired in `SceneEditorScreen`; interim panel removed)
- [x] R9 — Explicit live-apply: STAGED/INVALID/APPLIED/FAILED delivery states with service ack (NOOP acks applied; failures keep last-good and re-arm); RTMP/encoder/capture/audio continuity regression-pinned
- [x] R10 — Import→studio→live integration: hostile imports leave live bytes/status/flights/selection untouched (pure chain tests); parse never persists, confirm never writes delivery state, delete repoints without pushing (structure-pinned)
- [ ] R10b — Full UI regression and visual acceptance (needs device/CI: local SDK absent; Roborazzi has no golden assertions)

## Master phases A–O (original plan — restored, NOT replaced)

Provenance (2026-11-23 audit correction): the repo and its reachable
history (truncated at `e663bf3`) contain no statement of the master
A–O phase requirements — the M0–M6 entries above are milestone
checklists, and the H/I/J/K/L/R/P0 entries are engineering tracks.
The Phase M/N/O requirements below are restored verbatim from the
original planning direction. A prior audit draft mislabeled chat
hardening as "Phase M" (report-only, never committed to this file);
that label is withdrawn. Outstanding chat work lives in the Phase L
hardening checklist, and Phase M stays VIDEO QUALITY.

Reconciliation (2026-11-23 master-plan slice): R5–R8 verified
implemented against source + wiring + tests (roadmap ticks were
stale, not the code); K10 split (suite green, encoder parity
device-gated); L-H2/H5/H6 fixed with tests; Phase M extended with
the M9–M14 visual track (original M1–M8 + restored requirements
preserved verbatim); Phase N extended with the multistream track
(original performance scope preserved verbatim above it). A–G
remain PRESUMED COMPLETE (foundations present; user to confirm).
No CHANGELOG file exists in the repo (checked 2026-11-23).

Reconciliation (N multistream completion): N1–N6 are implemented
in `01f2514` (pure layer), `06e769f` (Android layer), and
`abf9800` (structure pins); harness 1332/0 across 93 classes.
Implemented still does NOT mean device-verified: the N-device
gates below remain open, including the Direct stats video-id
fallback check.

### Phase M — VIDEO QUALITY (IMPLEMENTED — NOT device-verified)
- [ ] HD and enhanced video quality.
- [ ] Resolution and frame-rate controls.
- [ ] Bitrate configuration.
- [ ] Encoder and quality configuration.
- [ ] SDR/HDR support where hardware and Android APIs permit.
- [ ] Quality stability and recovery.

#### Phase M engineering track (M1–M8) — implemented, device gates open
- [x] M1 audit (prior report): pipeline, ladder, recovery, and gaps baselined.
- [x] M2 pre-flight gating: `EncoderCapabilityProbe` (hardware AVC + surface + `areSizeAndRateSupported`) drives per-axis UI gating via `VideoCapabilityGate`; fail-open; 1440p ceiling; prepare-and-fallback ladder unchanged as the mandatory backstop.
- [x] M3 bitrate safety: `BitratePolicy` per-profile min/default/max, prepare + on-the-fly clamps (service is the authority), guidance lines, manual step-down suggestion. No ungated ABR: N6 adds governor-gated ABR only, below the manual ceiling, through the single shared applier (structure-pinned).
- [x] M4 encoder config: I-frame interval 1–4s (2s default) verified against RootEncoder 2.8.1 sources (`KEY_I_FRAME_INTERVAL`); profile/level deliberately stay at the library default (-1, documented in `EncoderConfig`); hardware H.264 mandatory; init failure keeps the "Try 720p30" guidance and fallback is now messaged + diagnosed.
- [x] M5 HDR: documented NO-GO — SDR only, nothing advertised (structure-pinned: no HDR string in any source).
- [x] M6 telemetry/recovery: measured sender drops + encoder/sender/network flags surfaced in the workspace health card; encoder-side drops do not exist in the library and are never fabricated; `changeVideoSource` seam analyzed (reauth keeps using it) with recommendation-only `SurfaceRecoveryPolicy` (no auto trigger).
- [x] M7 UI: extended video-profile card (gated resolution/FPS, manual bitrate + guidance, I-frame selector, health card, fallback messaging). No redesign; accounts/chat/scenes/overlays untouched.
- [x] M8 tests: 39 new JVM tests (harness 1239/0), repo scripts green. CI NOT RUN (awaiting authorization).
- [ ] M-device gate: on-device acceptance on the Galaxy S25 Ultra — per-profile matrix incl. fallback provocation, bitrate/I-frame selection, 2-hour stability, A/V sync, thermal behavior. REQUIRED; nothing above claims device verification.

#### Phase M visual track (M9–M14) — implemented, device gates open (doc: docs/M_VISUAL_QUALITY.md)
Reopened per the master-plan correction: bitrate/resolution controls
do not by themselves complete the video-quality objective.
- [x] M9 pipeline audit + placement: MediaProjection → ScreenSource/SceneSource(EGL compositor) → RootEncoder GL chain → H264 → RTMP; enhancement at filter-chain position 0 (one GPU pass, no CPU path, no capture-arch change). Post-composite trade-off documented with mitigation + readability gate.
- [x] M10 filter + modes + UI: `EnhancedSdrFilterRender` (single combined GLSL pass: brightness/contrast/saturation/vibrance/gamma/luminance micro-sharpness, BT.709 luma, halo clamp, neutral no-op); Standard/Enhanced/Custom selector + sliders + reset on the Stream page; persisted; live-switchable without re-consent; `VisualQualityTest` (8 tests) pins ranges/mapping/persistence.
- [x] M11 color audit + HDR verdict: SDR in/out, no color-space conversion; HDR NO-GO stands (no HDR source, 8-bit encoder, SDR ingest path); Enhanced SDR never advertised as HDR (structure-pinned: no `HDR` string in Kotlin sources). Noise reduction deliberately NOT implemented (no device evidence either way).
- [x] M12 M5 methodology + M13 M6 plan/fallback: fixed-fixture screenshot + unlisted-VOD comparisons with 9-criterion scoring; 30-min perf runs; GL-failure fallback clears to Standard with a recorded reason, never silently (service `applyVisualQuality`, structure-pinned).
- [ ] M14 M7 acceptance: Standard functional, demonstrable Enhanced difference, Custom persist, correct color, readable overlays, no new drops/A-V issues, profiles working, device verification documented. OPEN — automated CI cannot prove visual quality.

### Phase N — PERFORMANCE & COMPATIBILITY (original scope preserved below; multistreaming added per master plan)

Original N scope (still open — measurement + long-run validation):
- [ ] CPU/GPU/memory optimization.
- [ ] Battery consumption.
- [ ] Thermal management.
- [ ] Device compatibility.
- [ ] Background/lifecycle stability.
- [ ] Long-duration streaming tests.

#### Phase N multistream track — N1–N6 implemented, device gates open (doc: docs/N_MULTISTREAM.md)
- [x] N1 YouTube Direct control plane: `direct/YouTubeDirectApi` (list/insert broadcasts + streams, bind, transition, get; single `mine=true` filter; client-side eligibility; reused Play-services auth + existing `youtube` scope; documented quota 1/50/50/50; redacted stream keys); 10 lifecycle tests. Session + UI are implemented under N3/N4.
- [x] N2 engine: library audit proves `GenericStream` is single-output; `capture/MultiRtmpStream : StreamBase` fans one shared encoder to two independent `RtmpClient`s (audited `BaseSender` isolation: disconnected = no-op sends, stalled = bounded per-client drops); `DualRtmpStreamClient` (config fan-out, primary telemetry, independent retry); service migrated (single-output behavior identical); `MultiStreamStructureTest` pins, with the recorder-only pin retargeted for the live N4 secondary.
- [x] N3 independent destination lifecycle: `DirectLifecycle` reducer, conservative reuse-or-create provisioning, 1,000-unit/day control quota, low-quota stats, auth/quota/eligibility error taxonomy, off-main worker, key-memory handling, best-effort transitions/stats, independent Manual RTMP.
- [x] N4 modes + dual outputs: YouTube-only/Manual-only/DUAL modes; one Start; shared capture/encoder; independent RTMP state/retry/stop/health; aggregate session truth; invalid-secondary loud refusal; keyframe-on-attach fix from the 2.8.1 audit.
- [x] N5 floating dashboard: compact + full-panel surfaces from the existing popup, once-per-session auto-open, dismiss-safe/service-owned session, restore-after-recreation, preserved bitrate/chat/speaker/stream-audio/stop/minimize/close behavior.
- [x] N6 measurement/governor: requested/applied/measured bitrates, per-output drops/reconnects, fps, encoder/sender/network health, honest stats/vitals with explicit gaps, sustainable-throughput ABR with proof/fallback, independent mic mute, chronometer notification.
- [ ] N-device gates: real broadcast reuse-or-create/bind/stream, dual-output failure isolation, stats video-id mapping, dashboard truth, 2-hour dual stability. OPEN — nothing claims a working multistream yet.

### Phase O — FINAL INTEGRATION & RELEASE VALIDATION (NOT STARTED)
- [ ] Complete A–N integration audit.
- [ ] Full regression testing.
- [ ] Real-device installation and upgrade validation.
- [ ] RTMP, game audio, microphone, overlays and Scene Studio validation.
- [ ] APK signing and integrity verification.
- [ ] Documentation and release readiness.
- [ ] Public release only with explicit user approval.

### Phase L hardening / completion checklist (before Phase M)
Implemented does NOT mean device-verified. Phase L code is complete
per the 1175-test JVM gate, but none of it has on-device proof.
Defects L-H1…L-H6 from the 2026-11-23 audit:
- [x] L-H1 Twitch sticky-interrupt hot spin: fixed in `56a515a` (consumed interrupt, mirrored from `6caaaae`); `pendingPollsRespectServerIntervalAfterLinkWake` proves 1 poll per 5s server interval after the link wake (fails 3976-vs-1 without the fix); harness 1176/0.
- [x] L-H2 YouTube sends have no rate gate (`ChatRateLimiter` is Twitch-only); rapid taps spend 20 units each to the day cap. FIXED — `ChatRateLimiter.youtube()` (5-burst, 1/10s refill, 1.5s spacing; quota protection, not a YouTube-published limit) wired into `YouTubeChatProvider.drainOutbox` (limited entries stay QUEUED for a later tick); `YouTubeSendRateTest` (3 tests) pins spacing + lossless cross-tick drain.
- [x] L-H3 Stale privacy copy: fixed in `50e86f9` — in-app `PrivacyText`, `docs/privacy-policy.html`, and README now describe the real Google-authorization and Twitch device-code flows.
- [x] L-H4 Overlay misdirection: fixed in `50e86f9` — added the entry point (Settings → Accounts & Integrations) and repointed the overlay hint at it.
- [x] L-accounts hub (`50e86f9`): Settings → Accounts & Integrations page reusing the shared `ChatSessionManager` (no duplicate OAuth/token store/provider); YouTube connect/disconnect/reconnect + quota note, Twitch status + Client ID instructions + device code + disconnect, Coming Soon cards for Kick/Facebook Live that cannot start OAuth; 24 hub tests, harness 1200/0. Device OAuth still USER TEST REQUIRED.
- [x] L-research (`50e86f9`, `docs/INTEGRATIONS.md`): Kick (send yes, backendless read no — webhooks only) and Facebook Live (comments API, reviewed-app + Page tokens) documented as coming soon; TikTok LIVE and Rumble rejected (no public official chat API).
- [x] L-H5 Copy/KDoc nits: FIXED — overlay + status-panel retry copy branches per provider ("sign in again" for YouTube, "fresh code" for Twitch); `insertMessage` KDoc corrected to 20 units; `ChatDeviceAuth` KDoc now states only Twitch uses RFC 8628 (YouTube is Play-services, never CodeIssued).
- [x] L-H6 `ChatSessionManager.elapsedMs()` returns wall clock, not monotonic. FIXED — now `System.nanoTime()/1_000_000` per the `ChatSessionHost` contract (JVM-safe, no Android); pinned by `managerElapsedClockIsMonotonic`.
- [ ] L-device gate (K9 track above): full on-device acceptance on the Galaxy S25 Ultra — YouTube link/receive/send/retry/unlink, Twitch link/round-trip, reconnect drill with RTMP continuity, quota/renewal long session. REQUIRED before Phase M.

### A–O status matrix
| Phase | Scope (source) | Status |
| A–G | Earlier planning; no statement in repo/history. Foundations present in tree (FEATURE_BASELINE.md, M0–M6). | PRESUMED COMPLETE — user to confirm |
| H | Scene ownership/architecture/layers/widgets (docs/H1–H10) | SHIPPED per repo history (not re-audited here) |
| I | Scene canvas (docs/PHASE_I_SCENE_CANVAS_DESIGN.md) | SHIPPED per repo history (not re-audited here) |
| J | Graphics/video/animation/transitions/hardening (docs/J1–J5) | SHIPPED per repo history (not re-audited here) |
| K | Scene Studio K1–K10 + R-track (above) | COMPLETE except K10 encoder parity + R10b (both device-gated); R5–R8 verified complete |
| L | Chat L1–L4b + OAuth correction (6caaaae) + accounts hub (50e86f9) + OAuth repair + destination system + L-H2/H5/H6 fixes | IMPLEMENTED — NOT device-verified; L-device gate open |
| M | VIDEO QUALITY (restored original, above) + M1–M8 engineering track + M9–M14 visual track | IMPLEMENTED — NOT device-verified; M-device + M14 gates open |
| N | PERFORMANCE & COMPATIBILITY (original, above) + multistream track (N1–N6 implemented) | IMPLEMENTED — NOT device-verified; N-device gates open |
| O | FINAL INTEGRATION & RELEASE VALIDATION (restored original, above) | NOT STARTED — release only with explicit approval |

## Phase 02 — RTMP transport hardening (current workstream; distinct from historical Phase 2)

Detailed record: [`Phase 02 RTMP transport hardening`](PHASE02_RTMP_TRANSPORT_HARDENING.md). This follow-up does not change the historical dual-output Phase 2 status above and does not start Phase 03.

- [x] Enforce certificate-chain and SAN hostname verification for direct RTMPS and tunneled HTTPS; reject redirects and fail closed on invalid peers.
- [x] Bound and serialize tunnel I/O, fence close/cancellation, and count media writes only after the containing HTTP send succeeds.
- [x] Bind staged RTMP authorization to an exact destination and retain active credentials only for a same-destination reconnect; incomplete pairs and explicit clears retire pending/active state.
- [x] Preserve typed permanent failures for TLS identity/downgrade errors, invalid endpoints, and permanent server statuses; keep ambiguous `Connect.Closed`/`Publish.Failed` retryable.
- [x] Repair three Python JVM-harness source lists and update the RTMP receive-loop source guard.
- [x] Local source validation: RTMP manifest, scene-engine provenance, duplicate-import scan, release/workflow/native-page checks, streaming wiring, and 304 Python-only tests passed. Historical focused RTMP/TLS/tunnel JVM assertions and audio/capture harness evidence remain recorded in the detailed report.
- [x] Investigate and resolve the #919/#920 verify-only failures (auth recovery cadence, gRPC terminal-stream retry deadline, REST-only test cadence assumptions, stale telemetry/source assertions); final current-SHA run passed.
- [x] Current-SHA `verify_only` for `7bc0b164c91612b44448b6bbde8365768615f1bc` passed compile, production/instrumentation source checks, all Gradle JVM/module tests, review rendering/source attestation, and Android lint (run [#921](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/51259539140)); evidence artifact retained.
- [x] Non-publishing release verification for the same source SHA passed release build/lint, signer/package identity, APK alignment, DEX, and native-page attestation (run [#922](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/51260922188)); evidence artifact retained, no release/tag published.
- [ ] Physical-device/provider compatibility, real ingest/receiver proof, and long-session/thermal validation remain NOT VERIFIED; those gates were open when Phase 02 qualified and remain open in Phase 03.

## Phase 03 — RTMP diagnostics, failure classification and provider identity (current workstream)

Detailed record: [`Phase 03 RTMP diagnostics, failure classification and provider identity`](PHASE03_RTMP_DIAGNOSTICS_PROVIDER_IDENTITY.md). Distinct from the historical Phase 3 (destination assignment and integration) milestone; does not change Phase 01/02 documentation, Phase 02 qualification evidence, or its open device gates.

- [x] Remove preset-ID provider brand attribution for hostless presets; identity now derives only from a parsed, DNS-normalized provider endpoint (or the separate YouTube Direct provisioning ID).
- [x] Normalize a single DNS root dot and validate ASCII DNS labels before provider suffix matching; malformed and lookalike hosts stay generic RTMP.
- [x] Broaden `sanitizeDiagnosticText` and `CrashReportFormat.redact` to tunneled RTMP schemes, credential headers, and additional secret assignment names without double-redacting placeholders.
- [x] Preserve transport-layer fixed failure codes (`DNS_LOOKUP_FAILED`, `TRANSPORT_TIMEOUT`, `TLS_NEGOTIATION_FAILED`) in app failure classification and recovery guidance; keep TLS identity validation terminal.
- [x] Local Kotlin validation (real compiler/JVM harness, not Python substitution): 1,224 focused Kotlin tests across 143 test classes passed (0 failed), including the repository's 135-class capture harness (1,078 passed). 304 Python tests plus 8 nested Kotlin harnesses (800 tests) passed; RTMP manifest, duplicate-import scan, and `git diff --check` clean.
- [x] `PipelineRecording` STOPPED-state observation resolved as inaccurate: `STOPPED` is present in the published-state allowlist and `DiagnosticOutputState`; no defect demonstrated and no change made.
- [ ] Android/Gradle build, Android lint, and CI qualification of this worktree are NOT VERIFIED (global CI freeze; no Android SDK/Gradle locally). One unrelated nested Kotlin harness (`test_audio_learning_context`) is blocked by missing `kotlinx-coroutines-core-jvm` in the reconstructed local toolchain.
- [ ] Physical-device/provider compatibility, real ingest/receiver proof, and long-session/thermal validation remain NOT VERIFIED.

## Phase 03A — Production video pipeline integrity (current workstream)

Detailed record: [`Phase 03A production video pipeline integrity`](PHASE03A_VIDEO_PIPELINE_INTEGRITY.md). Scoped to the real production capture → GPU scene → MediaCodec → H.264 → RTMP path (single-output, independent GPU multistream and shared RootEncoder output); diagnostic-only `ScreenCaptureService` / `H264SurfaceEncoder` excluded. Does not change Phase 01/02/03 evidence or its open device gates.

- [x] Audit all six screenshot categories (A YouTube portrait background, B gameplay corruption, C GPU texture/geometry, D encoder quality/bitrate, E H.264/RTMP delivery, F receiver playback) against production code; the screenshot is a reference, not proof of an internal failure.
- [x] Demonstrate and fix the missing top-left → bottom-left OpenGL viewport origin conversion in `OutputGlProgram.draw()` via `OutputTransform.bottomLeftViewport`; add 8 focused `OutputViewportTest` regression cases (asymmetric placement, odd-letterbox 1-pixel shift, FIT/FILL/CROP, letterbox/pillarbox, multiple resolutions, orientation changes, rotation, bounds) and verify the real draw path with a local GL-stub harness (baseline fails, fixed passes).
- [x] Verify SurfaceTexture latch/transform/stale-frame handling, EGL lifecycle and cleanup, direct GPU-to-encoder architecture, MediaCodec config/drain/backpressure/Smart Auto, SPS/PPS/AVC packetization, CTS/keyframes and multistream isolation; no speculative bitrate/resolution/FPS changes and no blanket quality cap.
- [x] Local validation: 34 focused Kotlin tests, 1,232 comprehensive Kotlin tests (144 classes), 304 Python tests, RTMP/scene-engine/rootencoder manifests, duplicate-import scan and `git diff --check` all PASS.
- [ ] Android/Gradle build, Android lint and CI qualification of this worktree are NOT VERIFIED (global CI freeze; no Android SDK/Gradle locally). `test_audio_learning_context` remains blocked by missing JVM `kotlinx-coroutines-core-jvm` in the reconstructed local toolchain.
- [ ] Reproducible device/receiver comparison plan defined; local screen recording, encoder/receiver recording, YouTube landscape/portrait comparison, single/multistream and thermal/latency/AV-sync proof remain **DEVICE PENDING / BLOCKED**.

## Phase 03B — Video output clarity and continuity (root-cause audit and fixes)

Detailed record: [`Phase 03B video output clarity and continuity`](PHASE03B_VIDEO_OUTPUT_CLARITY_AND_CONTINUITY.md). Starting HEAD `e9a108e78c69b0614d3307532cd2c7ab32c14a4a`. Corrects Phase 03A's structural-only verification and false BT.709 VUI claim; preserves direct GPU-to-encoder architecture, Phase 03A viewport fix, and all Phase 01–09 evidence. No CI dispatch, APK/AAB build, version bump, or Play submission.

- [x] Fix `H264Packet` AVC access-unit defect: filter in-band SPS/PPS per NAL and detect IDR across all picture NALs instead of inspecting only `nals[0]` (previously dropped or mislabelled IDR frames); update pinned RTMP adaptation manifest.
- [x] Replace `mediump` with guarded `highp` (mediump fallback) in all 5 active video fragment shaders to remove FP16 UV quantization at 1080p/1440p.
- [x] Fix asymmetric portrait background blur UV step (`DirectSceneBlur` uses cover width for pass 1, output height for pass 2) so both passes share one output-pixel radius.
- [x] Align encoder colourimetry and rate control: enable `forceBt709Color(true)` on the classic RootEncoder path; request BT.709 colour keys, CBR-when-supported and BT.709 SPS VUI patching on the dual `OutputPipeline` path.
- [x] Route 20-second silent-socket stalls through the existing bounded socket-only reconnect driver (`socket_write_silence`) before any consent-losing session stop.
- [x] Local validation: 11/11 Phase 03B harness tests PASS; full Python discovery **433 / 424 passed / 0 failed / 9 BLOCKED**; pinned manifests, duplicate imports and `git diff --check` PASS.
- [ ] Kotlin/JVM compilation and 7 new Kotlin regression tests are **BLOCKED** (no local JVM/Kotlin compiler; CI freeze). Local screen recording, RTMP receiver capture (BT.709 VUI/IDR/PTS), YouTube portrait comparison and uplink-stall drill remain **DEVICE PENDING / BLOCKED**; no user-visible blur/cut/pause resolution is claimed.

### Phase 03B follow-up — framing, quality and diagnostic corrections

Starting HEAD `dc663a1cc97bdf19728d58c36e2654eac502d315`; all Phase 03B fixes preserved. No CI, APK/AAB build, version bump or Play submission.

- [x] Audit full production framing path (`OutputTransform`, `OutputGlProgram`, `CaptureTextureTransform`, `DualOutputEngine.drawPipeline`, `DirectSceneGlRenderer`, `DestinationSceneGlRenderer`, `FitMath`) and validate 573 deterministic placement checks (required resolution matrix, 4 rotations, pan/tilt boundaries, odd canvas, multi-destination); no additional geometry defect demonstrated; Phase 03A bottom-left viewport conversion intact.
- [x] Fix `OutputPipeline.applyBitrateMode()` API ≥ 29 → API ≥ 21 so CBR-capable encoders on API 21–28 match classic rate control (VBR fallback preserved).
- [x] Align local MP4 recording `csd-0` BT.709 colour metadata with patched RTMP streaming SPS via `VideoEncoder.isBt709Forced()` + `DisplayBase.getVideoData.onVideoFormat()`; update both pinned upstream manifests.
- [x] Align RootEncoder's decrementing `reTries` budget with `StreamRecoveryDriver`'s per-episode remaining attempts before socket-only retry, isolating primary and secondary destinations.
- [x] Improve exported diagnostics: typed evidence sections with `NOT AVAILABLE` for unknown metrics, honest local-FPS/bitrate boundary lines, framing/recovery JSON + plain-text export (`SAVE TEXT REPORT`), bounded enum-only watchdog/recovery events and ABI header; every string sanitized.
- [x] Local validation: framing matrix 9/9 (573 placements), Phase 03B clarity 11/11, full Python discovery **442 / 433 passed / 0 failed / 9 BLOCKED**, manifests, privacy/signing/wiring/duplicate-import checks and `git diff --check` PASS.
- [ ] Kotlin/JVM compilation and new/extended JUnit tests remain **BLOCKED** (no local JVM/Kotlin compiler; CI freeze). Physical-device, receiver, thermal, six-hour and 16 KB runtime remain **DEVICE PENDING / MISSING**; no "video output fixed" claim.

### Phase 03B diagnostics-correction follow-up

Starting HEAD `e8bf9988578159240588e4a7954da06f9262370a`; all prior Phase 03A/03B fixes preserved. Focused diagnostics-only corrections; no video-pipeline redesign, CI dispatch, APK/AAB build, version bump or Play submission.

- [x] Correct six independent-review diagnostics defects: classic/shared + DualOutputEngine framing evidence (verified codec canvas/source/placement, never requested-as-verified), `DeliveryStats.lastVideoMs`-based per-destination video stall (audio progress cannot reset it), bounded session-scoped write-failure counter, actual AVC/H.264 vs HEVC/H.265 codec identity, audio encoder lifecycle separated from MediaProjection activity, and latest fresh session/encoder-generation codec-output bitrate selection.
- [x] Keep explicit user-triggered export, `NOT AVAILABLE` for unmeasured metrics, bounded histories/counters, `sanitizeDiagnosticText` on every free-text field, and explicit local encoder/capture/socket vs receiver playback separation.
- [x] Local validation: framing matrix 9/9, Phase 03B clarity 11/11, full Python discovery **442 / 433 passed / 0 failed / 9 BLOCKED**, upstream lineage/manifests, signing/privacy/wiring/duplicate-import and `git diff --check` PASS.
- [ ] Kotlin/JVM compilation and new/extended JUnit tests **BLOCKED** (no local JVM/Kotlin compiler; CI freeze). Receiver/device validation, thermal, six-hour and 16 KB runtime remain **DEVICE PENDING / MISSING**; no Phase 03B full validation or "video output fixed" claim.

### Phase 03B final diagnostics correction

Starting HEAD `b7fc9145c5d6c05b8b7ec67aca9cb24daccd388a`; all prior Phase 03A/03B video pipeline fixes preserved. No CI dispatch, APK/AAB build, version bump or Play submission.

- [x] Fix four independent-review defects: persistent session/transport-generation-scoped per-destination write-failure counters; generation-bound `VideoPipelineProbe` codec identity cleared on session/encoder changes with all call sites updated; classic/shared producer source and placement reported `NOT AVAILABLE` (`CODEC_CANVAS_ONLY` basis) while retaining verified codec canvas and dual `PRODUCER_MEASURED` geometry; authoritative per-destination expected transport generation compared as `MATCH`/`MISMATCH`/`UNKNOWN` separately from session identity.
- [x] Distinguish requested/selected configuration, verified codec/canvas, producer-measured geometry, local encoder/capture, transport delivery and receiver (`NOT AVAILABLE`) evidence in the exported report.
- [x] Local validation: framing matrix 9/9, clarity 11/11, full Python discovery **442 / 433 passed / 0 failed / 9 BLOCKED**, upstream lineage/manifests, privacy/signing/wiring/duplicate-import checks and `git diff --check` PASS.
- [ ] Kotlin/JVM compilation and new/extended JUnit tests **BLOCKED** (no local JVM/Kotlin compiler; CI freeze). Physical-device, receiver, thermal, six-hour and 16 KB runtime remain **DEVICE PENDING / MISSING**; no "video output fixed" claim.

### Post-N audit (2026-11-23): YouTube Connecting + stats + Layer-2 cards
Evidence-based audit of HEAD `eda131c`, implemented on `arena/239daa25-mobilegamingstreamer`
(`a3d5902`, fixes `94a9a84`/`8572b24`); harness 1386/0; CI green (Android `45179644356`,
Dev `45179632339`); PR #2 stays OPEN. Nothing below is device-verified.
- [x] N-A1 YouTube "Connecting" stuck (Settings + Stream): an armed link nobody completes
  posted CONNECTING forever (root cause, traced provider→bus→both pages). FIXED — provider
  link watchdog 180s (pure `linkWaitExpired`, late grant still wins), manager-routed
  completions (`interactiveGrant/Denied/Failed`) that revive a stopped-but-enabled provider,
  60s `authorize()` watchdog in `YouTubeAuthActivity` (stands down at the picker,
  exactly-once), disarm-on-open-failure at all four sign-in entries, Stream `startAll()` +
  bus-reason parity with Settings.
- [x] N-A2 OAuth/silent/token/error/reconnect coverage: `YouTubeLinkWatchdogTest` (4),
  `ChatInteractiveCompletionTest` (3), `YouTubeConnectingStructureTest` (5) added; existing
  `YouTubeAuthFlowTest` (7) untouched and green.
- [x] N-B Direct end-to-end VERIFIED (no behavior change): conservative reuse-or-create +
  bind, memory-only handoff, projection gating with denial cleanup, live transition only
  on first confirmed frames (never LIVE from provisioning alone — reducer pin added),
  best-effort stop-complete, keys absent from logs/diagnostics.
- [x] N-C stats: the broadcast-ID-as-video-ID fallback is CORRECT per the official Live
  Streaming API (one resource, one shared ID — verified against the docs, not assumed) and
  is now explicit end to end (`Provisioned.videoId` → handoff extra → poll preference,
  pinned). Concurrent/cumulative stay independent with honest unavailable + poll age;
  ADDED independent elapsed + chat-this-session lines on the Stream dashboard and the
  overlay compact mini-line. Quota unchanged (1 unit/min + guardrail spend-first).
- [x] N-D overlay: Layer 1 ACCEPTED (compact auto-open/dismiss-safe + new stats mini-line);
  Layer 2 BUILT (`OverlayChatCardsController` + pure `ChatCardPolicy`: automatic
  translucent cards, 3 visible / 8 queued, 8s auto-dismiss, draggable + persisted, tap
  opens Stream Controls, hidden while the panel shows the log). MGS Stream Controls
  untouched.
- [x] N-E dual reliability VERIFIED (no code change): independent routers/drivers/budgets,
  fail-output-never-stop semantics, exhaustion-gated stop, per-output confirmation.
- [x] N-F audio/bitrate/notification VERIFIED (no code change): independent mic leg
  (`effectiveMicGain`), watchdog-only governor with single applier, notification carries
  destinations + outputs + chronometer.
- [ ] N-device gates (matrix above): unchanged — full on-device acceptance on the Galaxy
  S25 Ultra still REQUIRED, now extended with: Connecting stuck-drill (airplane/link-cancel
  mid-flow), stats/elapsed/chat lines, Layer-2 cards during gameplay, dual kill-one-leg
  drill. Device validation is the user's; nothing here claims it.

## Phase 04 — Floating chat and overlay optimization (current workstream)

Detailed record: [`Phase 04 floating chat and overlay optimization`](PHASE04_FLOATING_CHAT_OVERLAY_OPTIMIZATION.md). Starting HEAD `5cdb9c48bd8da32185b57cfa12e6b47af149d038`. Scoped to the production floating overlay, chat update/delivery efficiency, display metrics/status truth, overlay lifecycle/concurrency and provider icon verification. Preserves Phase 01/02/03/03A evidence, the original 11-phase roadmap, gRPC-primary/REST-fallback chat and six-hour quota target, endpoint-based provider identity, and the global CI freeze.

- [x] Complete audit and COMPLETE/PARTIAL/MISSING/BLOCKED/DEVICE PENDING gap matrix across `overlay/` (4,916 lines), `chat/` (7,308 lines), `OutputStatusCodec`, `RtmpBroadcastService` status/stats, `WidgetMetricsBus`, `ChatStatusPanel` and `ProviderMarks`/`ic_provider_*.xml`.
- [x] Fix `ChatBus` duplicate/redundant snapshot allocations (single-pass dedupe + early-return on identical state/notes), expose new-delivery result and gate `ChatSessionManager.sessionCounts` on it.
- [x] Fix Layer-2 chat cards: visibility tied to ticking/hidden state, hidden on stop, ticker re-armable, `OverlayPosition.restore`/`clampDraggedTo` drag/restore, `fitToDisplay()` on rotation/display change, keyed card-view reuse and theme repaint.
- [x] Fix panel chat ticker rescheduling on transient hide, baseline-on-start, and clear stale session chat (`ChatBus.clearMessages()` + overlay reset on session end/accepted owner change).
- [x] Clear stale `directStatsLikes` on session stop; verify all displayed metrics are sourced and gated on active/confirmed state, and seven distinct endpoint-mapped provider icons are rendered 1:1.
- [x] Final review fix (starting HEAD `27b1ac5`): confirmed and fixed the Android `ViewGroup.addView(child, index)` parent-ownership defect in `OverlayChatCardsController` card reordering via the pure-Kotlin `OverlayChatCardsReconciler` (detach-before-reinsert, keyed view reuse, order/count invariant checks, logged tick errors) with 10 `OverlayChatCardsReconcilerTest` regression cases.
- [x] Local validation: 206 focused chat/direct/overlay JVM tests (28 classes, 0 failed), 113 base chat/direct contracts (0 failed), 1,232 comprehensive + 34 focused Phase 03A Kotlin tests, 304 Python tests, 9 privacy tests, upstream manifests, duplicate-import scan and `git diff --check` all PASS.
- [ ] Android production/instrumentation compilation, Android lint, emulator and CI qualification are **NOT VERIFIED / BLOCKED** (no Android SDK/Gradle locally; strict global CI freeze). `test_audio_learning_context` remains blocked by missing JVM `kotlinx-coroutines-core-jvm`.
- [ ] Physical-device and receiver-side validation remain **DEVICE PENDING**; all Phase 03A device/receiver gates stay open and are not closed by Phase 04.

## Phase 05 — CI and Android build-system reliability (current workstream)

Detailed record: [`Phase 05 CI and Android build-system reliability`](PHASE05_CI_ANDROID_BUILD_RELIABILITY.md). Starting HEAD `00959206b7225fa14400e8bcdb7ac56c4f52f460`. Scoped to CI infrastructure, Android build reliability, test reproducibility and release-build consistency for 0.5.82 / code 93; preserves Phases 01–04/03A evidence, the original 11-phase roadmap, all product architecture and the global CI freeze.

- [x] Complete INITIAL AUDIT and COMPLETE / PARTIAL / MISSING / BLOCKED matrix across all 7 workflows, Gradle/JDK/AGP/Kotlin pins, SDK/build-tools, Robolectric cache, JVM/instrumentation/Python harnesses, release packaging/signing/attestation, emulator workflows and historical failure runs.
- [x] Fix demonstrated Robolectric pre-cache defects: replace two duplicated unbounded inline `curl` blocks (root cause of the ~46-minute #917 hang) with centralized `scripts/precache_robolectric_sdks.py` using bounded timeouts, atomic writes and both SDK 34 (`14-robolectric-10818077-i7`) and SDK 35 (`15-robolectric-13954326-i7`) jars required by `robolectric.properties` and `@Config(sdk = [34])`.
- [x] Unblock `test_audio_learning_context`: discover the Kotlin compiler distribution's `kotlinx-coroutines-core-jvm.jar` (1.8.0) or fail loudly; no test skipped and no assertion weakened (`5 passed, 0 failed`).
- [x] Add post-publish/download SHA-256 round-trip verification to both release-asset paths in `android-build.yml`; fix numeric `build-tools` ordering in `scripts/packaging_attestation.py`; add 12 new CI/toolchain structural regression tests.
- [x] Local validation: 316 Python tests + 9 embedded Kotlin harnesses (805 passed), 113 chat/direct contracts, 34 Phase 03A focus + 1,232 comprehensive Kotlin tests, 9 privacy tests, 982-file duplicate-import scan, upstream manifests, workflow/shell syntax and `git diff --check` all PASS; no major dependency upgrades.
- [ ] Android production/instrumentation compilation, Android lint, emulator, Robolectric Maven download, APK/AAB packaging/signing attestation and CI qualification are **NOT VERIFIED / BLOCKED** (no Android SDK/Gradle locally; strict global CI freeze). Historical raw logs for four older failures remain blocked by Actions log ZIP `EOF`/annotations `404`.
- [ ] Phase 03A physical-device and receiver-side gates remain **DEVICE PENDING**; Phase 06 is **NOT STARTED**.

## Phase 06 — Production signing and Android App Bundle (current workstream)

Detailed record: [`Phase 06 production signing and AAB`](PHASE06_PRODUCTION_SIGNING_AND_AAB.md). Starting HEAD `6c30ecd40d3c877d76800bcd35478905253cc777`. Scoped to production signing architecture, release packaging configuration and local verification logic; preserves the agreed 11-phase roadmap order, Phases 01–05 evidence, global CI freeze, and all streaming/RTMP/overlay behaviour.

- [x] Complete INITIAL AUDIT and COMPLETE / PARTIAL / MISSING / BLOCKED gap matrix across app identity/version metadata, development signing, Gradle build types/flavors, APK/AAB packaging, AGP/Gradle/Kotlin/JDK pins, native ABI configuration, release workflows/attestation, signing documentation, accidental dev-signing risk and secret leakage paths.
- [x] Add env-only `signingConfigs["production"]` and a distinct non-debuggable `playRelease` build type (same application ID/version metadata, `matchingFallbacks = ["release"]`, no debug fallback); keep `debug` and development-signed `release` APK builds intact for existing workflows.
- [x] Add fail-closed `gradle.taskGraph.whenReady` guard: refuse development-signed `:app:bundleRelease`; require all four `MGS_PRODUCTION_*` environment variables and an absolute external keystore for `:app:*PlayRelease` tasks with non-secret errors.
- [x] Add `scripts/verify_play_signing.py` (source/secret audit, APK/AAB identity/certificate/ABI/SHA-256 checks with tool-absence BLOCKED reporting and secret redaction) and `scripts/test_play_signing_security.py` regression tests; document Play App Signing, upload-key generation/backup, env vars, local AAB build and verification in `docs/PHASE06_PRODUCTION_SIGNING_AND_AAB.md`.
- [x] Tracked v0.5.82 stream-cutoff incident follow-up separately in [`docs/STREAMING_INCIDENT_FOLLOWUP_0_5_82.md`](STREAMING_INCIDENT_FOLLOWUP_0_5_82.md) — no speculative streaming changes; evidence items assigned to streaming reliability workstreams and Phase 09 physical-device acceptance.
- [ ] Production signing execution, AAB generation, `bundletool`/`apksigner` package verification and 16 KB device checks are **BLOCKED** (no Android SDK/Gradle/bundletool locally; CI freeze). Google Play App Signing enrollment, upload-key creation and OAuth credential registration are **USER ACTION REQUIRED / UNVERIFIED**. Phase 05 and Phase 06 qualification remain pending; Phase 07 policy/privacy readiness is recorded below.

## Phase 07 — Google Play policy, Android permissions, privacy, disclosure and publication readiness (current workstream)

Detailed record: [`Phase 07 Google Play policy, privacy and publication readiness`](PHASE07_GOOGLE_PLAY_POLICY_PRIVACY_READINESS.md). Starting HEAD `edac7aed1975274b1ae240d98eb2bae2b4ce975f` read from live remote before edits. Scoped to current official Play/Android policy audit, source-level permission/privacy/data-flow inventory and narrow documented corrections; preserves Phases 01–06, the original 11-phase roadmap order, global CI freeze and all streaming/RTMP/overlay/OAuth/Accessibility functionality. **NOT a Play Store readiness certificate.**

- [x] Complete Stage 1 baseline (HEAD/worktree/PR), all 6 manifests, Gradle direct dependencies, runtime permission/consent/FGS/MediaProjection/Accessibility flows, credentials, OAuth/RTMP/Cloudflare destinations, diagnostics and local storage inventory.
- [x] Complete Stage 2 audit against current official Google Play/Android policy pages (14 policy areas with URL, requirement, result, evidence and MANDATORY / RECOMMENDATION / BEHAVIOR-DEPENDENT classification), including User Data, Data safety, prominent disclosure/consent, sensitive permissions & Accessibility API, foreground service types, MediaProjection, account deletion, target API (36), SDK requirements, ads and 16 KB native compatibility.
- [x] Deliver evidence-backed [`DATA_SAFETY_EVIDENCE_MATRIX.md`](DATA_SAFETY_EVIDENCE_MATRIX.md) distinguishing VERIFIED COLLECTED, VERIFIED SHARED, ON-DEVICE ONLY, NOT COLLECTED, UNKNOWN / UNVERIFIED and OWNER CONFIRMATION REQUIRED; no tokens, keys, private URLs or personal data disclosed.
- [x] Correct demonstrated disclosure defects (optional pipeline diagnostic recording and permission-name accuracy) in `ProductPages.kt` and `docs/privacy-policy.html`; add 3 focused source-only regression tests; deliver [`PRIVACY_POLICY_DRAFT.md`](PRIVACY_POLICY_DRAFT.md) with owner-action placeholders and no invented identity, address, email, retention promise or legal commitment.
- [x] Local-only validation: 17 focused privacy/permission tests OK; full Python discovery 396 with 387 passed, 0 failed and 9 **BLOCKED** (missing local JVM/Kotlin compiler); signing source audit/secret scan PASS; release-readiness source audit PASS; 982 Kotlin files / 0 duplicate imports; syntax and whitespace checks OK; CI **NOT RUN**.
- [ ] Public privacy-policy URL/contact, Play Console Data safety and Accessibility/FGS/sensitive-permission declarations, demonstration videos, SDK licence notices, legal review, merged-manifest/lint/16 KB/AAB verification, production upload key/Play App Signing and device acceptance remain **OWNER ACTION REQUIRED / BLOCKED / DEVICE PENDING**. Phase 08 native-library and 16 KB page-size compatibility is recorded below.

## Phase 08 — Native library and Android 16 KB page-size compatibility (final workstream)

Detailed record: [`Phase 08 native library and 16 KB compatibility`](PHASE08_NATIVE_16KB_COMPATIBILITY.md). Starting HEAD `d5f8fab2715cebbf3fa16c5efbb2a46b731cd71e` verified against live remote before edits. Scoped to evidence-based 16 KB compatibility (ELF `PT_LOAD`/`GNU_RELRO`, ZIP/APK/AAB alignment, AGP/NDK, ABI coverage and runtime loading), preserving Phases 01–07, all streaming/capture/encoding/audio/RTMP/multistream behavior, ABI coverage, the global CI freeze, and the Phase 06/07 qualification-pending gates. **No 16 KB PASS is claimed.**

- [x] Complete Stage 1 inventory: 0 in-repo `.so`/native archives/JNI/CMake/APK/AAB artifacts (ELF fields NOT APPLICABLE for in-repo files); RootEncoder 2.8.1 GitHub source tree has no native files, but **resolved published AARs are UNKNOWN / BLOCKED** (no Gradle/JDK/Android SDK; no access to JitPack/Maven artifact bodies). Historical Actions artifact metadata recorded; ZIP/log download `EOF`, so no packaged ELF/ABI evidence inspected locally.
- [x] Complete Stage 2 official-doc-backed classification ([Android Developers — Support 16 KB page sizes](https://developer.android.com/guide/practices/page-sizes)): confirmed `targetSdk = 36` applicability and AGP `8.13.2` ≥ 8.5.1 configuration PASS; 0 demonstrated in-repo FAILs; ELF `PT_LOAD`, `GNU_RELRO`, ZIP `zipalign -c -P 16 4`, AAB `PAGE_ALIGNMENT_16K`, SDK prebuilts and 16 KB runtime loading all **UNKNOWN / BLOCKED** until real artifacts/device testing.
- [x] Fix demonstrated static-verification gaps only (no speculative dependency upgrade, `.so` removal, ABI restriction or capture/encoding rewrite): expand `scripts/verify_native_pages.py` with official `GNU_RELRO` compliance, **uncompressed-only** ZIP data-offset alignment (16 KB for 64-bit `.so`, 4-byte for other uncompressed entries; compressed entries have no ZIP offset alignment requirement per official `zipalign` guidance), ABI/ELF class/machine checks and `SONAME`/build ID/`DT_NEEDED` extraction; add synthetic regression tests (13 total, including compressed-non-4-byte-offset and uncompressed-alignment cases); expand `<apk>.native-pages.json` evidence in `scripts/packaging_attestation.py` while preserving existing workflow keys.
- [x] Stage 4 packaging audit: no `externalNativeBuild`/NDK/CMake/prefab/`abiFilters`/`packagingOptions`/`extractNativeLibs`/`android:pageSizeCompat`; AGP 8.13.2 default uncompressed native-lib packaging retained; `bundletool dump config` `PAGE_ALIGNMENT_16K` expectation documented; runtime linker/page-size code NOT APPLICABLE in-repo, UNKNOWN in third-party binaries.
- [x] Local-only validation with exact tool versions: `python3 -m unittest discover -s scripts -p 'test_native_pages.py' -v` **13 OK** (synthetic fixtures); full Python discovery **404 with 395 passed, 0 failed, 9 BLOCKED** (absent local JVM/Kotlin compiler); host-libc `readelf -l -d -n` metadata cross-check agreed; `py_compile`, `bash -n`, `git diff --check`, signing/secret and release-readiness audits OK. No real Android `.so`, APK ZIP alignment, AAB, device/emulator or CI result claimed.
- [ ] Real packaged ELF/RELRO/ZIP/AAB inspection, `zipalign -c -P 16 -v 4`, `bundletool dump config` `PAGE_ALIGNMENT_16K`, resolved-dependency SDK 16 KB confirmation and 16 KB device/emulator runtime acceptance (`adb shell getconf PAGE_SIZE` = `16384`) remain **BLOCKED / DEVICE PENDING**. Phase 06 and Phase 07 qualification gates remain pending; Google Play readiness is **NOT** complete.

## Phase 09 — Physical-device acceptance implementation and test readiness (current workstream)

Detailed record: [`Phase 09 physical-device acceptance`](PHASE09_PHYSICAL_DEVICE_ACCEPTANCE.md). Starting HEAD `75e316db0047a811ffc9e670ab482971c743c3ea` verified against live remote before edits. Scoped to a complete acceptance matrix, telemetry audit, structured evidence tooling, the mandatory v0.5.82 cutoff regression and owner's later device checklist. **TEST-READINESS COMPLETE / PHYSICAL-DEVICE ACCEPTANCE `DEVICE PENDING`**; no physical-device, receiver, thermal, six-hour or 16 KB runtime PASS is claimed. CI freeze remains active.

- [x] Audit existing diagnostics (`PipelineRecording` schema 3, `DiagnosticsReport`, `PipelineEventHistory`, `StreamTelemetry`, `StreamSessionDiagnostics`, watchdog/health policies) and classify every required acceptance field as COMPLETE / PARTIAL / MISSING / BLOCKED / OWNER ACTION REQUIRED / DEVICE PENDING; no new continuous production monitoring, no production streaming changes, no ImageReader/Bitmap frame copy, no ABI or direct-GPU-path change.
- [x] Build `scripts/phase09_acceptance.py` (offline analysis of real exported telemetry, quantitative thresholds, v0.5.82 `admission_policy caps=30` / `DEGRADED→STALLED` correlation with `INSUFFICIENT_EVIDENCE` root-cause classification, recursive secret-refusal gate that never echoes URLs/keys/tokens, never emits a physical PASS) and blank `docs/phase09_device_checklist.template.json` (A1–G4, R1, T1–T2, P1; no invented device results).
- [x] Add 17 focused synthetic/source-guard tests (`scripts/test_phase09_acceptance.py`) covering short/non-contiguous duration honesty, redaction refusal, incident conservatism, CLI, template emptiness, watchdog/admission/redaction source contracts, direct-GPU/ABI preservation, and 8 boundary/negative threshold regressions (reconnects, encoded cadence, PSS growth, thermal status, stalled transitions, missing metrics, separate exports, aggregated failures).
- [x] Correct the demonstrated analyzer threshold defect: `COMPLETE` now requires a measured value satisfying the configured threshold; violations report `FAILED`; unavailable measurements remain `MISSING`/`PARTIAL` (never zero or a pass); separate exports are never summed as contiguous endurance proof; the 3600 s single-export cap is reported explicitly; `DEVICE PENDING` physical qualification is preserved.
- [x] Local-only validation: focused Phase 09 **17/17 OK**; full Python discovery **422 with 413 passed, 0 failed, 9 BLOCKED** (absent local JVM/Kotlin compiler); `verify_streaming_wiring` 21 OK, `verify_release_readiness` / signing source + secret audit PASS, `verify_rtmp_transport` OK, `check_duplicate_imports` 982 / 0, `py_compile`, `bash -n`, `git diff --check` OK. Only the explicitly authorized APK-only workflow was dispatched (first attempt run `51358943190` failed compiling pre-existing Phase 06 Gradle Kotlin DSL errors; fixed narrowly with `import java.io.File` and untyped `whenReady` lambda plus a source regression test; no APK produced by the failed run).
- [ ] All physical-device, receiver, audio-sync, network-impairment, thermal-endurance (30 min / 60 min / 2 h / 6 h), v0.5.82 physical reproduction and 16 KB runtime results remain **DEVICE PENDING / MISSING / OWNER ACTION REQUIRED** until the owner runs them after all planned implementation phases. Phase 06, Phase 07 and Phase 08 qualification gates remain pending. Phase 10 and Phase 11 are **NOT STARTED** (stop after Phase 09).

### Phase 03B final two-defect correction

Starting HEAD `c3760bb561c852870e0d994aa557ab019609da75`; all Phase 03A/03B video pipeline fixes and the four prior diagnostics corrections preserved. No CI dispatch, APK/AAB build, version bump or Play submission.

- [x] Make destination failure counters independent for all `MAX_DESTINATIONS` (8) stable destination slots with authoritative constant, no index clamping, and no reset on ordinary diagnostics publication.
- [x] Establish authoritative positive codec evidence generation in classic/shared `StreamBase.prepareVideo()` (and parallel `DisplayBase.prepareVideo()`) before encoder callbacks, with generation-fenced `diagnosticVideoFormat(generation)`/MIME/canvas, reset/reconfigure/stop/release fencing and unique probe generations.
- [x] Add focused regression tests (`DiagnosticEvidenceTest`, `ClassicCodecGenerationTest`, `PipelineRecordingCorrectionTest`) and repeat all local Python/source-level checks.
- [ ] Kotlin/JVM and Android compilation/tests **BLOCKED** (no local JVM/Kotlin/Gradle/Android SDK; CI freeze). Physical-device, receiver, thermal, six-hour and 16 KB runtime remain **DEVICE PENDING / MISSING**; no "video output fixed" or Phase 03B complete claim.

### Phase 03B final source closure (2026-12-15, on `7090f2d5`)

Detailed fresh post-implementation audit, second defect matrix, closure answers and acceptance procedure: [`PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT`](PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT.md).

- [x] Owner-scoped unified `VideoPipelineProbe` codec evidence with one monotonic allocator; immutable per-codec `BaseEncoder` callback fence; `StreamBase`/`DisplayBase`/`MultiRtmpStream`/`DualOutputEngine`/`OutputPipeline` generation cleanup and parameter-set gating across every prepare/reset/stop/release failure path.
- [x] Video-specific `DeliveryStats.lastVideoMs` + generation stall detection (video-only, audio-only, full), watchdog pruning, `activeSessionToken` failure counters, unified `SystemClock.elapsedRealtime()` socket clock; actual active-path rendering geometry (`OutputGlProgram` / `DirectSceneGlRenderer` / `NOT_AVAILABLE`).
- [x] New Android GPU/OES sharp-foreground-over-blurred-background instrumentation test and deterministic JVM ownership/stall/watchdog tests; recomputed upstream manifest hashes.
- [x] Local deterministic validation: framing 9/9, clarity 11/11, privacy 12/12, full Python discovery **442 / 433 passed / 0 failed / 9 BLOCKED**, manifests, signing/wiring/duplicate-import checks, `py_compile`, `git diff --check` PASS.
- [ ] `ANDROID QUALIFICATION` **BLOCKED** (no local JVM/Kotlin/Gradle/Android SDK; CI freeze). `PHYSICAL DEVICE` and `RECEIVER PLAYBACK` **PENDING / MISSING**; no Phase 03B full validation or "video output fixed" claim.

### Phase 03B final callback retirement race correction (on `a8326d7`)

- [x] Two-phase `CodecCallbackOwnership` execution lease fence and `BaseEncoder.stop()` retirement ordering close Race A (dispatch during `stopImp`) and Race B (in-flight downstream processing after retirement / `join(500)` timeout); all four async callbacks and synchronous drain re-check `isActive` before forwarding; G711 and replacement/reset/release lifecycle preserved.
- [x] Added actual-`BaseEncoder`-path instrumentation tests (`BaseEncoderCallbackRetirementTest`, 6 cases) and expanded JVM fence tests (`CodecCallbackOwnershipTest`, 9 cases); recomputed upstream manifest hashes; updated defect matrix D-A19 and Stage E closure in [`PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT`](PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT.md).
- [x] Local deterministic checks repeated and PASS (442 / 433 passed / 9 BLOCKED, framing/clarity/privacy/wiring/manifests/duplicate imports/`git diff --check`).
- [ ] New JVM and Android instrumentation tests **BLOCKED** locally (no JDK/Kotlin/Gradle/Android SDK; CI freeze); physical-device and receiver playback **PENDING / MISSING**.

### Phase 03B full lifecycle and race verification correction (on `40ad3dd`, 2026-12-15)

Targeted correction only at `40ad3ddbe8ac8b9a7a8469e1a9dfaf26176041a6`; preserves all prior Phase 03B work and history. Full defect matrix D-A20..D-A28 and behavioural test classification: [`PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT`](PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT.md#full-lifecycle-and-race-correction-on-40ad3dd--supersedes-the-40ad3dd-status-complete-claim-above).

- [x] `stopImp()` moved behind the callback execution boundary: `stop()` first calls `beginRetirement(codec)` then unblocks threads/queue WITHOUT destroying codec resources; `stopImp()`, `flush()`, `stop()` and `release()` run only after explicit `QUIESCENT` or deferred indefinite quiescence.
- [x] `awaitQuiescence()` now returns `QUIESCENT` / `TIMED_OUT` / `INTERRUPTED`; timeout/interruption and re-entrant stop fail closed to a single daemon deferred-cleanup thread, preserve interrupt status, report honest `getLastTeardownResult()`, and never release codecs under active operations. `join(500)`/`awaitTermination(500)` remain cleanup aids only.
- [x] Every synchronous codec operation (`dequeueInputBuffer`, `getInputBuffer(s)`, `queueInputBuffer`, `dequeueOutputBuffer`, `getOutputBuffer(s)`, `getOutputFormat`, `releaseOutputBuffer`) is covered by one drain-wide execution lease; new drains after retirement are rejected. All four async callbacks, `reloadCodec` recovery and `VideoEncoder.setParameters` paths are lease-fenced and generation-bound; downstream forwarding/recovery re-checks `isActive`.
- [x] Re-entrant callback-thread `stop()` defers teardown via `hasActiveExecution(Thread)`; concurrent lifecycle calls are serialized by `teardownLock` for exactly-once cleanup; replacement registration cannot be destroyed by stale deferred teardown.
- [x] `CodecCallbackOwnershipTest` (12 JVM cases) and `BaseEncoderCallbackRetirementTest` (16 Android instrumentation cases) expanded with deterministic entry, retirement-start and release/teardown observations, bounded timeouts, fail-closed quiescence, re-entrant stop and sync-dequeue races; upstream manifest hashes recomputed.
- [x] Local checks repeated: Python discovery 442 / 433 passed / 0 failed / 9 compiler-blocked, framing 9/9, clarity 11/11, privacy 12/12, streaming wiring 4/4 + 9 entrypoints, lineage 146+4 / 75+3, RTMP 68+8, scene engine 48+17, signing/duplicate-import/`py_compile`/`git diff --check` PASS. Workflow triggers inspected before push; no CI run.
- [ ] **Behavioural JVM and Android instrumentation suites BLOCKED / NOT EXECUTED** (no local JDK/Kotlin/Gradle/Android SDK; CI/workflow dispatch prohibited). `SOURCE`: **PARTIAL / IN PROGRESS** (earlier COMPLETE superseded); `ANDROID QUALIFICATION`: **BLOCKED / NOT RUN**; `PHYSICAL DEVICE` and `RECEIVER PLAYBACK`: **NOT RUN / PENDING**. No crisp/stable/continuous video-quality claim.

### Phase 03B final recovery / reset deadlock correction (on `ea28af6`, 2026-12-15)

Scoped correction of the recovery/reset circular wait; preserves all prior callback leases, fail-closed quiescence, deferred teardown, synchronous drain protection and generation fencing. Full defect matrix D-A29..D-A35 in [`PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT`](PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT.md#final-recovery--reset-deadlock-correction-on-ea28af6-2026-12-15).

- [x] Two-stage `reloadCodec`: Stage 1 validates and reserves recovery ownership for the exact failing codec/generation while holding a short execution lease; `endExecution` releases that lease before Stage 2; Stage 2 runs on one bounded daemon recovery owner with no lease, revalidates ownership/`stopEpoch`/`closed`, transfers teardown ownership and calls `reset()`/`stop()`.
- [x] Monotonic per-generation recovery reservation prevents stale recovery and repeated recovery from the same retired generation; replacement generation is registered before any callback/configure/start; old callbacks/formats/frames cannot contaminate the replacement.
- [x] `stopEpoch` + `closed` + `teardownClaimedByRecovery` serialize recovery against application stop/release; replacement prepared while stop/release won is torn down instead of resurrected; `BaseEncoder.release()` wired into `StreamBase.release()`/`DisplayBase.release()`.
- [x] `ensureRetirementSettled()` fails closed on re-entrant lease-holding callers; `stopForReset()` used by subclass reset/prepare-failure paths; preparation failure cleans partial codecs and reports honest `getLastRecoveryResult()`; synchronous drain failures reuse the existing drain thread instead of spawning unbounded recovery threads.
- [x] Added `BaseEncoderRecoveryLifecycleTest` (12 deterministic Android instrumentation cases) and 3 JVM fence cases; recomputed encoder/library upstream manifest hashes.
- [x] Local checks repeated: Python discovery 442 / 433 passed / 0 failed / 9 compiler-blocked, framing 9/9, clarity 11/11, privacy 12/12, wiring 4/4 + 9 entrypoints, lineage 145+5 / 75+3, RTMP 68+8, scene engine 48+17, signing/duplicate-import 995 / 0/`py_compile`/`git diff --check` PASS. Workflow triggers inspected before push; no CI run.
- [ ] Behavioural JVM and Android instrumentation suites **BLOCKED / NOT EXECUTED** locally (no JDK/Kotlin/Gradle/Android SDK; CI freeze). `SOURCE`: **PARTIAL / IN PROGRESS** (recovery deadlock closed in source; behavioural closure criteria unmet); `ANDROID QUALIFICATION`: **BLOCKED / NOT RUN**; `PHYSICAL DEVICE` and `RECEIVER PLAYBACK`: **NOT RUN / PENDING**. No crisp/stable/continuous video-quality claim.

### Phase 03B final source-closure correction (on `e655e23`, 2026-12-15)

Fresh full lifecycle audit and correction of B1–B4 plus D-A40/D-A41; full defect table in [`PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT`](PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT.md#final-source-closure-correction-on-e655e23-2026-12-15). Supersedes the `e655e23` claims regarding lock holding and recovery executor lifetime.

- [x] B1: separated teardown reservation from quiescence/executor waits; `teardownLock` held only for short state mutations, never across `awaitQuiescence`, `join(500)`, `awaitTermination(500)` or deferred cleanup; `stopForReset()` has no outer lock; finalization revalidates codec identity, post-generation, `stopEpoch` and ownership.
- [x] B2: fixed `BaseEncoderRecoveryLifecycleTest.kt` missing imports, made `RecoveryEncoder` `open`, verified overrides/visibility and added `finally` latch cleanup to blocking scenarios.
- [x] B3: corrected `recoveryDoesNotWaitOnDeferredCleanupHoldingItsLease()` to assert the real retirement contract (`owns == false`, `beginExecution == 0`, active lease protected, no premature release).
- [x] B4: explicit single-owner recovery executor lifecycle (`activeRecoveryTasks`, shutdown when idle, safe recreation under `teardownLock`, deterministic `RECOVERY_EXECUTOR_REJECTED`).
- [x] Fresh audit corrections: split `stopEpoch` (finalization) vs `recoveryEpoch` (recovery invalidation); `releaseUnpreparedCodec()` in `VideoEncoder`/`AudioEncoder` prepare catches prevents partial codec leaks; `ensureRetirementSettled()` waits on `teardownFinalizationLatch` before replacement registration.
- [x] Expanded deterministic tests: `BaseEncoderRecoveryLifecycleTest` 20 cases + `CodecCallbackOwnershipTest` 15 cases + `BaseEncoderCallbackRetirementTest` 16 cases; local Python/static checks repeated and PASS (442 / 433 passed / 9 compiler-blocked; framing/clarity/privacy/wiring/lineage/signing/duplicate-import/`git diff --check` PASS); workflow triggers inspected, no CI run.
- [ ] JVM and Android instrumentation **BLOCKED / NOT RUN** locally (no JDK/Kotlin/Gradle/Android SDK; CI freeze). `SOURCE`: **PARTIAL** (all known source defects corrected; behavioural qualification unmet); `JVM`: **BLOCKED / NOT RUN**; `ANDROID`: **BLOCKED / NOT RUN**; `PHYSICAL DEVICE` and `RECEIVER PLAYBACK`: **PENDING / NOT RUN**. No Phase 03B full qualification, crisp/stable/continuous broadcasting or release-ready claim.
- [x] Final recovery-ownership audit from `22483bf`: **CONFIRMED** real defect in `stopForReset()` (recovery pre-set `teardownInProgress` caused early return, skipping `beginRetirement`, quiescence, `stopImp` and release of the exact failing codec); deterministic case 21 added; **CORRECTED** by consuming the recovery claim once and executing teardown, plus `isRecoveryInvalidated()` abort of recovery resets after stop/release and duplicate-`stopImp` avoidance in failure cleanup; upstream manifest hashes and docs updated. Fresh full-phase source audit found no further demonstrated source defect. `SOURCE`: **CORRECTED / STATICALLY AUDITED**; `JVM`: **BLOCKED / NOT RUN**; `ANDROID`: **BLOCKED / NOT RUN**; `PHYSICAL DEVICE` and `RECEIVER PLAYBACK`: **PENDING / NOT RUN**. No behavioural/JVM/Android/device/receiver or crisp/stable/continuous broadcast claim.
