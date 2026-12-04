# Reference-led UI upgrade — working implementation, NOT final approval

## Reference interpretation

Nine supplied 20261201 screenshots show three complete finishes across Live,
Studio and Telemetry. They define a visual language, not a request to restore
old version strings, invent connected accounts or replace functional routes.

- Glass: diagonal pink/lavender/cyan ambient field; translucent raised cards;
  crisp upper white edge, softer lower rim. Text remains solid near-black.
- Clay: pale lavender ground, milky crown, violet lower body, restrained soft
  shadow; rounded nested controls, not a dark outline around every card.
- Neu: lavender tone-on-tone ground/body, opposing casts, recessed fields/rows;
  violet selected actions. The current default ice-blue palette does not match.
- All: common text geometry, bold sentence-case titles, compact section labels,
  consistent page gutters and vertical rhythm. No UI should be made compact by
  shrinking important text to 7–9sp or reducing action targets below 48dp.
- Semantic green/red/amber remain status colors. Decorative violet is not evidence
  of LIVE, connection, available measurements or a working receiver.

## Starting-source preservation

The real checkout at the start of this request is at e1dc6cb on the required
arena/335c0c6e-mobilegamingstreamer branch, **not** the previously reported
qualified runtime HEAD. It contains 188 modified tracked files, 5 tracked deletions
and 331 untracked entries before this request. Remote branch reports d761b26.
No reset, checkout, clean, historical restoration, branch switch or blanket stage
has been performed. A local pre-edit tracked patch/status and copies of each
edited existing file are under .cache/ui-redesign. Those caches are not delivery
artifacts or committed source. Existing untracked files are preserved in place.
This discrepancy must be resolved safely before publishing an exact-source build;
never push a reconstructed partial source over the verified remote history.

## Audit of ownership and mismatch

Main host: AppShell/StudioShell -> StreamControlCentre, StudioPages, settings,
BroadcastManagerPage, AppearancePage, DiagnosticsPage and ProductPages. They
share MgsTheme, ClaySurface, ClayComponents and style-engine dispatch, but used
material-specific row structures, inset sizes and oversized nested corners.

Scene route: ReferenceSceneStudio -> SceneStudioHome / SceneEngineEditor.
Home replaced the host's palette with hard-coded blue/mint/sand plates and shrank
important descriptions to 7–9sp. Editor mapped GLASS to CLAYMORPHISM: passing
colors alone could not produce the host Glass renderer. Imported standalone
engine must keep a fallback; host theming cannot change programme pixels/models.

Floating route: native Android windows -> OverlayTheme -> OverlayStudioDrawable,
LiveDashboardView, FloatingAudioPanel, chat and pill controls. Palette resolution
was already shared, but inactive Neu used a contrasting gradient/stroke and text
used the system font rather than bundled Inter. Floating over arbitrary game pixels
requires a more opaque background than app-internal Glass, not game-frame blur.

Settings compatibility layer: NeuSky / SettingsThemeTokens already dispatch most
surfaces to the active material; their names do not mean the selected finish is Neu.
Existing saved alternate pigment, light/dark/system and legacy Hybrid preferences
must remain valid. Navigation/canvas geometry must not be globally density-scaled.

## Implementation in this working batch

- Default Neu repigmented to lavender/violet, with separate page/raised/inset roles
  and unchanged semantic status meanings and alternate palette selection.
- Unified Inter hierarchy across finishes; readable header/status sizes and icon
  now contained within its tile. No system fontScale override.
- Main-page content insets/corners normalized (Studio, Account/product, settings,
  appearance, advanced, broadcast manager); reduced overspread Clay/Neu shadows.
- Diagnostics rows now use one inset-plate structure across finishes rather than
  Neu-only separators, alternate spacing and smaller value text.
- Scene home no longer repaints host palette; descriptions >=11sp, action minimum
  48dp and common host header; its model, preview and callbacks remain intact.
- Optional SceneSurfaceSkin contract allows editor raised surfaces and wells to
  use the host's actual Glass/Clay/Neu renderer. Standalone fallback preserved,
  no app dependency in scene-engine. Original upstream hash records retained;
  the edited component's integration adaptation is explicitly recorded.
