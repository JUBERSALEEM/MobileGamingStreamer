#!/usr/bin/env python3
"""Startup checkpoint/guide contracts, not Android execution."""
from pathlib import Path
import unittest
P = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
A = (P / 'MainActivity.kt').read_text()
S = (P / 'capture/RtmpBroadcastService.kt').read_text()
UI = (P / 'StartupPipelineDialog.kt').read_text()

class StartupPipelineWiring(unittest.TestCase):
    def test_service_ack_precedes_promotion_and_engine(self):
        command = S.split('override fun onStartCommand(', 1)[1].split('return START_NOT_STICKY', 1)[0]
        self.assertLess(command.index('recordStartupCheckpoint("SERVICE_RECEIVED"'), command.index('if (promoteForStart(it)) startBroadcast(it)'))
        self.assertIn('StartupPipeline.EXTRA_ATTEMPT', command)
        for stage in ('VALIDATING', 'CAPTURE', 'ENCODER'):
            self.assertIn('recordStartupCheckpoint("' + stage + '"', S)
    def test_destroy_cannot_erase_failure(self):
        destroy = S.split('override fun onDestroy()', 1)[1].split('private fun recordDiagnostic', 1)[0]
        self.assertIn('"ERROR" -> currentMessage', destroy)
        self.assertIn('publishState(false, destroyMessage, 0L)', destroy)
        self.assertNotIn('val destroyMessage = BroadcastStatusMessages.SERVICE_STOPPED', destroy)
    def test_attempt_scoped_watchdog_and_late_start_fence(self):
        self.assertIn('StartupPipeline.acceptsAttempt(startupAttemptId', A)
        self.assertIn('StartupPipeline.timeoutMessage(startupStage', A)
        self.assertIn('pollStartupProgress()', A)
        self.assertIn('putString(StartupPipeline.CANCELLED, startupAttemptId)', A)
        self.assertIn('StartupPipeline.acceptsAttempt(startupAttempt, cancelled)', S)
    def test_live_attempt_latches_across_activity_restart_and_reconnect(self):
        checkpoint = S.split('private fun recordStartupCheckpoint(', 1)[1].split('override fun onStartCommand', 1)[0]
        self.assertIn('stage == "LIVE" || stage == "PARTIAL"', checkpoint)
        self.assertIn('putString(StartupPipeline.REACHED_LIVE_ATTEMPT, startupAttempt)', checkpoint)
        polling = A.split('private fun pollStartupProgress()', 1)[1].split('// Part A/E', 1)[0]
        self.assertIn('StartupPipeline.acceptsAttempt(startupAttemptId,', polling)
        self.assertIn('getString(StartupPipeline.REACHED_LIVE_ATTEMPT, null)', polling)
        self.assertIn('startupStageSince, reachedLive)', polling)

    def test_session_resource_estimate_comes_from_the_selector_and_reaches_review(self):
        review = A.split('private fun startupReviewPlan()', 1)[1].split('private fun outputPlanPreview()', 1)[0]
        self.assertIn('selectStartupProfiles(environment.requests, environment.conditions)', review)
        self.assertIn('resourceNote = report.resourceEstimate?.summary()', A)
        self.assertIn('state.startupReview.resourceNote?.let', UI)
        guide = (P / 'StartupGuide.kt').read_text()
        self.assertIn('resourceNote?.let { append("\\nSession resource estimate: ")', guide)
        handoff = A.split('private fun resolveReviewedDestinationPlan(', 1)[1].split('private fun liveCapabilityProbe()', 1)[0]
        self.assertIn('transaction.routed', handoff)
        self.assertIn('StartupSelectionPipeline.handoff(', handoff)
        self.assertNotIn('selectStartupProfiles(', handoff)
        self.assertNotIn('StartupSelectionPipeline.route(', handoff)
        production = (P / 'capture/StartupOutputPipeline.kt').read_text()
        self.assertIn('DestinationPlanCodec.build(routed.bound.map', production)

    def test_network_snapshot_is_read_without_publishing_and_reaches_review(self):
        reader = A.split('private fun startupNetworkSnapshot()', 1)[1].split('private fun startupConditions(', 1)[0]
        self.assertIn('manager?.activeNetwork', reader)
        self.assertIn('manager?.getNetworkCapabilities(it)', reader)
        self.assertIn('manager?.activeNetwork == network', reader)
        self.assertIn('StartupNetworkEvidence.classify', reader)
        self.assertNotIn('openConnection', reader)
        self.assertNotIn('socket', reader.lower())
        self.assertIn('networkNote = startupNetworkNote(environment.network)', A)
        self.assertIn('state.startupReview.networkNote?.let', UI)
        self.assertIn('resourceNote?.let', (P / 'StartupGuide.kt').read_text())
        self.assertIn('networkNote?.let', (P / 'StartupGuide.kt').read_text())
        manifest = (P.parents[3] / 'AndroidManifest.xml').read_text()
        self.assertIn('android.permission.ACCESS_NETWORK_STATE', manifest)

    def test_upload_result_is_fenced_by_default_network_generation_through_review(self):
        self.assertIn('registerDefaultNetworkCallback', A)
        self.assertIn('startupNetworkGenerationTracker.onCapabilitiesChanged', A)
        probe = A.split('private fun startStartupUploadPreflight()', 1)[1].split('private fun cancelStartupUploadPreflight(', 1)[0]
        self.assertIn('currentNetworkGeneration = { startupNetworkGenerationTracker.currentGeneration() }', probe)
        self.assertIn('current.generation == result.networkGeneration', probe)
        self.assertIn('current.identity == result.networkIdentity', probe)
        self.assertIn('StartupUploadCapacityPolicy.State.NETWORK_CHANGED', probe)
        inputs = (P / 'capture/StartupReviewTransaction.kt').read_text()
        self.assertIn('uploadEvidenceNetworkGeneration: Long?', inputs)
        self.assertIn('currentNetworkGeneration: Long', inputs)
        self.assertIn('Volatile device/network/evidence readings', inputs)
        self.assertNotIn('field(inputs.currentNetworkGeneration.toString())', inputs)
        self.assertIn('currentNetworkGeneration = network.generation', A)

    def test_no_overlay_failure_misreported_as_service_dispatch_failure(self):
        handoff = A.split('startForegroundService(liveIntent)', 1)[1].split('broadcastActive = false', 1)[0]
        self.assertIn('lastGoLiveStartDispatched = true', handoff)
        self.assertIn('runCatching', handoff)
    def test_guide_wired_to_stream_and_actual_service_progress(self):
        shell = (P / 'AppShell.kt').read_text()
        self.assertIn('StartupPipelineDialog(state, actions)', shell)
        self.assertIn('onGoLive = actions.onOpenStartupGuide', shell)
        self.assertIn('startupStage = startupStage', A)
        self.assertIn('StartupPipeline.STAGE', A)
        self.assertIn('StartupPipeline.EXTRA_STAGE', S)
        self.assertIn('state.startupDetail', UI)
    def test_guide_reopen_keeps_live_truth_and_cancelled_review_is_recoverable(self):
        opened = A.split('onOpenStartupGuide = {', 1)[1].split('onDismissStartupGuide', 1)[0]
        self.assertIn('if (broadcastActive)', opened)
        self.assertIn('showStartupStage("LIVE", status)', opened)
        self.assertIn('showStartupStage("PARTIAL", status)', opened)
        self.assertIn('Publication review was cancelled.', A)
    def test_user_consent_not_automated(self):
        self.assertIn('Android permission dialogs require your confirmation', UI)
        self.assertIn('acknowledgeGoLiveTap(confirmed = true)', A)
        self.assertIn('projectionPermission.launch(CaptureConsent.consentIntent(manager))', A)
    def test_orientation_rung_does_not_create_false_duplicate(self):
        orientation = (P / 'destinations/OrientationAssignment.kt').read_text()
        self.assertNotIn('l.quality == p.quality && l.fps == p.fps', orientation)
        self.assertIn('Conflict.DuplicatePlatform', orientation)
        self.assertIn('if (sameWithin)', orientation)
        card = (P / 'product/OrientationLanesCard.kt').read_text()
        self.assertIn('Move to ', card)
        self.assertIn('conflict != null ->', card)
    def test_orientation_changes_preserve_full_profile(self):
        shell = (P / 'AppShell.kt').read_text()
        self.assertIn('val assignments = seeded()', shell)
        self.assertNotIn('assignments = moved', shell)
        self.assertIn('(state.destinationProfiles[assignment.destinationId] ?: assignment.toProfile()).copy(', shell)
    def test_terminal_checkpoint_is_not_overruled_by_ready_or_starting_text(self):
        screen = (P / 'StreamControlCentre.kt').read_text()
        self.assertIn('startupStage == "ERROR" -> "ERROR"', screen)
        self.assertIn('if (checkpoint == "ERROR" || checkpoint == "STOPPED") broadcastStarting = false', A)
    def test_setup_editors_stay_in_the_guide_and_report_configuration_truth(self):
        self.assertIn('RtmpDestinationDialog(', UI)
        self.assertIn('YouTubeDualVerticalSection(', UI)
        self.assertIn('StartupOutputStep(row,stage,actions)', UI)
        for step in ('METADATA', 'ORIENTATION', 'RESOLUTION', 'FRAMERATE', 'BITRATE', 'PICTURE'):
            self.assertIn(step, UI)
        self.assertNotIn('actions.onPageChange(', UI)
        self.assertIn('Skipped · optional vertical feed is off', UI)
        self.assertIn('Studio association unverified', UI)
        self.assertIn('DONE · REVIEW PUBLICATION', UI)

    def test_review_reuses_router_and_selection_and_acknowledges_actual_preparation(self):
        self.assertIn('selectStartupProfiles(environment.requests, environment.conditions)', A)
        self.assertIn('private fun routeStartupReview(', A)
        selector = A.split('private fun selectStartupProfiles(', 1)[1].split('private fun startupNetworkNote(', 1)[0]
        self.assertIn('StartupSelectionPipeline.select(', selector)
        self.assertIn('startupConditions()', selector)
        self.assertIn('AdaptiveWorkloadStore.records(this, now)', selector)
        handoff = A.split('private fun resolveReviewedDestinationPlan(', 1)[1].split('private fun liveCapabilityProbe()', 1)[0]
        self.assertIn('transaction.routed', handoff)
        self.assertIn('StartupSelectionPipeline.handoff(', handoff)
        self.assertNotIn('selectStartupProfiles(', handoff)
        self.assertNotIn('StartupSelectionPipeline.route(', handoff)
        production = (P / 'capture/StartupOutputPipeline.kt').read_text()
        self.assertIn('ExperienceDrivenStartup.select(', production)
        self.assertIn('CapabilityConfirmationPolicy.confirm(', production)
        self.assertIn('DestinationRouting.route(requests.map', production)
        self.assertIn('EncoderStartupConfiguration.resolve(', S)
        self.assertIn('StartupOutputInputs.independent(plan, iframeSeconds)', S)
        self.assertIn('stream.prepareVideo(', S)
        self.assertIn('review.consentDetail(broadcastMetadata', A)
        self.assertIn('startupEncoderReport = prefs.getString(StartupPipeline.ENCODER_REPORT', A)
        self.assertIn('recordPreparedEncoders(preparedLabels', S)
        self.assertIn('recordPreparedEncoders("Picture: STANDARD', S)
        self.assertIn('.remove(StartupPipeline.ENCODER_REPORT)', S)

    def test_consent_transaction_is_fenced_and_handoff_does_not_reselect(self):
        acknowledge = A.split('private fun acknowledgeGoLiveTap(', 1)[1].split('private fun requestMissingMicrophoneDisclosure()', 1)[0]
        self.assertIn('buildStartupReviewTransaction()', acknowledge)
        self.assertIn('StartupReviewTransactionPolicy.isCurrent(', acknowledge)
        self.assertIn('acceptedStartupReviewTransaction = reviewed', acknowledge)
        self.assertIn('MAX_REVIEW_AGE_MS', (P / 'capture/StartupReviewTransaction.kt').read_text())
        self.assertIn('if (!ensureAcceptedStartupReviewCurrent()) return', A)
        handoff = A.split('private fun resolveReviewedDestinationPlan(', 1)[1].split('private fun liveCapabilityProbe()', 1)[0]
        self.assertIn('transaction.routed', handoff)
        self.assertIn('transaction.report.iframeSeconds', handoff)
        self.assertNotIn('selectStartupProfiles(', handoff)

    def test_vertical_default_is_seeded_before_migration_is_persisted(self):
        profiles = A.split('private fun destinationProfiles():', 1)[1].split('private fun resolveOutputPlan', 1)[0]
        self.assertLess(profiles.index('if (!verticalWasSaved)'),
                        profiles.index('prefs.edit().putString(DestinationProfileCodec.PREFS_KEY'))

    def test_progress_restore_never_saves_consent_or_endpoint(self):
        save = A.split('override fun onSaveInstanceState(', 1)[1].split('override fun onCreate(', 1)[0]
        for forbidden in ('provisioned', 'EXTRA_RESULT_DATA', 'rtmpUrl', 'streamKey'):
            self.assertNotIn(forbidden, save)
        self.assertIn('startup_attempt_ui', save)

if __name__ == '__main__':
    unittest.main()
