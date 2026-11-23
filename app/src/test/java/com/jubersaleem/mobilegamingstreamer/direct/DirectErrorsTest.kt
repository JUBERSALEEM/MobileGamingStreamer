package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N3 failure-taxonomy pins: every API outcome maps to exactly one
 * honest, actionable message with the right retry advice — quota is
 * terminal-for-the-day, auth/eligibility need user action, network
 * and 5xx/429 are retryable.
 */
class DirectErrorsTest {
    private fun err(code: Int, reason: String, message: String = "m") =
        YouTubeChatApi.ApiError(code, reason, message)

    @Test fun quotaIsTerminalWithManualFallback() {
        for (reason in listOf("quotaExceeded", "dailyLimitExceeded")) {
            val f = DirectErrors.fromApi(err(403, reason))
            assertEquals(DirectErrors.Kind.QUOTA, f.kind)
            assertFalse(f.retryable)
            assertTrue(f.message.contains("Manual RTMP"))
        }
        val guard = DirectErrors.quotaGuardrail()
        assertEquals(DirectErrors.Kind.QUOTA, guard.kind)
        assertFalse(guard.retryable)
    }

    @Test fun authNeedsRelink() {
        for (e in listOf(err(401, "authError"), err(403, "insufficientPermissions"))) {
            val f = DirectErrors.fromApi(e)
            assertEquals(DirectErrors.Kind.AUTH, f.kind)
            assertFalse(f.retryable)
            assertTrue(f.message.contains("re-link", ignoreCase = true))
        }
        assertFalse(DirectErrors.needsInteraction().retryable)
    }

    @Test fun eligibilityNamesYouTubeStudio() {
        val f = DirectErrors.fromApi(
            err(403, "liveStreamingNotEnabled", "Not enabled.")
        )
        assertEquals(DirectErrors.Kind.ELIGIBILITY, f.kind)
        assertFalse(f.retryable)
        assertTrue(f.message.contains("YouTube Studio"))
    }

    @Test fun networkAndServerErrorsAreRetryable() {
        assertTrue(DirectErrors.transport().retryable)
        for (code in listOf(429, 500, 503)) {
            val f = DirectErrors.fromApi(err(code, "backendError"))
            assertEquals(DirectErrors.Kind.NETWORK, f.kind)
            assertTrue(f.retryable)
        }
    }

    @Test fun badRequestsAreHonestAndTerminal() {
        val f = DirectErrors.fromApi(err(400, "invalidTransition"))
        assertEquals(DirectErrors.Kind.REQUEST, f.kind)
        assertFalse(f.retryable)
        assertTrue(f.message.contains("invalidTransition"))
        val gone = DirectErrors.fromApi(err(404, "notFound"))
        assertEquals(DirectErrors.Kind.REQUEST, gone.kind)
    }
}
