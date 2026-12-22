"""Shared source/test list for the JVM harness and the Phase 08 benchmark.

Kept identical to the original run-pipeline.py logic; both callers get the
same, compiles-together module so internal capture classes are visible to the
benchmark file (compiled in the same module, never as a separate module).
"""
from pathlib import Path

def build(root: Path):
    base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
    tb = root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture'
    names = ['RetireablePresenter','RenderTargetCache','RenderSnapshotCache','EncoderFrameAdmission','EncoderVideoConfig','EncoderGenerationFence','TransportVideoProfile','MediaGraphTransaction','TransportSnapshotFence','EncoderGroupMembershipFence','EncoderGroupMediaAssessment','CaptureSessionPolicy','CaptureOutputHealth','FpsStatusSnapshot','StatusObservationFence','EncoderCadenceTracker','CaptureCadenceTracker','RecentEncoderFps','StartupPipeline','StopRequestGate','LiveSessionControlGate','ProjectionPickerFence','ServiceHeartbeatObservation','GpuCompletionWait','OutputFrameMailbox','CaptureFrameHealth','AudioInputReplacement','AudioPcmIngressFence','SessionMediaAssessment','EncodedWorkloadGovernor','CaptureSizeMailbox','CaptureResizeReadiness','CaptureConsumerFence','CaptureConsentWait','CaptureMediaDeadline','CaptureProjectionUse','CaptureOwnerQueue','CaptureResizeRecovery','CaptureFreshnessDeadline','DirectSceneGeometry','PlannedLayerGeometry','SceneBufferGate','CaptureOwnership','CaptureTextureTransform','FramePacing','OutputFramePacing','OutputFrameClock','SessionMediaClock','Pcm16FrameReservoir','MicrophoneAudioDsp','VoiceNoiseReducer','AudioStudioEngine','VideoBacklogPolicy','CaptureFrameGate','PipelineLifecycle','OutputReconnectPolicy','SessionLifecycle','OutputTransform','ResourceCompletion','RetirementCoordinator']
    main = [base / (n + '.kt') for n in names]
    tests = [tb / (n + 'Test.kt') for n in names if (tb / (n + 'Test.kt')).exists()] + [tb / 'OutputClockIsolationTest.kt', tb / 'AdaptiveOutputClockTest.kt', tb / 'RealtimeAndCaptureOwnershipStructureTest.kt', tb / 'DirectSceneGlRendererPlanTest.kt']
    main += [base / 'PreviewPublicationPolicy.kt']
    tests += [tb / 'PreviewPublicationPolicyTest.kt']
    main += [tb / 'LegacyAudioStudioReference.kt']
    main += [root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/DestinationProfile.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/BroadcastMetadata.kt',
             base / 'StartupUploadCapacity.kt',
             base / 'StartupNetworkEvidence.kt',
             base / 'StartupReviewTransaction.kt']
    tests += [tb / 'StartupUploadCapacityPolicyTest.kt',
              tb / 'StartupNetworkGenerationTrackerTest.kt',
              tb / 'StartupReviewTransactionTest.kt']
    main += [root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderConfig.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/BitratePolicy.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputPlan.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderGroupPlan.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StreamingProfileSelector.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DeviceCapabilityQualification.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderHealthMonitor.kt', base / 'EncoderInitResultLedger.kt']
    tests += [tb / 'DeviceCapabilityQualificationTest.kt', tb / 'EncoderHealthMonitorTest.kt', tb / 'EncoderInitResultLedgerTest.kt']
    main += [root / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpEndpointPolicy.kt',
             root / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpConnectionFailure.kt',
             root / 'rtmp-transport/src/main/java/com/pedro/rtmp/utils/socket/TlsCertificateValidationException.kt']
    tests += [root / 'rtmp-transport/src/test/java/com/pedro/rtmp/rtmp/RtmpEndpointPolicyTest.kt',
              root / 'rtmp-transport/src/test/java/com/pedro/rtmp/rtmp/RtmpConnectionFailureTest.kt',
              root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/StreamUrlValidatorTest.kt']
    main += [base / 'DestinationDeliveryIsolation.kt', base / 'MediaExecutionConfig.kt',
             base / 'OutputStatusCodec.kt', base / 'StreamSessionDiagnostics.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamUrlValidator.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamDestination.kt',
             base / 'StreamConnectionPolicy.kt', base / 'DestinationRouting.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/CustomDestinations.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/RtmpProviderIdentity.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/YouTubeDualStream.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/MultiOutputCompatibility.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/LiveOutputPlan.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/LiveOutputPlanCodec.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/DestinationPlanCodec.kt',
             root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StartupOutputPipeline.kt']
    tests += [tb / 'DestinationDeliveryIsolationTest.kt', tb / 'Phase08IsolationTest.kt',
              tb / 'OutputStatusCodecTest.kt',
              root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/destinations/RtmpProviderIdentityTest.kt',
              root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/destinations/YouTubeDualStreamTest.kt',
              root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/destinations/DestinationPlanBoundsTest.kt',
              root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/destinations/CustomRtmpWiringStructureTest.kt']
    main += [root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ActiveWorkloadSummary.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/AdmissionDecision.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/SessionAdmission.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/WorkloadSummaryBuilder.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/SessionStartGate.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/JoinReservationRegistry.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/WorkloadAggregate.kt']
    tests += [tb / 'ActiveWorkloadSummaryTest.kt', tb / 'AdmissionDecisionTest.kt', tb / 'SessionAdmissionTest.kt', tb / 'WorkloadSummaryBuilderTest.kt', tb / 'SessionStartGateTest.kt', tb / 'ProductionStartupConcurrencyTest.kt', tb / 'ProductionIntegrationTest.kt', tb / 'JoinReservationRegistryTest.kt', tb / 'WorkloadAggregateTest.kt']
    main += [base / 'AsiCoordinator.kt', base / 'AdaptiveWorkloadLearning.kt', base / 'LocalWorkloadQualification.kt', base / 'WorkloadAssessment.kt', base / 'FpsOutputEffect.kt', base / 'BitrateOutputEffect.kt', base / 'RuntimeWorkloadEvidence.kt', base / 'VideoTimestampEvidence.kt', base / 'SharedNetworkHealth.kt', base / 'PerOutputThermalPolicy.kt', base / 'SustainableAbrPolicy.kt', base / 'StreamHealthMonitor.kt', base / 'StreamHealthState.kt', base / 'ThermalWorkloadPolicy.kt', base / 'AudioProtectionPolicy.kt', base / 'PreviewCpuPressure.kt', base / 'StartupProfileFence.kt']
    main += [base / 'RuntimePerformanceEvidence.kt', base / 'ThermalAdaptivePolicy.kt', base / 'MemoryPressurePolicy.kt', base / 'CpuGpuPressurePolicy.kt', base / 'RuntimeAdaptationCoordinator.kt', base / 'TransactionalQualityRecovery.kt', base / 'RuntimeAdaptationBridge.kt', base / 'AudioEncodedProgress.kt', base / 'SmartAutoLoop.kt', base / 'SmartAutoAdvisory.kt']
    tests += [tb / 'AsiWorkloadIntegrationTest.kt', tb / 'RuntimePerformanceEvidenceTest.kt', tb / 'ThermalAdaptivePolicyTest.kt', tb / 'MemoryPressurePolicyTest.kt', tb / 'CpuGpuPressurePolicyTest.kt', tb / 'RuntimeAdaptationCoordinatorTest.kt', tb / 'TransactionalQualityRecoveryTest.kt', tb / 'RuntimeAdaptationBridgeTest.kt', tb / 'AsiCoordinatorRuntimeAdaptationTest.kt', tb / 'SmartAutoLoopTest.kt', tb / 'SmartAutoAdvisoryTest.kt']
    main += [root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/FpsStepDownCandidate.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/QualityStepGate.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/MultistreamHealth.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RuntimeEvidenceLedger.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProductionCapabilityCache.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderRecoveryPolicy.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderRecoveryController.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/CapabilityConfirmationPolicy.kt']
    tests += [tb / 'FpsStepDownCandidateTest.kt', tb / 'QualityStepGateTest.kt', tb / 'NetworkBatteryOptionalWorkTest.kt', tb / 'MultistreamHealthTest.kt', tb / 'RuntimeEvidenceLedgerTest.kt', tb / 'ProductionCapabilityCacheTest.kt', tb / 'EncoderRecoveryPolicyTest.kt', tb / 'EncoderRecoveryControllerTest.kt', tb / 'CapabilityConfirmationPolicyTest.kt', tb / 'RecoveryIntegrationTest.kt', tb / 'CapabilityRulesSustainableLedgerTest.kt', tb / 'EncoderRecoveryPendingPlanTest.kt', tb / 'Phase07SmartAutoEvidenceTest.kt', tb / 'Phase09IntegrationTest.kt', tb / 'QualityStepGateLifecycleTest.kt', tb / 'QualityStepGateTerminalEvidenceTest.kt']
    main += [root / 'tools/jvm-harness/stubs/DualOutputEngineStub.kt']
    main += [root / 'scene-engine/src/main/java/com/jubersaleem/mobilegamingstreamer/sceneengine/VideoPipelineProbe.kt']
    tests += [root / 'scene-engine/src/test/java/com/jubersaleem/mobilegamingstreamer/sceneengine/VideoPipelineProbeTest.kt']
    main += [root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/PipelineEventHistory.kt']
    tests += [root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/diagnostics/PipelineEventHistoryTest.kt']
    main += [root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayWindowOwner.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/StopConfirmation.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatRows.kt', root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayRefreshPolicy.kt']
    tests += [root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayWindowOwnerTest.kt', root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/StopConfirmationTest.kt', root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatRowsTest.kt', root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayRefreshPolicyTest.kt']
    main += [root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CounterProgress.kt']
    tests += [root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/diagnostics/CounterProgressTest.kt']
    main += [root / 'scene-engine/src/main/java/com/jubersaleem/mobilegamingstreamer/sceneengine/CaptureEpoch.kt']
    tests += [root / 'scene-engine/src/test/java/com/jubersaleem/mobilegamingstreamer/sceneengine/CaptureEpochTest.kt']
    main += [root / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/SenderVideoOwnership.kt']
    tests += [root / 'rtmp-transport/src/test/java/com/pedro/rtmp/rtmp/SenderVideoOwnershipTest.kt']
    main += [root / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/DeliveryStats.kt', root / 'rootencoder-encoder/src/main/java/com/pedro/encoder/video/VideoCodecLineageObserver.kt', root / 'rootencoder-library/src/main/java/com/pedro/library/view/GlFrameLineageObserver.kt', root / 'rootencoder-library/src/main/java/com/pedro/library/view/GlTimestamp.kt', base / 'DeliveryHealth.kt', base / 'OutputAggregate.kt', base / 'StreamHealthState.kt', base / 'VideoFrameLineage.kt', base / 'SharedVideoFrameLineage.kt', base / 'VideoLineageHealth.kt', base / 'AudioDestinationFanout.kt', base / 'AudioDeliveryHealth.kt', base / 'AudioCaptureProgress.kt', base / 'AudioEncodedProgress.kt', base / 'EncoderOutputEvidence.kt', base / 'SharedNetworkHealth.kt', base / 'SharedMediaEvidence.kt', base / 'SharedAudioEvidence.kt', base / 'SharedCodecSocketLineage.kt']
    tests += [root / 'rtmp-transport/src/test/java/com/pedro/rtmp/rtmp/DeliveryStatsTest.kt', tb / 'DeliveryHealthTest.kt', tb / 'VideoFrameLineageTest.kt', tb / 'SharedVideoFrameLineageTest.kt', tb / 'AudioDestinationFanoutTest.kt', tb / 'AudioDeliveryHealthTest.kt', tb / 'SharedMediaEvidenceTest.kt', tb / 'SharedAudioEvidenceTest.kt', tb / 'AudioEncodedProgressTest.kt', tb / 'SharedCodecSocketLineageTest.kt']
    # Repeated paths above were historically passed to kotlinc multiple
    # times, producing duplicate source-root warnings and obscuring real
    # capture-pipeline diagnostics. Preserve the first occurrence of every
    # genuine source/test while keeping the intended single compilation unit.
    main = list(dict.fromkeys(main))
    tests = list(dict.fromkeys(tests))
    imports = '\n'.join('import org.junit.Assert.' + x for x in ['assertEquals','assertTrue','assertFalse','assertNull','assertNotNull','assertNotEquals','assertArrayEquals','fail','assertSame','assertNotSame'])
    return main, tests, imports
