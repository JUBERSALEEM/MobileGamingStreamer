# YouTube startup incident after 0.5.73

## Evidence and limits

The phone screenshot reports outgoing RTMP bitrate, exact-bound ingest `active`, broadcast lifecycle `ready`, monitor disabled, and a rejected `live` transition (`invalidTransition`). The leading notification says LIVE despite API publication not being confirmed. This is not proof of decoded receiver video, and not the previous missing-first-capture-frame failure.

The screenshot does not prove why YouTube rejected that transition. In particular it does not prove an ended broadcast, a wrong stream key, healthy encoded video, or that recreating the event will help. No authenticated phone result has been fabricated.

## Concrete changes in 0.5.74 candidate

- MainActivity requests app-managed startup (`enableAutoStart=false`) for both single and dual sessions. Previously single output enabled auto-start while the service independently requested LIVE. Provisioning already selects only broadcasts whose stored auto-start setting matches the requested mode; existing opposite-mode events are not rebound. The API insert now rejects an explicitly contradictory returned startup mode before starting capture. Unstated is still unknown, not a fabricated mismatch.
- One `YouTubeLiveStartup` object belongs to each existing verification worker. It reads the exact broadcast and that broadcast's exact bound stream. It requests only a legal next transition from the read state. Monitor-disabled sessions never fall back to testing.
- Every transition outcome, including a rejected request and an ambiguous lost response, is immediately followed by a broadcast read. Only a read reporting `live` confirms publication; POST success and RTMP bitrate cannot.
- Same-state writes are separated by at least 30 seconds and capped at three, within the existing overall verification deadline. Terminal API rejections fail promptly. Auth rejection invalidates the cached token through the existing service auth supplier. Deadline and failed-attempt details retain observed lifecycle/reason without credentials, stream keys or URLs.
- Existing worker ownership is checked around network calls and before publishing. A stopped or superseded worker cannot publish confirmation. No additional thread, poller, hidden reprovisioning, restart, or sibling-stop behavior was added. Removed the unused duplicate transition worker.
- Overall Direct active/LIVE presentation now requires both underlying delivery state and YouTube confirmation. Notification replaces false LIVE bitrate headlines with confirmation pending/publication failed. RTMP counters remain delivery metrics, not receiver proof. Capture/reconnect/stop errors are not hidden by the new wording.

## Verification

Local targeted Kotlin compilation and tests: 225 passed, zero failed (27 test classes), including protocol/controller, provisioning, API, error handling, status and service wiring. This is not an Android or physical-device claim. The repository-wide legacy standalone harness cannot compile gRPC-generated/Compose-dependent files in this environment; the focused run excludes those unrelated main files, while normal Android CI remains required. Existing tests were not disabled in Android CI.

Protocol regressions include ready/active/invalidTransition; a transition racing a change to live; committed writes with lost responses; successful writes without live reads; transition-time completion; monitor-enabled testing-to-live; monitor-disabled no-testing; inactive/unbound ingest; bounded writes and budget refusal; auth and permission errors; and stop during read/write. Status tests cover the photographed false LIVE, subsequent bitrate callbacks after failure, API-confirmed promotion, and preservation of manual RTMP/capture/stop lines. Insert tests cover managed-mode request and explicit startup-mode contradiction.

117 Python source tests, Kotlin duplicate-import scan and release-readiness source audit also passed. First full Android run 46969256850 compiled production and ran 2,724 tests; 2,723 passed, with one new source-wiring test failing because its path assumed repository-root working directory instead of Gradle's app-module directory. Fixed that test to locate source from either directory; all 225 focused tests then passed from both directories. No test was removed and no APK was produced from the failing run. Full Android/native CI must pass on the exact corrected candidate before any APK is offered.

## Remaining acceptance gates

Phone YouTube publication, actual receiver video/audio, requested single and mixed orientation dual-output profiles, local preview/Scene features, baseline FPS comparison, 20–30 minute soak, reconnect, rotation and stopping one destination without destroying its sibling remain NOT VERIFIED. The candidate is not a claim that all live-streaming problems are resolved. Do not reuse the rejected 0.5.73 artifact as the replacement.

## Verified automated candidate: 0.5.74-debug / code 85

Corrected source: `59c7e0a86d12d25d7e26f244e822ba76bf5e136c`.

- Full Android workflow: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46970235469 — SUCCESS.
- App tests: 2,724 executed; Scene module: 222; transport module: 67; zero failures/errors/skips in each suite (publisher cross-checked executed XML counts).
- Android lint, APK package identity, pinned signing-key check and packaging attestation: PASS.
- API 34 emulator install/launch and native instrumentation: `OK (24 tests)`. Includes real independent projection startup in both mismatched orientations, real portrait/landscape projection, GPU composition, resize/retirement and compositor start/stop coverage. This is not an authenticated YouTube or physical-phone test.
- Publisher: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46972659655 — SUCCESS. Publishes the same APK; no rebuild.
- Release: https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/tag/v0.5.74-debug.824
- APK: https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.74-debug.824/MobileGamingStreamer-0.5.74-debug.apk
- APK bytes: 87,454,012.
- APK SHA-256: `d1dc516de4eea9fc89396d0fc86af5bdcf682147ab3b4cd676ce05040a048883`.
- Signing: repository-pinned development key; build verified APK signer equals that key's certificate. Same-lineage debug update, not a production signing claim.

Phone acceptance remains open. Install as an update (do not clear settings), use the app's GO LIVE provisioning and Entire screen consent with original output profiles, and confirm actual YouTube watch-page video/audio rather than the sender bitrate. If startup fails, export the existing phone-only pipeline recording with the failure so further changes are tied to the actual state. No resolution/FPS downgrade or feature disablement is prescribed.
