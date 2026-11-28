# Play publication audit — phased execution ledger

Microphone fan-noise source upgrade and required listening matrix: [audio hardening](AUDIO_NOISE_HARDENING.md). Implemented but **not built or device-validated**; the build hold remains.


Status: IN PROGRESS. No new build or workflow is permitted until all planned code phases are applied and reviewed. Earlier successful APKs do not verify this patchset. Signing/AAB remain deferred by the owner's earlier instruction, not waived as release requirements.

## Review scope and limits

Inventory: 234 Kotlin production files at audit start, manifest/resources, Gradle dependencies/build and signing, workflow/release declarations, policy pages and test tooling. Risk-based code tracing covers capture/foreground startup, microphone/Accessibility, receiver IPC, token/secret storage, OAuth/unlink, TLS/HTTP, chat state retention, diagnostics, scene import/export and privacy controls. A file inventory is NOT a claim every line of every renderer has been manually reviewed. No physical device, Play Console, Cloud project or exact merged release artifact has been inspected this turn.

## Batches / gates

| Phase | Work | Initial status |
|---|---|---|
| 0 | Source inventory, trust boundaries, findings/data map and policy requirements | Recorded; inventory linked below |
| 1 | IPC and network trust: Android 10–12 receiver protection, Twitch TLS hostname validation | Source changes applied; runtime gate pending |
| 2 | Diagnostics minimization: redact before disk, strengthen patterns, explicit local deletion | Source changes applied; regression execution pending |
| 3 | Disconnect semantics and chat state: close Twitch transport, clear provider cache, avoid lost concurrent bus writes | Source changes applied; adversarial tests added, not executed |
| 4 | Privacy controls/disclosures, media/lifecycle boundary follow-up, retention map | Targeted source changes applied; coverage limitations below |
| 5 | Regression sources, source-only checks, external release evidence checklist, final review | Source checks passed; broader residual review open |
| 6 | Full Android tests/lint/build/device acceptance | HOLD — do not run until code phases complete; no automatic dispatch |

## Findings at intake

- **HIGH IPC-01:** MainActivity status receiver, FloatingControlService status receiver and broadcast command receiver use unrestricted legacy registerReceiver on API29–32. setPackage on outgoing intents is not sender authentication. An unrelated app could spoof status or controls there. Use app-specific signature permission on legacy receivers; keep NOT_EXPORTED on newer Android. Development signing key is public and remains a release blocker.
- **HIGH TLS-01:** TlsTwitchSocketFactory calls SSLSocket.startHandshake without explicit endpoint identification. Trust-chain validation alone is not sufficient hostname verification for a raw SSLSocket. Configure HTTPS endpoint identification before handshake.
- **HIGH AUTH-01:** Twitch unlink clears saved tokens and authState but does not stop its already-authenticated IRC socket. Stop/close before forgetting credentials, retain existing re-link capability. Provider-side revocation is a separate remaining obligation.
- **MEDIUM DATA-01:** ChatBus snapshot updates are volatile but read-modify-write operations are unsynchronized; provider threads can lose each other's changes. Provider unlink does not clear displayed messages/outbox/notes. Serialize mutations and clear only the unlinked provider's cache; do not reset the other platform.
- **HIGH LOG-01:** Crash breadcrumbs are persisted before redaction; render-time redaction cannot protect raw app-private entries or data read before report formatting. Redact before truncation/persistence and migrate on subsequent reads/writes.
- **MEDIUM LOG-02:** Crash redaction misses case-insensitive RTMP variants, some token/password assignments/JSON and general HTTP URLs. Streaming diagnostics omit Bearer headers. OutputPipeline logs unsanitized network failure reason.
- **MEDIUM UX-01:** A pending crash report can be dismissed, but stored breadcrumbs lack an explicit in-app deletion control. Add narrowly scoped clear-diagnostics action with confirmation, not a destructive whole-app reset.
- **MEDIUM FGS-01:** ScreenCaptureService (encoder test) promotes after old-resource release, consent-payload parsing and capture-owner refusal; inspect and fix promotion ordering separately before claiming lifecycle readiness. The production broadcast path already promotes early.
- **OPEN AUTH-02:** YouTube cold-start/silent-renew can accept late authorization after unlink unless guarded by a generation check; audit this separately. Existing tests do not prove every in-flight callback race is prevented.
- **OPEN MEDIA-01:** SceneExchange already caps import and strips unsafe imported URIs, but media loader/probe boundaries and exception log messages need broader artifact/device review. Preserve content-picker grants and avoid broad storage permissions.
- **OPEN POLICY-01:** In-app/HTML policies were corrected in prior pass, but legal hosting, owner contact, SDK/license inventory and Data safety choices require external verification. No developer account creation found; third-party unlink is not deletion of a Google/Twitch account or recording.
- **DEFERRED RELEASE-01:** release is still debug-key signed, workflow assembles APK not Play bundle. Explicitly deferred by owner. No Play-ready certification while these remain.

