# Clay / Glass surface correction review

## Evidence and scope

The user's latest screenshots show actual MGS fields, mixer, Account, Encoder and
Telemetry alongside the requested older ARCSTREAM Clay treatment and three Glass
reference pages. Treat these as design evidence, not as measurements of a new
candidate. Original app data, consent, eligibility, routes and streaming owners
must remain real. Do not reproduce fixture connection states as production state.

Reviewed production owners: ClayComponents, ClayStudioMaterial, GlassMaterial,
NeuSky adapters, StudioBackdrop, SceneStudioHome, SourceMixControls in StudioPages,
StreamControlCentre, AppTheme routing and MaterialReferenceScreenshotTest. Only
visual components and tests change; capture/encoder/transport/audio DSP owners do
not. SourceMixControls still saves through AudioStudioStore.

## Findings -> corrections

| Finding | Cause | Correction |
| --- | --- | --- |
| Flat outlined inputs, a second contour inside the sculpted surface | OutlinedTextField paints its default border over clayInsetModifier | Native TextField editing with transparent Material containers/indicators; one raised Clay field surface, retained recessed Glass/Neu finish; real focused state still drives the shared focus ring |
| Curved edge looks like stacked ledges | Five overlapping narrow/broad convex shadow masks | Three blended masks: opposing broad shoulder lobes and a soft continuous crest; wider shoulders scaled by rank and pressure; existing cast/contact shadows retained |
| Extra plate surrounding scene cards/actions and live-canvas controls | Outer StudioPlate -> inner StudioPlate -> individual rendered controls | Inner grouping is layout only; outer card and individual actionable controls remain, without an intermediate slab |
| Legacy flat wash repaints Clay and Glass | NeuRaisedPlate, NeuRowCard, NeuSwatchPill and NeuRaisedButton paint raisedBrush over material | Wash is restricted to Neu. Clay/Glass use only their renderer-owned finish |
| Mixer rows look carved and excessively tall | Inset well plus 16 compact-space vertical padding and extra gap | Raised luminous Clay/Glass rows, 8 compact-space vertical padding, no redundant label/slider gap; native slider's input/accessibility retained |
| Glass buttons have a tall plate rather than compact reference proportions | Same visible 48dp minimum and padding as Clay | Glass/Hybrid plate minimum40dp with6dp vertical padding, separate minimumInteractiveComponentSize48dp reservation; multiline labels can grow, never a hard clipping height |
| Glass background blends into uniformly muted lavender | Three height-sized ambient circles overlap across narrow portrait screens | Default light Ambient Glass uses separated pink/cyan/violet pools with radius derived from the shorter screen dimension; dark, matte, grid, alternative wallpaper choices retained |
| Glass selected dock looks purple rather than milky | Low neutral opacity plus purple selected overlay | More opaque luminous selected neutral fill and greatly reduced purple tint; semantic action fills unchanged |
| Telemetry rows look carved and values lack the reference small pill | Universal inset helper and half-width value allocation | Raised luminous Clay/Glass rows, Glass-only recessed value pill with non-filling weight; truthful NOT MEASURED strings retained |
| Broadcast metadata inner plate looks carved | Universal inset helper | Luminous elevated Clay/Glass metadata surface; Neu remains recessed |

## Verification boundaries

Previous source eac08151e2d1e5f94068c8663cac6ed9dd4ceabe passed run47308647715:
app2838, Scene231, RTMP67 tests; native8 pass/3capacity skips. Read-only extraction
47308662037 preserved actual PNGs. Reviewed its Glass Live render directly; it
confirms the muted ambient pools, tall Edit plate and selected dock issues above.
This passing **previous** source does not prove the changes described here.

Local corrected source: 149 Python +110 focused Kotlin +241 pipeline contracts
pass. These do not compile Android/Compose or establish visual equivalence.
MaterialFieldSurfaceTest adds actual production-control screenshots for Clay,
Glass and Neu, edit/focus/password callback checks, and minimum48dp button/click
checks. Existing route screenshot and interaction tests remain. Native/emulator
and source-identified fresh renders are required before accepting this candidate.
No exact-match percentage, sustained performance, physical-device measurement or
release qualification is asserted. Additional shadow masks have not been GPU
profiled; simplifying masks is not a measured efficiency claim.

## Corrected exact-source qualification

- Source: `d4dc6443fd66020929df0ccbcdd11dd5f6cf2528`.
- Run47315167199 **SUCCESS** (both Android and emulator jobs).
- App2841 / Scene231 / RTMP67 tests: zero failures/errors/skips.
- Original continuous-chat80 tests /20 iterations: pass.
- Native8mandatory pass,3capacity skips,0fail; skips are not supported-capacity proof.
- Unchanged48dp field-fixture button assertion now passes for Glass too.
- Read-only extraction47315189007 SUCCESS;80 images preserved under exact source.
- Directly inspected final Glass field surfaces, Clay Audio/mixer, Glass Telemetry,
  in addition to preceding correction-source Clay fields/Glass Live.
- APK: `MobileGamingStreamer-0.5.77-debug-d4dc6443fd66-debug.apk` within artifact
  `15831635227` of run47315167199.
- SHA256: `fc208ec30e04032b06a31bc7e1e4773a7150cc4130926a84d229e1d019348ff1`.
- Signer SHA256: `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`.
- Artifact identity/hash are from CI; downloading the APK into this sandbox failed
  at the artifact-storage network boundary. No locally downloaded copy claimed.

The requested field outline/double plate and tall Glass action defects are
corrected and Android-tested. This is **not** a claim of pixel-identical UI:
Telem value wells still do not all hug the trailing edge as in the reference;
brand/header proportions and real-data density differ, reference Studio shows
an alert channel not implemented by the production mix, and physical-device
GPU/performance/keyboard coverage is not established. Source tests/render capture
success cannot turn these remaining differences into a100-percent visual pass.
