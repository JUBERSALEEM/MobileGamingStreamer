package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * D2 control-plane classification pins: every named 403 family lands
 * in its own actionable state — never a generic auth failure.
 */
class DirectErrorsClassificationTest {
    private fun failure(code: Int, reason: String) =
        DirectErrors.fromApi(YouTubeChatApi.ApiError(code, reason, "$reason happened"))

    @Test fun livePermissionRejectionsAreEligibility() {
        for (reason in listOf("insufficientLivePermissions", "livePermissionBlocked")) {
            val failed = failure(403, reason)
            assertEquals(reason, DirectErrors.Kind.ELIGIBILITY, failed.kind)
            assertFalse(failed.retryable)
        }
    }

    @Test fun projectMisconfigurationIsSetupNotAuth() {
        val failed = failure(403, "accessNotConfigured")
        assertEquals(DirectErrors.Kind.SETUP, failed.kind)
        assertTrue(failed.message.contains("developer"))
    }

    @Test fun chatScopedRejectionsAreRequestTruth() {
        assertEquals(
            DirectErrors.Kind.REQUEST,
            failure(404, "liveChatEnded").kind
        )
        assertEquals(
            DirectErrors.Kind.REQUEST,
            failure(403, "liveChatDisabled").kind
        )
        assertEquals(
            DirectErrors.Kind.REQUEST,
            failure(404, "liveChatNotFound").kind
        )
    }

    @Test fun refusedTransitionsNameTheStateProblem() {
        val failed = failure(400, "invalidTransition")
        assertEquals(DirectErrors.Kind.REQUEST, failed.kind)
        assertTrue(failed.message.contains("transition"))
    }

    @Test fun rateLimitingAndServerErrorsStayRetryableNetwork() {
        val limited = failure(429, "rateLimitExceeded")
        assertEquals(DirectErrors.Kind.NETWORK, limited.kind)
        assertTrue(limited.retryable)
        val broken = failure(503, "backendError")
        assertEquals(DirectErrors.Kind.NETWORK, broken.kind)
        assertTrue(broken.retryable)
    }

    @Test fun streamNotFoundReadsAsGone() {
        assertEquals(
            DirectErrors.Kind.REQUEST,
            failure(404, "streamNotFound").kind
        )
    }
}
