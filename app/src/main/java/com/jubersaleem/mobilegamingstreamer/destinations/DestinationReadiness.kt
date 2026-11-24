package com.jubersaleem.mobilegamingstreamer.destinations

/**
 * Phase 4: whether a platform can actually be streamed to right now.
 *
 * ## Why this exists as its own decision
 *
 * The directive draws a hard line between three things that are easy to
 * conflate in a UI:
 *
 * - **connected** — an account is linked;
 * - **enabled** — the user has switched the platform on;
 * - **selected** — it participates in *this* stream.
 *
 * A platform is only offered on the stream page when it is genuinely
 * usable, and the Settings page must never render a state the app cannot
 * substantiate. Encoding that as one pure function means the rule is
 * tested once and cannot drift between the two pages.
 *
 * ## The "never lie" rule
 *
 * [Ready] requires positive evidence. A platform whose connection is
 * merely *assumed* — restored from disk, still being checked, or reported
 * by a stale cache — is [Readiness.Blocked] with a reason, never
 * [Readiness.Ready]. Facebook and Twitch are [Readiness.ComingSoon] with
 * their toggles forced off, so they can never contribute to a selection.
 *
 * Pure Kotlin: no Android types, no URLs, no keys.
 */
object DestinationReadiness {

    /** Which platform a row describes. */
    enum class Platform(val displayName: String) {
        YOUTUBE("YouTube"),
        RTMP("Custom RTMP"),
        FACEBOOK("Facebook"),
        TWITCH("Twitch");

        /** Only these are implemented in this build. */
        val isImplemented: Boolean
            get() = this == YOUTUBE || this == RTMP
    }

    /**
     * The connection evidence for an account-backed platform.
     *
     * Deliberately richer than a boolean: "we have not checked yet" must
     * not be rendered as either connected or disconnected.
     */
    enum class Connection {
        /** Verified connected, with a usable channel. */
        CONNECTED,

        /** Verified not connected. */
        DISCONNECTED,

        /** A check is in flight; the answer is not known yet. */
        CHECKING,

        /** Restored from disk but not yet re-verified this launch. */
        UNVERIFIED;

        /** Only a verified connection may be presented as connected. */
        fun isConfirmedConnected(): Boolean = this == CONNECTED
    }

    /** Endpoint validity for a URL-based platform. */
    enum class EndpointState {
        /** A syntactically valid server URL and a stored key. */
        VALID,

        /** No URL configured yet. */
        MISSING,

        /** The URL is malformed or not an RTMP(S) endpoint. */
        INVALID,

        /** The URL is fine but no stream key is stored. */
        NO_KEY
    }

    /**
     * How a platform should be presented right now.
     *
     * Every case carries the reason, because the UI must explain *why*
     * something cannot be used instead of just disabling it silently.
     */
    sealed class Readiness {
        /** Usable for a stream, and can be selected. */
        data class Ready(val platform: Platform, val enabled: Boolean) : Readiness()

        /** Usable once the user acts; the reason is actionable. */
        data class NeedsAttention(val platform: Platform, val reason: String) : Readiness()

        /** Not implemented in this build. Toggle is disabled and OFF. */
        data class ComingSoon(val platform: Platform) : Readiness() {
            val toggleAvailable: Boolean get() = false
            val isEnabled: Boolean get() = false
        }

        /** Cannot be used; the reason is a fact, not an instruction. */
        data class Blocked(val platform: Platform, val reason: String) : Readiness()

        /** Usable right now, and participating in this stream. */
        fun isSelectable(): Boolean = this is Ready

        /** Whether the Settings toggle should be interactive. */
        fun toggleInteractive(): Boolean = when (this) {
            is Ready -> true
            is ComingSoon -> false
            is NeedsAttention -> true
            is Blocked -> false
        }

        /** Whether the row may claim a connected state. */
        fun claimsConnected(): Boolean = isSelectable()
    }

    /**
     * Map the app's existing, tested link status onto [Connection].
     *
     * Deliberately explicit rather than a boolean conversion: each source
     * state maps to exactly one [Connection], and the states that are "not
     * an answer yet" stay that way. Keeping this in one place means the
     * Settings page and the accounts page cannot disagree about whether
     * YouTube is connected.
     */
    fun connectionFromLinkStatus(status: com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus): Connection =
        when (status) {
            com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus.CONNECTED ->
                Connection.CONNECTED
            com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus.NOT_CONNECTED ->
                Connection.DISCONNECTED
            // Signed in but no channel: the account IS connected, and the
            // channel problem is reported separately by youTube(hasChannel
            // = false). Treating it as disconnected would send the user to
            // sign in again, which would change nothing.
            com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus.NO_CHANNEL ->
                Connection.CONNECTED
            com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus.CONNECTING,
            com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus.RECONNECTING ->
                Connection.CHECKING
            // These need the user to act, but the app does not currently
            // hold a verified connection: never present them as connected.
            com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus.AUTH_REQUIRED,
            com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus.CONFIG_REQUIRED,
            com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus.CONNECTION_ERROR ->
                Connection.UNVERIFIED
            com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus.COMING_SOON ->
                Connection.DISCONNECTED
        }

