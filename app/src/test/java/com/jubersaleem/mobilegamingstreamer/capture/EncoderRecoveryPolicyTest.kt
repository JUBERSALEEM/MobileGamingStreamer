package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 07 production integration: honest failure classification — the decision contract.
 * Every expectation is a concrete value from the policy.
 */
class EncoderRecoveryPolicyTest {

    @Test
    fun networkIsNotEncoderRecoverable() {
        for (reason in listOf(
            FailureReason.TRANSPORT_FAILED,
            FailureReason.DNS_LOOKUP_FAILED,
            FailureReason.TRANSPORT_TIMEOUT
        )) {
            assertEquals(reason.name, EncoderFailureCategory.NETWORK, EncoderRecoveryPolicy.classify(reason))
        }
        assertFalse(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.NETWORK))
    }

    @Test
    fun authRefusedIsPermanent() {
        assertEquals(EncoderFailureCategory.AUTH_REFUSED, EncoderRecoveryPolicy.classify(FailureReason.AUTH_REFUSED))
        assertFalse(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.AUTH_REFUSED))
    }

    @Test
    fun terminalTransportFailuresNeverTriggerEncoderRecovery() {
        for (reason in listOf(
            FailureReason.TLS_VALIDATION_FAILED,
            FailureReason.TLS_NEGOTIATION_FAILED,
            FailureReason.TLS_DOWNGRADE_BLOCKED,
            FailureReason.INVALID_ENDPOINT,
            FailureReason.SERVER_REJECTED
        )) {
            assertEquals(reason.name, EncoderFailureCategory.UNKNOWN, EncoderRecoveryPolicy.classify(reason))
        }
        assertFalse(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.UNKNOWN))
    }

    @Test
    fun captureLossIsNeverEncoderRecovery() {
        for (reason in listOf(FailureReason.CAPTURE_LOST, FailureReason.CAPTURE_NO_FRAMES,
            FailureReason.CAPTURE_RESIZE_NO_FRAMES, FailureReason.CAPTURE_READ_FAILED)) {
            assertEquals(EncoderFailureCategory.CAPTURE_LOST, EncoderRecoveryPolicy.classify(reason))
            assertFalse(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.CAPTURE_LOST))
        }
    }

    @Test
    fun encoderUnavailableMapsToInitFailure() {
        assertEquals(EncoderFailureCategory.INIT_FAILURE, EncoderRecoveryPolicy.classify(FailureReason.ENCODER_UNAVAILABLE))
        assertTrue(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.INIT_FAILURE))
    }

    @Test
    fun internalMapsToRecoverableInternal() {
        assertEquals(EncoderFailureCategory.INTERNAL, EncoderRecoveryPolicy.classify(FailureReason.INTERNAL))
        assertTrue(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.INTERNAL))
    }

    @Test
    fun nullMapsToUnknownAndIsNeverRecoverable() {
        assertEquals(EncoderFailureCategory.UNKNOWN, EncoderRecoveryPolicy.classify(null))
        assertFalse(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.UNKNOWN))
    }

    @Test
    fun codecDrainAndStallCategoriesAreRecoverable() {
        assertTrue(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.DRAIN_ERROR))
        assertTrue(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.OUTPUT_STALLED))
        assertTrue(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.INIT_FAILURE))
    }

    @Test
    fun thermalIsNeverRecoverable() {
        assertFalse(EncoderRecoveryPolicy.isRecoverable(EncoderFailureCategory.THERMAL))
    }

    @Test
    fun everyCategoryHasHonestRefusalLine() {
        for (category in EncoderFailureCategory.values()) {
            assertTrue(EncoderRecoveryPolicy.refusalReason(category).isNotBlank())
        }
    }
}
