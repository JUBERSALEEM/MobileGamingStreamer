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
| `onDismissAccessibility` | `ArcstreamActivityBridge.kt:224`; `ArcstreamActivityBridge.kt:227` |
| `onConfirmAccessibility` | `ArcstreamActivityBridge.kt:226` |
| `onDismissStreamKey` | `ArcstreamActivityBridge.kt:229` |
| `onConfirmStreamKey` | `ArcstreamActivityBridge.kt:234` |
| `onCopyCrashReport` | `ArcstreamActivityBridge.kt:221` |
| `onDismissCrashReport` | `ArcstreamActivityBridge.kt:219`; `ArcstreamActivityBridge.kt:222` |
| `onServerChange` | `ArcstreamActivityBridge.kt:230` |
| `onKeyChange` | `ArcstreamActivityBridge.kt:231` |
| `onRememberStreamKeyChange` | `ArcstreamActivityBridge.kt:233` |
| `onQualityChange` | Per-destination quality is edited through onSaveDestinationProfile; global quality must not drive the encoder. |
| `onFpsChange` | Per-destination FPS is edited through onSaveDestinationProfile. |
| `onOrientationChange` | Per-destination output orientation is edited through onSaveDestinationProfile; scene orientation has its own action. |
| `onIframeChange` | `ArcstreamActivityBridge.kt:143` |
| `onAbrChange` | `ArcstreamActivityBridge.kt:145` |
| `onDirectTitleChange` | onMetadataChange persists title and direct_title together. |
| `onDirectPrivacyChange` | onMetadataChange persists privacy and direct_privacy together. |
| `onMicMuteChange` | `ArcstreamProductionControls.kt:20` |
| `onDestinationChange` | Multi-output selection supersedes the single legacy destination picker. |
| `onSaveDestination` | onAddCustomDestination/onUpdateCustomDestination supersede the single legacy record save. |
| `onAddCustomDestination` | `ArcstreamActivityBridge.kt:189` |
| `onUpdateCustomDestination` | `ArcstreamActivityBridge.kt:190` |
| `onDeleteCustomDestination` | `ArcstreamActivityBridge.kt:182` |
| `onToggleCustomDestination` | `ArcstreamActivityBridge.kt:51` |
| `onYouTubeSignIn` | `ArcstreamActivityBridge.kt:48`; `ArcstreamActivityBridge.kt:167` |
| `onToggleYouTubeSelection` | `ArcstreamActivityBridge.kt:50` |
| `onToggleYouTubeDualVertical` | `ArcstreamActivityBridge.kt:168` |
| `onSaveYouTubeDualVertical` | `ArcstreamActivityBridge.kt:169` |
| `onClearYouTubeDualKey` | `ArcstreamActivityBridge.kt:169` |
| `onSaveDestinationProfile` | `ArcstreamActivityBridge.kt:79` |
| `onSelectStreamingMode` | `ArcstreamActivityBridge.kt:67` |
| `onVisualModeChange` | `ArcstreamProductionControls.kt:35` |
| `onVisualCustomChange` | `ArcstreamProductionControls.kt:39`; `ArcstreamProductionControls.kt:40`; `ArcstreamProductionControls.kt:41`; `ArcstreamProductionControls.kt:42`; `ArcstreamProductionControls.kt:43`; `ArcstreamProductionControls.kt:44` |
| `onVisualReset` | `ArcstreamProductionControls.kt:45` |
| `onAudioModeChange` | `ArcstreamActivityBridge.kt:147`; `ArcstreamProductionControls.kt:14` |
| `onCreateScene` | `ArcstreamActivityBridge.kt:88`; `studio/home/ScenesHomeScreen.kt:24` |
| `onPushLive` | `ArcstreamActivityBridge.kt:105` |
| `onCreateSceneFromTemplate` | `ArcstreamActivityBridge.kt:89`; `studio/home/ScenesHomeScreen.kt:27` |
| `onApplyTheme` | `ArcstreamSceneWorkflows.kt:70` |
| `onCaptureTheme` | `ArcstreamSceneWorkflows.kt:74` |
| `onRenameTheme` | `ArcstreamSceneWorkflows.kt:76` |
| `onDeleteTheme` | `ArcstreamSceneWorkflows.kt:72` |
| `onActiveScene` | `ArcstreamActivityBridge.kt:90`; `ArcstreamActivityBridge.kt:104`; `studio/home/ScenesHomeScreen.kt:18` |
| `onEditScene` | `ArcstreamActivityBridge.kt:88`; `ArcstreamActivityBridge.kt:98` |
| `onDuplicateScene` | `ArcstreamActivityBridge.kt:90`; `studio/home/ScenesHomeScreen.kt:18` |
| `onDeleteScene` | `ArcstreamActivityBridge.kt:91`; `ArcstreamActivityBridge.kt:102` |
| `onConfirmDeleteScene` | `ArcstreamActivityBridge.kt:216` |
| `onDismissDeleteScene` | `ArcstreamActivityBridge.kt:215`; `ArcstreamActivityBridge.kt:217` |
| `onRenameScene` | `ArcstreamActivityBridge.kt:91`; `ArcstreamActivityBridge.kt:205` |
| `onSelectCollection` | `ArcstreamSceneWorkflows.kt:15`; `ArcstreamSceneWorkflows.kt:18` |
| `onCreateCollection` | `ArcstreamSceneWorkflows.kt:16` |
| `onDeleteCollection` | `ArcstreamSceneWorkflows.kt:20` |
| `onConfirmDeleteCollection` | `ArcstreamActivityBridge.kt:208` |
| `onDismissDeleteCollection` | `ArcstreamActivityBridge.kt:207`; `ArcstreamActivityBridge.kt:209` |
| `onRenameCollection` | `ArcstreamSceneWorkflows.kt:30` |
| `onAddSceneToActiveCollection` | `ArcstreamSceneWorkflows.kt:26` |
| `onRemoveSceneFromActiveCollection` | `ArcstreamSceneWorkflows.kt:26` |
| `onExportStudio` | `ArcstreamActivityBridge.kt:92`; `studio/home/ScenesHomeScreen.kt:21` |
| `onImportStudio` | `ArcstreamActivityBridge.kt:92`; `studio/home/ScenesHomeScreen.kt:20` |
| `onConfirmImport` | `ArcstreamActivityBridge.kt:202` |
| `onDismissImport` | `ArcstreamActivityBridge.kt:202` |
| `onCreateSource` | `ArcstreamSceneWorkflows.kt:40` |
| `onRenameSource` | `ArcstreamSceneWorkflows.kt:50` |
| `onUpdateSourceText` | `ArcstreamSceneWorkflows.kt:44` |
| `onReplaceSourceMedia` | `ArcstreamSceneWorkflows.kt:45` |
| `onDeleteSource` | `ArcstreamSceneWorkflows.kt:47` |
| `onConfirmDeleteSource` | `ArcstreamActivityBridge.kt:212` |
| `onDismissDeleteSource` | `ArcstreamActivityBridge.kt:211`; `ArcstreamActivityBridge.kt:213` |
| `onPlaceSource` | `ArcstreamSceneWorkflows.kt:46` |
| `onLinkLayerToSource` | `ArcstreamSceneWorkflows.kt:98` |
| `onUnlinkLayer` | `ArcstreamSceneWorkflows.kt:99` |
| `onClearLayerOverride` | `ArcstreamSceneWorkflows.kt:100` |
| `onUpdateLayerTransform` | `ArcstreamActivityBridge.kt:118`; `studio/inspector/LayerInspectorSheet.kt:51` |
| `onSceneTransition` | `ArcstreamSceneWorkflows.kt:58`; `ArcstreamSceneWorkflows.kt:59`; `ArcstreamSceneWorkflows.kt:60` |
| `onSceneOrientation` | `ArcstreamActivityBridge.kt:114` |
| `onAddLayer` | `ArcstreamActivityBridge.kt:106` |
| `onAddImageLayer` | `ArcstreamActivityBridge.kt:107` |
| `onAddVideoLayer` | `ArcstreamActivityBridge.kt:108` |
| `onAddClockLayer` | `ArcstreamActivityBridge.kt:109` |
| `onAddTimerLayer` | `ArcstreamActivityBridge.kt:110` |
| `onAddViewersLayer` | `ArcstreamActivityBridge.kt:111` |
| `onAddStatusLayer` | `ArcstreamActivityBridge.kt:112` |
| `onReplaceImageLayer` | `ArcstreamSceneWorkflows.kt:85` |
| `onReplaceVideoLayer` | `ArcstreamSceneWorkflows.kt:86` |
| `onRemoveLayer` | `ArcstreamActivityBridge.kt:132` |
| `onMoveLayer` | `ArcstreamSceneWorkflows.kt:87`; `ArcstreamSceneWorkflows.kt:88` |
| `onMoveLayerToIndex` | `ArcstreamSceneWorkflows.kt:89` |
| `onDuplicateLayer` | `ArcstreamActivityBridge.kt:132` |
| `onToggleLayerLock` | `ArcstreamActivityBridge.kt:131` |
| `onMoveLayerToEdge` | `ArcstreamActivityBridge.kt:127`; `ArcstreamActivityBridge.kt:128` |
| `onToggleLayer` | `ArcstreamActivityBridge.kt:131` |
| `onLayerText` | `ArcstreamActivityBridge.kt:124` |
| `onLayerAnchor` | `ArcstreamSceneWorkflows.kt:90` |
| `onLayerMargin` | `studio/inspector/LayerInspectorSheet.kt:34` |
| `onLayerMaxWidth` | `studio/inspector/LayerInspectorSheet.kt:36` |
| `onLayerAlpha` | `studio/inspector/LayerInspectorSheet.kt:38` |
| `onLayerScaleMode` | `ArcstreamSceneWorkflows.kt:91` |
| `onLayerAnimation` | `ArcstreamSceneWorkflows.kt:102`; `ArcstreamSceneWorkflows.kt:104`; `ArcstreamSceneWorkflows.kt:105`; `ArcstreamSceneWorkflows.kt:106`; `ArcstreamSceneWorkflows.kt:107` |
| `onLayerTextColor` | `ArcstreamSceneWorkflows.kt:92` |
| `onLayerBackground` | `ArcstreamSceneWorkflows.kt:93`; `ArcstreamSceneWorkflows.kt:94` |
| `onLayerBorderWidth` | `studio/inspector/LayerInspectorSheet.kt:40` |
| `onLayerBorderColor` | `ArcstreamSceneWorkflows.kt:95` |
| `onLayerCornerRadius` | `studio/inspector/LayerInspectorSheet.kt:42` |
| `onLayerShadowOffset` | `studio/inspector/LayerInspectorSheet.kt:44` |
| `onLayerShadowColor` | `ArcstreamSceneWorkflows.kt:96` |
| `onDismissSceneError` | `ArcstreamActivityBridge.kt:94`; `ArcstreamActivityBridge.kt:99` |
| `onMetadataChange` | `ArcstreamActivityBridge.kt:63`; `ArcstreamActivityBridge.kt:173`; `ArcstreamActivityBridge.kt:174`; `ArcstreamActivityBridge.kt:175` |
| `onSaveMetadataPreset` | `ArcstreamProductionControls.kt:62` |
| `onApplyMetadataPreset` | `ArcstreamProductionControls.kt:65` |
| `onDeleteMetadataPreset` | `ArcstreamProductionControls.kt:70` |
