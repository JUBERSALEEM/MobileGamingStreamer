# Scene Studio UX audit (pre-redesign)

Captured at `fa4647c` on `arena/239daa25-mobilegamingstreamer`
(version 0.5.23). This is the FIRST ACTION of the product UX upgrade:
an honest map of the current UI before the Streamlabs-Mobile-inspired
redesign. All file/line references are to this commit.

## 1. Existing scene-related screens

There is exactly ONE scene screen: the SCENES dock page
(`SceneEditorPage.kt`, 3119 lines, `SceneEditorPage` takes 69
parameters). Everything scene-related lives on one vertically
scrolling page, in this fixed order:

1. `ClayPageHeader` ("Scene editor" + subtitle).
2. Error banner (dismissible, `sceneError`).
3. `CollectionCard` — collection chips + create/rename/delete.
4. `SourcesCard` — NEW SOURCE buttons (TEXT/IMAGE/VIDEO/CLOCK/
   TIMER) + one row per reusable source (rename, text/media edit,
   refcount, ADD TO SCENE into the editing scene).
5. CREATE NEW SCENE button.
6. `TransitionCard` — global live-switch transition picker + demo
   canvas (`TransitionDemoCanvas`, aspect follows scene
   orientation).
7. One `SceneCard` per visible scene. Collapsed: name, ACTIVE pill,
   status line, USE / EDIT / COPY / DELETE (+ REMOVE FROM
   COLLECTION in custom collections). Expanded (`isEditing`):
   rename field, Canvas Landscape/Portrait toggle,
   `ScenePreviewCanvas`, `LayerInspector` (below canvas),
   `LayerListEditor`, action buttons.
8. `AddScenesCard` (custom collections only).

Non-scene screens (unchanged by this redesign except navigation
fit): STUDIO home (`StudioHomePage`), STREAM workspace
(`StreamWorkspacePage`: RTMP destination, video profile incl.
stream orientation, transport), AUDIO mixer, TOOLS, SETTINGS,
hidden ABOUT/TERMS/PRIVACY legal pages. All dialogs
(`ClayDialog`): stream-key entry, Accessibility disclosure,
delete confirmations (scene/collection/source).

## 2. Existing navigation flow

- No NavHost, no routes, no arguments, no back stack. The activity
  owns `var page by mutableStateOf("STUDIO")` (`MainActivity.kt:55`)
  with string keys (`STUDIO/STREAM/SCENES/AUDIO/TOOLS/SETTINGS` +
  hidden `ABOUT/TERMS/PRIVACY`); `StudioShell` switches with
  `when (state.page)` (`AppShell.kt:292`); the bottom `ClayNavDock`
  (6 entries) calls `onPageChange`.
- System back: `BackHandler(enabled = page != "STUDIO")` collapses
  EVERYTHING to STUDIO (legal pages return to SETTINGS). There is
  no way back from SCENES to a scenes list — there is no list.
- "Editing" is an inline expansion, not a destination:
  `editingSceneId` expands one `SceneCard` in place; DONE collapses
  it. Leaving the page loses nothing persisted (writes are
  immediate) but loses all transient UI state (see §3).
- Page identity is not persisted: every launch starts at STUDIO.
- Scene switching while live: USE sets active + editing, persists,
  and (courtesy-gated) pushes the fresh active encoding via
  `RtmpBroadcastService.requestSceneUpdate` (`MainActivity.kt:388`).
  There is no pending/saved/draft distinction — every edit is
  immediately the saved state, and the active scene's edits apply
  to the next live push, not the running frame (K8 model absent).

## 3. Existing UI components

Design system (retained — this is our visual identity, not the
problem): claymorphism via `AppTheme.kt` (`MgsPalette`: background,
surface, text, muted, primary, accent, success, warning, alert,
tones; `clayRaisedModifier`/`clayInsetModifier`, `ClaySurface`) and
`ClayComponents.kt` (17 components: Button, TextField, OptionGroup,
ToggleRow, NavDock, Dialog, StatusPill, Stat, MenuRow, IconButton,
IconBadge, Swatch, PageHeader, SectionLabel, KeyValueRow, Groove,
ButtonRow). Icons: Material `Icons.Rounded` + 4 local drawables
(launcher/bubble/clay-mark/status — no content assets).

