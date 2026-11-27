# Backup → new UI: control-level comparison

Baseline: root `UI_REWRITE_BACKUP/pre-rewrite-source-and-wiring.tar.gz`, extracted
read-only under ignored `build/backup-ui-reference/`. This review compares actual
control rendering and navigation, not `actions.*` occurrence counts. The prior
callback audit did not establish visible UI parity.

## Confirmed gaps before this pass

| Area | Backup evidence (paths relative to package) | New UI before this pass | Required correction |
|---|---|---|---|
| Narrow screens/font scaling | responsive ClayButtonRow controls | AppShell four intrinsic-width actions; long Row actions may clip | equal-width nav, wrapping actions, small-screen bounds tests |
| Audio | StudioPages.kt:975–1180 mixer/status/bridge | source/mute/bridge exist but are a tall undifferentiated form | explicit sections and honest voice-chain diagnostics |
| Floating controls | AdvancedSettingsPage.kt:122 SHOW when ready | bridge disables control once permission is available | keep show action operable, restore advanced entry |
| Capture test | AdvancedSettingsPage.kt:71–78 separate start/stop | same constant label whether active or stopped | truthful start/stop state and advanced entry |
| Stream telemetry | StudioPages.kt:633–773 bitrate/outputs/stats | telemetry omits output states, governor rates/proof and viewers | render all real values; unavailable is not zero |
| Per-output summary | StudioPages.kt:1282 dimensions/auto bitrate/save state | no dimensions or saved/dirty state | actual dimensions and selected-mode result |
| Scene home operations | studio/home/SceneHomeCard.kt popup rename/delete | only open/activate/duplicate | visible rename/delete with existing confirmation |
| Collection navigation | studio/home/CollectionSelector.kt | collection/source/transition stacked behind one hidden toggle | separate visible entry points, active name/count/empty state |
| Editor selected layer | studio/editor/SceneEditorScreen.kt:103–185 | canvas tap selects only; no inspected layer opens | tap opens inspector, explicit inspect and selection toolbar |
| Geometry | studio/inspector/LayerInspectorSheet.kt:269–466 | only offset/scale/rotation sliders | center X/Y, width/height, FIT/FILL/FULL/reset, same measurement math |
| Layer manager | studio/editor/SceneEditorScreen.kt:188–214 | full property cards under canvas; manager component unused | discoverable manager and inspect/select controls |
| Live apply | scene/SceneLiveApply.kt; editor top bar | push enabled for any broadcast, status not shown | exact canPush gate, staged/applied/failed feedback |
| Editor transitions | studio/editor/SceneEditorScreen.kt:254 | only hidden in home library | explicit editor transition entry |
| Source sharing safety | studio/sources/SourcePickerSheet.kt | no placement count or delete guard in source card | ref counts, inheritance vs local override and cap explanation |
| Multiline input | BroadcastManagerPage.kt:75; inspector text | every BasicTextField singleLine=true | genuine multiline description/overlay/source text |
| Metadata limits | BroadcastManagerPage.kt uses BroadcastMetadata.cap | raw unbounded edits | preserve limits and validation feedback |
| Accounts truth | studio/accounts/AccountsPage.kt:206–368 | authorization can be displayed as DISCONNECTED idle chat | accountLinkStatus + actual grant/auth failure detail |
| YouTube recovery | accounts:266,284 | no create-channel link/quota view | channel creation/retry and real quota |
| Chat status/history | studio/chat/ChatStatusPanel.kt | not called from any reachable route | settings account chat status/latest-message preview |
| Diagnostics | DiagnosticsPage.kt:105–118 audio/privacy | missing audio fields; copy report only five fields | same fields displayed and copied, no credentials |
| Coming soon providers | studio/accounts/AccountsPage.kt:529–595 | absent informational capability list | restore truthful non-operable capability descriptions |
| Media info | inspector:852–1060 | only replace action; no asset metadata/live pause note | URI/load failure, dimensions/duration and paused/live explanation |

## Acceptance method

Each correction gets code evidence and interaction/bounds tests where possible.
CI compile, tests, lint and launch remain separate from physical-device/OAuth/live
broadcast acceptance. Screenshots must be inspected before claiming visual approval.
App theme engine removal remains intentional; content scene style presets remain.

Implementation batches and test results are appended below, not inferred from
this checklist. This document does not certify anything still awaiting checks.

## Batch 1 — navigation/layout and settings visibility

Implemented equal-width selectable navigation tabs, wrapping editor/card action
rows, bounded page titles and keyboard-aware scroll forms. Long descriptions are
multiline again and metadata field limits match the backup model. Floating controls
remain operable after permission is granted; capture tests say Start/Stop. Stream
has direct visible shortcuts; output editors are named disclosures with dimensions,
effective bitrate, dirty state and real mode-plan summaries, also reachable from
Advanced. These are code changes; device visibility testing is still pending.

