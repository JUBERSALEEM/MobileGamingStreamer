# ARCSTREAM UI migration progress

## Implementation status
New implementations have been written from scratch for 37 of the 47 inventoried files.
The other 10 belong to the removed multi-theme engine and are intentionally retired,
not recreated. ArcstreamControls.kt adds the new shared form/page/dialog primitives.
No old UI implementation has been restored.

## Build/integration status — 0.5.43
- Activity state/actions are adapted in ArcstreamWiring.kt and ArcstreamActivityBridge.kt; no old screen implementation was restored.
- Runtime app-theme preferences are removed; retained Android View overlays use fixed ARCSTREAM roles.
- Actions run 46032388646 at 5b37d28c4e7529abe4e0882ade36da708b903074 passed production/test compilation, all 2331 tests, lint, signing/zipalign and emulator install/launch.
- Real Compose captures were produced for Settings, Stream, Scenes and Audio, as CI artifacts only (no screenshots added to app source).
- v0.5.43 is explicitly a UI-review prerelease, not full feature acceptance.

## Known limitations / remaining acceptance
- Scene previews show saved overlays, not captured gameplay; video uses a still thumbnail.
- Layer properties and transforms use controls; former canvas resize/rotate handles and viewport interactions need parity work.
- Advanced scene/source/collection workflows need a complete UI parity/device review.
- Supplied reference muted text has ~3.94:1 contrast on the darkest background; no WCAG AA claim is made for normal-sized muted copy.
- Full device streaming, OAuth and visual acceptance remain pending. Emulator smoke verification is install/launch only.
- New screenshot tests record actual output but do not establish screenshot-exact parity to user references.

## Rewritten files
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AdvancedSettingsPage.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AetherSettingsPage.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AppShell.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AppTheme.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AppearancePage.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/BroadcastManagerPage.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ClayComponents.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/DiagnosticsPage.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/NeuSky.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ProductPages.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamControlCentre.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StudioPages.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/product/DestinationSettingsPage.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/product/MgsPillToggle.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/product/OrientationLanesCard.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/accounts/AccountsPage.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/canvas/SceneCanvas.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/canvas/SceneCanvasOrientationSelector.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/canvas/ScenePreviewMeasure.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/chat/ChatStatusPanel.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/components/LayerControls.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/components/RenameDialog.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/components/SceneErrorBanner.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/components/StudioEmptyState.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/editor/SceneEditorScreen.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/editor/SceneEditorToolbar.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/editor/SceneEditorTopBar.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/CollectionSelector.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/ImportPreviewDialog.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/MiniScenePreview.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/SceneHomeCard.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/ScenesHomeScreen.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/TemplatePickerSheet.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/inspector/LayerInspectorSheet.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/layers/LayerManagerSheet.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/live/LiveTransitionSection.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/sources/SourcePickerSheet.kt`

## Retired old theme engine files
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ClayLighting.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ClayMaterial.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/GlassMaterial.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MgsMaterialTokens.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MgsStyle.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MgsStyleEngine.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/NeuMaterial.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StudioPalettes.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ThemePrefs.kt`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/themes/ThemePickerSheet.kt`

## Corrective wiring pass after 0.5.43 review

The sparse 0.5.43 review build is not the latest UI implementation. The phased
corrective work is recorded in `docs/ARCSTREAM_PARITY_VALIDATION.md`, with the
callback inventory in `docs/ARCSTREAM_WIRING_AUDIT.md`. Source 627dfb5 passed unit
tests, lint, APK verification and emulator launch. Original screen implementations
were not restored. Device/OAuth/broadcast and visual acceptance remain explicitly
unverified; do not infer parity approval from those CI results.
