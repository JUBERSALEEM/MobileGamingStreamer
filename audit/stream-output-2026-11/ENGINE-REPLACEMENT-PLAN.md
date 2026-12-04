# Complete video-engine replacement plan

**Status: proposed design, not implemented.** Companion to [AUDIT.md](AUDIT.md). Goal: one verified capture/render/encode architecture for landscape, portrait and simultaneous outputs, preserving user-facing behavior and existing audio/transport correctness.

## 1. Architectural decision

Replace **both** shared-source/compositor/RootEncoder video rendering and independent raw-OES rendering with one app-owned video graph. Use RootEncoder networking behind adapters where suitable; do not keep its second video renderer in the new graph. Do not rewrite OAuth, destination provisioning, ARCSTREAM controls or audio processing just to replace graphics.

```text
SessionController (serialized commands; session + geometry epochs)
  ├─ ProjectionCaptureSession (one grant → one VirtualDisplay)
  │    └─ capture SurfaceTexture / OES, latest-frame mailbox
  ├─ RenderOwner (one EGL context/thread; explicit surface ownership)
  │    ├─ CaptureNormalizer → canonical upright source texture
  │    ├─ Output A: Geometry → Game/Scene layers → Grade → output FBO
  │    └─ Output B: Geometry → Game/Scene layers → Grade → output FBO
  ├─ EncoderOwner per encoded rendition (surface input + acknowledged drain)
  ├─ PacketRouter → bounded per-destination TransportAdapter
  └─ Existing AudioGraph → AAC → timestamp-preserving packet fan-out
```

Same rendering specification may share a composed rendition/encoder; two different specifications receive independent renders/encoders. “Shared” becomes a resource optimization, **not a different feature engine**. A scene is evaluated per output canvas, not cropped from a final landscape composition to produce portrait. Global grade ordering must be explicitly chosen and match preview/export; propose game grade before UI overlays so text/colors remain stable, with any whole-scene effect represented separately.

### Core contracts

* `CaptureGeometry`: captured content dimensions, buffer dimensions when observable, producer matrix, visibility, capture epoch. Never equate output orientation with device orientation.
* `OutputSpec`: immutable destination/rendition identity, width/height, FPS, bitrate, FIT/FILL/CROP, crop pan/tilt, scene version, color/quality policy. Strict, versioned decoding; full-plan validation before resources start.
* `FrameToken`: session, geometry epoch, producer timestamp, resolved geometry version. No stale frame admitted after resize/revoke/stop.
* `ResolvedGeometry`: typed top-left pixel rectangles, normalized UV crop, explicit conversion into bottom-left GL coordinates. No undocumented booleans used as substitutes for dimensions.
* Separate sampler contracts: external OES producer transform; normalized FBO texture; Android bitmap upload. Normalize vertical direction at a named boundary, exactly once. Tests establish matrix order and 0/90/180/270 behavior.
* `EncodedPacket`: owned immutable bytes or explicit lifetime/refcount, codec config generation, PTS and keyframe flag. Never hand an asynchronously queued reference to a codec buffer that is about to be released.
* `HealthSnapshot`: capture frames, rendered frames, encoder formats/frames, transport sends and optional receiver qualification are different facts. LIVE is delivery status, not an automatic visual-correctness certificate.

### Ownership and concurrency

1. Service/main thread only accepts commands and publishes state; no EGL/codec joins or asset decoding there.
2. Session actor owns desired plan and transitions. Every callback is session/generation-scoped. Scene changes are graph updates, not capture source replacements.
3. Capture session alone owns projection callback and VirtualDisplay. On Android 14+ do not recreate a display on the same projection. Resize the existing display/surface; fresh consent for a new capture session when required.
4. Render owner alone creates/destroys GL resources and encoder EGL windows, makes current, latches OES, applies geometry and swaps buffers. Query actual surface sizes and assert them before drawing.
5. Asset workers decode/probe off render thread into bounded resources. Render owner uploads/switches complete scene snapshots atomically; old resources retire only after no frame references them. Failed preparation keeps the last accepted scene.
6. Encoder owner serializes drain/stop/release. Normal stop requests EOS, drains to an explicit deadline, acknowledges termination, then destroys codec. Timeout records unresolved/quarantined resources and blocks conflicting restart; never claim clean release merely because join expired.
7. Per-destination bounded packet queues isolate sockets from codec draining. Defined slow-client policy: drop to next keyframe or disconnect/recover; no unbounded latency. One blocked destination must not stall its sibling.
8. One monotonic session media epoch. Preserve current PCM/sample-derived audio timing; map video producer timestamps explicitly and test discontinuities. Transport reconnect neither resets capture nor shifts media epoch. New transport requires codec configuration + keyframe.