## Batch 2 — selected-layer editor restored in new presentation

`studio/editor/ArcstreamEditorWorkspace.kt` replaces the giant inline property list
with visible Layers/Add source/Scene styles/Transitions panels and a selected-layer
action strip. Canvas taps and manager Inspect open an actual inspector. Numeric
center X/Y, aspect-locked W/H, FIT/FILL/FULL/reset use the same pure geometry core
as backup; anchor rectangles now come from the renderer's measured inputs, not
fabricated dimensions. Delivery status uses SceneLiveApply and its exact canPush
gate. Media details read the real asset asynchronously, including failure state.

## Batch 3 — home/library, accounts and real telemetry

Scene cards now expose Rename/Delete directly. Collection name/count and separate
Collections/Sources/Transitions entry points stay visible. Sources show placement
reference counts, cap and inheritance explanations, and referenced sources cannot
be deleted accidentally. Accounts distinguish grant status from chat transport,
show denied/expired/failed details, no-channel repair, real quota/viewer notes,
shared latest messages, and non-connectable future API capability descriptions.
Stream telemetry now renders the omitted governor/output/viewer/freshness values.
Diagnostics export uses exactly the same safe field list as the screen, including
audio. No sample account, message, viewer count or port success was introduced.

## Additional side-by-side finding — configured endpoints were not editable

The Settings row's configured branch toggled selection instead of opening the
endpoint editor. Thus `onUpdateCustomDestination` had a reference but no usable
entry for an already configured RTMP endpoint. Fixed: row/Configure opens editing,
selection uses its separate switch, Delete is offered in Settings with the existing
confirmation. YouTube Configure opens Accounts. Endpoint-format validation is
explicitly local and never claims network success (the backup's standalone
DestinationSettingsSection test callback was not mounted by its shell).

Overlay comparison: backup/current FloatingControlService, LiveDashboardView,
OverlayChatController and OverlayChatCardsController retain their function sets
and control-label literals (apart from the authorized app-name replacement).
This is a code cross-check, not a device-window/gesture visual acceptance claim.

## Batch 5 — second review of interaction details

Restored front-first drag reorder handles in the layer manager (stable layer-key
pointer input; current row-height thresholds; same persistent display-index action),
not just callback mentions or front/back buttons. Restored About developer/product
information and direct legal shortcuts, plus the Audio voice-chain explanation.
App-theme controls remain intentionally removed per the redesign instruction.
Transition preview now has a real Play control and samples the shared timing,
slide/wipe/zoom/fade math; it is explicitly a simplified diagram, not gameplay.

## Behavioral/visual capture coverage added in this pass

`BackupParityInteractionTest` exercises: all nav tabs inside 320dp bounds at 150%
font; Show floating controls after grant; home rename/delete; manager→inspector→
numeric fields; center-pixel write using a known anchor; FULL transform; invalid
staged push; multiline editing; complete credential-free diagnostics; configured
endpoint→editor→persistent update without toggling; shared-source delete guard;
and authorized YouTube displayed independently of idle chat transport. Test fixtures
are confined to tests. Populated portrait editor/inspector captures join the four
existing normal-page captures, rather than relying only on empty scenes.

First cross-check run compiled and passed all but the Rename test, which matched
two actual controls across the underlying page and open dialog. The test is now
scoped to the dialog; production controls were not removed to make it pass.

## Validation checkpoint and visual-review transport

Source `48b44e3` passed Android workflow 46053311487: **2,352 executed tests,
0 failures/errors/skips**, lint, APK verification and emulator install/launch.
The new pointer tests exercise measured canvas picking and drag-reorder dispatch.
Six captures were generated (four normal pages plus populated editor/inspector).

Because normal artifact download returned EOF at GitHub's blob-storage redirect,
an opt-in CI transport now publishes JPEG review copies of only those six
synthetic Roborazzi fixtures through GitHub check metadata. No PNG is committed,
no live device/account image is read, and the default is off. This permits actual
visual inspection through the available GitHub API instead of declaring screenshots
reviewed from filenames or a successful capture step.

Transport correction: GitHub truncated annotation payloads to 4096 bytes and ten
notices per step. Those partial images were rejected, not treated as reviewed.
The dedicated `Synthetic UI artifact review` workflow instead downloads the existing
synthetic artifact inside CI and publishes neutral review-only check output in
bounded chunks; it does not rebuild the app or mark visual acceptance as passed.

## Actual rendered review — additional defects found and corrected

