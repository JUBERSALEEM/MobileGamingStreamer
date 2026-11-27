# ARCSTREAM UI migration progress

## Implementation status
New implementations have been written from scratch for 37 of the 47 inventoried files.
The other 10 belong to the removed multi-theme engine and are intentionally retired,
not recreated. ArcstreamControls.kt adds the new shared form/page/dialog primitives.
No old UI implementation has been restored.

## Important remaining work
These are new presentation implementations, NOT an integrated, buildable app yet.
MainActivity, retained overlay services, older state consumers and tests still use
removed APIs. Adapters must map their real models/actions into the new view contracts.
The GL scene renderer must be attached to the new canvas host; no fake preview is drawn.
The floating service's old rendering is still present and must be migrated separately.
No build, Android screenshot or screenshot-exact validation has been claimed.

The supplied reference defines Settings. Other screen layouts are new designs using
its fixed colors, surfaces and controls, pending more specific references.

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