    // ---- YouTube ---------------------------------------------------

    /**
     * Readiness for YouTube Direct.
     *
     * @param connection the verified connection evidence.
     * @param enabled the user's enable switch.
     * @param hasChannel false when the linked account has no channel —
     *   a real and common state that must not be shown as ready, because
     *   broadcast creation would fail.
     */
    fun youTube(
        connection: Connection,
        hasChannel: Boolean,
        enabled: Boolean
    ): Readiness {
        return when (connection) {
            Connection.CHECKING -> Readiness.NeedsAttention(
                Platform.YOUTUBE,
                "Checking your YouTube account…"
            )
            Connection.UNVERIFIED -> Readiness.NeedsAttention(
                Platform.YOUTUBE,
                "Reconnect YouTube to confirm the account is still authorised."
            )
            Connection.DISCONNECTED -> Readiness.NeedsAttention(
                Platform.YOUTUBE,
                "Connect your YouTube account in Settings to stream to YouTube."
            )
            Connection.CONNECTED -> when {
                !hasChannel -> Readiness.NeedsAttention(
                    Platform.YOUTUBE,
                    "This account has no YouTube channel. Create one, then reconnect."
                )
                else -> Readiness.Ready(Platform.YOUTUBE, enabled)
            }
        }
    }

    // ---- Custom RTMP -----------------------------------------------

    /**
     * Readiness for a custom RTMP destination.
     *
     * @param endpoint the validated endpoint state. Callers pass
     *   [EndpointState.VALID] only after a real syntactic check, never
     *   because a string is non-empty.
     */
    fun rtmp(endpoint: EndpointState, enabled: Boolean): Readiness {
        return when (endpoint) {
            EndpointState.MISSING -> Readiness.NeedsAttention(
                Platform.RTMP,
                "Add your server URL to start streaming."
            )
            EndpointState.INVALID -> Readiness.NeedsAttention(
                Platform.RTMP,
                "That server URL is not a valid RTMP or RTMPS address."
            )
            EndpointState.NO_KEY -> Readiness.NeedsAttention(
                Platform.RTMP,
                "Add your stream key. It is stored securely and never shown."
            )
            EndpointState.VALID -> Readiness.Ready(Platform.RTMP, enabled)
        }
    }

    // ---- Unimplemented platforms -----------------------------------

    /** Facebook and Twitch: shown, explained, never selectable. */
    fun comingSoon(platform: Platform): Readiness {
        require(!platform.isImplemented) {
            "${platform.displayName} is implemented; use its own readiness call."
        }
        return Readiness.ComingSoon(platform)
    }

    // ---- the selection gate ----------------------------------------

    /**
     * True only when a destination may participate in the current stream:
     * usable AND switched on.
     */
    fun isStreamable(readiness: Readiness): Boolean =
        readiness is Readiness.Ready && readiness.enabled

    /**
     * Filter a user's selection down to what may really start.
     *
     * Returns the streamable destinations and the ones dropped, with
     * reasons. The caller must refuse GO LIVE when anything was dropped
     * rather than silently streaming to fewer places than the user chose.
     */
    fun gateSelection(
        selection: List<Pair<String, Readiness>>
    ): Gate {
        val streamable = mutableListOf<String>()
        val refused = mutableListOf<Pair<String, String>>()
        for ((id, readiness) in selection) {
            when {
                isStreamable(readiness) -> streamable.add(id)
                readiness is Readiness.Ready && !readiness.enabled -> refused.add(
                    id to "${readiness.platform.displayName} is turned off."
                )
                readiness is Readiness.ComingSoon -> refused.add(
                    id to "${readiness.platform.displayName} is coming soon."
                )
                readiness is Readiness.NeedsAttention -> refused.add(
                    id to readiness.reason
                )
                readiness is Readiness.Blocked -> refused.add(id to readiness.reason)
                else -> refused.add(id to "Not available right now.")
            }
        }
        return Gate(streamable, refused)
    }

    /** Result of gating a selection. */
    data class Gate(
        val streamable: List<String>,
        val refused: List<Pair<String, String>>
    ) {
        val isEmpty: Boolean get() = streamable.isEmpty()
        val hasRefusals: Boolean get() = refused.isNotEmpty()

        /** True when the session may start with what survived. */
        val canStart: Boolean get() = streamable.isNotEmpty() && !hasRefusals

        /** User-facing explanation of what was refused, or null. */
        fun refusalMessage(): String? {
            if (refused.isEmpty()) return null
            return refused.joinToString(" ") { it.second }
        }
    }
}