## 2. Required behavior for both orientations

| Scenario | Required output |
|---|---|
| Landscape source → landscape FIT | Whole source visible; bars only for actual aspect mismatch (including tall phone displays), not accidental portrait conversion. |
| Landscape source → portrait FILL | Full 9:16 canvas covered by deliberate crop; pan/tilt selects visible gameplay; readable output-relative overlays. |
| Portrait source → landscape FIT/FILL | FIT deliberately pillarboxes; FILL deliberately crops. Exact selection is preserved and shown. |
| Portrait source → portrait | Upright composition on fixed portrait pixels; no reliance on RTMP rotation metadata. |
| Simultaneous landscape + portrait | Independent specifications, correct geometry/features in both; no copying orientation, encoder config or stream key. |
| Source rotation / app-window resize | Existing capture resizes; output dimensions stay fixed; new geometry epoch invalidates old frame; no baked-in scaling accepted as normal. |
| Scene/quality update | Atomic scene-version change on both relevant outputs; no projection recreation and no loss of controls/audio. |
| Destination stop/reconnect | Only affected socket/encoder ownership changes as necessary; healthy sibling, audio and capture remain stable. |

For 1920×1080 source and 1080×1920 FILL, the centered source crop is approximately 608×1080 (rounding/alignment specified), not the entire landscape squeezed into portrait. FIT is approximately 1080×608 with intentional bars. For 2560×1440 → 1920×1080 FIT the image should cover the entire canvas. Tests must distinguish intentional bars from a tiny invalid patch.

## 3. Ordered implementation phases and hard gates

No phase is complete because code compiles. Each produces reproducible evidence tied to source SHA, device/OS, plan and test-source version. Do not begin production migration before the preceding gate passes.

### Phase 0 — Freeze contracts and establish the failing baseline

**Deliverables:** approved audit/design; preserved current APK/source/recovery artifacts; synthetic source app or deterministic capture fixture; redacted geometry snapshots and sampled A/B/C/D frames described in audit. Trace landscape and portrait individually and together with scene on/off, grade on/off and FIT/FILL.

**Gate:** identify the first failing pixel boundary for the tiny-patch reproduction, or explicitly keep the incident unresolved. Add failing regression evidence before proposing a remedy. No “orientation fixed” release based only on codec size.

### Phase 1 — Strict plans and pure geometry model

**Replace:** permissive plan handoff and scattered orientation assumptions with immutable validated specs and explicit migrations.

**Tests:** valid/invalid enum, truncated plan, duplicate IDs, missing destination, all-or-nothing decode, grouping equality, dimensions/alignment, all rotations, FIT/FILL/CROP/pan/tilt extremes and asymmetric destination rectangles. Property tests: finite/bounded rectangles, no negative area, no unintended stretch, preserved aspect ratio within rounding tolerance. Verify exact legacy-setting preservation.

**Gate:** reference geometry fixtures for landscape/portrait combinations approved; routing refuses unsupported combinations without silently changing profiles/endpoints.

### Phase 2 — Persistent capture session and acknowledged lifecycle

**Replace:** source-swap capture ownership and lossy callbacks with one display, latest-size mailbox, epochs and explicit teardown completion.

**Tests:** resize before/inside/after display assignment, static screen after resize, app-window selection, projection revocation, stop during startup, double stop, restart during pending release and stale callbacks. Inject every acquisition failure and verify rollback.

**Gate:** one display creation per projection grant on target Android 14+; scene/quality changes create none. Main thread remains responsive. After acknowledged stop: no active capture callback/display/worker owned by session. Timeouts fail honestly and prevent overlapping reuse.

### Phase 3 — Canonical GPU renderer and layer correctness

**Replace:** both competing GL graphs with a single render owner, normalized capture texture and per-output compositions. Introduce explicit bitmap/FBO/OES conventions and state reset per pass (viewport, scissor, blend, framebuffer, program, texture units).

**Tests:** labelled asymmetric corner patterns, upright text, image alpha edges, timers, video overlays, transforms, transition snapshots and grades. GPU readback goldens for each output, same tests whether one or two renditions. Test actual EGL window dimensions and context-loss/error paths.

**Gate:** correct coverage/corners/orientation at capture normalization and composed FBO boundaries on emulator **and physical target GPU**. Baseline target: expected fiducial/crop positions within 2 pixels at 1080p, aspect error ≤0.5%; define per-device color tolerance separately. Synthetic FILL regions must not contain unexpected black bars. Not all black gameplay pixels are bugs—use deterministic patterns.

### Phase 4 — Unified surface encoders and isolated transports

