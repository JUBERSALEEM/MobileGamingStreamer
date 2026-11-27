# ARCSTREAM UI wiring audit

This is a callback-reference inventory, NOT proof that every control is reachable or correct. Interaction tests and human/device checks remain necessary.

- Contracts: 118
- Referenced by new UI: 67
- Explicit legacy aliases: 7
- Missing references: 44

| Action | New UI evidence / disposition |
|---|---|
| `onPageChange` | `ArcstreamActivityBridge.kt:36`; `ArcstreamActivityBridge.kt:46`; `ArcstreamActivityBridge.kt:53`; `ArcstreamActivityBridge.kt:54`; `ArcstreamActivityBridge.kt:90`; `ArcstreamActivityBridge.kt:126` |
| `onGoLive` | `ArcstreamActivityBridge.kt:55` |
| `onStopLive` | `ArcstreamActivityBridge.kt:55` |
| `onReconnectCapture` | `ArcstreamActivityBridge.kt:57` |
| `onAllowNotifications` | **MISSING** |
| `onStartCaptureTest` | `ArcstreamActivityBridge.kt:78` |
| `onStopCaptureTest` | `ArcstreamActivityBridge.kt:78` |
| `onEnableFloatingControls` | `ArcstreamActivityBridge.kt:77` |
| `onEnableAccessibility` | **MISSING** |
| `onDismissAccessibility` | `ArcstreamActivityBridge.kt:200`; `ArcstreamActivityBridge.kt:203` |
| `onConfirmAccessibility` | `ArcstreamActivityBridge.kt:202` |
| `onDismissStreamKey` | `ArcstreamActivityBridge.kt:205` |
| `onConfirmStreamKey` | `ArcstreamActivityBridge.kt:208` |
| `onCopyCrashReport` | `ArcstreamActivityBridge.kt:197` |
| `onDismissCrashReport` | `ArcstreamActivityBridge.kt:195`; `ArcstreamActivityBridge.kt:198` |
| `onServerChange` | `ArcstreamActivityBridge.kt:206` |
| `onKeyChange` | `ArcstreamActivityBridge.kt:207` |
| `onRememberStreamKeyChange` | **MISSING** |
| `onQualityChange` | Per-destination quality is edited through onSaveDestinationProfile; global quality must not drive the encoder. |
| `onFpsChange` | Per-destination FPS is edited through onSaveDestinationProfile. |
| `onOrientationChange` | Per-destination output orientation is edited through onSaveDestinationProfile; scene orientation has its own action. |
| `onIframeChange` | `ArcstreamActivityBridge.kt:131` |
| `onAbrChange` | `ArcstreamActivityBridge.kt:133` |
| `onDirectTitleChange` | onMetadataChange persists title and direct_title together. |
| `onDirectPrivacyChange` | onMetadataChange persists privacy and direct_privacy together. |
| `onMicMuteChange` | `ArcstreamActivityBridge.kt:126` |
| `onDestinationChange` | Multi-output selection supersedes the single legacy destination picker. |
| `onSaveDestination` | onAddCustomDestination/onUpdateCustomDestination supersede the single legacy record save. |
| `onAddCustomDestination` | `ArcstreamActivityBridge.kt:173` |
| `onUpdateCustomDestination` | `ArcstreamActivityBridge.kt:174` |
| `onDeleteCustomDestination` | **MISSING** |
| `onToggleCustomDestination` | `ArcstreamActivityBridge.kt:50` |
| `onYouTubeSignIn` | `ArcstreamActivityBridge.kt:47`; `ArcstreamActivityBridge.kt:155` |
| `onToggleYouTubeSelection` | `ArcstreamActivityBridge.kt:49` |
| `onToggleYouTubeDualVertical` | `ArcstreamActivityBridge.kt:156` |
| `onSaveYouTubeDualVertical` | `ArcstreamActivityBridge.kt:157` |
| `onClearYouTubeDualKey` | `ArcstreamActivityBridge.kt:157` |
| `onSaveDestinationProfile` | `ArcstreamActivityBridge.kt:76` |
| `onSelectStreamingMode` | `ArcstreamActivityBridge.kt:65` |
| `onVisualModeChange` | **MISSING** |
| `onVisualCustomChange` | **MISSING** |
| `onVisualReset` | **MISSING** |
| `onAudioModeChange` | `ArcstreamActivityBridge.kt:135` |
| `onCreateScene` | `ArcstreamActivityBridge.kt:85`; `studio/home/ScenesHomeScreen.kt:23` |
| `onPushLive` | `ArcstreamActivityBridge.kt:96` |
| `onCreateSceneFromTemplate` | `ArcstreamActivityBridge.kt:86`; `studio/home/ScenesHomeScreen.kt:26` |
| `onApplyTheme` | **MISSING** |
| `onCaptureTheme` | **MISSING** |
| `onRenameTheme` | **MISSING** |
| `onDeleteTheme` | **MISSING** |
| `onActiveScene` | `ArcstreamActivityBridge.kt:87`; `ArcstreamActivityBridge.kt:95`; `studio/home/ScenesHomeScreen.kt:17` |
| `onEditScene` | `ArcstreamActivityBridge.kt:85`; `ArcstreamActivityBridge.kt:92` |
| `onDuplicateScene` | `ArcstreamActivityBridge.kt:87`; `studio/home/ScenesHomeScreen.kt:17` |
| `onDeleteScene` | `ArcstreamActivityBridge.kt:88` |
| `onConfirmDeleteScene` | `ArcstreamActivityBridge.kt:192` |
| `onDismissDeleteScene` | `ArcstreamActivityBridge.kt:191`; `ArcstreamActivityBridge.kt:193` |
| `onRenameScene` | `ArcstreamActivityBridge.kt:88`; `ArcstreamActivityBridge.kt:189` |
| `onSelectCollection` | **MISSING** |
| `onCreateCollection` | **MISSING** |
| `onDeleteCollection` | **MISSING** |
| `onConfirmDeleteCollection` | **MISSING** |
| `onDismissDeleteCollection` | **MISSING** |
| `onRenameCollection` | **MISSING** |
| `onAddSceneToActiveCollection` | **MISSING** |
| `onRemoveSceneFromActiveCollection` | **MISSING** |
| `onExportStudio` | `ArcstreamActivityBridge.kt:89`; `studio/home/ScenesHomeScreen.kt:20` |
| `onImportStudio` | `ArcstreamActivityBridge.kt:89`; `studio/home/ScenesHomeScreen.kt:19` |
| `onConfirmImport` | `ArcstreamActivityBridge.kt:186` |
| `onDismissImport` | `ArcstreamActivityBridge.kt:186` |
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
| `onSceneOrientation` | `ArcstreamActivityBridge.kt:105` |
| `onAddLayer` | `ArcstreamActivityBridge.kt:97` |
| `onAddImageLayer` | `ArcstreamActivityBridge.kt:98` |
| `onAddVideoLayer` | `ArcstreamActivityBridge.kt:99` |
| `onAddClockLayer` | `ArcstreamActivityBridge.kt:100` |
| `onAddTimerLayer` | `ArcstreamActivityBridge.kt:101` |
| `onAddViewersLayer` | `ArcstreamActivityBridge.kt:102` |
| `onAddStatusLayer` | `ArcstreamActivityBridge.kt:103` |
| `onReplaceImageLayer` | **MISSING** |
| `onReplaceVideoLayer` | **MISSING** |
| `onRemoveLayer` | `ArcstreamActivityBridge.kt:119` |
| `onMoveLayer` | **MISSING** |
| `onMoveLayerToIndex` | **MISSING** |
| `onDuplicateLayer` | `ArcstreamActivityBridge.kt:119` |
| `onToggleLayerLock` | `ArcstreamActivityBridge.kt:118` |
| `onMoveLayerToEdge` | `ArcstreamActivityBridge.kt:115`; `ArcstreamActivityBridge.kt:116` |
| `onToggleLayer` | `ArcstreamActivityBridge.kt:118` |
| `onLayerText` | `ArcstreamActivityBridge.kt:112` |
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
| `onDismissSceneError` | `ArcstreamActivityBridge.kt:93` |
| `onMetadataChange` | `ArcstreamActivityBridge.kt:61`; `ArcstreamActivityBridge.kt:161`; `ArcstreamActivityBridge.kt:162`; `ArcstreamActivityBridge.kt:163` |
| `onSaveMetadataPreset` | **MISSING** |
| `onApplyMetadataPreset` | `ArcstreamActivityBridge.kt:164` |
| `onDeleteMetadataPreset` | **MISSING** |
