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

## Automated verification and published candidate

- Source: `592cefac6c81288eb918d2a1f0b05a337ad90c39`.
- Android CI https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46975592858 — SUCCESS.
- App: 2,725 tests executed; Scene: 226; transport: 67; zero failures/errors/skips. Includes the three new service-handle sharing/revocation tests, independent layer model test and native capture epoch test.
- Android lint, upstream-adaptation integrity, pinned APK signer check, packaging, emulator install/launch: PASS.
- Real API 34 MediaProjection/compositor instrumentation: all 24 tests passed. The extended local service test used one consent for landscape/portrait readers and verified hiding portrait did not stop capture or the landscape reader. This does not constitute physical UI gesture/pixel or receiver acceptance.
- Publisher https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46977587839 — SUCCESS; same APK, no rebuild.
- Version: 0.5.75-debug / code 86, signing: repository-pinned development key.
- APK: https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.75-debug.825/MobileGamingStreamer-0.5.75-debug.apk
- Bytes: 87,470,396.
- SHA-256: `a6574d82ad4c678b040298d60d24482456c7e21a3fc07e6f61843c4bf15926a5`.

Install as an update without clearing scenes. With local sharing connected once, open each existing landscape/portrait scene and use SCREEN layers reading the same input; adding or switching between them must not show another consent dialog. Verify independent transform/visibility, and that hiding one does not stop the other. Only use the explicitly global stop action to stop local capture for every scene. Broadcast startup remains a distinct capture session in the existing architecture, as described above. All S25-specific behavior and broader streaming performance gates remain NOT VERIFIED pending phone results.
