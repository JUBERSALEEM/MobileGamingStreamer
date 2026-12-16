#!/usr/bin/env python3
"""Production failure routing and recovery transaction semantics — source wiring only.

Not a substitute for device verification. Pins that the production engine:
- routes every failure source through the honest category-aware path,
- classifies failures by source (drain/init/presenter/audio/internal),
- records recovery counters only for policy-recoverable categories,
- consumes a bounded attempt only when a plan actually engaged,
- never reconciles a stale pending plan, never double-records known-good,
- never submits a recovery plan over an in-flight rollback.
"""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
ENGINE = (SRC / 'DualOutputEngine.kt').read_text()
PIPELINE = (SRC / 'OutputPipeline.kt').read_text()
CONTROLLER = (SRC / 'EncoderRecoveryController.kt').read_text()
POLICY = (SRC / 'EncoderRecoveryPolicy.kt').read_text()


class FailureRouting(unittest.TestCase):
    def test_engine_callbacks_carry_real_categories(self):
        # No raw onFatal/onEncoderFatal signature; callbacks carry the category.
        self.assertIn('onFatal = { message, category -> outputFaulted(input.id, message, category) }', ENGINE)
        self.assertIn('onEncoderFatal = { owner, generation, message, category -> postEncoderFailure(owner, generation, message, category) }', ENGINE)
        self.assertIn('private val onFatal: ((String, EncoderFailureCategory) -> Unit)?', PIPELINE)
        self.assertIn('private val onEncoderFatal: ((OutputPipeline, Long, String, EncoderFailureCategory) -> Unit)?', PIPELINE)

    def test_no_wrapper_bypass_around_output_faulted(self):
        # The engine-level outputFaulted is the single failure router; the bringUp
        # encoder failures go through it with an explicit honest category, never the old
        # raw INTERNAL failOutput.
        self.assertIn('outputFaulted(input.id, "encoder unavailable', ENGINE)
        self.assertIn('outputFaulted(input.id, "eglCreateWindowSurface failed", EncoderFailureCategory.INIT_FAILURE)', ENGINE)
        self.assertIn('outputFaulted(input.id, "presenter surface failed', ENGINE)
        # The bringUp transform refusal is routed through the honest router too
        # (a plan-time geometry refusal, never an encoder fault) — no raw failOutput.
        self.assertIn('outputFaulted(input.id, "transform refused: ${reason.message()}", EncoderFailureCategory.INTERNAL)', ENGINE)
        self.assertNotIn('failOutput(input.id, FailureReason.ENCODER_UNAVAILABLE)', ENGINE)
        self.assertNotIn('failOutput(input.id, FailureReason.INTERNAL)', ENGINE)

    def test_drain_deaths_classify_as_drain_error(self):
        self.assertIn('EncoderFailureCategory.DRAIN_ERROR', PIPELINE)
        self.assertIn('category: EncoderFailureCategory = EncoderFailureCategory.DRAIN_ERROR', ENGINE)
        self.assertIn('postEncoderFailure(owner, generation, message, category)', ENGINE)

    def test_destination_delivery_classifies_as_network(self):
        self.assertIn('val category = EncoderFailureCategory.NETWORK', PIPELINE)
        self.assertIn('outputFaulted(id, "audio delivery failed: $message", EncoderFailureCategory.NETWORK)', ENGINE)

    def test_presenter_and_render_failures_classify_as_internal(self):
        self.assertIn('outputFaulted(member.id, "presenter failed", EncoderFailureCategory.INTERNAL)', ENGINE)
        self.assertIn('outputFaulted(pipeline.id, "render failed (', ENGINE)
        self.assertIn('outputFaulted(input.id, "render worker failed (', ENGINE)

    def test_recovery_counters_incremented_only_for_recoverable_categories(self):
        # recordFailureCategory must gate on policy.isRecoverable and must only
        # increment counters for drain/init — never for internal/unknown/thermal/network.
        self.assertIn('if (!EncoderRecoveryPolicy.isRecoverable(category)) return', ENGINE)
        self.assertIn('EncoderFailureCategory.DRAIN_ERROR -> counters.drainErrors += 1', ENGINE)
        self.assertIn('EncoderFailureCategory.INIT_FAILURE -> counters.initFailures += 1', ENGINE)
        self.assertIn('else -> { /* no fabricated evidence', ENGINE)

    def test_unknown_and_internal_never_claim_counters(self):
        # The policy must not grant recoverability to UNKNOWN, and the
        # refusal lines stay honest.
        self.assertIn('EncoderFailureCategory.UNKNOWN -> false', POLICY)
        self.assertTrue('UNKNOWN -> false' in POLICY or 'EncoderFailureCategory.UNKNOWN -> false' in POLICY)


class RecoveryTransactionSemantics(unittest.TestCase):
    def test_pending_plan_is_fenced_to_its_transaction(self):
        # A pending plan owns the group until its terminal record resolves;
        # the record must match the pending transaction id.
        self.assertIn('controller.pendingTransactionId() != record.transactionId', ENGINE)
        self.assertIn('setPendingTransactionId(record.transactionId)', ENGINE)
        self.assertIn('fun pendingTransactionId(): Long?', CONTROLLER)
        self.assertIn('private data class PendingPlan(', CONTROLLER)

    def test_stale_pending_generation_cannot_mutate(self):
        # A pending plan fenced at a stale generation is cleared without consuming
        # the attempt and without mutating known-good.
        self.assertIn('isPendingGenerationStale(liveGen)', ENGINE)
        self.assertIn('isPendingGenerationStale(', CONTROLLER)
        self.assertIn('pending?.transactionId?.takeIf { it >= 0L }', CONTROLLER)

    def test_attempt_consumed_only_for_engaged_plans(self):
        # Only plans that engaged the switch consume the bounded attempt.
        self.assertIn('val engaged = when (record.state)', ENGINE)
        self.assertIn('MediaGraphTransaction.State.ABORTED_PREPARE_FAILED', ENGINE)
        self.assertIn('MediaGraphTransaction.State.ROLLBACK_UNVERIFIED', ENGINE)
        self.assertIn('MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED', ENGINE)
        self.assertIn('MediaGraphTransaction.State.ROLLED_BACK_VERIFIED', ENGINE)

    def test_known_good_advances_in_single_source_only(self):
        # Known-good advances in observeMediaGraphTransactions on terminal verified
        # commits/rollbacks — never double-recorded in reconcilePendingTransactions.
        recovery_section = ENGINE.split('private fun reconcilePendingTransactions', 1)[1].split('private val mediaGraphTransactions', 1)[0]
        self.assertNotIn('markKnownGood', recovery_section)
        self.assertIn('controller.markKnownGood(profile)', ENGINE.split('private fun observeMediaGraphTransactions', 1)[1])

    def test_rollback_in_flight_refuses_plan_at_decision(self):
        # A plan must not be submitted over an in-flight rollback.
        self.assertIn('if (mediaGraphTransactions.hasUncertainRollback(leaderId)) continue', ENGINE)

    def test_single_plan_per_group_is_enforced(self):
        # The sweep skips any group whose controller is still pending.
        self.assertIn('if (controller.isPending()) continue', ENGINE)


if __name__ == '__main__':
    unittest.main()
