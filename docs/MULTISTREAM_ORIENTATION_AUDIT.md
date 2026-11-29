# Multistream + per-orientation deep audit

Date: 2026-11-29. Commit: `5f719f1` ("Seed portrait vertical default before
persisting first-run profile migration"), branch
`arena/df1184ea-mobilegamingstreamer`, version 0.5.48 (code 59).

Question answered: **does multistream work, why is it "broken", and why does
different orientation seem unsupported in multistream?**

Everything below is code-verified at this commit. Test evidence is recorded
in §2. No device evidence exists — every device gate in
`PLAY_DEVICE_MULTISTREAM_ACCEPTANCE.md` and `N_MULTISTREAM.md` is still open.

---

## 1. What "multistream" actually is in this build

Three distinct engines, chosen by routing — never by a UI toggle:

| # | Selection shape | Engine | Ceiling |
|---|---|---|---|
| 1 | All destinations want the **same rendering** (orientation + quality + fps + bitrate + scaling + crop all equal) | `MultiRtmpStream`: ONE capture, ONE video encoder, ONE audio encoder, N RTMP sockets (`primary` + `secondary` + `extras` #3+, each with own checker/retry/health) | 8 destinations (storage/UI limit) |
| 2 | Destinations want **different rendering** (e.g. one landscape, one portrait) | `DualOutputEngine`: one VirtualDisplay, one GL context, **one hardware encoder per destination**, per-pipeline `OutputTransform` placement, per-pipeline RTMP client | **2 destinations total** (`DualOutputPlan.MAX_INDEPENDENT_PIPELINES = 2`) |
| 3 | YouTube Dual-stream vertical special case | Engine 2 with `youtube` (landscape) + `youtube_vertical` (portrait) | 2 feeds, same broadcast |

Routing lives in `capture/DestinationRouting.route()` (called from
`MainActivity.resolveDestinationPlan`, line ~2550). The decision is grouped by
`DualOutputPlan.sameRendering`; **all-or-nothing**: either every destination
rides the shared encoder (groups == 1) or every destination gets its own
encoder (groups > 1). There is no hybrid shared+independent session —
architecturally impossible while capture has a single owner.

The wire format is the v2 plan (`DestinationPlanCodec`, one entry per
destination with its own `orientation`, `quality`, `fps`, `scaling`, route and
URL). The service (`RtmpBroadcastService.startDualIfPlanned`, line 2317)
consumes it and refuses loudly on any error; a present-but-unreadable v2 plan
never falls back to the shared path.

---

## 2. Verification status at this commit

| Suite | Result | Notes |
|---|---|---|
| JVM harness (`tools/jvm-harness` logic + structure pins) | **2383 passed / 0 failed**, 201 test classes | Run via an external wrapper — see §6, the committed `run.sh` cannot compile the test tree as-is |
| Python source-contract suites (`scripts/test_*.py`) | **10/10 OK** (multistream hardening 9, setup 9, capture startup 10, go-live 3, startup pipeline, audio, permissions, privacy, native pages) | Structural checks only |
| `scripts/verify_release_readiness.py` | passed | |
| Android CI / emulator / APK | not re-run for this audit | Previous runs were green per CHANGELOG, but CI compiles tests against **real JUnit**, which hides the local harness defect (§6) |
| Physical device (S25 Ultra) multistream matrix M01–M14 | **NOT RUN** | `PLAY_DEVICE_MULTISTREAM_ACCEPTANCE.md` status: execution not run |
| N-device gates 1–4, Part-E gates E-ENG/E-SVC/E-ACT/E-CHT | **all open** | `N_MULTISTREAM.md`, `PART_E_MULTISTREAM_AUDIT.md` |

So: **every automated check that can run without a phone is green; zero
authenticated receiver-side evidence exists.** "Multistream works" cannot be
claimed from this tree — only "multistream is internally consistent and fully
pinned by tests".

Relevant pinned coverage (all green): `EndToEndOrientationFlowTest`
(lanes → profiles → routing → v2 wire → decode, both directions),
`DestinationRoutingTest`, `DualOutputPipelineTest`, `MultiStreamStructureTest`,
`PhaseNStructureTest`, `ExtraOutputSlotTest`, `OutputTransformTest`,
`MultiOutputCompatibilityTest`, `OrientationAssignmentTest`,
`StreamingProfileSelectorTest`, `DestinationPlanCodecTest`,
`YouTubeDualStreamTest`, `ArenaIndependentDestinationsStructureTest`.

---

## 3. Is different orientation supported? — Yes, for exactly two outputs

The per-orientation path exists end to end and is pinned:

1. **UI**: `OrientationLanesCard` (Settings → Advanced) moves a platform
   between Landscape/Portrait lanes; `DestinationProfileEditorCard` sets
   orientation per destination. `onMove` persists
   `copy(orientation = lane.orientation, scaling = …)` through
   `MainActivity.saveDestinationProfile` → `DestinationProfileCodec.put`.
2. **Profiles**: `resolveDestinationPlan` reads each destination's saved
   profile (`destinationProfiles()`), runs `StreamingProfileSelector`
   (never rewrites orientation), then `DestinationRouting.route`.
3. **Routing**: differing orientation ⇒ two groups ⇒ both destinations bound
   as `INDEPENDENT_PIPELINE` (capability-probed per profile; refusal names the
   destination if the device cannot encode e.g. 1080×1920@30).
4. **Wire**: `DestinationPlanCodec` carries `PORTRAIT`/`LANDSCAPE` per entry;
   `EndToEndOrientationFlowTest` proves it survives encode/decode with correct
   dimensions (2560×1440 vs 1080×1920) and `PIPELINE` routes.
5. **Service**: `startDualIfPlanned` builds one `DualOutputEngine.PipelineInput`
   per entry; `bringUp` → `OutputTransform.resolveFor` computes that
   destination's own placement (FIT/FILL/crop) on its own canvas; the render
   loop presents each pipeline into its own EGL window surface at its own
   encoder size (`drawPipeline`, viewport = whole encoder canvas).
   Per-pipeline fps pacing, bitrate, reconnect and health are independent.

Reversed assignments (YouTube portrait + RTMP landscape) are equally
supported — nothing assumes YouTube is landscape.

**Conclusion: in code, "one platform portrait, one platform landscape" is a
first-class, tested configuration.** The complaints below are the real reasons
it *feels* unsupported or broken.

---

## 4. Why it looks / behaves like "orientation is not supported" — ranked root causes

### 4.1 HARD LIMIT: any 3-destination selection that mixes profiles is refused

`DestinationRouting.route` (lines 197–207): once `groups.size > 1`, the
ceiling counts **destinations**, not distinct profiles, and **every**
destination would get its own encoder:

```
if (requested.size > MAX_INDEPENDENT_PIPELINES /* 2 */) → Refusal.TooManyOutputs
"$count destinations need their own encoder, but this build runs at most 2 at once …"
```

Consequences, all reachable from the UI today:

- 3 platforms where one is portrait → **whole start refused**, even though two
  of them share a profile (the router deliberately does not merge
  same-profile destinations onto one encoder inside a mixed session).
- **YouTube Dual-stream vertical + ANY custom RTMP destination is always
  refused**: `planOutputs` appends `youtube_vertical` (portrait) to the base
  selection, producing 3 outputs with 2 distinct profiles. The only way to run
  the vertical feed is YouTube-only.
- The message ("3 destinations need their own encoder") is technically true of
  this implementation but misleading — the user reads it as "orientation isn't
  supported in multistream".

This is the single most likely answer to "different orientation is not
supporting in multi stream": **it is supported for 2 outputs and hard-refused
for 3+, regardless of orientation** (any profile difference triggers it).

### 4.2 The portrait leg streams letterboxed (FIT) — and scaling is not editable anywhere

Chain of custody for scaling:

- `DestinationProfile` default `scaling = FIT` (`DestinationProfile.kt:50`).
- `DestinationProfileCodec.migrateLegacySession` seeds every known destination
  with that default (`DestinationProfileCodec.kt:110–119`).
- `MainActivity.destinationProfiles()` seeds all ids on first read, so
  **every destination has a saved profile with `scaling = FIT`**.
- `AppShell`'s lane seeding uses `saved?.scaling ?: (portrait ? FILL : FIT)` —
  the `FILL` fallback is dead in practice because `saved` is never null.
  Moving a platform to the Portrait lane therefore persists
  `orientation = PORTRAIT, scaling = FIT`.
- `resolveFor` then maps the (usually landscape) captured frame onto the
  portrait canvas with FIT: a 16:9 game becomes a small horizontal strip with
  large black bars on a 1080×1920 canvas.

There is **no production UI control for `ScalingMode`** (the editor exposes
orientation/quality/fps/bitrate only; `OrientationAssignment.setLaneOutput` has
no production caller). So the user cannot switch the portrait leg to FILL/CROP
from the app. `OrientationAssignment`'s documented "portrait defaults to FILL"
intent never executes.

Result: the portrait output *works* but looks wrong — the classic "broken
different-orientation stream" symptom.

### 4.3 Scene compositor / text / widget overlays are silently dropped on the independent path

`startDualIfPlanned` runs (line 2086) and **returns before** the scene logic
(`useSceneSource`, `EXTRA_SCENE_CONFIG`, `buildVideoSource`) at lines
2099+. `DualOutputEngine` has no scene support at all (zero references to
scene): it renders raw VirtualDisplay frames only.

Every different-orientation session takes the independent path ⇒ **scene
layouts, text layers, images, widgets and transitions the user configured are
simply not in the output**, with no warning in the plan, the preview, or the
status line. Same-profile sessions keep the scene path. This is documented
architecturally (`DUAL_OUTPUT_ARCHITECTURE_MAP.md` §2: independent capture =
one VD "created by DualOutputEngine"; shared = "ScreenSource **or
SceneSource**") but never surfaced to the user.

Related: the scene baked for GO LIVE uses the **global** orientation token
(`designOrientationForOutputToken(orientation)`, `MainActivity:984`), not the
per-destination orientation — moot today only because dual sessions drop the
scene entirely.

### 4.4 The previews lie about 3+ mixed selections

- `outputPlanPreview()` (`MainActivity:2753`) builds a `LiveOutputPlan`; when
  that fails it falls back to per-destination `"… · own encoder"` lines. It
  never runs `DestinationRouting.route`, so **TooManyOutputs, UnsupportedOutput
  and capability refusals are invisible before the tap**.
- `OrientationLanesCard`'s footer says *"Both groups are in use, so each gets
  its own encoder and its own orientation"* whenever both lanes are
  non-empty — with 3 platforms selected this is false; GO LIVE will refuse.

The user does everything the UI says, taps GO LIVE, and gets a refusal →
"multistream with different orientation is broken".

### 4.5 Device capability gates (device-dependent, unverified here)

- `StreamingProfileSelector.selectAll` → `CapabilityRules.concurrency`:
  refuses the whole mixed session when `getMaxSupportedInstances()` <
  pipelines (`UNSUPPORTED`). If a device advertises 1 instance, **no
  different-profile session can ever start** — correct behavior, but it reads
  as "orientation not supported". `NOT_TESTED`/`UNKNOWN` only warn.
- `EncoderCapabilityProbe.isComboSupported` is tri-state but the service path
  treats `null` (no readable answer) as *unsupported* and refuses
  (`startDualIfPlanned` line ~2350) — a probe glitch can block a valid start.
- Two concurrent hardware encoders at 2560×1440 + 1080×1920 have never been
  run on the target device (E-ENG-1, M03 gates open).

### 4.6 The one recorded device attempt with this exact shape failed pre-stream

`MULTISTREAM_STARTUP_INCIDENT.md` (0.5.45): user screenshots show **YouTube
landscape 2560×1440 + custom RTMP portrait 1080×1920** selected, GO LIVE
enabled, stuck at PROVISIONING / waiting for capture consent — neither RTMP
connection was ever attempted. Startup lifecycle defects found there were
repaired across 0.5.46–0.5.48, but **no recorded device re-run exists**. So
the most recent real-world evidence for dual-orientation multistream is a
failure, pre-repair.

### 4.7 Minor / contributing

- **Discoverability**: orientation lanes and the per-destination editor live
  only in Settings → Advanced (and the startup guide's Output stage). The
  Stream → Video quality simple page exposes only global resolution/fps; the
  global AUTO/LANDSCAPE/PORTRAIT selector (Advanced) seeds *new* profiles
  only and does nothing to already-saved destinations — easy to misread as
  "orientation setting doesn't work".
- **`DualOutputPlan.decide`/`pipelinesOf` are dead in production** (tests
  only) — flagged as an open item in `DUAL_OUTPUT_ARCHITECTURE_MAP.md` §8:
  two planners can drift.
- **`outputPlanPreview` vs gate** also ignores `StreamingProfileSelector`'s
  mode-driven reselection (`liveSelectedProfiles`), so AUTO/Performance modes
  can change the real plan after the preview was drawn.
- Capture-test (`ScreenCaptureService`) can still run alongside a live
  session (known risk, architecture map §9.4).
- Engine `state` is mutated from render/audio/encoder threads without a
  single lock (architecture map §9.5, still open).

---

## 5. What is genuinely solid (code-level)

- Shared fan-out (`MultiRtmpStream`): packet-level isolation per client,
  config replay for outputs #3+ (`addExtraOutput` replays cached SPS/PPS/VPS
  and audio info), keyframe-on-attach, per-output retry/health slots
  (`ExtraOutputSlot`) — all pinned by `MultiStreamStructureTest` /
  `PhaseNStructureTest` / `ExtraOutputSlotTest`.
- Independent path: per-destination orientation/fps/bitrate/scaling honored
  end-to-end; honest refusals that name the destination; all-or-nothing
  startup with a 25 s deadline; post-start isolation (one output failing does
  not kill the other); no silent profile downgrade anywhere.
- Orientation flow: `EndToEndOrientationFlowTest` proves lane → profile →
  routing → wire → decode with different orientations in both directions.
- Key material never appears in plans' loggable strings (`describeSafe`,
  pinned).

---

## 6. Verification-infrastructure defect found during this audit

`tools/jvm-harness/run.sh` **cannot compile the current test tree**: since
0.5.47 several tests use `import org.junit.Assert.*`, and Kotlin does not
allow on-demand imports of an *object's* members — the harness stub declares
`object Assert` (real JUnit is a Java class, where static star-imports are
legal, so CI never sees this). 10 test files fail with
`cannot import on demand from object 'Assert'` (+ missing `assertArrayEquals`
in the stub).

Evidence for this audit was produced with an external wrapper
(`/tmp/harness2.sh`) that expands the star imports to explicit imports in a
mirrored copy and adds `assertArrayEquals` to the stub, without touching the
repo. Recommended repo fix: expand the 10 star imports (or make the stub a
pre-compiled Java class) so `run.sh` works again as documented.

---

## 7. Verdict

| Claim | Verdict |
|---|---|
| "Multistream (same output everywhere)" works | **Code-complete and fully pinned; device-unverified.** Shared N-output fan-out is the proven path (same engine lineage as the pre-Part-E build). |
| "Different orientation in multistream" works | **Supported for exactly 2 destinations, code-verified and test-pinned.** Refused for 3+ mixed selections by design (`MAX_INDEPENDENT_PIPELINES = 2` counted per destination). |
| Why it feels broken | (1) 3-destination mixed selections hard-refuse, incl. YouTube vertical + any RTMP; (2) portrait leg letterboxes (FIT) with no scaling control; (3) scenes/overlays silently vanish on the independent path; (4) previews/cards promise what routing refuses; (5) device concurrency/size gates, never device-tested; (6) the only recorded device run of this exact configuration failed pre-stream and was never re-run. |
| Is it "working"? | **Not proven.** All local verification is green (2383 JVM tests, 10/10 Python suites, release-readiness audit); every physical-device gate is open. |

## 8. Recommended next actions (priority order)

1. **Device drill M02 + M03** on the S25 Ultra: same-profile pair, then
   landscape+portrait pair; record receiver-side resolution/orientation. This
   is the only thing that converts "code-verified" into "works".
2. Surface the 3-output/mixed-profile refusal **before** the tap: run
   `DestinationRouting.route` inside `outputPlanPreview` and the lanes-card
   footer so the preview shows the real `TooManyOutputs`/capability refusals.
3. Fix portrait framing: give the Portrait lane (and/or the editor) a
   scaling control, or make lane moves persist `FILL` for portrait as the
   docs already promise.
4. Either implement scene delivery on `DualOutputEngine` or, at minimum,
   warn in the plan/preview that independent (mixed) sessions run
   raw screen capture without scene overlays.
5. Re-word `TooManyOutputs` to name the real rule ("mixed settings run
   per-destination encoders; at most 2 destinations in a mixed session").
   Consider merging same-profile destinations onto one encoder inside mixed
   sessions to lift the 3-output ceiling.
6. Repair `tools/jvm-harness/run.sh` (§6) so the documented local
   verification path works again.
7. Delete dead `DualOutputPlan.decide`/`pipelinesOf` with their tests
   (already an open item) so routing has a single source of truth.