Scene-page components (`SceneEditorPage.kt`): `ScenePreviewCanvas`
(K3 gestures: 0 pending / 1 move / 2 pan / 3 pinch / 4 corner /
 5 rotate; tap-to-select topmost; zoom/pan viewport with reset;
 selection ring + corner/rotate handles; K5 lock gates),
`LayerInspector` (K4 numeric center/size/rotation + reset; K5
read-only note when locked), `LayerListEditor` (5 ADD buttons +
rows, top-is-front), `LayerRow` (header: visibility, lock,
name, `z•anchor•hidden•locked` badges, step arrows, expand,
delete; expanded: DUPLICATE/TO FRONT/TO BACK + kind-specific
controls + `AnimationSection` + anchor + Margin/MaxWidth/Opacity
sliders + 6 style controls + link/unlink/override), plus
`ImageLayerThumbnail`, `ScaleModeRow`, `StyleSwatchRow`,
`LayerSlider`, `VideoLayerCard`, `TransitionCard`.

Transient (composition-only, lost on navigation): selection,
viewport, `expandedLayers`, inspector drafts. Persisted: scenes,
sources, collections, active id, transition (`ScenePrefsStore`,
SharedPreferences, write-through every mutation, self-healing).

## 4. Features already implemented (engine is ahead of UI)

Scene engine (all preserved as-is; the redesign is IA + screens,
not engine): K1 collections/identity; K2 source registry (shared
sources, scene-local placements, overrides, refcounts, implicit
GC, explicit orphans survive); K3 free transform
(dx/dy/scalePct/rotDeg) + direct manipulation + shared
preview/GL geometry core (parity pinned ≤ 1 px); K4 numeric
inspector + canvas handles; K5 duplicate/reorder/lock/visibility
+ codec v9; J2 real video layers (decoder budget, lifecycle);
J3 animations; J4 transitions + live switching; H9 clock/timer
widgets (rendered, never stored); H8 live scene push path;
codecs v1–v9 with migration; isolation pins (editor chrome never
in output). 899 JVM unit tests green on both kotlinc gates.

## 5. UI elements to remove, simplify or relocate

REMOVE from user sight (keep engine): the single-page stack
itself; per-scene inline editors (N scenes × full editor on one
scroll); `TransitionCard` from the scene flow (relocate to live/
switch settings); `SourcesCard` as a permanent top block (its jobs
split between Source Picker and per-source config); `AddScenesCard`
inline block (fold into collection overflow); technical subtitle
copy ("The active scene is used on your next GO LIVE" →
state-driven Save/Live indicators); the 69-parameter page
(constructor fan-out becomes per-screen state holders).

SIMPLIFY: `LayerRow` expanded dump (20+ controls incl. sliders,
swatches, link/unlink, animation) → row keeps identity +
visibility/lock/reorder/overflow; everything else moves to the
contextual inspector. SceneCard button rows (USE/EDIT/COPY/DELETE/
REMOVE) → card tap opens editor; overflow holds the rest.

RELOCATE: ADD TEXT/IMAGE/VIDEO/CLOCK/TIMER → Source Picker
categories; Canvas orientation toggle → editor top bar (K6:
per-orientation editing); rename → home overflow + editor title;
collections → home-level switcher, not above every scene.

## 6. Existing functionality that must be preserved

Every §4 engine behaviour; write-through persistence + self-heal
(ScenePrefsStore contract); H8 live-switch path and transition
engine; video decoder budget + lifecycle; backward-compatible
codecs; preview/GL parity; isolation pins; the clay design system
and all accessibility labels/talkback behaviour; FEATURE_BASELINE
items (streaming, audio, tools, settings, legal); PR #2 stays
open/mergeable; no identity/signing change.

## 7. Missing functionality (vs the product directive)

