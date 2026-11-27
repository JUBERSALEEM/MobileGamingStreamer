# ARCSTREAM UI wiring audit

This is a callback-reference inventory, NOT proof that every control is reachable or correct. Interaction tests and human/device checks remain necessary.

- Contracts: 118
- Referenced by new UI: 111
- Explicit legacy aliases: 7
- Missing references: 0

| Action | New UI evidence / disposition |
|---|---|
| `onPageChange` | `ArcstreamActivityBridge.kt:38`; `ArcstreamActivityBridge.kt:48`; `ArcstreamActivityBridge.kt:55`; `ArcstreamActivityBridge.kt:56`; `ArcstreamActivityBridge.kt:105`; `ArcstreamProductionControls.kt:10` |
| `onGoLive` | `ArcstreamActivityBridge.kt:57` |
| `onStopLive` | `ArcstreamActivityBridge.kt:57` |
| `onReconnectCapture` | `ArcstreamActivityBridge.kt:68` |
| `onAllowNotifications` | `ArcstreamActivityBridge.kt:64` |
| `onStartCaptureTest` | `ArcstreamActivityBridge.kt:93`; `ArcstreamActivityBridge.kt:124` |
| `onStopCaptureTest` | `ArcstreamActivityBridge.kt:93`; `ArcstreamActivityBridge.kt:124` |
| `onEnableFloatingControls` | `ArcstreamActivityBridge.kt:92`; `ArcstreamActivityBridge.kt:125` |
| `onEnableAccessibility` | `ArcstreamProductionControls.kt:29` |
| `onDismissAccessibility` | `ArcstreamActivityBridge.kt:205`; `ArcstreamActivityBridge.kt:208` |
| `onConfirmAccessibility` | `ArcstreamActivityBridge.kt:207` |
| `onDismissStreamKey` | `ArcstreamActivityBridge.kt:210` |
| `onConfirmStreamKey` | `ArcstreamActivityBridge.kt:215` |
| `onCopyCrashReport` | `ArcstreamActivityBridge.kt:202` |
| `onDismissCrashReport` | `ArcstreamActivityBridge.kt:200`; `ArcstreamActivityBridge.kt:203` |
| `onServerChange` | `ArcstreamActivityBridge.kt:211` |
| `onKeyChange` | `ArcstreamActivityBridge.kt:212` |
| `onRememberStreamKeyChange` | `ArcstreamActivityBridge.kt:214` |
| `onQualityChange` | Per-destination quality is edited through onSaveDestinationProfile; global quality must not drive the encoder. |
| `onFpsChange` | Per-destination FPS is edited through onSaveDestinationProfile. |
| `onOrientationChange` | Per-destination output orientation is edited through onSaveDestinationProfile; scene orientation has its own action. |
| `onIframeChange` | `ArcstreamActivityBridge.kt:118` |
| `onAbrChange` | `ArcstreamActivityBridge.kt:120` |
| `onDirectTitleChange` | onMetadataChange persists title and direct_title together. |
| `onDirectPrivacyChange` | onMetadataChange persists privacy and direct_privacy together. |
| `onMicMuteChange` | `ArcstreamProductionControls.kt:22` |
| `onDestinationChange` | Multi-output selection supersedes the single legacy destination picker. |
| `onSaveDestination` | onAddCustomDestination/onUpdateCustomDestination supersede the single legacy record save. |
| `onAddCustomDestination` | `ArcstreamActivityBridge.kt:168` |
| `onUpdateCustomDestination` | `ArcstreamActivityBridge.kt:169` |
| `onDeleteCustomDestination` | `ArcstreamActivityBridge.kt:161` |
| `onToggleCustomDestination` | `ArcstreamActivityBridge.kt:52` |
| `onYouTubeSignIn` | `ArcstreamActivityBridge.kt:49`; `ArcstreamActivityBridge.kt:140` |
| `onToggleYouTubeSelection` | `ArcstreamActivityBridge.kt:51` |
| `onToggleYouTubeDualVertical` | `ArcstreamActivityBridge.kt:141` |
| `onSaveYouTubeDualVertical` | `ArcstreamActivityBridge.kt:142` |
| `onClearYouTubeDualKey` | `ArcstreamActivityBridge.kt:142` |
| `onSaveDestinationProfile` | `ArcstreamActivityBridge.kt:90`; `ArcstreamActivityBridge.kt:126` |
| `onSelectStreamingMode` | `ArcstreamActivityBridge.kt:76` |
| `onVisualModeChange` | `ArcstreamProductionControls.kt:38` |
| `onVisualCustomChange` | `ArcstreamProductionControls.kt:42`; `ArcstreamProductionControls.kt:43`; `ArcstreamProductionControls.kt:44`; `ArcstreamProductionControls.kt:45`; `ArcstreamProductionControls.kt:46`; `ArcstreamProductionControls.kt:47` |
| `onVisualReset` | `ArcstreamProductionControls.kt:48` |
| `onAudioModeChange` | `ArcstreamActivityBridge.kt:122`; `ArcstreamProductionControls.kt:14` |
| `onCreateScene` | `ArcstreamActivityBridge.kt:100`; `studio/home/ScenesHomeScreen.kt:27` |
| `onPushLive` | `studio/editor/ArcstreamEditorWorkspace.kt:34` |
| `onCreateSceneFromTemplate` | `ArcstreamActivityBridge.kt:101`; `studio/home/ScenesHomeScreen.kt:30` |
| `onApplyTheme` | `ArcstreamSceneWorkflows.kt:88` |
| `onCaptureTheme` | `ArcstreamSceneWorkflows.kt:92`; `studio/editor/ArcstreamEditorWorkspace.kt:110` |
| `onRenameTheme` | `ArcstreamSceneWorkflows.kt:94` |
| `onDeleteTheme` | `ArcstreamSceneWorkflows.kt:90` |
| `onActiveScene` | `ArcstreamActivityBridge.kt:102`; `studio/home/ScenesHomeScreen.kt:20`; `studio/editor/ArcstreamEditorWorkspace.kt:33` |
| `onEditScene` | `ArcstreamActivityBridge.kt:100`; `studio/editor/ArcstreamEditorWorkspace.kt:26` |
| `onDuplicateScene` | `ArcstreamActivityBridge.kt:102`; `studio/home/ScenesHomeScreen.kt:20` |
| `onDeleteScene` | `ArcstreamActivityBridge.kt:103`; `studio/home/ScenesHomeScreen.kt:20`; `studio/editor/ArcstreamEditorWorkspace.kt:35` |
| `onConfirmDeleteScene` | `ArcstreamActivityBridge.kt:197` |
| `onDismissDeleteScene` | `ArcstreamActivityBridge.kt:196`; `ArcstreamActivityBridge.kt:198` |
| `onRenameScene` | `ArcstreamActivityBridge.kt:103`; `ArcstreamActivityBridge.kt:186`; `studio/home/ScenesHomeScreen.kt:25`; `studio/editor/ArcstreamEditorWorkspace.kt:59` |
| `onSelectCollection` | `ArcstreamSceneWorkflows.kt:24`; `ArcstreamSceneWorkflows.kt:27` |
| `onCreateCollection` | `ArcstreamSceneWorkflows.kt:25` |
| `onDeleteCollection` | `ArcstreamSceneWorkflows.kt:29` |
| `onConfirmDeleteCollection` | `ArcstreamActivityBridge.kt:189` |
| `onDismissDeleteCollection` | `ArcstreamActivityBridge.kt:188`; `ArcstreamActivityBridge.kt:190` |
| `onRenameCollection` | `ArcstreamSceneWorkflows.kt:43` |
| `onAddSceneToActiveCollection` | `ArcstreamSceneWorkflows.kt:35` |
| `onRemoveSceneFromActiveCollection` | `ArcstreamSceneWorkflows.kt:35` |
| `onExportStudio` | `ArcstreamActivityBridge.kt:104`; `studio/home/ScenesHomeScreen.kt:23` |
| `onImportStudio` | `ArcstreamActivityBridge.kt:104`; `studio/home/ScenesHomeScreen.kt:22` |
| `onConfirmImport` | `ArcstreamActivityBridge.kt:183` |
| `onDismissImport` | `ArcstreamActivityBridge.kt:183` |
| `onCreateSource` | `ArcstreamSceneWorkflows.kt:52` |
| `onRenameSource` | `ArcstreamSceneWorkflows.kt:64` |
| `onUpdateSourceText` | `ArcstreamSceneWorkflows.kt:57` |
| `onReplaceSourceMedia` | `ArcstreamSceneWorkflows.kt:58` |
| `onDeleteSource` | `ArcstreamSceneWorkflows.kt:61` |
| `onConfirmDeleteSource` | `ArcstreamActivityBridge.kt:193` |
| `onDismissDeleteSource` | `ArcstreamActivityBridge.kt:192`; `ArcstreamActivityBridge.kt:194` |
| `onPlaceSource` | `ArcstreamSceneWorkflows.kt:59` |
| `onLinkLayerToSource` | `ArcstreamSceneWorkflows.kt:118` |
| `onUnlinkLayer` | `ArcstreamSceneWorkflows.kt:119` |
| `onClearLayerOverride` | `ArcstreamSceneWorkflows.kt:120` |
| `onUpdateLayerTransform` | `studio/editor/ArcstreamEditorWorkspace.kt:41`; `studio/editor/ArcstreamEditorWorkspace.kt:133`; `studio/editor/ArcstreamEditorWorkspace.kt:136`; `studio/editor/ArcstreamEditorWorkspace.kt:137`; `studio/editor/ArcstreamEditorWorkspace.kt:138`; `studio/editor/ArcstreamEditorWorkspace.kt:139`; `studio/inspector/LayerInspectorSheet.kt:51` |
| `onSceneTransition` | `ArcstreamSceneWorkflows.kt:72`; `ArcstreamSceneWorkflows.kt:75`; `ArcstreamSceneWorkflows.kt:76` |
| `onSceneOrientation` | `studio/editor/ArcstreamEditorWorkspace.kt:38` |
| `onAddLayer` | `studio/editor/ArcstreamEditorWorkspace.kt:65` |
| `onAddImageLayer` | `studio/editor/ArcstreamEditorWorkspace.kt:66` |
| `onAddVideoLayer` | `studio/editor/ArcstreamEditorWorkspace.kt:67` |
| `onAddClockLayer` | `studio/editor/ArcstreamEditorWorkspace.kt:68` |
| `onAddTimerLayer` | `studio/editor/ArcstreamEditorWorkspace.kt:69` |
| `onAddViewersLayer` | `studio/editor/ArcstreamEditorWorkspace.kt:70` |
| `onAddStatusLayer` | `studio/editor/ArcstreamEditorWorkspace.kt:71` |
| `onReplaceImageLayer` | `ArcstreamSceneWorkflows.kt:103` |
| `onReplaceVideoLayer` | `ArcstreamSceneWorkflows.kt:104` |
| `onRemoveLayer` | `studio/editor/ArcstreamEditorWorkspace.kt:55`; `studio/editor/ArcstreamEditorWorkspace.kt:87`; `studio/editor/ArcstreamEditorWorkspace.kt:111` |
| `onMoveLayer` | `ArcstreamSceneWorkflows.kt:105`; `ArcstreamSceneWorkflows.kt:106` |
| `onMoveLayerToIndex` | `ArcstreamSceneWorkflows.kt:107`; `studio/editor/ArcstreamEditorWorkspace.kt:77` |
| `onDuplicateLayer` | `studio/editor/ArcstreamEditorWorkspace.kt:52`; `studio/editor/ArcstreamEditorWorkspace.kt:84` |
| `onToggleLayerLock` | `studio/editor/ArcstreamEditorWorkspace.kt:53`; `studio/editor/ArcstreamEditorWorkspace.kt:82`; `studio/editor/ArcstreamEditorWorkspace.kt:99` |
| `onMoveLayerToEdge` | `studio/editor/ArcstreamEditorWorkspace.kt:85`; `studio/editor/ArcstreamEditorWorkspace.kt:86` |
| `onToggleLayer` | `studio/editor/ArcstreamEditorWorkspace.kt:54`; `studio/editor/ArcstreamEditorWorkspace.kt:83` |
| `onLayerText` | `studio/editor/ArcstreamEditorWorkspace.kt:101` |
| `onLayerAnchor` | `ArcstreamSceneWorkflows.kt:108` |
| `onLayerMargin` | `studio/inspector/LayerInspectorSheet.kt:34` |
| `onLayerMaxWidth` | `studio/inspector/LayerInspectorSheet.kt:36` |
| `onLayerAlpha` | `studio/inspector/LayerInspectorSheet.kt:38` |
| `onLayerScaleMode` | `ArcstreamSceneWorkflows.kt:109` |
| `onLayerAnimation` | `ArcstreamSceneWorkflows.kt:122`; `ArcstreamSceneWorkflows.kt:124`; `ArcstreamSceneWorkflows.kt:125`; `ArcstreamSceneWorkflows.kt:126`; `ArcstreamSceneWorkflows.kt:127` |
| `onLayerTextColor` | `ArcstreamSceneWorkflows.kt:110` |
| `onLayerBackground` | `ArcstreamSceneWorkflows.kt:111`; `ArcstreamSceneWorkflows.kt:112` |
| `onLayerBorderWidth` | `studio/inspector/LayerInspectorSheet.kt:40` |
| `onLayerBorderColor` | `ArcstreamSceneWorkflows.kt:113` |
| `onLayerCornerRadius` | `studio/inspector/LayerInspectorSheet.kt:42` |
| `onLayerShadowOffset` | `studio/inspector/LayerInspectorSheet.kt:44` |
| `onLayerShadowColor` | `ArcstreamSceneWorkflows.kt:114` |
| `onDismissSceneError` | `ArcstreamActivityBridge.kt:106`; `studio/editor/ArcstreamEditorWorkspace.kt:27` |
| `onMetadataChange` | `ArcstreamActivityBridge.kt:72`; `ArcstreamActivityBridge.kt:146`; `ArcstreamActivityBridge.kt:147`; `ArcstreamActivityBridge.kt:149`; `ArcstreamActivityBridge.kt:150`; `ArcstreamActivityBridge.kt:151`; `ArcstreamActivityBridge.kt:152`; `ArcstreamActivityBridge.kt:154` |
| `onSaveMetadataPreset` | `ArcstreamProductionControls.kt:65` |
| `onApplyMetadataPreset` | `ArcstreamProductionControls.kt:68` |
| `onDeleteMetadataPreset` | `ArcstreamProductionControls.kt:73` |
