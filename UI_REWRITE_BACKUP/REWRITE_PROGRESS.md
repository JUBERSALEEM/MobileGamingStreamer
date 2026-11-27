# ARCSTREAM from-scratch UI rewrite

The backup archive is reference-only. No deleted file has been restored.

## Current state
- New fixed design tokens/theme, shared surface/navigation/switch components, and normal Settings page have been written from scratch.
- Settings callbacks require real state; no demo destinations, fake OAuth, fake telemetry or fake port-test results.
- Active source/resource display branding updated to ARCSTREAM. Package ID, storage keys and OAuth identity unchanged.
- MainActivity and service bridges still target removed APIs; this intermediate tree is intentionally NOT buildable.
- Other screen-specific references are still forthcoming. No claim of screenshot-exact rendering or completed wiring.

## File migration inventory

| Former path | Status |
|---|---|
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AdvancedSettingsPage.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AetherSettingsPage.kt` | New implementation started; integration pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AppShell.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AppTheme.kt` | New implementation started; integration pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AppearancePage.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/BroadcastManagerPage.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ClayComponents.kt` | New implementation started; integration pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ClayLighting.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ClayMaterial.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/DiagnosticsPage.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/GlassMaterial.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MgsMaterialTokens.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MgsStyle.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MgsStyleEngine.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/NeuMaterial.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/NeuSky.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ProductPages.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamControlCentre.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StudioPages.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StudioPalettes.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ThemePrefs.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/product/DestinationSettingsPage.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/product/MgsPillToggle.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/product/OrientationLanesCard.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/accounts/AccountsPage.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/canvas/SceneCanvas.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/canvas/SceneCanvasOrientationSelector.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/canvas/ScenePreviewMeasure.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/chat/ChatStatusPanel.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/components/LayerControls.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/components/RenameDialog.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/components/SceneErrorBanner.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/components/StudioEmptyState.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/editor/SceneEditorScreen.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/editor/SceneEditorToolbar.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/editor/SceneEditorTopBar.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/CollectionSelector.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/ImportPreviewDialog.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/MiniScenePreview.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/SceneHomeCard.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/ScenesHomeScreen.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/TemplatePickerSheet.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/inspector/LayerInspectorSheet.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/layers/LayerManagerSheet.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/live/LiveTransitionSection.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/sources/SourcePickerSheet.kt` | Deleted; replacement pending |
| `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/themes/ThemePickerSheet.kt` | Deleted; replacement pending |
