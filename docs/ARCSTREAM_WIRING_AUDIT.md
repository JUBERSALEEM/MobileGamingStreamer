# ARCSTREAM UI wiring audit

This is a callback-reference inventory, NOT proof that every control is reachable or correct. Interaction tests and human/device checks remain necessary.

- Contracts: 118
- Referenced by new UI: 111
- Explicit legacy aliases: 7
- Missing references: 0

| Action | New UI evidence / disposition |
|---|---|
| `onPageChange` | `ArcstreamActivityBridge.kt:37`; `ArcstreamActivityBridge.kt:47`; `ArcstreamActivityBridge.kt:54`; `ArcstreamActivityBridge.kt:55`; `ArcstreamActivityBridge.kt:95`; `ArcstreamProductionControls.kt:10` |
| `onGoLive` | `ArcstreamActivityBridge.kt:56` |
| `onStopLive` | `ArcstreamActivityBridge.kt:56` |
| `onReconnectCapture` | `ArcstreamActivityBridge.kt:61` |
| `onAllowNotifications` | `ArcstreamActivityBridge.kt:57` |
| `onStartCaptureTest` | `ArcstreamActivityBridge.kt:83` |
| `onStopCaptureTest` | `ArcstreamActivityBridge.kt:83` |
| `onEnableFloatingControls` | `ArcstreamActivityBridge.kt:82` |
| `onEnableAccessibility` | `ArcstreamProductionControls.kt:26` |
| `onDismissAccessibility` | `ArcstreamActivityBridge.kt:234`; `ArcstreamActivityBridge.kt:237` |
| `onConfirmAccessibility` | `ArcstreamActivityBridge.kt:236` |
| `onDismissStreamKey` | `ArcstreamActivityBridge.kt:239` |
| `onConfirmStreamKey` | `ArcstreamActivityBridge.kt:244` |
| `onCopyCrashReport` | `ArcstreamActivityBridge.kt:231` |
| `onDismissCrashReport` | `ArcstreamActivityBridge.kt:229`; `ArcstreamActivityBridge.kt:232` |
| `onServerChange` | `ArcstreamActivityBridge.kt:240` |
| `onKeyChange` | `ArcstreamActivityBridge.kt:241` |
| `onRememberStreamKeyChange` | `ArcstreamActivityBridge.kt:243` |
| `onQualityChange` | Per-destination quality is edited through onSaveDestinationProfile; global quality must not drive the encoder. |
| `onFpsChange` | Per-destination FPS is edited through onSaveDestinationProfile. |
| `onOrientationChange` | Per-destination output orientation is edited through onSaveDestinationProfile; scene orientation has its own action. |
| `onIframeChange` | `ArcstreamActivityBridge.kt:145` |
| `onAbrChange` | `ArcstreamActivityBridge.kt:147` |
| `onDirectTitleChange` | onMetadataChange persists title and direct_title together. |
| `onDirectPrivacyChange` | onMetadataChange persists privacy and direct_privacy together. |
| `onMicMuteChange` | `ArcstreamProductionControls.kt:20` |
| `onDestinationChange` | Multi-output selection supersedes the single legacy destination picker. |
| `onSaveDestination` | onAddCustomDestination/onUpdateCustomDestination supersede the single legacy record save. |
| `onAddCustomDestination` | `ArcstreamActivityBridge.kt:197` |
| `onUpdateCustomDestination` | `ArcstreamActivityBridge.kt:198` |
| `onDeleteCustomDestination` | `ArcstreamActivityBridge.kt:190` |
| `onToggleCustomDestination` | `ArcstreamActivityBridge.kt:51` |
| `onYouTubeSignIn` | `ArcstreamActivityBridge.kt:48`; `ArcstreamActivityBridge.kt:169` |
| `onToggleYouTubeSelection` | `ArcstreamActivityBridge.kt:50` |
| `onToggleYouTubeDualVertical` | `ArcstreamActivityBridge.kt:170` |
| `onSaveYouTubeDualVertical` | `ArcstreamActivityBridge.kt:171` |
| `onClearYouTubeDualKey` | `ArcstreamActivityBridge.kt:171` |
| `onSaveDestinationProfile` | `ArcstreamActivityBridge.kt:81` |
| `onSelectStreamingMode` | `ArcstreamActivityBridge.kt:69` |
| `onVisualModeChange` | `ArcstreamProductionControls.kt:35` |
| `onVisualCustomChange` | `ArcstreamProductionControls.kt:39`; `ArcstreamProductionControls.kt:40`; `ArcstreamProductionControls.kt:41`; `ArcstreamProductionControls.kt:42`; `ArcstreamProductionControls.kt:43`; `ArcstreamProductionControls.kt:44` |
| `onVisualReset` | `ArcstreamProductionControls.kt:45` |
| `onAudioModeChange` | `ArcstreamActivityBridge.kt:149`; `ArcstreamProductionControls.kt:14` |
| `onCreateScene` | `ArcstreamActivityBridge.kt:90`; `studio/home/ScenesHomeScreen.kt:24` |
| `onPushLive` | `ArcstreamActivityBridge.kt:107` |
| `onCreateSceneFromTemplate` | `ArcstreamActivityBridge.kt:91`; `studio/home/ScenesHomeScreen.kt:27` |
| `onApplyTheme` | `ArcstreamSceneWorkflows.kt:71` |
| `onCaptureTheme` | `ArcstreamSceneWorkflows.kt:75` |
| `onRenameTheme` | `ArcstreamSceneWorkflows.kt:77` |
| `onDeleteTheme` | `ArcstreamSceneWorkflows.kt:73` |
| `onActiveScene` | `ArcstreamActivityBridge.kt:92`; `ArcstreamActivityBridge.kt:106`; `studio/home/ScenesHomeScreen.kt:18` |
| `onEditScene` | `ArcstreamActivityBridge.kt:90`; `ArcstreamActivityBridge.kt:100` |
| `onDuplicateScene` | `ArcstreamActivityBridge.kt:92`; `studio/home/ScenesHomeScreen.kt:18` |
| `onDeleteScene` | `ArcstreamActivityBridge.kt:93`; `ArcstreamActivityBridge.kt:104` |
| `onConfirmDeleteScene` | `ArcstreamActivityBridge.kt:226` |
| `onDismissDeleteScene` | `ArcstreamActivityBridge.kt:225`; `ArcstreamActivityBridge.kt:227` |
| `onRenameScene` | `ArcstreamActivityBridge.kt:93`; `ArcstreamActivityBridge.kt:215` |
| `onSelectCollection` | `ArcstreamSceneWorkflows.kt:16`; `ArcstreamSceneWorkflows.kt:19` |
| `onCreateCollection` | `ArcstreamSceneWorkflows.kt:17` |
| `onDeleteCollection` | `ArcstreamSceneWorkflows.kt:21` |
| `onConfirmDeleteCollection` | `ArcstreamActivityBridge.kt:218` |
| `onDismissDeleteCollection` | `ArcstreamActivityBridge.kt:217`; `ArcstreamActivityBridge.kt:219` |
| `onRenameCollection` | `ArcstreamSceneWorkflows.kt:31` |
| `onAddSceneToActiveCollection` | `ArcstreamSceneWorkflows.kt:27` |
| `onRemoveSceneFromActiveCollection` | `ArcstreamSceneWorkflows.kt:27` |
| `onExportStudio` | `ArcstreamActivityBridge.kt:94`; `studio/home/ScenesHomeScreen.kt:21` |
| `onImportStudio` | `ArcstreamActivityBridge.kt:94`; `studio/home/ScenesHomeScreen.kt:20` |
| `onConfirmImport` | `ArcstreamActivityBridge.kt:212` |
| `onDismissImport` | `ArcstreamActivityBridge.kt:212` |
| `onCreateSource` | `ArcstreamSceneWorkflows.kt:41` |
| `onRenameSource` | `ArcstreamSceneWorkflows.kt:51` |
| `onUpdateSourceText` | `ArcstreamSceneWorkflows.kt:45` |
| `onReplaceSourceMedia` | `ArcstreamSceneWorkflows.kt:46` |
| `onDeleteSource` | `ArcstreamSceneWorkflows.kt:48` |
| `onConfirmDeleteSource` | `ArcstreamActivityBridge.kt:222` |
| `onDismissDeleteSource` | `ArcstreamActivityBridge.kt:221`; `ArcstreamActivityBridge.kt:223` |
| `onPlaceSource` | `ArcstreamSceneWorkflows.kt:47` |
| `onLinkLayerToSource` | `ArcstreamSceneWorkflows.kt:99` |
| `onUnlinkLayer` | `ArcstreamSceneWorkflows.kt:100` |
| `onClearLayerOverride` | `ArcstreamSceneWorkflows.kt:101` |
| `onUpdateLayerTransform` | `ArcstreamActivityBridge.kt:120`; `studio/inspector/LayerInspectorSheet.kt:51` |
| `onSceneTransition` | `ArcstreamSceneWorkflows.kt:59`; `ArcstreamSceneWorkflows.kt:60`; `ArcstreamSceneWorkflows.kt:61` |
| `onSceneOrientation` | `ArcstreamActivityBridge.kt:116` |
| `onAddLayer` | `ArcstreamActivityBridge.kt:108` |
| `onAddImageLayer` | `ArcstreamActivityBridge.kt:109` |
| `onAddVideoLayer` | `ArcstreamActivityBridge.kt:110` |
| `onAddClockLayer` | `ArcstreamActivityBridge.kt:111` |
| `onAddTimerLayer` | `ArcstreamActivityBridge.kt:112` |
| `onAddViewersLayer` | `ArcstreamActivityBridge.kt:113` |
| `onAddStatusLayer` | `ArcstreamActivityBridge.kt:114` |
| `onReplaceImageLayer` | `ArcstreamSceneWorkflows.kt:86` |
| `onReplaceVideoLayer` | `ArcstreamSceneWorkflows.kt:87` |
| `onRemoveLayer` | `ArcstreamActivityBridge.kt:134` |
| `onMoveLayer` | `ArcstreamSceneWorkflows.kt:88`; `ArcstreamSceneWorkflows.kt:89` |
| `onMoveLayerToIndex` | `ArcstreamSceneWorkflows.kt:90` |
| `onDuplicateLayer` | `ArcstreamActivityBridge.kt:134` |
| `onToggleLayerLock` | `ArcstreamActivityBridge.kt:133` |
| `onMoveLayerToEdge` | `ArcstreamActivityBridge.kt:129`; `ArcstreamActivityBridge.kt:130` |
| `onToggleLayer` | `ArcstreamActivityBridge.kt:133` |
| `onLayerText` | `ArcstreamActivityBridge.kt:126` |
| `onLayerAnchor` | `ArcstreamSceneWorkflows.kt:91` |
| `onLayerMargin` | `studio/inspector/LayerInspectorSheet.kt:34` |
| `onLayerMaxWidth` | `studio/inspector/LayerInspectorSheet.kt:36` |
| `onLayerAlpha` | `studio/inspector/LayerInspectorSheet.kt:38` |
| `onLayerScaleMode` | `ArcstreamSceneWorkflows.kt:92` |
| `onLayerAnimation` | `ArcstreamSceneWorkflows.kt:103`; `ArcstreamSceneWorkflows.kt:105`; `ArcstreamSceneWorkflows.kt:106`; `ArcstreamSceneWorkflows.kt:107`; `ArcstreamSceneWorkflows.kt:108` |
| `onLayerTextColor` | `ArcstreamSceneWorkflows.kt:93` |
| `onLayerBackground` | `ArcstreamSceneWorkflows.kt:94`; `ArcstreamSceneWorkflows.kt:95` |
| `onLayerBorderWidth` | `studio/inspector/LayerInspectorSheet.kt:40` |
| `onLayerBorderColor` | `ArcstreamSceneWorkflows.kt:96` |
| `onLayerCornerRadius` | `studio/inspector/LayerInspectorSheet.kt:42` |
| `onLayerShadowOffset` | `studio/inspector/LayerInspectorSheet.kt:44` |
| `onLayerShadowColor` | `ArcstreamSceneWorkflows.kt:97` |
| `onDismissSceneError` | `ArcstreamActivityBridge.kt:96`; `ArcstreamActivityBridge.kt:101` |
| `onMetadataChange` | `ArcstreamActivityBridge.kt:65`; `ArcstreamActivityBridge.kt:175`; `ArcstreamActivityBridge.kt:176`; `ArcstreamActivityBridge.kt:178`; `ArcstreamActivityBridge.kt:179`; `ArcstreamActivityBridge.kt:180`; `ArcstreamActivityBridge.kt:181`; `ArcstreamActivityBridge.kt:183` |
| `onSaveMetadataPreset` | `ArcstreamProductionControls.kt:62` |
| `onApplyMetadataPreset` | `ArcstreamProductionControls.kt:65` |
| `onDeleteMetadataPreset` | `ArcstreamProductionControls.kt:70` |