- Native inactive Neu surfaces use the same tone rather than a blue gradient/
  stroke. Floating HUD/audio use bundled Inter, resolved on construction rather
  than on refresh, preserving opaque text and safe Glass background opacity.

## Verification so far

- Latest local Python suite: **145 checks pass**, including seven new redesign
  source/contrast checks, plus **110 focused Kotlin tests pass**.
- Pipeline harness after native-font edit: 241 pass / zero failures, 32 classes.
- Source contrast test checks default Neu text/muted/action ink >=4.5:1 against
  page, surface and inset in light and dark modes; no contrast assertion removed.
- Existing Neu expected-color test updated for the deliberately changed reference
  colors; its separate-role, alternate-palette and contrast assertions retained.
- Imported-source verifier finds a **pre-existing SourceCrop.kt hash mismatch**;
  do not silently bless that unrelated change as part of this UI redesign.
- Full-tree diff check finds two pre-existing trailing blank-line warnings in
  StudioStatusTest/FloatingStatusTest; not rewritten as unrelated cleanup.

## Still open — do not call this a finished whole-app redesign

Android compilation and fresh production-page renders have NOT run for this
batch. Old audit/ui-render-review images are historical, not post-change proof.
Need review every routed page, editor tool/inspector/source sheets, dialogs,
landscape, IME, long labels, large system text, all dark/alternate palettes and
floating HUD/chat/audio expansion. Some editor switches/chips/sliders still own
special material recipes; the main plate/well bridge alone is not universal parity.
Scene collection now uses a two-column phone grid, reverting to one column below
300dp available width or at fontScale >=1.3. All Edit/Select/Rename/Copy/Delete/Take
callbacks remain available. Stream metadata now has the same label/inset hierarchy
in every finish. Navigation hierarchy/placement and destination rows still require
final visual review. Production render fixture coverage was expanded with 21 main
host route/theme combinations (settings, broadcast manager, advanced, output
engineering, about, terms, privacy); those fixtures have NOT yet executed. No APK/version/signature/delivery claim is made. No CI has
been dispatched for this incomplete batch and no streaming regression acceptance
has been inferred from source checks.


## Deep cross-check follow-up

The nine originals are preserved under `reference-design/` with SHA-256 and real
1440x3120 dimensions; the chat display was scaled. They are reference inputs,
not fresh candidate screenshots. Header now uses the two-capsule hierarchy and
host-owned three-finish selector. Narrow/large-text screens deliberately wrap
rather than shrink targets. App name/version, actual account state and available
features are not forged to reproduce the sample text.

Primary navigation now follows Live / Studio / Account / Encoder / Telemetry,
routing to the existing real feature owners. Audio remains in the Studio switch;
Settings/light-dark remain in header actions. Swipe order has matching routes,
no wrapping, and preserves child-gesture priority. The previous swipe test's
expected next route was intentionally updated for the new navigation; edge and
invalid-input assertions remain and intermediate routes were added.

Latest local checks: **146 Python checks**, **110 focused Kotlin**, **241 pipeline
Kotlin** pass. Added an Android interaction test for all three theme callbacks,
back, settings and light/dark actions. No claim that it has run locally.

Fetched remote history read-only. Temporary-index comparison proves the restored
workspace is the remote's qualified source plus a bounded intentional UI delta;
no streaming source delta. Plan: preserve the restored snapshot in a local commit,
join the existing remote ancestry retaining this exact tree, then push once for
consolidated Android qualification. No force-push, switch, reset or file cleanup.
The imported SourceCrop verifier mismatch was the already-qualified public
geometry contract; its original hash is retained and adaptation now documented.
The separate RTMP provenance verifier reports a pre-existing RtmpClient mismatch;
no transport source has been changed or silently rehashed for this UI work.

The consolidated workflow now retains actual generated production-page PNGs and
exposes compile/test errors directly. CI results and image review remain pending;
no 100-percent visual claim is made from source or test counts.

### First Android qualification and reviewed corrections

