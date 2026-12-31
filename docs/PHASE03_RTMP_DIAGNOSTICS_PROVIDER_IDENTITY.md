# Phase 03 — RTMP diagnostics, failure classification and provider identity

Date: 2026-12-15 (UTC)
Branch: `arena/5d8f3871-mobilegamingstreamer`
Starting SHA (and current HEAD): `5e2442363f0a3c4fe1580be11fe25fd651fbe340` (Phase 02 evidence commit; its qualified source SHA `7bc0b164c91612b44448b6bbde8365768615f1bc` passed `verify_only` #921 and non-publishing `release_verification_only` #922).

> Scope boundary: this is the Phase 03 follow-up workstream. It is distinct from the historical Phase 3 (destination assignment and integration) row in `MASTER_PHASE_EXECUTION_STATUS.md` and does not modify Phase 01/Phase 02 documentation or their open device gates. No CI workflow, release, APK publication, or Google Play submission was performed.

## Status matrix

| Area | Status |
|---|---|
| Provider identity & DNS normalization (implementation) | **COMPLETE** |
| Diagnostic redaction across recorded details & crash reports (implementation) | **COMPLETE** |
| Transport failure classification & recovery guidance (implementation) | **COMPLETE** |
| Kotlin compilation (changed production + changed/focused test sources, local harness) | **TESTED — PASS** (169 production + 141 test sources compiled; 143 test classes, 1,224 tests, 0 failed) |
| Broader local JVM harnesses (Python-invoked) | **TESTED — PASS** (304 Python tests + 8 nested Kotlin harnesses = 800 Kotlin tests, 0 failed; 1 unrelated nested harness blocked by reconstructed local toolchain) |
| Android build / Gradle / Robolectric / Android lint | **NOT VERIFIED** (no Gradle/Android SDK in this sandbox; CI frozen) |
| Physical device / emulator instrumentation | **NOT VERIFIED** |
| Provider ingest / receiver playback / long-session thermal | **NOT VERIFIED** |
| CI qualification of these Phase 03 changes | **BLOCKED — global CI freeze** (Phase 02 #921/#922 evidence preserved unchanged) |

Local toolchain established for real Kotlin validation inside the git-ignored `.cache/` directory (no repository dependencies or build files changed): Temurin JRE `25.0.5.1` via `jdk4py` wheel (PyPI SHA-verified metadata) and official Kotlin compiler `2.2.20` via npm `kotlin-compiler@2.2.20` (tarball SHA-1 `a793e1a490286286ed844bfc863eaa5ee2f4ba20` matched registry metadata). This is a pure-Kotlin/JVM harness toolchain, **not** an Android build.

## Demonstrated defects and fixes

1. **Preset ID could claim a branded provider without a provider endpoint.** `RtmpProviderResolver.forPreset(presetId, serverUrl)` mapped fixed preset IDs to branded identities when the server URL was blank, although the Kick/TikTok/Instagram presets explicitly require an account-issued host. Replaced with `RtmpProviderResolver.fromPresetEndpoint(serverUrl)` in `AetherSettingsPage.kt` and `RtmpPlatformPicker.kt`, and removed the preset-ID table. Hostless YouTube Direct still resolves via `forDestination(CustomDestinationPolicy.YOUTUBE_ID, null)`, the deliberate app-owned provisioning exception.
2. **Provider host matching lacked DNS normalization.** Added removal of exactly one DNS root dot and strict ASCII DNS label validation (1–63 chars per label, alphanumeric edges, `-` interior, total ≤ 253) before suffix matching in `RtmpProviderIdentity.kt`. IP literals and IDN lookalikes remain generic RTMP. Added lookalike/malformed-host and regional-host assertions to `RtmpProviderIdentityTest.kt`.
3. **Diagnostic redaction missed credential headers, tunneled schemes and additional secret fields.** Extended `sanitizeDiagnosticText` in `StreamSessionDiagnostics.kt` to cover `rtmp(?:s|ts|t)?://`, `Authorization`/`Proxy-Authorization`/`Cookie`/`Set-Cookie`/`x-*-key|token|secret|auth|credential` headers, `signature`/`sig`/`session_id`/session-token assignments, plus a negative lookahead so `<redacted>` is never rewritten into `key=<redacted>`. Extended `StreamSessionDiagnosticsTest.kt`.
4. **Second diagnostic path (crash reporter) had a narrower redactor.** `CrashReportFormat.redact` in `diagnostics/CrashReporter.kt`, used by `CrashBreadcrumbs` and `CrashCapture` for user-visible/logged crash reports, did not recognize RTMPT/RTMPTS URLs, credential headers, or `signature`/`sig`/`session_id`/generic `key=` assignments. Extended it while preserving its existing `scheme://<redacted>` output shape, and added `redactCoversTunneledUrlsCredentialHeadersAndAdditionalSecrets` plus double-redaction stability checks to `CrashReporterTest.kt`.
5. **App recovery collapsed transport-specific fixed failure codes.** Added `DNS_LOOKUP_FAILED`, `TRANSPORT_TIMEOUT`, and `TLS_NEGOTIATION_FAILED` to `FailureReason` with truthful `describe()`/`recovery()` text, bounded recoverability, `TLS_VALIDATION_FAILED at ...` mapping (terminal), and `EncoderRecoveryPolicy.classify` mappings (network for DNS/timeout; unknown/non-encoder for TLS negotiation). Updated `OutputReconnectTest.kt` and `EncoderRecoveryPolicyTest.kt`. No URL, key, or token appears in any new user-facing string.

## Section 3 — Provider identity audit

All production identity callers were inspected:

| Surface | Source of identity | Result |
|---|---|---|
| Settings destination cards, add/edit RTMP sheets | `forDestination(dest.id, record?.serverUrl)` / `fromServerUrl(url)` / `forDestination(record.id, url)` in `AetherSettingsPage.kt` | Host-derived; editable display name never used |
| Platform preset chips & `RtmpPlatformPicker` | `fromPresetEndpoint(preset.serverUrl)` | Host-derived; hostless presets render generic RTMP |
| Stream destination rows (`MainActivity.kt`, `StreamControlCentre.kt`) | `forDestination(CustomDestinationPolicy.YOUTUBE_ID, null)` for YouTube Direct; `forDestination(custom.id, custom.serverUrl)` for custom rows | Provisioning-ID exception + host-derived custom rows |
| Service output statuses & status broadcast (`RtmpBroadcastService.kt`) | `fromServerUrl` for primary, secondary, dual and extra outputs | Host-derived |
| Floating overlay destination rows (`ArcDestinationListView.kt`) | `status.providerIdentity` decoded from `OutputStatusCodec` | Host-derived, round-tripped |
| Built-in platform settings cards (`DestinationSettingsPage.kt`) | Fixed enum values for built-in YouTube/Facebook/Twitch rows, generic for custom | No editable-name derivation |

Provider domain coverage: YouTube (`youtube.com`, `youtube-nocookie.com`), Twitch (`twitch.tv`, `ttvnw.net`, `jtvnw.net`, `live-video.net`), TikTok (`tiktok.com`, `tiktokcdn.com`, `tiktokcdn-us.com`, `tiktokv.com`), Facebook (`facebook.com`, `fbcdn.net`), Instagram (`instagram.com`, `cdninstagram.com`), Kick (`kick.com`); anything else is `GENERIC_RTMP`. Normalization strips one trailing DNS dot, rejects multi-dot/host-looking/underscore-leading/IPv6/IDN hosts, and uses exact or dot-delimited suffix matching (`twitch.tv.attacker.example` stays generic). No duplicate provider detection system was introduced.

### Platform icon audit

All seven `RtmpProviderIdentity` values map one-to-one in `ProviderMarks.kt` (`ProviderMarkAssets`) to distinct, valid 24dp VectorDrawable XML files (`ic_provider_{youtube,twitch,facebook,tiktok,instagram,kick,rtmp}.xml`), distinct accessible names, and distinct contrast colors. `ArcDestinationListView` uses the same asset/background/accessibility mapping; no missing or mismatched mark was found.

## Section 4 — Diagnostic redaction audit

- `StreamSessionDiagnostics.record` sanitizes every recorded detail via `sanitizeDiagnosticText`, covering RTMP/RTMPS/RTMPT/RTMPTS and HTTP(S) URLs (query parameters included), credential headers, Bearer tokens, and key/password/secret/token/signature/session assignments.
- `OutputStatusCodec` sanitizes both encoded detail fields and legacy display lines through the same function (version `os1`, payload cap 64,000 chars, detail cap 4,043 chars).
- `DiagnosticsReport.safe` passes all free-text fields through `sanitizeDiagnosticText`; destination inputs are key-free by construction.
- `CrashReportFormat.redact` (now extended) protects crash breadcrumbs, crash reports, and migrated legacy crash lines.
- `PipelineRecording` exports numeric/enum data only; its allowlisted states never include endpoint strings or exception text.
- Idempotence: `<redacted>` and `scheme://<redacted>` placeholders are preserved without double-redaction (pinned for both sanitizers).

## Section 5 — Failure classification audit

`RtmpConnectionFailure.safeMessage` emits fixed codes (no exception or URL text) for `TLS_VALIDATION`, `TLS_NEGOTIATION`, `DNS`, `TIMEOUT`, `TRANSPORT`, and `INTERNAL` at the current `DeliveryStats.Stage`. `RtmpSender` write failures and `RtmpClient` handshake/read/tunnel failures all route through this function; remote disconnect calls `onDisconnect()`, auth rejection calls `onAuthError()`.

Mapping through `FailureReason.fromRtmpConnectionFailure` and `OutputReconnectPolicy.decide`:
- `TLS_CERTIFICATE_HOSTNAME_VALIDATION_FAILED at ...` and `TLS_VALIDATION_FAILED at ...` → `TLS_VALIDATION_FAILED`, **terminal** (`isRecoverable = false`, `GiveUp`); recovery text says to check endpoint/certificate and never recommends downgrade.
- `TLS_DOWNGRADE_BLOCKED`, `INVALID_ENDPOINT`, `RTMP server rejected a command`, permanent `NetConnection.Connect.Rejected` / `NetStream.Publish.{BadName,Denied,Rejected}` → terminal.
- `DNS_LOOKUP_FAILED`, `TRANSPORT_TIMEOUT`, `TLS_NEGOTIATION_FAILED`, `TRANSPORT_FAILED`, `No response from server`, ambiguous server status drops (e.g. `NetStream.Publish.Failed`) → bounded, output-scoped retry within the 5-attempt budget.
- `onAuthError()` → `AUTH_REFUSED` (terminal, guidance says check stream key without echoing it); `onDisconnect()` → `TRANSPORT_FAILED` (recoverable).
- Unknown/unclassified fixed codes (e.g. `RTMP_INTERNAL_FAILURE at ...`) intentionally remain `TRANSPORT_FAILED` per Phase 02's conservative retry policy; no Phase 02 behavior was reopened.

Production execution path: `OutputPipeline.gatedChecker` classifies before generation-fenced `onTransportLost`, `DualOutputEngine.transportLost` consults `OutputReconnectPolicy.decide` under the state lock and fences by transport generation, leaving sibling outputs independent. `EncoderRecoveryPolicy.isRecoverable` / `refusalReason` are used by `DualOutputEngine.recordFailureCategory` and codec-init failure logging; `EncoderRecoveryPolicy.classify` encodes the decision contract pinned by `EncoderRecoveryPolicyTest` (network/capture/auth/thermal/unknown categories never trigger encoder replacement). TLS identity validation remains terminal and cannot downgrade because `RtmpEndpointPolicy.permitsReconnect` forbids secure→plaintext retry.

## Section 6 — STOPPED-state investigation

The prior "published-state allowlist omits STOPPED" observation was **inaccurate on this source**. `PipelineRecording.publish` allowlists `"IDLE", "CONNECTING", "LIVE", "RECONNECTING", "FAILED", "STOPPED", "DEGRADED"`, `OutputAggregate.OutputState` declares `STOPPED`, and `DiagnosticOutputState` declares `STOPPED`. Service status rows are produced by `DeliveryHealth.present(...).state.name`, so a `STOPPED` output is preserved in both the sampled JSON `state` field and `OUTPUT_STATE_CHANGED` history (`DiagnosticOutputState.STOPPED`); no UI or lifecycle misclassification is demonstrated. **No change made**, per the instruction not to expand scope on speculation.

## Sections 7 & 12 — Validation evidence (actual Kotlin vs Python)

| Check | Actual result |
|---|---|
| Kotlin compiler smoke (`kotlinc 2.2.20` + Temurin 25) | **PASS** |
| `python3 -B tools/jvm-harness/run-pipeline.py` (repository's 135-class capture harness) | **PASS — 1,078 passed, 0 failed** (2 pre-existing non-fatal warnings) |
| Comprehensive focused Kotlin compile + run (169 production + 141 test sources: provider identity, sanitizer, reconnect/failure classification, RTMP transport policy/failure, endpoint/URL validation, multistream isolation & generation fencing, session/media health, crash reporter) | **PASS — 143 test classes, 1,224 passed, 0 failed** (2 pre-existing non-fatal warnings) |
| `CrashReporterTest` standalone compile + run after redaction extension | **PASS — 11 passed, 0 failed** |
| `python3 -B -m unittest discover -s scripts -p 'test_*.py'` (excluding one unrelated toolchain-blocked module, see below) | **PASS — 304 Python tests + 8 nested Kotlin harnesses (55 + 386 + 55 + 32 + 2 + 11 + 122 + 137 = 800 Kotlin tests), 0 failures/errors** |
| `scripts/test_audio_learning_context.py` | **BLOCKED by reconstructed local toolchain** — `AdaptiveWorkloadStore.kt` imports `kotlinx.coroutines.flow`, which was bundled in the original (unavailable) fat kernel jar; our local compiler classpath has no `kotlinx-coroutines-core-jvm` jar. Unrelated to Phase 03 changes; no repo dependency was added to work around it. |
| `python3 scripts/verify_rtmp_transport.py` | **PASS** — RTMP 2.8.1 `cca548ab`: 69 exact + 7 adaptations verified; application health helper separately tested |
| `python3 scripts/check_duplicate_imports.py` | **PASS** — 978 Kotlin files, 0 duplicate imports |
| `git diff --check` | **PASS** |
| Android/Gradle build, Android lint, CI workflows, device/provider/receiver | **NOT RUN / NOT VERIFIED** |

Python-equivalent sanitizer checks are **not** substituted for Kotlin results: the real `StreamSessionDiagnosticsTest.kt` and `CrashReporterTest.kt` compiled and passed on the JVM.

## Files changed in this workstream

- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/RtmpProviderIdentity.kt`, `AetherSettingsPage.kt`, `RtmpPlatformPicker.kt`; `app/src/test/java/com/jubersaleem/mobilegamingstreamer/destinations/RtmpProviderIdentityTest.kt`.
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StreamSessionDiagnostics.kt`; `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/StreamSessionDiagnosticsTest.kt`.
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CrashReporter.kt`; `app/src/test/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CrashReporterTest.kt`.
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/PipelineLifecycle.kt`, `EncoderRecoveryPolicy.kt`; `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/OutputReconnectTest.kt`, `EncoderRecoveryPolicyTest.kt`.
- `docs/PHASE03_RTMP_DIAGNOSTICS_PROVIDER_IDENTITY.md`, `docs/ROADMAP.md`.

## Remaining blockers

- No Gradle/Android SDK/Robolectric tooling is available locally; CI is frozen, so production/instrumentation Gradle compilation, Android lint, and CI qualification of these Phase 03 changes remain **PENDING**.
- One unrelated local Python-invoked Kotlin harness (`test_audio_learning_context`) needs `kotlinx-coroutines-core-jvm` in the reconstructed `.cache` toolchain.
- Device/emulator instrumentation, real provider ingest, receiver playback, and long-session/thermal validation remain **NOT VERIFIED** (unchanged from Phase 02).
