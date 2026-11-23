package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * D2 chat-error taxonomy pins: ended/disabled/unknown chats surface
 * their own states — never a generic auth failure.
 */
class ChatApiErrorsTest {
    private fun classify(code: Int, reason: String) =
        ChatApiErrors.classify(YouTubeChatApi.ApiError(code, reason, "$reason happened"))

    @Test fun quotaIsTerminalForTheDay() {
        assertEquals(ChatApiErrors.Guidance.QUOTA, classify(403, "quotaExceeded").guidance)
    }

    @Test fun endedChatIsTerminalForTheSession() {
        val verdict = classify(404, "liveChatEnded")
        assertEquals(ChatApiErrors.Guidance.CHAT_ENDED, verdict.guidance)
    }

    @Test fun disabledChatNamesTheFix() {
        val verdict = classify(403, "liveChatDisabled")
        assertEquals(ChatApiErrors.Guidance.CHAT_DISABLED, verdict.guidance)
        assertEquals(true, verdict.message.contains("YouTube Studio"))
    }

    @Test fun unknownChatIdReResolves() {
        assertEquals(ChatApiErrors.Guidance.CHAT_UNKNOWN, classify(404, "liveChatNotFound").guidance)
    }

    @Test fun genuineAuthNeedsRelink() {
        assertEquals(ChatApiErrors.Guidance.AUTH, classify(401, "authError").guidance)
        assertEquals(ChatApiErrors.Guidance.AUTH, classify(401, "unknown").guidance)
    }

    @Test fun transientFailuresRetry() {
        assertEquals(ChatApiErrors.Guidance.RETRY, classify(500, "backendError").guidance)
        assertEquals(ChatApiErrors.Guidance.RETRY, classify(429, "rateLimitExceeded").guidance)
    }

    @Test fun requestShapeIsNotAuth() {
        assertEquals(ChatApiErrors.Guidance.REQUEST, classify(400, "invalidParameter").guidance)
        val other403 = classify(403, "forbidden")
        assertEquals(ChatApiErrors.Guidance.REQUEST, other403.guidance)
    }

    @Test fun classifierHelpers() {
        val ended = YouTubeChatApi.ApiError(404, "liveChatEnded", "m")
        assertEquals(true, ended.isChatEnded())
        assertEquals(false, ended.isAuth())
        assertEquals(true, YouTubeChatApi.ApiError(403, "liveChatDisabled", "m").isChatDisabled())
        assertEquals(true, YouTubeChatApi.ApiError(404, "liveChatNotFound", "m").isChatNotFound())
        assertEquals(true, YouTubeChatApi.ApiError(404, "broadcastNotFound", "m").isNotFound())
        assertEquals(true, YouTubeChatApi.ApiError(429, "x", "m").isRateLimited())
        assertEquals(true, YouTubeChatApi.ApiError(503, "x", "m").isServerError())
        assertEquals(
            true,
            YouTubeChatApi.ApiError(403, "accessNotConfigured", "m").isAccessNotConfigured()
        )
        assertEquals(
            true,
            YouTubeChatApi.ApiError(403, "insufficientLivePermissions", "m").isInsufficientLivePermissions()
        )
        assertEquals(
            true,
            YouTubeChatApi.ApiError(403, "livePermissionBlocked", "m").isLivePermissionBlocked()
        )
        assertEquals(
            true,
            YouTubeChatApi.ApiError(403, "liveStreamingNotEnabled", "m").isLiveStreamingNotEnabled()
        )
    }
}