## Data flow map

| Data | Source → sink | Storage/control | Remaining evidence |
|---|---|---|---|
| Screen/app frames | Android consent → encoder → selected RTMP(S) provider | MediaProjection session; no app-owned stream archive observed | Device revocation/STOP and protected-surface tests |
| Mic/game audio | RECORD_AUDIO / selected mode → mixer → encoder/provider | In-memory queues; optional Accessibility-assisted manager | Device/OEM concurrency, mute/revoke behavior, policy declaration |
| Stream keys/Twitch token bundles | User/OAuth → endpoint and Keystore vault | AES-GCM, app-private ciphertext, backup disabled | Artifact/log audit, credential-removal tests |
| Google access token | Play authorization → Google API headers | Memory/cache, no app-pref persistence observed | Public client/signature registration, verification, in-flight unlink races |
| Chat names/text/timestamps | YouTube/Twitch → provider → shared ChatBus/UI | Bounded displayed ring; pending provider outboxes also require review | Unlink purge/reconnect, outgoing retention |
| Statistics/metadata | Google API/user → UI/shared prefs/Google | Local last readings; destination publication settings | Data safety purpose/transfer classification |
| Scene media/settings | Android document picker → URI references/import/export | Local prefs and user-selected export file | Persisted-grant release, export disclosure/license review |
| Crash/session diagnostics | Local errors/events → local prefs/logcat → optional copy/share | Bounded ring/report; no automatic developer upload observed | Redaction-at-rest, clear control, retention evidence |

## Policy references / external gates

- Foreground services must be user-beneficial, user-initiated/perceptible and stoppable; applicable manifest and Console declarations: https://support.google.com/googleplay/android-developer/answer/16559646 . Same source requires respecting other apps' FLAG_SECURE.
- Accessibility declaration, non-accessibility-tool prominent disclosure and affirmative consent: https://support.google.com/googleplay/android-developer/answer/10964491 . Do not set isAccessibilityTool=true merely to simplify review.
- User data / SDK obligations: https://support.google.com/googleplay/android-developer/answer/18265346?hl=en-GB_in . No operator backend does not automatically establish 'no data collected' on the Data safety form; evaluate applicable definitions/exemptions.
- Production OAuth scopes/verification, YouTube API terms, public privacy URL, a real private support/privacy contact and reviewer demonstrations remain owner/platform tasks. Never invent contact details or assert Console completion.
- Public developer keystore cannot be used as production security identity. Android App Signing/AAB work remains explicitly out of current implementation scope.

## Acceptance evidence still needed

Android 10/12 spoofed-broadcast negative tests; API34–36 capture revocation and FGS startup; real Twitch hostname mismatch/valid-chain checks; Google/Twitch unlink during blocked network calls; repeated provider reconnects; clear diagnostics while streaming; long-session thermal/memory behavior; consent readability at large fonts/landscape; microphone and audio permissions denied/revoked; platform demo videos and declarations. Unit/source tests are not substitutes.

## Batch 1 applied (source only)

