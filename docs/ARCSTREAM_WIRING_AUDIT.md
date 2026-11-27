# ARCSTREAM UI wiring audit

This is a callback-reference inventory, NOT proof that every control is reachable or correct. Interaction tests and human/device checks remain necessary.

- Contracts: 118
- Referenced by new UI: 111
- Explicit legacy aliases: 7
- Missing references: 0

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
| `onDismissAccessibility` | `ArcstreamActivityBridge.kt:221`; `ArcstreamActivityBridge.kt:224` |
| `onConfirmAccessibility` | `ArcstreamActivityBridge.kt:223` |
| `onDismissStreamKey` | `ArcstreamActivityBridge.kt:226` |
| `onConfirmStreamKey` | `ArcstreamActivityBridge.kt:231` |
| `onCopyCrashReport` | `ArcstreamActivityBridge.kt:218` |
| `onDismissCrashReport` | `ArcstreamActivityBridge.kt:216`; `ArcstreamActivityBridge.kt:219` |
| `onServerChange` | `ArcstreamActivityBridge.kt:227` |
| `onKeyChange` | `ArcstreamActivityBridge.kt:228` |
| `onRememberStreamKeyChange` | `ArcstreamActivityBridge.kt:230` |
| `onQualityChange` | Per-destination quality is edited through onSaveDestinationProfile; global quality must not drive the encoder. |
| `onFpsChange` | Per-destination FPS is edited through onSaveDestinationProfile. |
| `onOrientationChange` | Per-destination output orientation is edited through onSaveDestinationProfile; scene orientation has its own action. |
| `onIframeChange` | `ArcstreamActivityBridge.kt:139` |
| `onAbrChange` | `ArcstreamActivityBridge.kt:141` |
| `onDirectTitleChange` | onMetadataChange persists title and direct_title together. |
| `onDirectPrivacyChange` | onMetadataChange persists privacy and direct_privacy together. |
| `onMicMuteChange` | `ArcstreamProductionControls.kt:20` |
| `onDestinationChange` | Multi-output selection supersedes the single legacy destination picker. |
| `onSaveDestination` | onAddCustomDestination/onUpdateCustomDestination supersede the single legacy record save. |
| `onAddCustomDestination` | `ArcstreamActivityBridge.kt:186` |
| `onUpdateCustomDestination` | `ArcstreamActivityBridge.kt:187` |
| `onDeleteCustomDestination` | `ArcstreamActivityBridge.kt:179` |
| `onToggleCustomDestination` | `ArcstreamActivityBridge.kt:51` |
| `onYouTubeSignIn` | `ArcstreamActivityBridge.kt:48`; `ArcstreamActivityBridge.kt:164` |
| `onToggleYouTubeSelection` | `ArcstreamActivityBridge.kt:50` |
| `onToggleYouTubeDualVertical` | `ArcstreamActivityBridge.kt:165` |
| `onSaveYouTubeDualVertical` | `ArcstreamActivityBridge.kt:166` |
| `onClearYouTubeDualKey` | `ArcstreamActivityBridge.kt:166` |
| `onSaveDestinationProfile` | `ArcstreamActivityBridge.kt:79` |
| `onSelectStreamingMode` | `ArcstreamActivityBridge.kt:67` |
| `onVisualModeChange` | `ArcstreamProductionControls.kt:35` |
| `onVisualCustomChange` | `ArcstreamProductionControls.kt:39`; `ArcstreamProductionControls.kt:40`; `ArcstreamProductionControls.kt:41`; `ArcstreamProductionControls.kt:42`; `ArcstreamProductionControls.kt:43`; `ArcstreamProductionControls.kt:44` |
| `onVisualReset` | `ArcstreamProductionControls.kt:45` |
| `onAudioModeChange` | `ArcstreamActivityBridge.kt:143`; `ArcstreamProductionControls.kt:14` |
| `onCreateScene` | `ArcstreamActivityBridge.kt:88`; `studio/home/ScenesHomeScreen.kt:24` |
| `onPushLive` | `ArcstreamActivityBridge.kt:104` |
| `onCreateSceneFromTemplate` | `ArcstreamActivityBridge.kt:89`; `studio/home/ScenesHomeScreen.kt:27` |
| `onApplyTheme` | `ArcstreamSceneWorkflows.kt:67` |
| `onCaptureTheme` | `ArcstreamSceneWorkflows.kt:71` |
| `onRenameTheme` | `ArcstreamSceneWorkflows.kt:73` |
| `onDeleteTheme` | `ArcstreamSceneWorkflows.kt:69` |
| `onActiveScene` | `ArcstreamActivityBridge.kt:90`; `ArcstreamActivityBridge.kt:103`; `studio/home/ScenesHomeScreen.kt:18` |
| `onEditScene` | `ArcstreamActivityBridge.kt:88`; `ArcstreamActivityBridge.kt:98` |
| `onDuplicateScene` | `ArcstreamActivityBridge.kt:90`; `studio/home/ScenesHomeScreen.kt:18` |
| `onDeleteScene` | `ArcstreamActivityBridge.kt:91` |
| `onConfirmDeleteScene` | `ArcstreamActivityBridge.kt:213` |
| `onDismissDeleteScene` | `ArcstreamActivityBridge.kt:212`; `ArcstreamActivityBridge.kt:214` |
| `onRenameScene` | `ArcstreamActivityBridge.kt:91`; `ArcstreamActivityBridge.kt:202` |
| `onSelectCollection` | `ArcstreamSceneWorkflows.kt:12`; `ArcstreamSceneWorkflows.kt:15` |
| `onCreateCollection` | `ArcstreamSceneWorkflows.kt:13` |
| `onDeleteCollection` | `ArcstreamSceneWorkflows.kt:17` |
| `onConfirmDeleteCollection` | `ArcstreamActivityBridge.kt:205` |
| `onDismissDeleteCollection` | `ArcstreamActivityBridge.kt:204`; `ArcstreamActivityBridge.kt:206` |
| `onRenameCollection` | `ArcstreamSceneWorkflows.kt:27` |
| `onAddSceneToActiveCollection` | `ArcstreamSceneWorkflows.kt:23` |
| `onRemoveSceneFromActiveCollection` | `ArcstreamSceneWorkflows.kt:23` |
| `onExportStudio` | `ArcstreamActivityBridge.kt:92`; `studio/home/ScenesHomeScreen.kt:21` |
| `onImportStudio` | `ArcstreamActivityBridge.kt:92`; `studio/home/ScenesHomeScreen.kt:20` |
| `onConfirmImport` | `ArcstreamActivityBridge.kt:199` |
| `onDismissImport` | `ArcstreamActivityBridge.kt:199` |
| `onCreateSource` | `ArcstreamSceneWorkflows.kt:37` |
| `onRenameSource` | `ArcstreamSceneWorkflows.kt:47` |
| `onUpdateSourceText` | `ArcstreamSceneWorkflows.kt:41` |
| `onReplaceSourceMedia` | `ArcstreamSceneWorkflows.kt:42` |
| `onDeleteSource` | `ArcstreamSceneWorkflows.kt:44` |
| `onConfirmDeleteSource` | `ArcstreamActivityBridge.kt:209` |
| `onDismissDeleteSource` | `ArcstreamActivityBridge.kt:208`; `ArcstreamActivityBridge.kt:210` |
| `onPlaceSource` | `ArcstreamSceneWorkflows.kt:43` |
| `onLinkLayerToSource` | `ArcstreamSceneWorkflows.kt:95` |
| `onUnlinkLayer` | `ArcstreamSceneWorkflows.kt:96` |
| `onClearLayerOverride` | `ArcstreamSceneWorkflows.kt:97` |
| `onUpdateLayerTransform` | `studio/inspector/LayerInspectorSheet.kt:51` |
| `onSceneTransition` | `ArcstreamSceneWorkflows.kt:55`; `ArcstreamSceneWorkflows.kt:56`; `ArcstreamSceneWorkflows.kt:57` |
| `onSceneOrientation` | `ArcstreamActivityBridge.kt:113` |
| `onAddLayer` | `ArcstreamActivityBridge.kt:105` |
| `onAddImageLayer` | `ArcstreamActivityBridge.kt:106` |
| `onAddVideoLayer` | `ArcstreamActivityBridge.kt:107` |
| `onAddClockLayer` | `ArcstreamActivityBridge.kt:108` |
| `onAddTimerLayer` | `ArcstreamActivityBridge.kt:109` |
| `onAddViewersLayer` | `ArcstreamActivityBridge.kt:110` |
| `onAddStatusLayer` | `ArcstreamActivityBridge.kt:111` |
| `onReplaceImageLayer` | `ArcstreamSceneWorkflows.kt:82` |
| `onReplaceVideoLayer` | `ArcstreamSceneWorkflows.kt:83` |
| `onRemoveLayer` | `ArcstreamActivityBridge.kt:128` |
| `onMoveLayer` | `ArcstreamSceneWorkflows.kt:84`; `ArcstreamSceneWorkflows.kt:85` |
| `onMoveLayerToIndex` | `ArcstreamSceneWorkflows.kt:86` |
| `onDuplicateLayer` | `ArcstreamActivityBridge.kt:128` |
| `onToggleLayerLock` | `ArcstreamActivityBridge.kt:127` |
| `onMoveLayerToEdge` | `ArcstreamActivityBridge.kt:123`; `ArcstreamActivityBridge.kt:124` |
| `onToggleLayer` | `ArcstreamActivityBridge.kt:127` |
| `onLayerText` | `ArcstreamActivityBridge.kt:120` |
| `onLayerAnchor` | `ArcstreamSceneWorkflows.kt:87` |
| `onLayerMargin` | `studio/inspector/LayerInspectorSheet.kt:34` |
| `onLayerMaxWidth` | `studio/inspector/LayerInspectorSheet.kt:36` |
| `onLayerAlpha` | `studio/inspector/LayerInspectorSheet.kt:38` |
| `onLayerScaleMode` | `ArcstreamSceneWorkflows.kt:88` |
| `onLayerAnimation` | `ArcstreamSceneWorkflows.kt:99`; `ArcstreamSceneWorkflows.kt:101`; `ArcstreamSceneWorkflows.kt:102`; `ArcstreamSceneWorkflows.kt:103`; `ArcstreamSceneWorkflows.kt:104` |
| `onLayerTextColor` | `ArcstreamSceneWorkflows.kt:89` |
| `onLayerBackground` | `ArcstreamSceneWorkflows.kt:90`; `ArcstreamSceneWorkflows.kt:91` |
| `onLayerBorderWidth` | `studio/inspector/LayerInspectorSheet.kt:40` |
| `onLayerBorderColor` | `ArcstreamSceneWorkflows.kt:92` |
| `onLayerCornerRadius` | `studio/inspector/LayerInspectorSheet.kt:42` |
| `onLayerShadowOffset` | `studio/inspector/LayerInspectorSheet.kt:44` |
| `onLayerShadowColor` | `ArcstreamSceneWorkflows.kt:93` |
| `onDismissSceneError` | `ArcstreamActivityBridge.kt:94`; `ArcstreamActivityBridge.kt:99` |
| `onMetadataChange` | `ArcstreamActivityBridge.kt:63`; `ArcstreamActivityBridge.kt:170`; `ArcstreamActivityBridge.kt:171`; `ArcstreamActivityBridge.kt:172` |
| `onSaveMetadataPreset` | `ArcstreamProductionControls.kt:62` |
| `onApplyMetadataPreset` | `ArcstreamProductionControls.kt:65` |
| `onDeleteMetadataPreset` | `ArcstreamProductionControls.kt:70` |
