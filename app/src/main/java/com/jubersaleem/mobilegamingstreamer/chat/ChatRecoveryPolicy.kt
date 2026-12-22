package com.jubersaleem.mobilegamingstreamer.chat

/**
 * What the YouTube chat worker does after a failed message-list call (pure).
 *
 * A `liveChatMessages.list` 404 or `liveChatNotFound` means the chat ID we
 * hold is unknown to YouTube: the chat may still be attaching to the
 * broadcast, or the ID may have rotated. The right response is to forget the
 * ID, resolve it again, and retry a bounded number of times. Only then is the
 * chat declared not found. A chat that has ended or has chat disabled is
 * terminal at once, and quota never triggers a re-resolve.
 *
 * Pure Kotlin with no Android dependencies, so it is unit-tested directly.
 */
object ChatRecoveryPolicy {

    /** Re-resolutions allowed for one run of not-found errors, before giving up. */
    const val MAX_CHAT_NOT_FOUND_RETRIES = 3

    enum class Action {
        /** Forget the chat ID, wait a capped delay, and resolve it again. */
        RE_RESOLVE,
        /** Not-found persisted through every re-resolution: terminal for this session. */
        GIVE_UP_NOT_FOUND,
        /**
         * A 404 with no chat-not-found reason. It does not prove the chat ID
         * is wrong, so it is not re-resolved in a loop. It is terminal and
         * the worker shows the HTTP diagnostic.
         */
        NOT_FOUND_UNEXPLAINED,
        /** The chat ended with its broadcast: terminal. */
        CHAT_ENDED,
        /** Live chat is disabled on the broadcast: terminal until re-enabled. */
        CHAT_DISABLED,
        /** Daily quota spent: halt, do not retry. */
        QUOTA,
        /** Grant problem: silent re-authorize, then relink if that fails. */
        AUTH,
        /** Permanent 4xx (including invalid request parameters): show the API error and halt. */
        PERMANENT_API_ERROR,
        /** Transient 5xx, rate-limit or transport issue: capped backoff. */
        BACKOFF
    }

    /**
     * Decide the action for one failed message-list call.
     *
     * @param notFoundRetriesSoFar re-resolutions already spent in this run of
     *   not-found errors (reset by a successful page).
     */
    fun forMessagesError(error: YouTubeChatApi.ApiError, notFoundRetriesSoFar: Int): Action {
        return when {
            error.isQuota() -> Action.QUOTA
            error.isAuth() -> Action.AUTH
            error.isChatEnded() -> Action.CHAT_ENDED
            error.isChatDisabled() -> Action.CHAT_DISABLED
            // An intercepted path (HTML from a VPN/proxy) says nothing about
            // the chat: bounded retry, never terminal, never a re-resolve.
            error.isGateway() -> Action.BACKOFF
            // Only the explicit chat-not-found reason proves the ID is unknown.
            error.isChatNotFound() ->
                if (notFoundRetriesSoFar < MAX_CHAT_NOT_FOUND_RETRIES) Action.RE_RESOLVE
                else Action.GIVE_UP_NOT_FOUND
            error.isNotFound() -> Action.NOT_FOUND_UNEXPLAINED
            error.code in 400..499 && !error.isRateLimited() && !error.isGateway() ->
                Action.PERMANENT_API_ERROR
            else -> Action.BACKOFF
        }
    }

    /**
     * Delay before re-resolution number [retry] (1-based): the existing capped
     * exponential backoff, without jitter so the schedule is predictable.
     */
    fun reResolveDelayMs(retry: Int): Long = ChatBackoff.delayFor(retry)
}