- IPC-01: app-specific signature permission authenticates the three legacy receivers; API33+ NOT_EXPORTED behavior retained. Release-key isolation still required (debug key is public).
- TLS-01: HTTPS endpoint identification enabled before Twitch TLS handshake.
- AUTH-01 initial containment: Twitch unlink stops transport and clears provider outbox. Manager stops provider and clears its shared cache. In-flight link completion and callbacks after timed-out worker joins remain **open**, so this is not complete race-proof unlinking.
- DATA-01: ChatBus mutation methods synchronized; targeted provider cache deletion preserves the other platform. Added regression sources for targeted purge and concurrent message counts.
- LOG-01/02 initial containment: breadcrumbs scrubbed on append/encode/decode; crash secret matching handles mixed-case RTMP, HTTP URLs and quoted credential assignments. Streaming diagnostics now remove HTTP URLs/Bearer tokens. Output transport logs sanitize remote reasons and avoid raw exception messages. Breadcrumb append/persist synchronized.
- Added regression source for pre-persistence redaction (including old decoded entries). These Kotlin tests have **not been compiled or executed** under the no-build hold.

Source-only checks executed successfully: permission disclosure script (5), go-live feedback script (3), duplicate-import scan (448 main/test Kotlin files, zero duplicate imports), git diff --check. No Gradle, APK/AAB, emulator or workflow dispatch run.

Phase 1 initial edits applied, pending regression execution and device negative tests. Phases 2/3 partially applied; remaining work includes late OAuth/link callbacks, provider worker generation fences, deletion UI, remaining log sites and FGS test path. Phases 4/5 remain in progress. **Do not start a build on the basis of this batch alone.**


## Batch 2/3 — continued implementation, 25 November 2026

### Applied code changes

1. **Late authorization fencing:** YouTube cold-start/silent renewal installs grants under the same lock as unlink, checking an authorization generation. Interactive OAuth activity carries a disconnect ticket (retained through activity state saving), so an old consent result cannot overwrite an explicit later relink. Suppressed late denial/failure callbacks do not overwrite disconnected state. Twitch device-code issue, token-grant persistence and refresh persistence check the unlink generation.
2. **Worker/callback isolation:** Both provider loops reject superseded workers. A delayed Twitch connect is closed before login if its authorization/worker is obsolete, and an obsolete worker cannot close its replacement's socket. Manager-provided hosts fence every callback against a stop/unlink generation; invalidation happens before unlink/cleanup, preventing late network results from repopulating cleared messages/notes. Explicit stopped UI state is posted by the manager.
3. **Targeted Google revocation:** Unlink passes the token captured from the old grant to the token supplier instead of allowing a delayed thread to claim a later account's cached token. The supplier no longer silently authorizes an arbitrary fresh account merely to revoke it. Revoke POST does not follow redirects. Remote revocation is still best effort and not a guarantee of server-side removal while offline.
4. **Local deletion:** Settings → Privacy Policy has a confirmation-protected Clear local crash history action. It deletes only saved crash report/breadcrumb keys, updates pending UI state, reports success/failure, and leaves accounts/stream keys/scenes/broadcasts intact. In-app and hosted-source policies explain new events, Android logs and previously shared copies separately.
5. **Diagnostic capture lifecycle:** Diagnostic ScreenCaptureService promotes before cleanup/parsing/ownership refusal, stops old projection resources rather than forgetting the reference, fences old onStop callbacks and releases the ownership ticket after resource cleanup. No production capture/audio topology or overlay layout redesign.
6. **Media boundaries:** Image/video probe/player entry points now apply the existing local URI allowlist before framework loading. Image subsampling uses the longest edge with long arithmetic, preventing extreme-aspect images from bypassing sampling. Existing content/file/resource sources remain supported; no broad file permission added.
7. **Transport/logging:** Production HTTP transport rejects cleartext loopback by default; local mock-server tests explicitly opt in. Dual-output remote detail and media failure logs were reduced/sanitized. This is defense in depth, not a claim every possible platform/vendor exception contains no sensitive data.

### Regression sources and checks

Added/expanded Kotlin tests for unlink cache isolation, concurrent counts, late callbacks across restart, blocked cold-start authorization, late interactive result across relink, production cleartext refusal and breadcrumb redaction before persistence. Updated the manager host identity assertion to test actual callback behavior rather than require the now-intentionally-wrapped host object. Updated the revocation ordering source check to require the captured old token. No tests disabled.