Run 47277137551, runtime bd30154, compiled/packaged and executed 2,832 app tests:
**2 failed**, both existing native-overlay tests finding the new font holder's
initializer-order bug. Scene 231 and RTMP 67 passed; native mandatory 8 passed,
three existing capacity probes skipped. This is NOT a qualified candidate.
Read-only extraction 47278354789 preserved 60 exact-source PNGs under
`audit/ui-reference-upgrade/bd30154...`; those are actual renders, not proof that
the failed runtime is safe to install. History was preserved and joined without
force-push or changing the reviewed tree; clean fast-forward retrieved evidence.

Reviewed actual Glass Live/Telemetry, Clay Audio/Scene home, Neu Live/editor
renders against original references. Corrections batched before the next run:
font holder initialization moved before dependent TextViews; semantic success and
white fills use strong Glass opacity (ON switches/knobs must not disappear);
selected Glass dock uses a light plate rather than an accent outline; shared
legacy dock delegates to production dock; removed Neu-only duplicate quality
section before Go Live (same controls remain in Encoder); Telemetry header uses
Preview live rather than a redundant full-width Settings-back button. Added
Glass Scene home/editor fixtures and a source regression check for initialization.
Latest local suite: **147 Python / 110 focused Kotlin pass**, diff-check clean.
No assertions removed or failing overlay tests disabled.

### Second qualification and final correction batch

Run 47279798019 (1b3143e): production/instrumentation compiled; original overlay
startup tests now pass. App **2,834 tests / one failure**, Scene231/RTMP67 pass;
native8 mandatory pass/three capacity skips. Remaining failure is the existing
ClayEngineStructureTest selection-state assertion after dock delegation. Fixed
by explicitly forwarding selectedState from the compatibility dock into the
shared renderer, while disabling only the selected dock's decorative rim. The
assertion is unchanged. No selection state is spoofed by a comment/test string.
Read-only extraction 47279834615 preserved 62 actual PNGs for this source.

Additional cross-check corrections in the same final source batch: selector
visual track 34dp inside 48dp targets, reference-proportioned Live headings and
pill destination outlines; Scene editor host now paints the actual shared ambient
field rather than flattening Glass behind the editor. Added actual native
floating-pill/four-tab render fixtures for Glass and Neu as well as existing Clay,
with existing visibility/focus/state-owner assertions retained. Screenshot upload
and extraction now include those native PNGs, not only reference_*.png names.

A comparison viewer under audit/ui-reference-upgrade/index.html displays original
references beside actual source-identified Android screenshots. It is explicitly
not a web mockup of the app. It labels missing originals/captures and failed
candidates; recorded images or a successful build cannot produce a fabricated
100-percent similarity score.

### Reference hierarchy correction before final approval

Run 47282090369 was deliberately canceled/superseded, NOT passed, after the
remaining Scene render mismatch was confirmed: live canvas still displaced the
scene grid/mixer from the primary viewport. Matching read-only extraction
47282121988 was canceled too. No overlapping replacement build is permitted.
The corrected Scene home now places Scenes, then the **same SourceMixControls**
used by Audio, then the retained live-canvas editor/monitor. It adds no audio
source, projection or audio policy and does not fabricate an alert channel.
Two interaction tests explicitly scroll to the retained lower preview before
checking its button/geometry; every original picker/geometry assertion remains.
No timeout or assertion relaxed. This is a genuine reference-layout correction,
not an infrastructure rerun of identical source. Local script suite remains147
pass, with the new item-order/shared-mixer contract included.

### User-corrected Clay treatment and button text

The latest supplied images explicitly reject the existing Clay finish and text
placement. Shared Clay painter now uses top-down cushion lighting for the default
orientation (explicit other gradient settings remain available), brighter inset
top roll and stronger soft lower extrusion, using the real recipe bevel width.
This is real shadow/volume painting, not generated image assets. Shared buttons
now reserve bounded label width beside icons, reduce excessive tracking/padding,
use explicit line height and allow two centered lines rather than clipping long
labels. Segmented options fill their own width with centered, padded multiline
labels, fixing the left-biased selected Auto label visible in the supplied image.
All action owners, minimum48dp targets, eligibility and selection remain unchanged.
Added Android geometry/click tests and local source regression coverage.

