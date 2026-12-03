# Follow-up: 15 FPS notification, preview pacing and avoidable monitor overhead

Status: exact-source Android build/full suites/lint/install/launch/native verification PASS. Physical heat, actual receiver FPS and sustained smoothness remain PENDING; no blanket performance acceptance claim.

## Starting identity and preservation

Remote/current intended checkpoint0f51b79. Sandbox HEAD initiallye1dc6cb with apparent large dirty tree due to old index/HEAD. After fetch ALL1,358 remote tracked blobs exactly matched workspace bytes (zero missing/different); reconciled index without writing working files and fast-forwarded ONLY current branch to0f51b79. Worktree clean afterward. No reset/clean/switch/force, no user bytes overwritten. Screenshot not copied into repository: unrelated personal notification/identifier content is unnecessary.

## What the screenshot establishes

App reports two publishing destinations, elapsed session and a local-monitor15FPS cap. It does NOT establish capture FPS, encoded FPS, receiver FPS, frame pacing, OS temperature or installed APK source. It also cannot establish whether game, preview or receiver looked below60FPS. Bitrate and API LIVE do not measure video cadence. The cap is preview-only in source; encoded profiles/audio are not changed by this policy. OS status4+ can immediately cap preview15; persistent severe/headroom pressure caps30. A retained15cap remains until120seconds of known cool evidence, so mild physical warmth alone cannot prove a policy defect.

## Confirmed defects, not presumed phone root causes

1. **Preview clock quantization.** `PreviewFrameClock` used last-accepted-time minimum gap. At60FPS budget and90Hz callback source, old PRODUCTION source admits450draws/10virtualseconds instead of600; at144Hz the same mechanism admits480. Phase-preserving clock now advances scheduled deadlines, rebases rate changes, handles clock rollback/reset and skips missed debt without bursts. Existing encoder OutputFrameClock is separate and unchanged. This is a preview admission fix, NOT proof of60encoded/receiverFPS or perfectly uniform cadence on non-divisible refresh rates.
2. **Misleading retained thermal warning.** Old text could continue saying pressure while current OS status2 no longer asserts pressure, because restriction is deliberately latched until known cool. New text distinguishes preview cap from streamFPS, current pressure from recovery/unavailable evidence. Safety thresholds,120s recovery and encoded/audio settings unchanged. Service refreshes notification on semantic budget/message changes, not only FPS-cap transitions; no new timer/thread/poll.
3. **Unnecessary hidden-preview work.** Every successful output composition entered four EGL-current queries even with NO local preview. New no-request/no-retained-view fast path avoids those queries while retaining old-view cleanup when detached. Stable capture metadata now checks equality BEFORE constructing Session each frame. These are source-level removed driver calls/allocations, NOT measured CPU/GPU/temperature savings. Renderer work for visible preview, scene animation and output independence retained.
4. **Thermal diagnosis gap.** Bounded user-initiated report now includes normalized forecast thermal headroom, sample age, observation age, forecast interval10s and fixed policy explanation. Missing values remain null, not zero; headroom is NOT Celsius. Existing5s/10min/120sample recording bounds and polling cadence unchanged. No endpoints or credentials added.

## Tests

- Existing policy assertions retained. Three new tests FAIL on archived0f51b79 production source: baseline5PASS/3FAIL, raw evidence/preview-followup/baseline-new-regressions.log. This includes90Hz preview600-target receiving450admissions.
- Changed actual pure production policies/tests:110PASS/0FAIL,14classes, including thermal caps15/30,60FPS admission on60/90/120/144Hz, cap changes/recovery, idle gaps, rollback/reset, honest retained-cap messaging.
- Wiring guards6PASS, including hidden-preview EGL fast path ordering and cleanup preservation. These are source guards, not native performance measurements.
- Android full suites/lint/package/signature/install/launch/native24rotation stress pending exact-source CI. Prior APK is not substituted.

## Remaining boundaries and device evidence

Raising actual preview admission from45/48toward60can INCREASE visible-preview work; no heat reduction claimed. Thermal protections remain. A blocked local-preview swap on parent GL context remains a potential shared boundary requiring device evidence, not solved by this clock change. Static-image/animated-media scheduling cannot be simplified without preserving animations. No bitrate/FPS/resolution cuts, fake frames, software encoding or priority changes.

