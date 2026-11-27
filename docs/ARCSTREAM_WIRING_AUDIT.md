# ARCSTREAM UI wiring audit

This is a callback-reference inventory, NOT proof that every control is reachable or correct. Interaction tests and human/device checks remain necessary.

- Contracts: 118
- Referenced by new UI: 76
- Explicit legacy aliases: 7
- Missing references: 35

| Action | New UI evidence / disposition |
|---|---|
| `onPageChange` | `ArcstreamActivityBridge.kt:37`; `ArcstreamActivityBridge.kt:47`; `ArcstreamActivityBridge.kt:54`; `ArcstreamActivityBridge.kt:55`; `ArcstreamActivityBridge.kt:93`; `ArcstreamProductionControls.kt:10` |
| `onGoLive` | `ArcstreamActivityBridge.kt:56` |
| `onStopLive` | `ArcstreamActivityBridge.kt:56` |
| `onReconnectCapture` | `ArcstreamActivityBridge.kt:59` |
| `onAllowNotifications` | `ArcstreamActivityBridge.kt:57` |
| `onStartCaptureTest` | `ArcstreamActivityBridge.kt:81` |
| `onStopCaptureTest` | `ArcstreamActivityBridge.kt:81` |
| `onEnableFloatingControls` | `ArcstreamActivityBridge.kt:80` |
| `onEnableAccessibility` | `ArcstreamProductionControls.kt:26` |
| `onDismissAccessibility` | `ArcstreamActivityBridge.kt:207`; `ArcstreamActivityBridge.kt:210` |
| `onConfirmAccessibility` | `ArcstreamActivityBridge.kt:209` |
| `onDismissStreamKey` | `ArcstreamActivityBridge.kt:212` |
| `onConfirmStreamKey` | `ArcstreamActivityBridge.kt:217` |
| `onCopyCrashReport` | `ArcstreamActivityBridge.kt:204` |
| `onDismissCrashReport` | `ArcstreamActivityBridge.kt:202`; `ArcstreamActivityBridge.kt:205` |
| `onServerChange` | `ArcstreamActivityBridge.kt:213` |
| `onKeyChange` | `ArcstreamActivityBridge.kt:214` |
| `onRememberStreamKeyChange` | `ArcstreamActivityBridge.kt:216` |
| `onQualityChange` | Per-destination quality is edited through onSaveDestinationProfile; global quality must not drive the encoder. |
| `onFpsChange` | Per-destination FPS is edited through onSaveDestinationProfile. |
| `onOrientationChange` | Per-destination output orientation is edited through onSaveDestinationProfile; scene orientation has its own action. |
| `onIframeChange` | `ArcstreamActivityBridge.kt:133` |
| `onAbrChange` | `ArcstreamActivityBridge.kt:135` |
| `onDirectTitleChange` | onMetadataChange persists title and direct_title together. |
| `onDirectPrivacyChange` | onMetadataChange persists privacy and direct_privacy together. |
| `onMicMuteChange` | `ArcstreamProductionControls.kt:20` |
| `onDestinationChange` | Multi-output selection supersedes the single legacy destination picker. |
| `onSaveDestination` | onAddCustomDestination/onUpdateCustomDestination supersede the single legacy record save. |
| `onAddCustomDestination` | `ArcstreamActivityBridge.kt:180` |
| `onUpdateCustomDestination` | `ArcstreamActivityBridge.kt:181` |
| `onDeleteCustomDestination` | `ArcstreamActivityBridge.kt:173` |
| `onToggleCustomDestination` | `ArcstreamActivityBridge.kt:51` |
| `onYouTubeSignIn` | `ArcstreamActivityBridge.kt:48`; `ArcstreamActivityBridge.kt:158` |
| `onToggleYouTubeSelection` | `ArcstreamActivityBridge.kt:50` |
| `onToggleYouTubeDualVertical` | `ArcstreamActivityBridge.kt:159` |
| `onSaveYouTubeDualVertical` | `ArcstreamActivityBridge.kt:160` |
| `onClearYouTubeDualKey` | `ArcstreamActivityBridge.kt:160` |
| `onSaveDestinationProfile` | `ArcstreamActivityBridge.kt:79` |
| `onSelectStreamingMode` | `ArcstreamActivityBridge.kt:67` |
| `onVisualModeChange` | `ArcstreamProductionControls.kt:35` |
| `onVisualCustomChange` | `ArcstreamProductionControls.kt:39`; `ArcstreamProductionControls.kt:40`; `ArcstreamProductionControls.kt:41`; `ArcstreamProductionControls.kt:42`; `ArcstreamProductionControls.kt:43`; `ArcstreamProductionControls.kt:44` |
| `onVisualReset` | `ArcstreamProductionControls.kt:45` |
| `onAudioModeChange` | `ArcstreamActivityBridge.kt:137`; `ArcstreamProductionControls.kt:14` |
| `onCreateScene` | `ArcstreamActivityBridge.kt:88`; `studio/home/ScenesHomeScreen.kt:23` |
| `onPushLive` | `ArcstreamActivityBridge.kt:99` |
| `onCreateSceneFromTemplate` | `ArcstreamActivityBridge.kt:89`; `studio/home/ScenesHomeScreen.kt:26` |
| `onApplyTheme` | **MISSING** |
| `onCaptureTheme` | **MISSING** |
| `onRenameTheme` | **MISSING** |
| `onDeleteTheme` | **MISSING** |
| `onActiveScene` | `ArcstreamActivityBridge.kt:90`; `ArcstreamActivityBridge.kt:98`; `studio/home/ScenesHomeScreen.kt:17` |
| `onEditScene` | `ArcstreamActivityBridge.kt:88`; `ArcstreamActivityBridge.kt:95` |
| `onDuplicateScene` | `ArcstreamActivityBridge.kt:90`; `studio/home/ScenesHomeScreen.kt:17` |
| `onDeleteScene` | `ArcstreamActivityBridge.kt:91` |
| `onConfirmDeleteScene` | `ArcstreamActivityBridge.kt:199` |
| `onDismissDeleteScene` | `ArcstreamActivityBridge.kt:198`; `ArcstreamActivityBridge.kt:200` |
| `onRenameScene` | `ArcstreamActivityBridge.kt:91`; `ArcstreamActivityBridge.kt:196` |
| `onSelectCollection` | **MISSING** |
| `onCreateCollection` | **MISSING** |
| `onDeleteCollection` | **MISSING** |
| `onConfirmDeleteCollection` | **MISSING** |
| `onDismissDeleteCollection` | **MISSING** |
| `onRenameCollection` | **MISSING** |
| `onAddSceneToActiveCollection` | **MISSING** |
| `onRemoveSceneFromActiveCollection` | **MISSING** |
| `onExportStudio` | `ArcstreamActivityBridge.kt:92`; `studio/home/ScenesHomeScreen.kt:20` |
| `onImportStudio` | `ArcstreamActivityBridge.kt:92`; `studio/home/ScenesHomeScreen.kt:19` |
| `onConfirmImport` | `ArcstreamActivityBridge.kt:193` |
| `onDismissImport` | `ArcstreamActivityBridge.kt:193` |
| `onCreateSource` | **MISSING** |
| `onRenameSource` | **MISSING** |
| `onUpdateSourceText` | **MISSING** |
| `onReplaceSourceMedia` | **MISSING** |
| `onDeleteSource` | **MISSING** |
| `onConfirmDeleteSource` | **MISSING** |
| `onDismissDeleteSource` | **MISSING** |
| `onPlaceSource` | **MISSING** |
| `onLinkLayerToSource` | **MISSING** |
| `onUnlinkLayer` | **MISSING** |
| `onClearLayerOverride` | **MISSING** |
| `onUpdateLayerTransform` | `studio/inspector/LayerInspectorSheet.kt:51` |
| `onSceneTransition` | **MISSING** |
| `onSceneOrientation` | `ArcstreamActivityBridge.kt:108` |
| `onAddLayer` | `ArcstreamActivityBridge.kt:100` |
| `onAddImageLayer` | `ArcstreamActivityBridge.kt:101` |
| `onAddVideoLayer` | `ArcstreamActivityBridge.kt:102` |
| `onAddClockLayer` | `ArcstreamActivityBridge.kt:103` |
| `onAddTimerLayer` | `ArcstreamActivityBridge.kt:104` |
| `onAddViewersLayer` | `ArcstreamActivityBridge.kt:105` |
| `onAddStatusLayer` | `ArcstreamActivityBridge.kt:106` |
| `onReplaceImageLayer` | **MISSING** |
| `onReplaceVideoLayer` | **MISSING** |
| `onRemoveLayer` | `ArcstreamActivityBridge.kt:122` |
| `onMoveLayer` | **MISSING** |
| `onMoveLayerToIndex` | **MISSING** |
| `onDuplicateLayer` | `ArcstreamActivityBridge.kt:122` |
| `onToggleLayerLock` | `ArcstreamActivityBridge.kt:121` |
| `onMoveLayerToEdge` | `ArcstreamActivityBridge.kt:118`; `ArcstreamActivityBridge.kt:119` |
| `onToggleLayer` | `ArcstreamActivityBridge.kt:121` |
| `onLayerText` | `ArcstreamActivityBridge.kt:115` |
| `onLayerAnchor` | **MISSING** |
| `onLayerMargin` | `studio/inspector/LayerInspectorSheet.kt:34` |
| `onLayerMaxWidth` | `studio/inspector/LayerInspectorSheet.kt:36` |
| `onLayerAlpha` | `studio/inspector/LayerInspectorSheet.kt:38` |
| `onLayerScaleMode` | **MISSING** |
| `onLayerAnimation` | **MISSING** |
| `onLayerTextColor` | **MISSING** |
| `onLayerBackground` | **MISSING** |
| `onLayerBorderWidth` | `studio/inspector/LayerInspectorSheet.kt:40` |
| `onLayerBorderColor` | **MISSING** |
| `onLayerCornerRadius` | `studio/inspector/LayerInspectorSheet.kt:42` |
| `onLayerShadowOffset` | `studio/inspector/LayerInspectorSheet.kt:44` |
| `onLayerShadowColor` | **MISSING** |
| `onDismissSceneError` | `ArcstreamActivityBridge.kt:96` |
| `onMetadataChange` | `ArcstreamActivityBridge.kt:63`; `ArcstreamActivityBridge.kt:164`; `ArcstreamActivityBridge.kt:165`; `ArcstreamActivityBridge.kt:166` |
| `onSaveMetadataPreset` | `ArcstreamProductionControls.kt:62` |
| `onApplyMetadataPreset` | `ArcstreamProductionControls.kt:65` |
| `onDeleteMetadataPreset` | `ArcstreamProductionControls.kt:70` |