The neutral check-output transport succeeded. All six JPEG review copies from
validated source f8e94d0 were reconstructed and opened, rather than inferred from
artifact names. Settings, Stream, empty Scenes and Audio showed their controls.
The populated portrait editor revealed overlay drawing outside canvas bounds and
an over-tall preview pushing Layers/Add source below the first viewport. Fixed:
clip the canvas, bound its editor/thumbnail height while preserving aspect ratio,
put the editor toolbar before the preview, and collapse lengthy gesture help.

The image named layer_inspector was still the previous Layer Manager dialog
because capture raced the dialog transition. The capture now asserts the actual
inspector title is displayed and waits for idle first. This filename mismatch is
why screenshot generation alone was not accepted as review. Added an initial-
viewport toolbar visibility test, and canvas picking now exercises the same
retained gesture policy used by the real editor, not the thumbnail tap handler.

A second direct read of backup `SceneCanvas.kt` draw code found styled preview
regressions: border/shadow properties were measured but not painted, and bitmap
previews ignored FILL crop. The new canvas now paints shadow/background/border
and preserves ARGB opacity times animation alpha, with content inset by style
padding and the shared `SceneImageLayer.fillCrop` rule. No old screen restored.

Run 46055654747 compiled and executed 2,353 tests; one screenshot test failed
Espresso idling while waiting for the inspector with a live CLOCK fixture.
The capture now freezes the test clock and advances dialog frames explicitly;
this keeps the clock widget in the capture without disabling production updates.
Fresh green validation and reinspection remain required.

Follow-up capture failures showed the inspector node existed but was not visible
after the long manager scroll. Dialog identity is now keyed by title, so changing
from manager to inspector cannot reuse the previous window/scroll state. Capture
explicitly returns the inspector title to view rather than freezing its clock.
The earlier clock workaround was insufficient and has been removed.

Native screenshot execution still timed out on the long four-layer manager→
inspector scroll sequence (46057119578). The inspector capture now uses the other
real entry, Inspect selected layer, with activity-owned preselection. The separate
manager→inspector interaction regression still runs unchanged; no assertion or
test was suppressed. The long native manager screenshot path is not accepted.

Selected-action capture also hit native idling with the periodic live widget
fixture. The test clock is now controlled from before setContent, with explicit
frame advancement after initial layout, scroll and dialog open (rather than
freezing mid-transition). This is still under validation, not accepted evidence.

## Release validation follow-up

Release run 46068800159 failed before assembly: 2,353 tests executed, one native
screenshot test exhausted the Java heap. No lint/APK/install pass is claimed.
Freezing the Compose clock while a scroll operation waits for frames was not a
valid workaround. The native screenshot fixture now uses static TEXT placements
in place of its CLOCK/TIMER placements and uses normal clock advancement. This
is test-only deterministic capture data, not a production widget change; the
inspector assertion and all interaction/unit tests remain enabled.

Further diagnosis: the timeout consistently occurs on the inspector assertion
*after* the first native hardware capture. The editor and inspector captures are
now separate tests/Activity lifecycles, so a PixelCopy renderer initialized for
the first window cannot leak traversals into a newly opened dialog. Restored the
original live CLOCK/TIMER fixture and default API 35 configuration; no static
substitution or frozen clock remains. Both screenshot assertions still execute.

Native window attempts remained unsuccessful, including separate Activity tests
and API 34. Those hypotheses were not fixes. The long inspector is now presented
as an in-window, full-height scrollable page with Back/Close and system Back,
not a nested native dialog. All inspector controls and manager entry paths are
unchanged; native screenshot and interaction assertions remain enabled. This also
avoids constraining the complete numeric/media/style form to a tall modal window.

## Successful release build and publication

Source d8eb633d75a60fc87594bf585ed7875f7c6c182b passed full release validation
46073216631 and publication run 46074060789. Publication run: 2,354 executed
JUnit tests, zero failures/errors/skips across 195 reports; lint, release assembly,
signing identity, zipalign, upload-copy equality, packaging attestation and API 34
emulator install/launch all successful. The existing v0.5.43 prerelease APK asset
was replaced with explicit user authorization; the prerelease status was retained.
Asset ID 802237999, 58,410,486 bytes; GitHub's uploaded-asset digest matches CI:
fe47b4ed3872640a896e0f2d2fa156ea143f36119d634d1655e05d36529e7267.
Only failure-only diagnostics/uploads and the optional review-only job were
skipped. Release-specific unit/lint tasks are not configured: the workflow uses
testDebugUnitTest/lintDebug before assembleRelease. Physical-device/live-stream/
OAuth end-to-end and fresh screenshot visual approval remain separate acceptance.
