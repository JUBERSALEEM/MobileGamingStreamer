# Reference scene cutover — integrated source candidate

Reference: JUBERSALEEM/ARCSTREAM `arena/b0736c01-arcstream` at
`5cff4582bbb5f1eb385cc4ef41e34cccf15e783f`.

**Android compilation and runtime acceptance have NOT been performed. This is not a device-verified release.**
No APK, CI dispatch, commit, push or release was made for this implementation.

## Active source wiring

- `:scene-engine` is now an app dependency. It contains the reference scene model,
  geometry, render plan, compositor, media/camera providers and original editor.
- The Scenes tab routes to the full-screen `ReferenceSceneStudio`, not the previous
  MGS scene home/editor. It hosts the reference editor, source picker, portrait
  placement, framing, background and media controls through a separate MGS host.
- Scene library selection, create, copy, rename and delete use `SceneStudioState`.
  The scene's reference aspect sets the scalar stream orientation before broadcast.
- The shared broadcast source and independent-output producer both use
  `ReferenceSceneSource` -> `ProgrammeRenderer` -> reference `SceneCompositor`.
  The existing MGS encoder/RTMP/audio/auth/destination machinery remains in place.
- Shared output scaling uses the existing tested `OutputTransform` for saved
  FIT/FILL/CROP and crop pan/tilt. Independent outputs retain their own transforms
  and encoder profiles over one composed scene canvas.
- The previous standalone local designer service, editor and control panel have
  been removed from Android source paths and retained as text under
  `docs/retired-scene-designer/` for recovery. Some legacy models/UI helpers/GL
  capture utilities remain because persisted-data code, diagnostics and existing
  tests still depend on them. They are not the active scene editor/programme path.
- Legacy pixel-scene switch commands are explicitly rejected; they cannot swap
  the retired renderer back into a live session. GO LIVE no longer attaches the
  old pixel-scene payload. No automatic scene-to-screen fallback reuses a consumed
  Android projection grant after startup failure.

## Preview, consent and programme

The imported screen-sharing flow obtains fresh system consent and starts a
non-exported mediaProjection foreground service. Its notification explicitly says
local sharing is NOT LIVE. The MGS application supplies an exclusive DESIGNER
capture lease. With no policy, capture fails closed. Rejected/stale designer
commands cannot clear a broadcast-owned input registry.

The reference editor displays actual captured screen/camera/media sources. The
library monitor runs the same compositor: draft before broadcasting, programme
while broadcasting, clearly labelled as composition rather than receiver playback.
It stops rendering monitor bitmaps when the UI lifecycle is not started.

GO LIVE stops local sharing, waits up to five seconds for its capture lease to be
released, then follows normal broadcast review and fresh consent. The broadcast
service owns its projection. The reference frame reader creates one virtual
display; the independent engine must not create another when the reference source
is installed. Rotation updates resize capture, not the fixed composed canvas.

Programme is frozen at broadcast start. Editing or selecting does not take a draft
to air. Take uses the reference transition timeline. A Take changing canvas aspect
or introducing camera when the session was not started with camera is refused
with an instruction to restart safely. Background camera has explicit permission
and foreground-service type handling. Draft source lifecycle is separated from
programme lifetime.

Readback and output callbacks have generation fencing; source resources belong to
one worker/session, including rollback/restart cleanup. Screen-required scenes do
not manufacture initial black frames as proof of working capture. Missing/stale
input signals capture failure rather than silently switching to raw capture.
These lifecycle choices still need stress testing on Android.

## Persistence and recovery

The new library uses the reference `arc_scenes.json` store; old MGS scene
preferences and media references are not overwritten. There is no lossy automatic
conversion into the rejected pixel scene model. AtomicFile backup restoration is
performed before loading. Malformed/oversized libraries are retained and reported,
not overwritten with defaults. Explicit saves and debounced edits use the reference
atomic writer. Picked media obtains persistent read permission; a provider unable
to retain access is rejected clearly rather than saving a URI that will break after
process death. No unbounded UI-thread video copying or broad storage permission.

## Provenance

`scene-engine/upstream-manifest.json` preserves every original SHA-256. **64 files
remain byte-for-byte upstream; one capture-service adaptation is separately hashed
and explained** (host arbitration, scoped teardown and local-only wording). MGS
host/output adapters are outside the pinned file list. The upstream package names
are retained for source isolation, not as app branding.

## Validation

- MGS pure scene harness: **773 passed, 0 failed** (170 pure production files,
  46 test classes). Includes ownership and replacement wiring guards.
- Imported reference pure/model tests: **181 passed, 0 failed**, from 21 upstream
  test files, using a temporary JVM harness. Compose state/Color and the storage
  snapshot type are stubbed; the pure frame-packing helper is extracted verbatim.
  This validates model/math/state transformations, not Compose/Android persistence.
- Python tooling unit tests: **99 passed**.
- Kotlin syntax parser on the new integration/changed core files: no syntax errors
  at the time checked. This is NOT Android type checking.
- Source provenance, duplicate imports (594 Kotlin files), scoped whitespace and manifest XML checks.
- Future consolidated CI unit/lint steps now include the scene-engine module and
  verify that its tests actually executed. No workflow was dispatched.
- Updated local capture instrumentation targets the reference service/compositor.
  It and the imported canvas interaction test are **uncompiled and unrun** here.

## Remaining acceptance / limitations

1. Compile app/library and instrumentation with the Android SDK; execute Compose
   interactions, real consent, pixels, lifecycle, rollback/restart, stop/revoke and
   fresh-consent handoff tests. No Android SDK is installed in this workspace.
2. Prove portrait/landscape orientation, color channels, texture coordinates,
   crop/rotation, per-destination scaling and receiver output on actual devices.
3. Test BufferQueue/Canvas teardown under backpressure, startup failure, process
   death, background transitions and repeated sessions. Measure memory, CPU, heat
   and 2K/frame-rate behavior. Reference input is capped at a 1440px long edge;
   full-resolution source detail and hardware performance are not proven.
4. CHAT and ALERT in this exact upstream engine are static labelled cards, not
   real integrations. Newly added cards are explicitly labelled "not connected".
   Existing platform telemetry/auth/viewer collection remains, but legacy dynamic
   scene widgets are not automatically migrated into this reference schema.
5. Old saved scenes remain recoverable in preferences, not automatically recreated
   in the new library. The reference template gallery is exposed by the new host;
   broader legacy collections/import/export require an explicit schema migration,
   not silent conversion or deletion.
6. Run the broader app test suite (including old capture structure assertions,
   which may need updating for the intentionally replaced path), Android lint,
   physical receiver acceptance and soak. The checks above are not full-app or
   physical-device certification.

The active source cutover is substantial, but these pending integration/runtime
checks mean it must not be represented as a finished, verified broadcasting engine.
