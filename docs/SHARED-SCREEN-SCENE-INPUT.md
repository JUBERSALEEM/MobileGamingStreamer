# Shared screen input for independent scene layouts — 0.5.75 candidate

## Contract

One active capture session is a source, not a property of a scene canvas. Landscape and portrait scenes can contain independent SCREEN layers that read that source. Crop, fit, position, size, rotation and visibility remain per layer; adding, duplicating, selecting, hiding or editing a layer must not request another MediaProjection or stop its sibling's input.

Android still requires consent for a genuinely new/revoked capture session. This patch does not reuse a consumed consent Intent, bypass Android permission, or promise that a local-design session continues unchanged into broadcast: the existing GO LIVE path explicitly retires local design capture before obtaining the broadcast session. Within either active session all scene readers share it.

## Diagnosed code paths

- The host rejected every `requestShare` whenever the global ownership gate had any holder, including its own active DESIGNER capture. Adding another SCREEN layer invokes that action.
- The screen-share handle requested consent again without first attaching to the service's active/starting capture state.
- A SCREEN inspector's primary action stopped the process-wide share, although it appeared inside one selected layer.
- Permission completion stored only a layer ID, then applied geometry to the scene currently open at completion. The origin scene ID was lost.
- Broadcast capture is now native/OES and does not populate the old bitmap registry. The editor still interpreted that registry as the capture authority and displayed CPU source bodies rather than borrowing native capture.

## Changes

- Reuse active/starting local capture in the consent handle, including after notification permission resolves. Multiple request taps do not start multiple consent flows. Follow service-published capture lifecycle and size reactively; do not infer LIVE from foreground-service launch success.
- Treat DESIGNER as a shared source to attach to, BROADCAST as a native read to borrow, and DIAGNOSTIC as a conflicting capture owner. Do not weaken the exclusive projection-owner gate or create per-scene projections.
- Store pending `(sceneId, layerId)`. Geometry adoption after consent targets that pair only.
- A live screen inspector toggles its selected layer's visibility instead of stopping the producer. The home menu labels global stop as `Stop shared input for all scenes`. Guard global stop from revoking broadcast ownership even during publication-pending startup.
- Publish native capture lifecycle/dimensions as metadata only after capture has been latched. Epoch-check publication/release so an old native owner's cleanup cannot clear a newer feed.
- Add an optional native canvas preview under existing gesture/selection overlays. Draft preview consumes the existing capture owner's texture, not a second MediaProjection, screen bitmap readback or encoder. Draft scene snapshots are independent of frozen on-air programmes and require existing Take semantics to go on air. Keep local bitmap preview behavior unchanged.
- Document intentional upstream adaptations with source hashes and reasons.

## Verification and remaining limits

117 Python source tests, Kotlin duplicate-import scan, upstream provenance verification and release-readiness source audit pass before CI. New Android/module tests cover repeated handle requests while capturing/starting without another consent activity/service start, shared revocation propagation and stale native-owner cleanup. Extended existing real MediaProjection test renders landscape and portrait scene readers from one consent, hides portrait and checks landscape/capture survive, then stops the shared producer once.

Android compilation, Compose/module tests, native instrumented run and packaging must pass on the exact candidate before offering an APK. Physical S25 Ultra scene switching/editing, permission counts, actual preview pixels, YouTube publication, mixed-output receiver FPS/audio and sustained sibling independence remain NOT VERIFIED. No resolution/FPS reduction or feature disabling is an acceptance workaround.
