# Capture and resize: causal trace and unknowns

## Production chain
`RtmpBroadcastService` obtains a legitimate MediaProjection and registers stop handling; `DualOutputEngine.start` registers API34 content-size callback before creating its one VD. EGL owner creates OES texture, SurfaceTexture, Surface and VD. A dedicated capture-events HandlerThread only signals arrivals. EGL owner alone calls updateTexImage/getTransformMatrix and composes.

API34+ resize requester: Android `onCapturedContentResize`, publishing valid dimensions to CaptureSizeMailbox. Earlier versions: service configuration change reads display metrics. API34 service intentionally does NOT overwrite selected-app dimensions with display metrics. Same-size requests are no-ops; mailbox coalesces newest size.

Applied resize: clear latched flag/pending notification BEFORE changes; setDefaultBufferSize then VD.resize; update source geometry; invalidate pending output mailbox epochs and recompute placements. Same SurfaceTexture/Surface/VD remain attached: there is NO replacement endpoint or old surface retirement during ordinary resize. Thus premature replacement-surface retirement is not supported by this path. Full teardown is separate and waits for owners.

Then renderer waits for callback, acquires on EGL owner, emits first-frame-after-resize and resumes output scheduling. No acquisition by unchanged ten-second deadline produces CAPTURE_RESIZE_NO_FRAMES if any previous capture was acquired. All outputs depend on this one source. Transport retries do not repair it and do not run for this terminal reason; zero transport retries is expected policy, not evidence of a failed automatic capture restart.

## Confirmed defect and correction
Prior code reset captureWaitStartedMs after EVERY resize. Alternating valid sizes without frames could indefinitely extend watchdog. CaptureFreshnessDeadline keeps the first outstanding wait until actual successful acquisition; subsequent resize does not renew it. A successful acquisition allows the next resize its normal ten seconds. Exact transition tests cover startup resize, repeated resize, and successful-acquisition reset. Local focused suite99PASS. No artificial delay, watchdog suppression, frame injection, Surface reattachment or consent reuse added.

## Diagnostics
Lifecycle edges include monotonic elapsed timestamp, observed size generation, fixed endpoint1 (single endpoint per engine), successful acquisition counter, last producer timestamp, arrivals/last arrival, source size, surface validity, visibility, and failure stage. Generation is a SIZE-REQUEST generation, not proof of buffer dimensions or a projection-authorization ID. Callback arrival alone is not acquisition; successful updateTexImage alone is not encoder delivery. Existing per-output probe stages supply later boundaries.

## Phone root cause: UNPROVEN
No new exact failing-session trace/installed hash was supplied with this mission. Cannot know whether callbacks stopped, acquisition blocked, producer was hidden/stopped, or GPU scheduling stalled. Native pending-frame notifications can coalesce; a callback does not identify the producing geometry. Do not claim resized-size integrity solely from first-frame event. Need real capture pixels/geometry fixture plus device trace. New instrumentation asserts resize-applied then acquisition, not physical Samsung recovery.

## Expanded platform evidence (not a phone-cause claim)

Source5c2c35a/run47121488248: both real MediaProjection startup orientation cases passed after legitimate consent-scroll fixture correction. Repeated VD-resize test failed at540x960 (fourth requested size). Existing native sibling/pixel scene cases passed; hardware capacity cases skipped. This is an actual failing architectural-boundary assertion, not a successful recovery claim. Test used synthetic explicit display-size requests onAPI35 rather than actual game orientation; a competing authoritative content callback is a possible explanation that must be distinguished from a stalled producer.

Next source4c237df records requester provenance in the coalesced mailbox (`PROJECTION_CONTENT` versus `DISPLAY_CONFIGURATION`) and the last eight lifecycle edges on test failure. Source6f2bc72 retains the failing static fixture and ADDS a changing-pixel source arm; no existing assertion removed. This comparison separates static-content behavior from continuous source movement. No surface replacement/reattachment or projection reuse has been introduced speculatively.

### Trace resolution: superseded synthetic size, not absent acquisition

Run47125133006/source6f2bc72: native6PASS/1FAIL/3SKIP. Failing static case says `applied=false` for960x540 while events show applied2400x1080 and a subsequent real fresh acquisition; Android's authoritative content callback wins the latest-size mailbox. Moving fixture passes. Accordingly no detach/recreate workaround is justified by that evidence. Test corrected in c8e7c58 to trigger actual orientations onAPI34+, preserving strict applied-resize→fresh-acquisition requirements and7s wait. This is a corrected test stimulus/expectation, not a production repair of the Samsung incident. Phone cause remains UNKNOWN.
