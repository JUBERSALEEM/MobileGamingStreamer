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

    /**
     * Prompt §9: diagnostics must classify, not just describe. The
     * canonical codes stay stable so a support report (or a log grep)
     * identifies the exact class without parsing prose.
     */
    @Test fun canonicalClassificationCodes() {
        assertEquals("QUOTA_EXCEEDED", failure(403, "quotaExceeded").code)
        assertEquals("NO_CHANNEL", failure(403, "youtubeSignupRequired").code)
        assertEquals("AUTH_REQUIRED", failure(401, "unauthorized").code)
        assertEquals(
            "ELIGIBILITY_REQUIRED",
            failure(403, "liveStreamingNotEnabled").code
        )
        assertEquals(
            "INVALID_BROADCAST_TRANSITION",
            failure(400, "invalidTransition").code
        )
        assertEquals(
            "INVALID_INGEST_CONFIGURATION",
            failure(400, "invalidIngestProfile").code
        )
        // Every code is a stable UPPER_SNAKE token, never prose.
        for (code in listOf(
            failure(403, "quotaExceeded").code,
            failure(403, "youtubeSignupRequired").code,
            failure(401, "unauthorized").code,
            failure(400, "invalidTransition").code
        )) {
            assertTrue("not a stable code: $code", code.matches(Regex("[A-Z][A-Z_]+")))
        }
    }

    @Test fun unspecifiedFailuresStillCarryAKindDerivedCode() {
        // A code is always present: the default is the Kind name, so
        // nothing downstream ever sees a null classification.
        val unknown = failure(418, "teapot")
        assertEquals(DirectErrors.Kind.UNKNOWN, unknown.kind)
        assertEquals("UNKNOWN", unknown.code)
    }
}