Previous run47283643205 failed: Maven returned429 for Robolectric artifacts;
Android/native emulator job passed, but missing JVM renders are NOT a pass or
visual acceptance. No claim of pixel equivalence or qualified redesign APK.

### Full-perimeter curved Clay edges

User requested a fully curved 3D edge rather than only a top highlight. Shared
Clay convex surfaces now have a continuous zero-offset blurred shoulder around
all sides/corners, with broad upper-light/lower-shade lobes, the existing narrow
specular roll, and a close contact shadow under the existing soft cast shadow.
Shoulder width scales Chip/Control/Card and contracts with press pressure. Insets
retain recessed lighting; Glass/Neu unchanged. No layout/callback/capture changes.
Local148 Python +110 focused Kotlin pass; Android rendering and graphics cost
remain unverified (no performance claim). Superseded run47308320033 and its
read-only extractor47308331746 canceled before replacing this candidate; neither
is accepted as a passing qualification. Full-edge visual acceptance pending.

### Deep Clay/Glass surface-owner correction

See MATERIAL-SURFACE-REVIEW.md for the owner-by-owner analysis of the supplied
field/Account/Encoder/Telemetry/mixer screenshots and Glass reference comparison.
This consolidated batch removes default field borders, legacy gradient overpaint
and intermediate nested Studio plates; refines a single continuous Clay shoulder;
uses raised luminous mixer/metadata/telemetry rows; separates compact Glass visual
button height from48dp interaction bounds; and corrects muted Glass ambient pools
and the selected neutral dock. Existing callback/state/streaming owners remain.
Adds real field-control render/edit/focus/password and button-hit/click tests.
Local149Python110focusedKotlin241pipeline PASS. No local Android SDK.

The now-finished prior run47308647715 is SUCCESS for eac0815 (app2838, Scene231,
RTMP67, native8pass/3capacity skips). Read-only extraction47308662037 succeeded;
its preserved Glass Live render was directly inspected. That is evidence for the
previous source, not visual approval or a qualified APK for these new changes.

### Android-discovered compact Glass target correction

Run47312282752: compilation passes; app2841 tests/one failure. New field test
caught Glass button semantics reporting40dp even though the minimum-interactive
layout surrounded it. The clickable was inside the expansion modifier. Corrected
modifier order puts click/semantics OUTSIDE the48dp layout while the renderer stays
inside at40dp. The48dp Android assertion is unchanged. Field edit/focus/password
checks and every other app test passed. No duplicate test run while native job
remains active. Local149Python110focusedKotlin pass after boundary fix; pipeline
241 passed for the batch. This retry is for an observed accessibility defect,
not a cosmetic-only or identical-source rebuild. New source contract checks the
clickable-before-expansion ordering so it cannot silently regress.

Native job47312282752 now completed SUCCESS; source qualification remains FAILURE
because of the one48dp assertion. Read-only extraction47312310593 preserved the
new field fixtures and page captures. Directly inspected reference_clay_field_surfaces.png
and reference_glass_stream_lavender_phone.png: field default borders removed;
Glass Edit/add/go-live plates are shorter, pink/cyan pools distinctly separated.
These are reviewed actual Android captures, not mockups and not pixel-identity
approval. Only the observed click-boundary fix is included in the corrected retry.

### Corrected qualification completed

Source d4dc644, run47315167199 SUCCESS: app2841/Scene231/RTMP67 all pass;
originalchat80/20pass; native8mandatory pass/3capacity skips. Crucially the
unchanged Glass48dp assertion now passes. Extraction47315189007 SUCCESS with80
source-identified images. Reviewed final Glass field, Clay mixer and Glass
Telemetry captures. Exact APK filename/hash/artifact and visual limitations are
recorded in MATERIAL-SURFACE-REVIEW.md; no100-percent-match or physical GPU claim.
No extra build is needed for this documentation/evidence-only update.