Executed source-only checks: new privacy boundary script **8/8**, permission disclosure script **5/5**, go-live feedback script **3/3**, release-readiness declarations, duplicate imports **0 across 448 main/test files**, whitespace diff checks. Kotlin tests are **not compiled or run**. No Android build/workflow dispatched.

### Coverage and remaining work (not hidden behind a pass label)

[PLAY_SOURCE_INVENTORY.md](PLAY_SOURCE_INVENTORY.md) lists all production Kotlin files with content hashes. Whole-tree searches traced network/IPC entry points, permissions, credential persistence, URI loading and logging. Manual boundary review concentrated on manifest, MainActivity consent/import/permission paths, AppShell/legal wiring, ScreenCaptureService resource lifecycle, production service IPC/transport diagnostics, vault, HTTP/TLS, both chat providers/manager/bus/supplier, diagnostic ring/storage/report builders and scene import/load/probe/player boundaries. The renderer, mixer/DSP and all editor composables have **not** each received a full line-by-line review in this pass; do not label the entire repository exhaustively reviewed.

**Remaining source-review batch before lifting the build hold:** extended exception/log sites and provider stop/send retention; production capture/audio revoke paths; native/SDK license and packaged-library inventory design; review structural regression assumptions and all edited control flows. No speculative dependency upgrade without compatibility evidence. Signing/AAB remain explicitly deferred rather than implemented. The no-build hold remains active while this batch is open.

**External/runtime release blockers:** full enabled Android tests/lint and install verification after the hold, authenticated device unlink/relink/offline-revocation tests, Android 10–12 hostile broadcast negative tests, 16 KB binary/device evidence, microphone/Accessibility/OEM acceptance, public policy/private contact and Play/Google declarations. Updated root PLAY_STORE_READINESS.md separates these gates and removes stale WebView/version and blanket target-policy claims.

## Batch 4 — extended boundary and future artifact gate

- Reviewed production service early foreground promotion, RECORD_AUDIO preflight, projection-stop token routing, dual-output revoke stop, and terminal resource/foreground release. Existing user-consented reauthorization/continuity behavior was **not** replaced or removed. Device evidence remains mandatory, particularly for shared-source audio during projection interruption.
- Reduced raw exception/cause logging on production broadcast and dual-engine boundary failures to sanitized text plus exception type; crash-report stack collection remains separately redacted. Added OAuth-specific assignment regression sources for access_token, refresh_token and client_secret in session diagnostics. Existing pending crash reports migrate through the newer redactor on read; report/breadcrumb deletion and persistence use the same monitor.
- Added an adversarial Twitch regression source: a device-code response completing after unlink cannot re-arm linking. Added a YouTube interactive ticket test for unlink → relink → old activity result.
- Added `scripts/verify_native_pages.py` to inspect every packaged arm64-v8a/x86_64 ELF PT_LOAD alignment and offset congruence. Future packaging attestation now checks this and uses `zipalign -c -P 16 4`. **No APK was inspected and no alignment success is claimed.** If an SDK packages incompatible native code, the future gate must fail; investigate/update the actual offending dependency rather than disabling this gate.
- Four synthetic native-parser regressions passed. Source-only totals now **20 Python test cases passed** (8 privacy + 5 disclosures + 3 go-live + 4 native parser), declarations passed, zero duplicate imports, edited Python parser sanity passed, diff whitespace passed. These do not execute Kotlin/Android or prove the final merged manifest/dependency graph.

### Batch status at this checkpoint

The planned targeted code batches (IPC/TLS, credential/cache lifecycle, diagnostics/deletion, local-media boundaries and diagnostic foreground/resource handling) have implementations and regression sources. Extended whole-repo manual review and the unresolved dependency/license/actual-artifact evidence remain open; the inventory is deliberately not marked as exhaustive manual review. No approval, signing, AAB, authenticated device result or compatibility result has been fabricated. Build hold remains in effect at this checkpoint; do not dispatch an APK just because the source scripts pass.

## Multistream and code-side release gate follow-up

