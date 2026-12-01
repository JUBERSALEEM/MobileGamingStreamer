# Reference scene engine for Mobile Gaming Streamer

Pinned source: JUBERSALEEM/ARCSTREAM, `arena/b0736c01-arcstream`, commit
`5cff4582bbb5f1eb385cc4ef41e34cccf15e783f`.

## Current status

This library is an app dependency and its scene model/editor/compositor are wired
into the active Scenes route, local capture and shared/independent broadcast
producer paths. **Android compilation and runtime acceptance remain pending.**
This is not an APK release or a verified broadcasting implementation.

The original reference package names isolate the implementation from old MGS
scene types. The app remains Mobile Gaming Streamer. Original model, geometry,
editor and compositor files are preserved verbatim. Of 65 pinned source/test/
resource files, 64 remain byte-identical; one service has a separately documented
capture-arbitration/local-notification adaptation.

Run `python scripts/verify_scene_engine_upstream.py` from the repository root.
Original hashes remain in `upstream-manifest.json`; reviewed adaptations have
separate hashes and rationale, not silently rewritten upstream history.

MGS host adapters are under
`src/main/java/com/jubersaleem/mobilegamingstreamer/sceneengine/`:

- `SceneEngineEditor`: original editor plus source/placement, media, framing and
  background sheet wiring. Capture, save/error reporting and theme stay host-owned.
- `CaptureLeasePolicy`: fail-closed capture arbitration installed by MgsApplication.
- `ProgrammeRenderer`: one reference compositor for local/programme output, with
  a fresh screen snapshot and live-aspect resolution per frame.
- `ProgrammeCapture`: reference frame reader against a service-owned projection;
  generation/epoch fencing, resize, and no projection/network/audio ownership.

The app adapters own library recovery, selected/draft/programme semantics and
RootEncoder/independent-output integration. Old preferences remain untouched.
No upstream RTMP/auth pipeline, app manifest, signing setup or secrets were copied.

See `../docs/REFERENCE-SCENE-CUTOVER.md` for implementation, validation details,
recovery, limitations and the outstanding Android/device acceptance checklist.
The retired standalone MGS designer service/editor are retained as text outside
Android sources, not registered as a competing capture service.

## Validation limits

181 imported pure/model tests passed in a temporary JVM harness with Compose
state/Color and storage snapshot stubs. This does not execute Compose, JSON
persistence, Camera2, MediaProjection, RootEncoder or Surface/Canvas output.
Imported instrumentation remains uncompiled/unrun. Source hashes and syntax
parsing are not functionality evidence. No Android SDK is installed here.

## Attribution / permission

No top-level license file was present in the downloaded snapshot. This port is
being prepared in the repository owner's session following their explicit request
to copy their ARCSTREAM implementation. Public visibility alone is not a license
grant to third parties. Retain provenance and confirm rights for any third-party
content before distribution. No upstream branding assets were copied except the
screen-sharing notification vector required by its source.
