# Multi-stream isolation boundaries

Path: projection→one VD→one OES capture acquisition→scene composition per compatible encode group→bounded RGBA mailbox→shared-context worker→one codec per group→codec drain fanout→per-destination bounded RTMP client→remote endpoint.

Destination independent: transport generations/keyframe gating/reconnect timers/backlog/sent counters. Enqueue and error-observer exceptions isolated by DestinationDeliveryIsolation. Three fault tests include repeated failures. Encode-group shared: codec, input window, render worker, immutable texture mailbox and actual encoded format. Complete compatible profile key includes scene, orientation, resolution, normalized FPS/effective bitrate and codec requirements; do not call members independent encoders.

Global shared: MediaProjection/VD/OES/acquisition/render owner/audio session. A failed shared capture ends every destination for the SAME source reason. Existing per-output callbacks occur because every output terminates; capture lifecycle diagnostic scopes component=shared_capture, not evidence of independent codec failures.

Preceding native stalled-callback test verifies sibling admission/pixel integrity/retirement, not remote RTMP receiver pacing. Slow packet enqueue is synchronous; library enqueue must remain nonblocking. Fault exception isolation does not prove a blocked client cannot block drain. Real network throttling/rejection, codec exhaustion, one-group shutdown and restart, mixed-profile sessions and hardware stall propagation remain explicit device/integration gates. No stronger isolation claim than tested boundaries.
