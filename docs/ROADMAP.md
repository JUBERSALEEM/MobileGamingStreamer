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
- [ ] Parity on all encoder profiles; full suite + perf pins green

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
- [ ] R5 — Canvas manipulation completion
- [ ] R6 — Layer Manager
- [ ] R7 — Source Picker and configuration
- [ ] R8 — Contextual Property Inspector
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
- [x] M3 bitrate safety: `BitratePolicy` per-profile min/default/max, prepare + on-the-fly clamps (service is the authority), guidance lines, manual step-down suggestion. No ABR (structure-pinned).
- [x] M4 encoder config: I-frame interval 1–4s (2s default) verified against RootEncoder 2.8.1 sources (`KEY_I_FRAME_INTERVAL`); profile/level deliberately stay at the library default (-1, documented in `EncoderConfig`); hardware H.264 mandatory; init failure keeps the "Try 720p30" guidance and fallback is now messaged + diagnosed.
- [x] M5 HDR: documented NO-GO — SDR only, nothing advertised (structure-pinned: no HDR string in any source).
- [x] M6 telemetry/recovery: measured sender drops + encoder/sender/network flags surfaced in the workspace health card; encoder-side drops do not exist in the library and are never fabricated; `changeVideoSource` seam analyzed (reauth keeps using it) with recommendation-only `SurfaceRecoveryPolicy` (no auto trigger).
- [x] M7 UI: extended video-profile card (gated resolution/FPS, manual bitrate + guidance, I-frame selector, health card, fallback messaging). No redesign; accounts/chat/scenes/overlays untouched.
- [x] M8 tests: 39 new JVM tests (harness 1239/0), repo scripts green. CI NOT RUN (awaiting authorization).
- [ ] M-device gate: on-device acceptance on the Galaxy S25 Ultra — per-profile matrix incl. fallback provocation, bitrate/I-frame selection, 2-hour stability, A/V sync, thermal behavior. REQUIRED; nothing above claims device verification.

### Phase N — PERFORMANCE & COMPATIBILITY (NOT STARTED)
- [ ] CPU/GPU/memory optimization.
- [ ] Battery consumption.
- [ ] Thermal management.
- [ ] Device compatibility.
- [ ] Background/lifecycle stability.
- [ ] Long-duration streaming tests.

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
- [ ] L-H2 YouTube sends have no rate gate (`ChatRateLimiter` is Twitch-only); rapid taps spend 20 units each to the day cap. Add a spacing gate.
- [x] L-H3 Stale privacy copy: fixed in `50e86f9` — in-app `PrivacyText`, `docs/privacy-policy.html`, and README now describe the real Google-authorization and Twitch device-code flows.
- [x] L-H4 Overlay misdirection: fixed in `50e86f9` — added the entry point (Settings → Accounts & Integrations) and repointed the overlay hint at it.
- [x] L-accounts hub (`50e86f9`): Settings → Accounts & Integrations page reusing the shared `ChatSessionManager` (no duplicate OAuth/token store/provider); YouTube connect/disconnect/reconnect + quota note, Twitch status + Client ID instructions + device code + disconnect, Coming Soon cards for Kick/Facebook Live that cannot start OAuth; 24 hub tests, harness 1200/0. Device OAuth still USER TEST REQUIRED.
- [x] L-research (`50e86f9`, `docs/INTEGRATIONS.md`): Kick (send yes, backendless read no — webhooks only) and Facebook Live (comments API, reviewed-app + Page tokens) documented as coming soon; TikTok LIVE and Rumble rejected (no public official chat API).
- [ ] L-H5 Copy/KDoc nits: "fresh code" prompts on the codeless YouTube flow (both surfaces); `insertMessage` KDoc "(50 units)" vs actual 20; `ChatDeviceAuth` KDoc still claims YouTube uses device flow.
- [ ] L-H6 `ChatSessionManager.elapsedMs()` returns wall clock, not monotonic; switch to an uptime clock.
- [ ] L-device gate (K9 track above): full on-device acceptance on the Galaxy S25 Ultra — YouTube link/receive/send/retry/unlink, Twitch link/round-trip, reconnect drill with RTMP continuity, quota/renewal long session. REQUIRED before Phase M.

### A–O status matrix
| Phase | Scope (source) | Status |
| A–G | Earlier planning; no statement in repo/history. Foundations present in tree (FEATURE_BASELINE.md, M0–M6). | PRESUMED COMPLETE — user to confirm |
| H | Scene ownership/architecture/layers/widgets (docs/H1–H10) | SHIPPED per repo history (not re-audited here) |
| I | Scene canvas (docs/PHASE_I_SCENE_CANVAS_DESIGN.md) | SHIPPED per repo history (not re-audited here) |
| J | Graphics/video/animation/transitions/hardening (docs/J1–J5) | SHIPPED per repo history (not re-audited here) |
| K | Scene Studio K1–K10 + R-track (above) | COMPLETE except K10 parity, R5–R8, R10b |
| L | Chat L1–L4b + OAuth correction (6caaaae) + accounts hub (50e86f9) | IMPLEMENTED — NOT device-verified; L-H2, L-H5, L-H6 + L-device open |
| M | VIDEO QUALITY (restored original, above) + M1–M8 engineering track | IMPLEMENTED — NOT device-verified; M-device gate open |
| N | PERFORMANCE & COMPATIBILITY (restored original, above) | NOT STARTED |
| O | FINAL INTEGRATION & RELEASE VALIDATION (restored original, above) | NOT STARTED — release only with explicit approval |