Request: apply code-enforceable release gates, specify device tests, and professionally cross-check multistream without removing working features. Build hold retained.

### Source findings and fixes

| Finding | Applied containment / regression source |
|---|---|
| Independent reconnect watchdog stopped at handshake, not media delivery | CONNECTED now has a media deadline; LIVE cancels it. Timeout vs media race is resolved under stateLock; a repeated handshake cannot reset the retry budget. Added a pure-model JUnit case preserving the live sibling. |
| First transport could send before connect / without the reconnect keyframe gate | First connection starts suspended and awaiting a keyframe. Send captures the permitted client/generation; stale frames cannot select a replacement client mid-send. |
| AAC declaration hard-coded to 48 kHz, potentially differing from engine settings | Pass engine sample rate into each pipeline, declare AAC before connect, retain the existing single shared audio encoder. |
| Audio iterated mutable pipeline list during other-thread mutations | Snapshot iteration plus independent buffer cursor/BufferInfo for each pipeline. RootEncoder 2.8.1 BaseSender deep-copies packet bytes; packet memory sharing is not itself proof of a bug. |
| stopPipeline moved a context current on the renderer to an arbitrary caller | Caller marks/suspends only; render thread retires terminal EGL surfaces between frame passes. Slow codec/socket release is handed off instead of blocking the healthy renderer. |
| Timed teardown join assumed the GL owner exited; startup timeout made same assumption | Worker detaches EGL in finally; background teardown joins before migrating/destroying context. Setup exceptions release startup waiter. Late setup/registration/audio are fenced or joined before cleanup. A hung vendor driver remains a device-risk, not something concurrent EGL destruction safely solves. |
| Failed GL bind/swap/capture latch could silently freeze a supposedly live feed | Output-scoped GL failure becomes explicit failure; lost capture is session-scoped. Encoder-start failure releases partial pipeline resources; release is idempotent and continues cleanup after release exceptions. |
| Shared outputs #3+ could register after codec/audio metadata was emitted | Cache metadata/codec choices and replay them before registration, under the same monitor as metadata publication. Preserve shared encoder/capture and existing frame fan-out. Accept only actual rtmp:// or rtmps:// schemes at engine entry points. |

### Code-side publication evidence

- Accessibility XML explicitly declares `isAccessibilityTool=false`; content retrieval remains false and functionality preserved. This does NOT constitute a Play declaration submission or approval.
- APK workflow source-check step now includes the privacy/multistream/native parser regression scripts. No workflow dispatched and no automatic trigger broadened.
- Future packaging attestation writes `NATIVE_PAGES.json` into the support bundle: exact APK hash/size, source SHA, all packaged native library paths/ABIs/sizes/hashes, ELF64 alignment errors and an explicit unexecuted runtime-test marker. Existing fail-closed ZIP/ELF alignment checks retained. Tested only on synthetic fixtures this turn; no actual APK was examined.
- GitHub Pages settings lookup returned HTTP403 (integration permission limitation). No hosting status, public reachability or hosting change is asserted. Console/OAuth approvals and a private owner contact cannot be truthfully implemented as local Kotlin flags.

### Evidence / current limits

`docs/PLAY_DEVICE_MULTISTREAM_ACCEPTANCE.md` supplies 14 multistream cases, audio submatrix, 10 privacy/lifecycle cases, exact-artifact/16 KB commands and declaration/demo/hosting instructions. All device cases are NOT RUN for this patch. RootEncoder 2.8.1 source inspected via GitHub: common/base/BaseSender.kt, common/Extensions.kt and rtmp/rtmp/RtmpClient.kt; dependency source inspection is not binary provenance evidence.

Executed source/parser checks: **31 Python cases** (9 multistream, 9 privacy, 5 native parser/inventory, 5 disclosures, 3 go-live), release declarations, duplicate imports (0 across 448 Kotlin main/test files), edited Python syntax and git diff whitespace. New/changed Kotlin source and model test remain uncompiled/unexecuted. No Android build, emulator, physical device test, AAB/signing change, Play/Cloud submission, or policy publication performed. Multistream has concrete source fixes, not a blanket device-working certification.
