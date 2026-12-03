# Follow-up: 15 FPS notification, preview pacing and avoidable monitor overhead

Status: implementation and local regressions verified; exact-source Android/native CI pending. No physical heat or stream60FPS acceptance claim.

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
