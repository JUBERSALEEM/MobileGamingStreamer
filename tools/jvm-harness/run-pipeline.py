#!/usr/bin/env python3
"""Focused real pure-Kotlin contracts using the existing assertion/runner bridge.
Requires jdk4py + kotlin-jupyter-kernel in MGS_KOTLIN_TOOLS (default .cache/kotlin-tools).
Copies tests only to expand Assert wildcard imports unsupported by the Kotlin
assertion bridge. No test bodies/production sources are rewritten. This does NOT
compile Android/Compose/GL glue or run Robolectric/native graphics tests.
"""
from pathlib import Path
import subprocess,glob,shutil,os
root=Path(__file__).resolve().parents[2]; os.chdir(root)
out=root/'tools/jvm-harness/out/pipeline';out.mkdir(parents=True,exist_ok=True)
tools=Path(os.environ.get('MGS_KOTLIN_TOOLS', str(root/'.cache/kotlin-tools'))); java=str(tools/'jdk4py/java-runtime/bin/java'); jars=tools/'run_kotlin_kernel/jars';kernel=glob.glob(str(jars/'*all.jar'))[0];std=glob.glob(str(jars/'kotlin-stdlib*.jar'))[0]
base=root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture';tb=root/'app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture'
names=['RetireablePresenter','RenderTargetCache','RenderSnapshotCache','EncoderFrameAdmission','EncoderVideoConfig','EncoderGenerationFence','TransportVideoProfile','MediaGraphTransaction','TransportSnapshotFence','EncoderGroupMembershipFence','EncoderGroupMediaAssessment','CaptureSessionPolicy','CaptureOutputHealth','FpsStatusSnapshot','StatusObservationFence','EncoderCadenceTracker','CaptureCadenceTracker','RecentEncoderFps','StartupPipeline','StopRequestGate','LiveSessionControlGate','ProjectionPickerFence','ServiceHeartbeatObservation','GpuCompletionWait','OutputFrameMailbox','CaptureFrameHealth','AudioInputReplacement','AudioPcmIngressFence','SessionMediaAssessment','EncodedWorkloadGovernor','CaptureSizeMailbox','CaptureResizeReadiness','CaptureConsumerFence','CaptureConsentWait','CaptureMediaDeadline','CaptureProjectionUse','CaptureOwnerQueue','CaptureResizeRecovery','CaptureFreshnessDeadline','DirectSceneGeometry','PlannedLayerGeometry','SceneBufferGate','CaptureOwnership','CaptureTextureTransform','FramePacing','OutputFramePacing','OutputFrameClock','SessionMediaClock','Pcm16FrameReservoir','MicrophoneAudioDsp','VoiceNoiseReducer','AudioStudioEngine','VideoBacklogPolicy','CaptureFrameGate','PipelineLifecycle','OutputReconnectPolicy','SessionLifecycle','OutputTransform','ResourceCompletion','RetirementCoordinator']
main=[base/(n+'.kt') for n in names];tests=[tb/(n+'Test.kt') for n in names if (tb/(n+'Test.kt')).exists()]+[tb/'OutputClockIsolationTest.kt', tb/'AdaptiveOutputClockTest.kt', tb/'RealtimeAndCaptureOwnershipStructureTest.kt', tb/'DirectSceneGlRendererPlanTest.kt']
# Preview publication-gate decision: pure policy, pinned in the pipeline.
main += [base/'PreviewPublicationPolicy.kt']
tests += [tb/'PreviewPublicationPolicyTest.kt']
main += [tb/'LegacyAudioStudioReference.kt']
main += [root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/DestinationProfile.kt']
# Phase 07 device-capability qualification: pure decision layer over the
# existing evidence stack (StreamingProfileSelector + owned pure files).
main += [root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderConfig.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/BitratePolicy.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputPlan.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderGroupPlan.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StreamingProfileSelector.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DeviceCapabilityQualification.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderHealthMonitor.kt']
tests += [tb/'DeviceCapabilityQualificationTest.kt', tb/'EncoderHealthMonitorTest.kt']
# Phase 07 production integration: runtime ledger, capability cache, recovery controller,
# honest failure classification and honest pre-flight confirmation gate.
main += [root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RuntimeEvidenceLedger.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProductionCapabilityCache.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderRecoveryPolicy.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderRecoveryController.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/CapabilityConfirmationPolicy.kt']
tests += [tb/'RuntimeEvidenceLedgerTest.kt', tb/'ProductionCapabilityCacheTest.kt', tb/'EncoderRecoveryPolicyTest.kt', tb/'EncoderRecoveryControllerTest.kt', tb/'CapabilityConfirmationPolicyTest.kt', tb/'RecoveryIntegrationTest.kt', tb/'CapabilityRulesSustainableLedgerTest.kt', tb/'EncoderRecoveryPendingPlanTest.kt', tb/'Phase07SmartAutoEvidenceTest.kt']
main += [root/'tools/jvm-harness/stubs/DualOutputEngineStub.kt']
main += [root/'scene-engine/src/main/java/com/jubersaleem/mobilegamingstreamer/sceneengine/VideoPipelineProbe.kt']
tests += [root/'scene-engine/src/test/java/com/jubersaleem/mobilegamingstreamer/sceneengine/VideoPipelineProbeTest.kt']
main += [root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/PipelineEventHistory.kt']
tests += [root/'app/src/test/java/com/jubersaleem/mobilegamingstreamer/diagnostics/PipelineEventHistoryTest.kt']
main += [root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayWindowOwner.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/StopConfirmation.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatRows.kt', root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayRefreshPolicy.kt']
tests += [root/'app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayWindowOwnerTest.kt', root/'app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/StopConfirmationTest.kt', root/'app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatRowsTest.kt', root/'app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayRefreshPolicyTest.kt']
main += [root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CounterProgress.kt']
tests += [root/'app/src/test/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CounterProgressTest.kt']
main += [root/'scene-engine/src/main/java/com/jubersaleem/mobilegamingstreamer/sceneengine/CaptureEpoch.kt']
tests += [root/'scene-engine/src/test/java/com/jubersaleem/mobilegamingstreamer/sceneengine/CaptureEpochTest.kt']
main += [root/'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/SenderVideoOwnership.kt']
tests += [root/'rtmp-transport/src/test/java/com/pedro/rtmp/rtmp/SenderVideoOwnershipTest.kt']
main += [root/'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/DeliveryStats.kt', root/'rootencoder-encoder/src/main/java/com/pedro/encoder/video/VideoCodecLineageObserver.kt', root/'rootencoder-library/src/main/java/com/pedro/library/view/GlFrameLineageObserver.kt', root/'rootencoder-library/src/main/java/com/pedro/library/view/GlTimestamp.kt', base/'DeliveryHealth.kt', base/'OutputAggregate.kt', base/'StreamHealthState.kt', base/'VideoFrameLineage.kt', base/'SharedVideoFrameLineage.kt', base/'VideoLineageHealth.kt', base/'AudioDestinationFanout.kt', base/'AudioDeliveryHealth.kt', base/'AudioCaptureProgress.kt', base/'AudioEncodedProgress.kt', base/'EncoderOutputEvidence.kt', base/'SharedNetworkHealth.kt', base/'SharedMediaEvidence.kt', base/'SharedAudioEvidence.kt', base/'SharedCodecSocketLineage.kt']
tests += [root/'rtmp-transport/src/test/java/com/pedro/rtmp/rtmp/DeliveryStatsTest.kt', tb/'DeliveryHealthTest.kt', tb/'VideoFrameLineageTest.kt', tb/'SharedVideoFrameLineageTest.kt', tb/'AudioDestinationFanoutTest.kt', tb/'AudioDeliveryHealthTest.kt', tb/'SharedMediaEvidenceTest.kt', tb/'SharedAudioEvidenceTest.kt', tb/'AudioEncodedProgressTest.kt', tb/'SharedCodecSocketLineageTest.kt']
imports='\n'.join('import org.junit.Assert.'+x for x in ['assertEquals','assertTrue','assertFalse','assertNull','assertNotNull','assertNotEquals','assertArrayEquals','fail'])
copies=[]
for t in tests:
 p=out/t.name;p.write_text(t.read_text().replace('import org.junit.Assert.*',imports));copies.append(p)
classes=out/'classes';shutil.rmtree(classes,ignore_errors=True);classes.mkdir()
cmd=[java,'-Xmx2g','-cp',kernel,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-cp',std,'-d',str(classes)]+[str(p) for p in main+copies+[root/'tools/jvm-harness/stubs/JunitStub.kt',root/'tools/jvm-harness/Runner.kt']]
r=subprocess.run(cmd);r.check_returncode()
subprocess.run([java,'-cp',str(classes)+':'+std,'RunnerKt',str(classes)],check=True)
