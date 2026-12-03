# Source inventory (source declarations, NOT merged manifest)

Generated from current dirty worktree. Transitive/merged SDK declarations remain unverified.

## app/src/debug/AndroidManifest.xml

- `activity`: name=.scene.ProjectionProbeActivity, exported=false, configChanges=orientation|screenSize|smallestScreenSize
- `service`: name=.scene.ProjectionProbeService, exported=false, foregroundServiceType=mediaProjection

## app/src/main/AndroidManifest.xml

- `uses-permission`: name=android.permission.FOREGROUND_SERVICE
- `uses-permission`: name=android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION
- `uses-permission`: name=android.permission.FOREGROUND_SERVICE_MICROPHONE
- `uses-permission`: name=android.permission.FOREGROUND_SERVICE_CAMERA
- `uses-permission`: name=android.permission.RECORD_AUDIO
- `uses-permission`: name=android.permission.CAMERA
- `uses-feature`: name=android.hardware.camera.any, required=false
- `uses-permission`: name=android.permission.MODIFY_AUDIO_SETTINGS
- `uses-permission`: name=android.permission.POST_NOTIFICATIONS
- `uses-permission`: name=android.permission.INTERNET
- `uses-permission`: name=android.permission.SYSTEM_ALERT_WINDOW
- `permission`: name=${applicationId}.permission.INTERNAL_CONTROL, protectionLevel=signature
- `uses-permission`: name=${applicationId}.permission.INTERNAL_CONTROL
- `activity`: name=.AudioStudioActivity, exported=false, theme=@android:style/Theme.Material.NoActionBar
- `activity`: name=.MainActivity, exported=true
- `activity`: name=.chat.YouTubeAuthActivity, exported=false, theme=@android:style/Theme.Translucent.NoTitleBar
- `service`: name=.capture.RtmpBroadcastService, exported=false, foregroundServiceType=mediaProjection|microphone|camera
- `service`: name=.capture.MgsMicAccessibilityService, label=@string/accessibility_service_label, permission=android.permission.BIND_ACCESSIBILITY_SERVICE, exported=true
- `service`: name=.overlay.FloatingControlService, exported=false
- `service`: name=com.arcstream.studio.capture.ScreenCaptureService, exported=false, foregroundServiceType=mediaProjection
- `service`: name=.capture.ScreenCaptureService, exported=false, foregroundServiceType=mediaProjection
- `provider`: name=androidx.core.content.FileProvider, authorities=${applicationId}.pipeline-reports, exported=false, grantUriPermissions=true

## rtmp-transport/src/main/AndroidManifest.xml


## scene-engine/src/main/AndroidManifest.xml

- `uses-permission`: name=android.permission.CAMERA

## Activities/services/receivers/providers

- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AudioStudioActivity.kt:15`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:133`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/MgsMicAccessibilityService.kt:17`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:71`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ScreenCaptureService.kt:29`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatAndroidWiring.kt:97`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeAuthActivity.kt:36`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt:46`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:554`

## Runtime permission and settings entry points

- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:753`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:757`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1204`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1491`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1535`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:4336`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:4355`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/ReferenceSceneStudio.kt:63`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/ReferenceSceneStudio.kt:145`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCapture.kt:233`

## Notifications / foreground entry points

- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1073`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1117`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:1562`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:4102`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:4103`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ScreenCaptureService.kt:52`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ScreenCaptureService.kt:138`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ScreenCaptureService.kt:143`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/GoLivePhasePolicy.kt:69`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCapture.kt:257`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:593`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:595`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:731`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:732`

## Receivers / jobs / background workers

- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:610`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:611`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:617`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:660`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:665`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1150`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:2107`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:2211`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:4409`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DestinationSceneGlRenderer.kt:35`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DestinationSceneGlRenderer.kt:154`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DeviceVitals.kt:80`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:386`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:389`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:413`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:430`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:441`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:464`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:796`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:797`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:838`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:839`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:860`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:879`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:1322`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:1335`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:1367`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:1423`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:1426`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:1486`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:1491`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/H264SurfaceEncoder.kt:57`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/H264SurfaceEncoder.kt:112`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputPipeline.kt:220`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputPipeline.kt:621`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:154`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:171`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:192`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:194`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:202`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ResourceCompletion.kt:39`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ResourceCompletion.kt:45`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:557`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:558`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:2988`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:3109`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:3110`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:3202`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:4159`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatAndroidWiring.kt:209`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManager.kt:23`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManager.kt:24`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatProvider.kt:65`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatProvider.kt:179`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatProvider.kt:341`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatProvider.kt:370`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatProvider.kt:489`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:244`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:254`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:475`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:504`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:1180`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/PipelineRecording.kt:95`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/PipelineRecording.kt:96`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/PipelineRecording.kt:114`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt:305`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt:306`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt:1860`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt:65`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt:190`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:204`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:234`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:252`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:290`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:297`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:322`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:343`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:470`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:493`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:624`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt:787`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneSource.kt:352`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneVideoPlayer.kt:49`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneVideoPlayer.kt:180`
- `scene-engine/src/main/java/com/arcstream/studio/capture/CameraCaptureProvider.kt:76`
- `scene-engine/src/main/java/com/arcstream/studio/capture/CameraCaptureProvider.kt:77`
- `scene-engine/src/main/java/com/arcstream/studio/capture/CameraCaptureProvider.kt:79`
- `scene-engine/src/main/java/com/arcstream/studio/capture/CameraCaptureProvider.kt:80`
- `scene-engine/src/main/java/com/arcstream/studio/capture/CameraCaptureProvider.kt:237`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:256`
- `scene-engine/src/main/java/com/arcstream/studio/engine/AnimatedImageProvider.kt:45`
- `scene-engine/src/main/java/com/arcstream/studio/engine/AnimatedImageProvider.kt:46`
- `scene-engine/src/main/java/com/arcstream/studio/engine/BroadcastSceneHolder.kt:147`
- `scene-engine/src/main/java/com/arcstream/studio/engine/BroadcastSceneHolder.kt:148`
- `scene-engine/src/main/java/com/arcstream/studio/engine/OutputSessions.kt:143`
- `scene-engine/src/main/java/com/arcstream/studio/engine/OutputSessions.kt:144`
- `scene-engine/src/main/java/com/arcstream/studio/engine/VideoFrameProvider.kt:34`
- `scene-engine/src/main/java/com/arcstream/studio/engine/VideoFrameProvider.kt:35`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpClient.kt:229`

## Projection and capture

- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:656`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureConsent.kt:28`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureConsent.kt:32`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:187`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:192`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:490`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:1264`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt:1274`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:1415`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:1430`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:2022`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:2044`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:2405`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ScreenCaptureService.kt:73`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ScreenCaptureService.kt:77`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ScreenCaptureService.kt:93`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt:91`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt:92`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt:131`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneSource.kt:195`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneSource.kt:201`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneSource.kt:216`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCapture.kt:109`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:312`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:622`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:633`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:640`
- `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt:680`
- `scene-engine/src/main/java/com/jubersaleem/mobilegamingstreamer/sceneengine/ProgrammeRenderer.kt:112`
- `scene-engine/src/main/java/com/jubersaleem/mobilegamingstreamer/sceneengine/ProgrammeRenderer.kt:121`

## Audio

- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:6`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:19`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:90`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:91`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:120`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt:121`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:2299`

## Network and external intents

- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AetherSettingsPage.kt:1003`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1948`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1949`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:2042`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:3206`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:3265`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/PipelineDiagnosticsCard.kt:81`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ProductPages.kt:259`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ProductPages.kt:310`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ProductPages.kt:317`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamControlCentre.kt:301`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamControlCentre.kt:313`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamDestination.kt:121`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/MultiRtmpStream.kt:107`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/MultiRtmpStream.kt:108`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/MultiRtmpStream.kt:181`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/MultiRtmpStream.kt:182`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/MultiRtmpStream.kt:251`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/MultiRtmpStream.kt:252`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatAndroidWiring.kt:229`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/HttpTransport.kt:37`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/HttpTransport.kt:114`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/HttpTransport.kt:115`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatApi.kt:20`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatApi.kt:21`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatApi.kt:22`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatApi.kt:23`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatApi.kt:34`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatApi.kt:35`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatApi.kt:36`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatApi.kt:130`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/NeuSettingsPresenter.kt:124`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/NeuSettingsPresenter.kt:125`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/NeuSettingsPresenter.kt:127`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/NeuSettingsPresenter.kt:146`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/NeuSettingsPresenter.kt:157`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/NeuSettingsPresenter.kt:166`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/YouTubeDualStream.kt:140`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/YouTubeDualVerticalSettings.kt:64`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/YouTubeDualVerticalSettings.kt:66`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CrashReporter.kt:71`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CrashReporter.kt:72`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CrashReporter.kt:74`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CrashReporter.kt:77`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeDirectApi.kt:470`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/accounts/AccountsPage.kt:276`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/accounts/AccountsPage.kt:667`
- `scene-engine/src/main/java/com/arcstream/studio/ui/components/RtmpPlatforms.kt:68`
- `scene-engine/src/main/java/com/arcstream/studio/ui/components/RtmpPlatforms.kt:78`
- `scene-engine/src/main/java/com/arcstream/studio/ui/components/RtmpPlatforms.kt:88`
- `scene-engine/src/main/java/com/arcstream/studio/ui/components/RtmpPlatforms.kt:98`
- `scene-engine/src/main/java/com/arcstream/studio/ui/components/RtmpPlatforms.kt:108`
- `scene-engine/src/main/java/com/arcstream/studio/ui/components/RtmpPlatforms.kt:118`
- `scene-engine/src/main/java/com/arcstream/studio/ui/model/StudioModels.kt:77`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfBoolean.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfData.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfDate.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfEcmaArray.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfLongString.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfNull.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfNumber.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfObject.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfObjectEnd.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfStrictArray.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfString.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfType.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfUndefined.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfUnsupported.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/amf/AmfXmlDocument.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/BasePacket.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/FlvPacket.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/FlvType.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/audio/AudioFormat.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/audio/AudioFourCCPacketType.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/audio/AudioSize.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/audio/AudioSoundRate.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/audio/AudioSoundType.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/audio/config/OpusAudioSpecificConfig.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/audio/packet/AacPacket.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/audio/packet/G711Packet.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/audio/packet/OpusPacket.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/VideoDataType.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/VideoFormat.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/VideoFourCCPacketType.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/VideoNalType.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/config/VideoSpecificConfigAV1.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/config/VideoSpecificConfigAVC.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/config/VideoSpecificConfigHEVC.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/config/Vp9ColorSpace.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/config/Vp9Level.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/packet/Av1Packet.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/packet/H264Packet.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/flv/video/packet/H265Packet.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/CommandsManager.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/CommandsManagerImp.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/Handshake.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpClient.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpClient.kt:249`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpClient.kt:265`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpClient.kt:282`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpSender.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/chunk/ChunkStreamId.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/chunk/ChunkType.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/Abort.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/Acknowledgement.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/Aggregate.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/Audio.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/BasicHeader.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/MessageType.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/RtmpHeader.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/RtmpMessage.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/SetChunkSize.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/SetPeerBandwidth.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/Video.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/WindowAcknowledgementSize.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/control/Event.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/control/Type.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/control/Type.kt:113`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/control/Type.kt:132`
- `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/message/control/UserControl.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/utils/AuthUtil.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/utils/AuthUtil.kt:48`
- `rtmp-transport/src/main/java/com/pedro/rtmp/utils/AuthUtil.kt:49`
- `rtmp-transport/src/main/java/com/pedro/rtmp/utils/AuthUtil.kt:51`
- `rtmp-transport/src/main/java/com/pedro/rtmp/utils/CommandSessionHistory.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/utils/RtmpConfig.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/utils/socket/RtmpSocket.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/utils/socket/TcpSocket.kt:8`
- `rtmp-transport/src/main/java/com/pedro/rtmp/utils/socket/TcpTunneledSocket.kt:8`

## WebView / executable loading

- No direct source match. This is not proof of absence in dependencies.

## Credential storage / deletion

- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1540`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1614`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:1723`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:4028`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt:4032`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/ProductPages.kt:308`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamDestination.kt:8`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamKeyVault.kt:41`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamKeyVault.kt:60`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamKeyVault.kt:78`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamKeyVault.kt:80`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt:3155`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatAndroidWiring.kt:165`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatAndroidWiring.kt:198`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManager.kt:281`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManager.kt:286`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManager.kt:339`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatProvider.kt:165`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:81`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:108`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:123`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:443`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:449`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:483`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:486`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt:1225`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeTokenSupplier.kt:24`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeTokenSupplier.kt:42`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CrashCapture.kt:142`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/AuthorizedYouTubeTransport.kt:24`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatController.kt:230`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatController.kt:243`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneSources.kt:278`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/accounts/AccountLinkState.kt:129`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/accounts/AccountsPage.kt:139`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/accounts/AccountsPage.kt:149`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/accounts/AccountsPage.kt:184`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/chat/ChatStatusPanel.kt:114`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/chat/ChatStatusPanel.kt:117`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/chat/ChatStatusPanel.kt:134`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/inspector/LayerInspectorSheet.kt:89`
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/inspector/LayerInspectorSheet.kt:534`