Need owner to specify where below60is observed (local preview, game or receiver Stats for nerds), output resolution/FPS/scene per destination, and a bounded redacted pipeline recording with moving gameplay spanning warning/recovery. Compare CAPTURE_ACQUIRE, ENCODER_INPUT/ENCODED_VIDEO, sender frame progress and socket packet cadence separately; socket packets include protocol overhead and are NOT receiver decodedFPS. Record game/receiver skipped frames and AV independently. Controlled comparable sessions with preview open/closed are needed for CPU/thermal benefit; no device available to agent.

## Exact delivery and final verification

[Download new debug APK artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47148127962/artifacts/15747073371). Extract `candidate-evidence/MobileGamingStreamer-0.5.77-debug-ada42be51eab-debug.apk` (not the androidTest APK). Same-signed update; do not uninstall/clear settings merely to test.

- Exact source **ada42be51eabf520979536f458f59678e8eec4ac**, source tree `24f1ce89f83ffe638560625a9325dd13b4428cdb`.
- Version **0.5.77-debug / code88**, package `com.jubersaleem.mobilegamingstreamer.debug`.
- APK SHA256 **8140a6e5ae203892d61fa3f33b35bbb256bf8f78878d439186e517505aa70798**.
- Verified v2 signer certificate SHA256 **9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b**; signing unchanged.
- [CI47148127962 SUCCESS](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47148127962); independent binary-identity/count retrieval47148269062. JDK17/Gradle8.13; runner-reported build-start `2026-12-03T16:14:23Z` recorded verbatim.

| Gate | Exact result |
|---|---|
| Android compile/package/signature/package version |PASS|
| App full unit suite |2783tests/0fail/0error/0skip|
| Scene-engine full suite |231/0/0/0|
| RTMP transport full suite |67/0/0/0|
| Original chat20forced repetitions |80tests/0fail/0skip|
| Lint |PASS|
| Emulator install/launch Status:ok/live PID |PASS|
| Native instrumentation |7PASS/0FAIL/3hardware-capacity assumption skips|
| Local focused pure policies |110PASS/0FAIL|
| Local pipeline harness |214PASS/0FAIL|
| Wiring source guards |6PASS/0FAIL|

Native suite preserves24real capture rotations across static/moving fixtures and bounded EGL sibling/pixel tests. No claim that these native cases measure preview presentation smoothness or sustained codec throughput. Hardware1440p60 tests remain3assumption skips, NOT passes.

Scoped UNIT selections (overlap; not additional tests): EGL/render1097, capture resize/freshness14, encoder104, thermal18, AV89, RTMP isolation97; all0fail/0error/0skip. Exact selectors preserved in evidence/preview-followup/exact-identity-and-counts.json. Baseline new-regression failures remain preserved separately; none relabeled green.

No physical CPU/GPU/heat improvement measured here. Four unnecessary EGL driver queries and duplicate Session construction are removed on the no-monitor path, but no percentage savings claimed. Correct60FPS preview admission can increase visible-preview workload compared with the previous under-delivery; thermal safety remains active. The15FPS cap may still apply legitimately under Android thermal pressure/recovery, and its existence does NOT establish stream15FPS. Actual encoded/transmitted/receiver rates must be measured separately.

### Phone-only next evidence (no PC/ADB required)

Please identify WHERE below60is observed: local preview, game itself, or destination playback. In the new APK open **Diagnostics → Pipeline recording · phone only → START DIAGNOSTIC RECORDING**, return to moving gameplay with the same two-output profiles for3–5minutes spanning the warning/recovery, then stop and **SHARE JSON REPORT** (review before sharing). Recording continues with page closed and remains bounded to10minutes. Report includes requested per-output profiles, stage event windows, sender/socket progress, thermal status/headroom/sample ages; receiver FPS remains unavailable without receiver evidence. No keys/endpoints/pixels requested. Keep the installed APK source/hash distinct: many builds share0.5.77/code88.

### Final repository scope

Current branch unchanged; runtime/test source only inada42be. Subsequent documentation commit contains evidence/report changes, not a substituted APK. Root prior-delivery report/signing unchanged. Full source diff and final clean-tree/remote equality checked after push; final checkpoint given in delivery response. Broad deep-audit physical acceptance remains open, not completed by this preview follow-up.