- No Scenes Home (grid/list, thumbnails, overflow, empty state).
- No dedicated Scene Editor destination (canvas-first layout,
  ADD SOURCE / LAYERS actions, contextual toolbar).
- No Source Picker (bottom sheet/screen with categories +
  honest availability states + per-source config workflows).
- No Layer Manager screen (reorder/visibility/lock/select-return).
- No contextual inspector screen (per-kind properties only).
- No template/theme browser, model, or assets (K7 greenfield).
- No per-orientation placements: `scene.orientation` only flips
  canvas aspect; one layout per scene (K6 core work).
- No saved/unsaved/pending/live state model (K8 greenfield —
  `pendingLive` today is only a GO LIVE permission flag).
- No Compose UI tests, no `androidTest`, no screenshot
  infrastructure (see §8 verification note).
- Back stack / route args / persisted UI state (page, editor
  scene, selection) do not exist.

### Source availability matrix (actual, honest)

| Category | State | Evidence |
|---|---|---|
| Screen Capture | UNAVAILABLE as source | MediaProjection pipeline exists for broadcast only; no SCREEN layer kind; must never fork a second session |
| Camera | PLANNED | Zero camera code in tree |
| Image | AVAILABLE | Doc picker → loader → preview + GL |
| Video | AVAILABLE | Picker → budgeted decoder → preview + GL |
| Text | AVAILABLE | Full entry + styling + preview |
| Graphics | PLANNED | J1 design doc only; no bundled/imported assets beyond app icons |
| Widgets (clock/timer) | AVAILABLE | Local render, no data source needed |
| Widgets (chat/alerts/events/labels) | PLANNED | No data sources exist; nothing fabricated |
| Themes | PLANNED | Nothing exists (K7) |
| Stream Labels | PLANNED | No data sources exist |

## 8. Proposed final navigation architecture

Keep the existing architecture (activity-owned state, stateless
screens, no NavHost dependency — it is simple, JVM-testable, and
already the app convention). Extend it, not replace it:

- SCENES dock destination becomes SCENES HOME (grid + collections
  + create/overflow; thumbnails reuse `ScenePreviewBoxes` off the
  shared geometry core, neutral placeholder when unrenderable).
- New activity-owned `sceneRoute`: HOME → EDITOR(sceneId) →
  sheets (SOURCE_PICKER → SOURCE_CONFIG(kind) → confirm;
  LAYERS; INSPECTOR(layerId)). Sheets are state, not routes:
  back dismisses sheet → editor → home → studio (2-level stack
  + sheet level; replaces collapse-to-STUDIO for the scene flow).
- Per-scene UI state (selection, expanded, viewport bookmark)
  moves from `remember` to an activity-owned per-scene holder so
  back/forward and process recreation preserve editing context;
  page + editor scene persist in SharedPreferences (new keys).
- K6–K10 plug into this skeleton: K6 orientation selector +
  per-orientation placements; K7 template browser route + apply
  flows; K8 saved/pending/live indicators + Apply-to-Live gate on
  the H8 push path; K9 picker categories + widget config honor
  the §7 matrix (PLANNED renders as planned, never fake); K10
  persists new UI state + import/export + regression.
- Engine reuse rule (hard): new screens call the same
  `StudioActions`/activity handlers and pure `scene/*` cores. No
  second registry, geometry model, or preview renderer. New
  screens get JVM-testable state holders where logic lives.

### Verification note (sandbox limits, no local SDK)

Screenshots and Compose UI tests cannot render in this sandbox
(no Android SDK/Gradle; Maven unreachable). The plan, consistent
with standing gates: (1) JVM screenshot tests in CI
(Paparazzi-style, no emulator) with PNG artifacts attached to the
PR run for human review + dimensions/pixel-hash printed to
check-run annotations for agent verification; (2) instrumented
Compose navigation tests on the CI emulator; (3) existing dual
kotlinc gates + exact-HEAD dev/release CI unchanged. A green
Android compile is still not visual acceptance — the PNG
artifacts are.
