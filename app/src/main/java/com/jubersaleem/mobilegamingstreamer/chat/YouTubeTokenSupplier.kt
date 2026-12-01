package com.jubersaleem.mobilegamingstreamer.chat

/**
 * YouTube access-token supply (pure seam; Play-services lives behind
 * it in [PlayServicesYouTubeTokens], fakes in tests).
 *
 * Per Google's Android authorization guide, a backendless app never
 * holds a refresh token: it calls `AuthorizationClient.authorize()`
 * whenever it needs a token, and Play services returns a fresh
 * access token silently once the user has granted the scopes. The
 * first grant needs user interaction (account picker + consent),
 * which [YouTubeAuthActivity] runs; everything after that —
 * including hourly renewal mid-stream — is silent.
 *
 * Threading: calls block (Binder + network) and run on the
 * provider's worker thread only. Never throws — failures arrive as
 * [SilentAuth.Failed].
 */
interface YouTubeTokenSupplier {
    /** Silent token (no UI): granted, interaction-needed, or failed. */
    fun authorizeSilently(): SilentAuth

    /** Best-effort cache drop after a 401 (the next call re-mints). */
    fun dropCached(accessToken: String)

    /** Remember the newest minted token so a disconnect can revoke it. */
    fun rememberToken(accessToken: String) { }

    /**
     * Best-effort REVOKE of the app's grant (user tapped disconnect).
     *
     * A cache drop alone is not a disconnect: Play services would
     * silently re-mint the same scopes on the next authorize() with
     * no prompt, so the account reconnected itself on the next start
     * and "disconnect" looked broken. Revoking the token removes the
     * app from the account's third-party access, so the next connect
     * genuinely asks for consent again. Never throws; failures leave
     * the cache drop in place.
     */
    fun revokeGrant() { }

    /** Revoke the grant captured by unlink, not a later account's cached token. */
    fun revokeGrant(accessToken: String?) { revokeGrant() }
}

sealed interface SilentAuth {
    data class Granted(val accessToken: String) : SilentAuth
    data object NeedsInteraction : SilentAuth
    data class Failed(val reason: String) : SilentAuth
}