**Replace:** video-specific encoder orchestration with rendition owners; retain proven protocol adapters where feasible. Reuse one encoder only for identical complete rendition specs. Keep current maximum-two policy until qualified.

**Tests:** individual and concurrent prepare/start failures; first codec format; SPS/PPS generations; PTS monotonicity; queue ownership; blocked drain/send; keyframe-gated reconnect; independent bitrate/mute semantics; independent destination stop. Decode captured receiver streams using test infrastructure, not application screenshots.

**Gate:** decoded landscape and portrait frames match composed expectations; rotation metadata zero; no wrong-key/cross-destination packets. Sustained delivered FPS ≥95% of configured target over a defined 10-minute steady-state lab sample absent imposed network starvation; report thermal/unsupported-device refusal honestly. Suggested initial A/V target: absolute offset ≤100 ms and drift ≤50 ms over 30 minutes, measured with synchronized visual/audio markers and reviewed for platform latency constraints.

### Phase 5 — Application integration and feature parity

**Migrate:** service acts as session adapter, not a second engine. Route preview from the same composed rendition (or explicitly equivalent scaled view). Preserve all scenes/source types, quality controls, per-destination settings, ARCSTREAM viewer/control state, two-tap stop, permissions, privacy, reconnect and audio/accessibility controls. Consolidate health polling; no duplicate state machines/pollers.

**Gate:** product parity checklist signed off; shared/independent routing change does not silently change composition. Independent mic/game/local playback/broadcast and headset/speaker/voice-chat behavior regression-tested. No claim of Samsung-wide speaker capture or physical S25 validation without measured device evidence. OAuth/YouTube event binding remains real; distinct keys alone are not event-binding proof.

### Phase 6 — Adversarial endurance and performance qualification

**Matrix:** Android 14+ full display/app window; user's target hardware plus another GPU family where available; single landscape, single portrait, both mixed, identical shared rendition; 720/1080/1440 settings where supported; 30/60 FPS only where selected and sustainable; rotate repeatedly; lock/background/foreground; revoke permission; switch scene/grade; headset and audio-route changes; network loss/recovery and one slow destination.

**Gate:** at least **100 start/stop cycles per primary configuration**, with both orientations represented, plus 100 scene changes/resize events and a 60-minute dual-output soak. Zero crashes/ANRs/EGL_BAD_* unhandled faults; no stale-session UI callbacks; no accumulating capture/codec/surface/thread/FD ownership after acknowledged stop. Sample warm baseline after 10 cycles and trend cycles 11–100; allocator/GPU caches need documented bounded behavior, not a false requirement that RSS instantly returns to zero. Keep both decoded streams and redacted metrics from failures. Deliberate network-fault periods are excluded from normal FPS gate but assessed for bounded queues/recovery.

### Phase 7 — Cutover, retire old engine and release

**Deliverables:** evidence pack, remaining-known-issues list, device support table, installable APK and changelog. Keep existing APK-only signing/internal-install workflow; extend stream validation within it or its existing jobs without an unrelated AAB/signing/standalone emulator-dispatch overhaul.

During development use an internal engine selector at **session start only**; never hot-swap engines on a used projection. Preserve old source history/release APK for recovery. Once all gates pass and migration is approved, remove old competing render paths, deceptive fallback, obsolete geometry flags and source-string tests superseded by actual contracts. Keep regression tests. No permanent duplicate engine/polling architecture.

**Gate:** explicit user acceptance of real playback for landscape **and** portrait, plus simultaneous output; exact build SHA linked to test evidence. Only then describe the replacement as verified and retire the old runtime path.

## 4. Failure and rollback policy

* Before consent/resource acquisition: reject the entire invalid plan with destination-specific reason.
* During prepare: unwind only acquired resources; acknowledge completion before a new session. No “Nothing started” claim if capture/encoder ownership remains unresolved.
* During live render error: fail or degrade an explicitly documented layer on the same capture session; never disguise compositor failure by constructing another wrapper around it.
* During one transport failure: retain capture/render/encoder clock if healthy; bounded per-output reconnect, codec config and keyframe gate. Healthy sibling continues.
* During capture revoke/context loss: invalidate session frames immediately; stop through owners. Resume only with legal capture ownership/consent and clearly reported state.
* Recovery between releases means installing/selecting the preserved known build at a fresh session, not silently replaying an already-consumed projection grant.

## 5. Definition of done

A professional replacement is complete only when the old parallel graphics architecture is retired, feature parity is measured, both decoded orientations meet geometry expectations, lifecycle ownership is acknowledged under fault injection, 100+ cycle evidence exists, and the user's physical playback is accepted. Compilation, shader success, RTMP connection, codec dimensions, generated mockups and install screenshots remain necessary or useful evidence—but never substitutes for that outcome.
