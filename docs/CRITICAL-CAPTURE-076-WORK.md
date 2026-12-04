# Critical capture / YouTube work in progress

## Source identity and safety

Working branch: arena/335c0c6e-mobilegamingstreamer. Starting HEAD: 4c26da8.
Known-good published source: 592cefac6c81288eb918d2a1f0b05a337ad90c39 (0.5.75 / 86).
Compared candidate: 7cdba514bb4cb7ab38850b7f3f521b9c2bb4d200 (0.5.76 / 87).
User subsequently authorized commit, push and CI. Candidate version recorded as 0.5.77 / versionCode 88; existing branch and work preserved. Exact-source Android verification follows.
Existing cosmetic work is preserved, with no additional theme work in this task.

## Findings, not a claimed device root cause

Every intervening commit was listed and production paths compared. Only 0929daf changes production scene model/editor behavior and versioning; 142500b is a debug probe experiment reverted by 7cdba51, with consent test diagnostics retained. Other commits are docs/render evidence. No production MediaProjection, FGS, EGL, codec, audio or RTMP implementation changes exist in that interval.

DualOutputEngine.kt SHA-256 is identical at baseline and failing candidate:
05e8991e8cf77b69bc1875eb30a893ca53f3128913635f6bf96d0c367fd22382.

This does NOT establish that scene changes cannot indirectly expose a lifecycle issue. It means an exact capture regression commit/root cause cannot yet be asserted. The installed failing APK identity and failing-session trace have not been supplied here; version strings alone do not establish its exact source/artifact identity.

Confirmed reporting defect: applyPendingCaptureSize resets hasLatchedFrame, and renderLoop applies the initial ten-second first-frame deadline again after resize. Thus a post-LIVE resize failure was incorrectly labeled initial startup failure. That path predates 0.5.76. Local change preserves the deadline and failure reporting, distinguishing CAPTURE_RESIZE_NO_FRAMES from CAPTURE_NO_FRAMES. It does not pretend to fix missing producer buffers or extend the timeout.

## Local implementation

- CaptureFrameGate / PipelineLifecycle: distinct initial and post-resize failure, regression test.
- DualOutputEngine: bounded lifecycle-edge events for projection handle attachment, EGL init failure, OES surface creation, VD attachment/failure, visibility changes, resize begin/applied, first latched frame / first frame after resize, latch errors, deadline and render-worker exceptions. Includes shared-source scope, source size, surface validity, arrival count/last-arrival timestamp, applicable EGL context/error and safe exception class. No per-frame handler posting, screenshots, endpoints or credentials. Existing detailed per-output Probe instrumentation retained.
- RtmpBroadcastService / StreamSessionDiagnostics: engine event timestamps captured before main-thread posting into existing bounded redacted session history; actual Android projection onStop recorded distinctly. Existing output state events remain output-specific.
- YouTubeLiveStartup: in liveStarting/testStarting, read only exact broadcast lifecycle (no useless ingest request or transition). Observe every 7.5s in these states, replacing two one-unit reads every 15s with one every 7.5s: same steady-state read quota rate, lower observation latency. Ready/testing still checks exact bound active ingest, follows monitor policy, and retains 15s cadence and bounded 30s write backoff. No additional worker, retry loop, resource recreation or false LIVE confirmation.
- Replay tests added for in-progress read counts, no transition writes, exact LIVE confirmation, and normal active-ingest prerequisite/cadence.

## Timing evidence

User's baseline: connect +2s; ready/inactive +3s; liveStarting +22s; authoritative LIVE +37s.
This does not expose the server's exact LIVE entry time. A 15s observation interval adds 0–15s observation delay plus request latency; new in-progress cadence bounds that interval to 7.5s plus request latency. This is a scheduling bound, NOT measured end-to-end speedup.
Corrected real-YouTube median/worst case: NOT MEASURED. No account/server/device session is available in this environment. Resource preparation/reuse is not changed without evidence that recreation is causing delay.

## Verification matrix

| Scenario | Current local patch status |
|---|---|
| Source Python checks | PASS: 117 |
| Kotlin duplicate imports / diff whitespace | PASS: 669 files / zero duplicates |
| Kotlin compile / new JVM tests / lint / packaging | BLOCKED pending exact-source CI |
| Native instrumentation, landscape/portrait/dual first frame | BLOCKED pending exact-source CI |
| Minimize after LIVE for 2min / restore / repeated cycles | BLOCKED: physical device required |
| Rotation / Activity and Surface recreation | BLOCKED for current patch |
| Single-output failure isolation / shared-source attribution | Existing contracts retained; current Android verification BLOCKED |
| YouTube repeated handshake median/worst case | BLOCKED: real authorized YouTube sessions required |
| Long stream / receiver delivery / sustained 60FPS pacing | BLOCKED: no physical/receiver measurement |
| Corrected installable APK | NOT BUILT; no substitute APK offered |

Prior run 46986056630 is successful for 7cdba51, NOT verification of this patch and NOT proof against the device incidents. This task is incomplete: capture root cause, architectural recovery correction and phone acceptance remain unproven. Do not label diagnostic changes as a capture fix.

## First candidate CI failure and correction

Run 46993492223 (41a02a4) failed scene-engine unit tests: 231 tests, one failure in the retained image Stretch regression test. A square/narrow FIT image has w<1, so the geometric full-width band heuristic missed its explicit IN_BAND intent. Corrected setFit to honor that intent; manual move/resize already clears it, preserving freehand authority. The failing assertion remains intact. This is a confirmed media-model defect, not the capture root cause. No APK from this failed run is deliverable.

## Delivery update

Final exact-source run 46994095593 and publisher 46996670194 succeeded for 4d22dc6, version 0.5.77-debug/code88. See [delivery report](CRITICAL-CAPTURE-077-DELIVERY.md) for APK identity, complete test counts, rerun disclosure and remaining blocked phone gates. Earlier pending/not-built rows above describe the implementation checkpoint, not final artifact availability. Capture root cause and physical acceptance remain unresolved.
