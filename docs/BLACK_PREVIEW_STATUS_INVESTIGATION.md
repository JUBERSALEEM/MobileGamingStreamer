# Black preview / contradictory status investigation

## Device evidence

User screenshots after 0.5.50 show notification headline LIVE with idle/connecting legacy labels, alongside a per-output live line. Studio Manage shows a scheduled item; a separate Studio event screen shows LIVE and Excellent but a black preview. Those images do not establish whether the Manage item and live event are identical, whether playback is enabled, or whether the receiver is getting useful captured pictures.

## Source-confirmed defects addressed

- `update()` rewrote a dual-engine message using single-engine primary/secondary flags. Those flags are not populated by the independent engine. Guard that legacy rewrite when the independent engine is active.
- `renderLoop()` presented cleared black canvases before any SurfaceTexture capture callback. Successful delivery of those frames could promote an output to LIVE without any captured picture. Do not present to encoder surfaces before the first actual captured frame; stop with CAPTURE_LOST after 10 seconds without one. Repeating the last actual frame for static screens remains supported.
- Notification now separates the RTMP aggregate from Direct API phase and prints the non-secret Direct event ID. Manual RTMP has no authenticated event identity/lifecycle verification.
- Dual transport readiness is described as Sending encoded video, not standalone proof of a YouTube receiver's picture.

## What is NOT established

These corrections do not prove the user's black preview was exclusively caused by pre-capture black frames. Real captured content may itself be black; GL sampling, protected content, app/window selection, encoder configuration/headers, event association and receiver playback still require device/runtime evidence. No speculative codec/GL/key rewrite is included. No change bypasses Studio association or marks an event LIVE without API confirmation.

## Checks

2,398 pure-JVM harness tests passed. Five ingestion/capture/status source-contract tests passed; all other Python contract scripts also passed. Zero duplicate Kotlin imports. These are not physical capture/RTMP/receiver tests. No new installable build or Android CI result is claimed by this investigation commit.

## Required next evidence

For the exact same attempt: Settings → Diagnostics screenshot (capture phase, output FPS, per-output bitrate/status and drops), the full Direct status/event identifier, and YouTube Stream health details for that event. Check the watch-page playback on another device if available to distinguish a black outgoing stream from a paused/unavailable local Studio preview. Do not share stream keys, OAuth tokens or passwords. Stop the public session after collecting evidence if it is broadcasting black video.
