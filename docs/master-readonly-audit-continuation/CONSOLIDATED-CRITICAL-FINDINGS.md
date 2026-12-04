# Critical findings continuation

**Status: PARTIAL open register; finding count NOT completeness.** Original21 preserved. Refinements and new findings below distinguish proved source behavior from unverified runtime effects. No fixes made.

## Preliminary finding corrections

R08 applies directJAVA flag path, not automatically tunneledHTTPS; packagedcommon unverified. R13 same mic-manager class doesn't rule out OS accessibility policy; DSP/source also changes. R15 initialManual call unconditional, quota and modeinterrupt separate. R03/R04 shared4s vs dual10s, recovery differs. R10/R16 transition+blur highwater may exceed3targets illustration. R07 upstream graph exposes more transports/crypto but not resolved versions.

## C01 HIGH — shared route recomposes unchanged scene

Paths scene/ReferenceSceneSource.kt Session.tick:139–171, capture/OutputFrameClock.kt. Root: clock.take(now,true) after firstframe on every1–8ms tick irrespective capture/scene revision; ordinary single/shared native route. Potential avoidableCPU/GPU/battery at configuredFPS; movingBGMI legitimately changes. All tiers, resolution/FPS/effects-dependent. Repro static producer/programme previewoff, compare capture arrivals vs draws. Tests scheduler/revision/pixels/codec-repeat/receiver + matched physical A/B. Proposal event/deadline/cache exact pixels, preserve profile. Block claimed sustainable efficiency until measured/addressed; no actual temperature reduction asserted. RelatedR11 but distinct always-true production route previously missed.

## C02 MEDIUM — quota refund assertion unsupported

Paths direct/QuotaAccounting.kt settle/UNPROCESSED_REASONS, DirectStats.fetch, service pollDirectStatsOnce. Source asserts quota/rate rejection never billed/refunds full reservation; official table says every request incl invalid>=1, exact exceptions unestablished. Actual charging UNKNOWN, local guardrail/display may undercount retries; no paid-billing claim. All integrated users/tiers. Repro repeated fake403quota/429 vs reservation/session totals; ownerCloud exact usage needed. Proposal conservative unknown settlement+no autonomous quota retry. Block accurate quota/nohidden-call claims pending explicit contract or correction. Test all errors/unknown transport/manual across caller paths.

## C03 MEDIUM — active recorder cannot distinguish policy silence

Paths ProcessedMixAudioSource.kt isRunning/SafeMicrophoneManager and app/upstream encoder recording-config source scan. No AudioRecordingCallback/isClientSilenced integration found. Android can return silence while recorder running. Not proof S25 actually loses audio. All29+tiers, game/private source/route-dependent. Repro concurrent privacy-sensitive capture, inspect actual recording config+receiver. Tests silenced/unsilenced/device/effects/permission transitions + physical route/game. Proposal honest recording config state without bypass. Block universal commentary/concurrency claims, not permission removal.

## C04 HIGH — transport raw logs bypass central redaction

Paths local RtmpClient.kt:502,537,547, TcpTunneledSocket configureSocket, RtmpSender exceptions. Direct androidLog server descriptions/URLs/errors outside sanitizer. Actual secret leak NOT OBSERVED; malicious server can echo key-shaped canary. Impact endpoint/session/account data in logs/shared diagnostics depending capture; all tiers, source routes differ reachability. Repro controlled server description, inspect logcat/exports/UI/crash. Proposal bounded structured redacted logging. Release block confidential-data canary/security closure. No claim ordinary other apps freely read all logcat.

## C05 HIGH — false made-for-kids assertion inferred from gaming

Path direct/YouTubeDirectApi.kt insertBroadcast status body, MainActivity provisioning caller. selfDeclaredMadeForKids=false hardcoded; no per-broadcast input in reviewed chain. Gaming/interactive content doesn't establish every audience. All tiers using Direct create; potential provider/content representation/legal impact. Repro capture POST body across settings/fake transport, review actual audience UI. Proposal truthful explicit applicable choice/confirmation/preserve reused provider setting; no live change. Tests body/consent/reuse; owner content scope required. Block generalpurpose production create unless validly scoped/disclosed, not a proven actual channel violation.

## Hypotheses not promoted to defects

No proved H264softwarefallback, memoryleak, runaway retries, thermal safety violation, deadlock, exact CSD incident or maliciousSDK. Targeted evidence gates remainR03–05/R07/R17–20. No combine unknown failure modes into “fixed reliability.”19fieldCSV supplemental rows in CONTINUATION-FINDINGS.csv; original register unchanged. Full semantic review may reveal independent issues; don't invent findings to raise count.


## C06 HIGH — capture recovery can accept audio-only transmission

Paths capture/RtmpBroadcastService.kt:1939–1955, StreamCallbackRouter.kt:onNewBitrate, local RtmpSender bytesSendPerSecond for audio/video, pinned common BaseSender bitrateTask. Root: post-attach time latch+positive aggregate bitrate -> onFramesResumed -> capture ACTIVE, without capture-buffer generation witness. Source condition confirmed, device manifestation unobserved. Existing DeliveryHealth10sec video-starved presentation does not restore capture-interrupted phase. Repro fake shared worker with attach committed, no new video/capture, audio writes positive -> inspect state/banner; also retained texture forcedFPS case. All tiers shared recovery route; can misrepresent recovery and reactivate normal stall policy. Require captured-buffer epoch/sequence evidence, keep audio continuity and transport status separate. Test ordering/queued preattach callbacks/stale video/audio-only/real-frame/stop. Physical receiver/game test separately. Blocks fresh-capture recovery assurance; not claimed root cause of owner's original stall. No timeout extension/fake frames proposed.
