package com.jubersaleem.mobilegamingstreamer.chat

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope

/**
 * First-grant UI for YouTube chat (transparent, finishes itself).
 * Launched explicitly (never exported) from the overlay or the
 * status panel after [YouTubeChatProvider.beginLink] arms the
 * attempt. Runs `AuthorizationClient.authorize()`: if Play services
 * needs the user, the resolution intent shows the account picker +
 * consent and returns here; otherwise the grant completes silently
 * and the provider's worker proceeds on its own.
 *
 * Every path completes the provider exactly once (grant / denied /
 * failed) and finishes — there is no stuck state, including when
 * the user backs out or Play services is missing. Completions route
 * through [ChatSessionManager.interactiveGrant] (and siblings) so a
 * stop that raced this UI still leaves a running worker behind the
 * fresh grant. A watchdog ([AUTH_TIMEOUT_MS]) bounds the initial
 * `authorize()` call itself — a stalled Play services answer fails
 * the attempt instead of wedging every surface on CONNECTING — but
 * never fires once the account picker is in front of the user.
 */
class YouTubeAuthActivity : ComponentActivity() {
    private val watchdogHandler = Handler(Looper.getMainLooper())

    /** True once a completion reached the manager (exactly-once guard for the watchdog). */
    private var completionDelivered = false
    private var grantGeneration = 0L

    /** True once the account picker left this activity (the watchdog must not fire past here). */
    private var resolutionLaunched = false

    private val authorizeWatchdog = Runnable {
        if (!completionDelivered && !resolutionLaunched) {
            completeFailed(AUTH_TIMEOUT_REASON)
            toast(AUTH_TIMEOUT_REASON)
            finish()
        }
    }

    private val resolutionLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            try {
                if (result.resultCode == Activity.RESULT_OK) {
                    val token = try {
                        Identity.getAuthorizationClient(this)
                            .getAuthorizationResultFromIntent(result.data).accessToken
                    } catch (_: Exception) {
                        null
                    }
                    if (token.isNullOrBlank()) {
                        completeFailed("Google sign-in returned no token.")
                        toast("Google sign-in returned no token.")
                    } else {
                        deliverGrant(token)
                        toast("YouTube chat linked.")
                    }
                } else {
                    completeDenied("Sign-in was cancelled.")
                }
            } catch (_: Exception) {
            } finally {
                finish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val provider = youTubeProvider()
        if (provider == null) {
            finish()
            return
        }
        grantGeneration = savedInstanceState?.getLong("disconnect_generation")
            ?: provider.interactiveGeneration()
        if (provider.authState is ChatDeviceAuth.State.Authorized) {
            finish()
            return
        }
        // Breadcrumb the exact OAuth-registration identity BEFORE
        // Play services answers: if the installed APK's package or
        // signing certificate is not registered as an Android OAuth
        // client, authorize() fails with error 10 and no account can
        // ever connect. Recording package + SHA-1 makes that fixable
        // from the phone (Tools → diagnostics), never silently stuck.
        crumb("youtube sign-in " + oauthIdentity())
        watchdogHandler.postDelayed(authorizeWatchdog, AUTH_TIMEOUT_MS)
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope(YouTubeChatApi.SCOPE_READ),
                    Scope(YouTubeChatApi.SCOPE_SEND)
                )
            )
            .build()
        try {
            Identity.getAuthorizationClient(this)
                .authorize(request)
                .addOnSuccessListener { result ->
                    // After the picker owns the flow the result comes
                    // back through [resolutionLauncher]; a late
                    // success callback must not complete a second time.
                    if (completionDelivered) return@addOnSuccessListener
                    try {
                        if (result.hasResolution()) {
                            val pending = result.pendingIntent
                            if (pending == null) {
                                completeFailed("Google sign-in unavailable.")
                                toast("Google sign-in unavailable.")
                                finish()
                            } else {
                                // The picker owns the wait from here:
                                // the watchdog stands down.
                                resolutionLaunched = true
                                watchdogHandler.removeCallbacks(authorizeWatchdog)
                                resolutionLauncher.launch(
                                    IntentSenderRequest.Builder(pending.intentSender).build()
                                )
                            }
                        } else {
                            val token = result.accessToken
                            if (token.isNullOrBlank()) {
                                completeFailed("Google sign-in returned no token.")
                                toast("Google sign-in returned no token.")
                            } else {
                                deliverGrant(token)
                                toast("YouTube chat linked.")
                            }
                            finish()
                        }
                    } catch (_: Exception) {
                        try {
                            completeFailed("Google sign-in failed — tap LINK to retry.")
                        } catch (_: Exception) {
                        }
                        finish()
                    }
                }
                .addOnFailureListener { error ->
                    if (completionDelivered) return@addOnFailureListener
                    try {
                        crumb("youtube sign-in failed: " + friendlyError(error))
                        completeFailed(friendlyError(error))
                        toast(friendlyError(error))
                    } catch (_: Exception) {
                    } finally {
                        finish()
                    }
                }
        } catch (_: Exception) {
            try {
                crumb("youtube sign-in unavailable (Play services)")
                completeFailed("Google Play services unavailable.")
                toast("Google Play services unavailable.")
            } catch (_: Exception) {
            }
            finish()
        }
    }

    override fun onDestroy() {
        try {
            watchdogHandler.removeCallbacks(authorizeWatchdog)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    /**
     * Deliver a REAL grant — this always wins. The exactly-once
     * guard here is the activity instance only (a second, late
     * result on the SAME instance must not re-deliver); a grant is
     * never dropped because a sibling completion already landed.
     * The watchdog, the silent path, or a lost UI must not be able
     * to make a successful account picker "not connect": the old
     * shared guard silently discarded the user's fresh grant in
     * that race, stranding the card on CONNECTING/AUTH REQUIRED
     * until they signed in again.
     */
    private fun deliverGrant(accessToken: String) {
        if (completionDelivered) return
        completionDelivered = true
        try {
            watchdogHandler.removeCallbacks(authorizeWatchdog)
        } catch (_: Exception) {
        }
        crumb("youtube sign-in granted")
        try {
            chatManager()?.interactiveGrant(ChatProviderId.YOUTUBE, accessToken, grantGeneration)
        } catch (_: Exception) {
        }
    }

    /**
     * Non-grant completions (denial/failure): exactly once against
     * the watchdog and the result paths via [completionDelivered].
     * Grants use [deliverGrant]; an explicit disconnect still invalidates the ticket.
     */
    private fun completeDenied(reason: String) {
        if (completionDelivered) return
        completionDelivered = true
        try {
            watchdogHandler.removeCallbacks(authorizeWatchdog)
        } catch (_: Exception) {
        }
        try {
            chatManager()?.interactiveDenied(ChatProviderId.YOUTUBE, reason, grantGeneration)
        } catch (_: Exception) {
        }
    }

    private fun completeFailed(reason: String) {
        if (completionDelivered) return
        completionDelivered = true
        try {
            watchdogHandler.removeCallbacks(authorizeWatchdog)
        } catch (_: Exception) {
        }
        try {
            chatManager()?.interactiveFailed(ChatProviderId.YOUTUBE, reason, grantGeneration)
        } catch (_: Exception) {
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong("disconnect_generation", grantGeneration)
        super.onSaveInstanceState(outState)
    }

    private fun chatManager(): ChatSessionManager? {
        return try {
            ChatManagerHolder.get(this)
        } catch (_: Exception) {
            null
        }
    }

    private fun youTubeProvider(): YouTubeChatProvider? {
        return try {
            ChatManagerHolder.get(this).provider(ChatProviderId.YOUTUBE) as? YouTubeChatProvider
        } catch (_: Exception) {
            null
        }
    }

    private fun toast(message: String) {
        try {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
        }
    }

    /** Diagnostics breadcrumb (short line; never token-shaped). Never throws. */
    private fun crumb(event: String) {
        try {
            com.jubersaleem.mobilegamingstreamer.diagnostics.CrashCapture.crumb(this, event)
        } catch (_: Exception) {
        }
    }

    /** The exact package + signing SHA-1 the OAuth Android client must match. */
    private fun oauthIdentity(): String {
        return try {
            SigningIdentity.oauthClientLine(this)
        } catch (_: Exception) {
            "package=unknown sha1=unknown"
        }
    }

    private fun friendlyError(error: Exception): String {
        return when (error) {
            is ApiException -> when (error.statusCode) {
                7 -> "Network error during Google sign-in — tap LINK to retry."
                // S1 discriminator: DEVELOPER_ERROR means this build
                // isn't in the OAuth client's registration
                // (package/certificate mismatch) — no retry or
                // re-link can fix it; it needs console action. The
                // exact fingerprint is breadcrumbed by [online] /
                // the diagnostics report so it CAN be fixed.
                10 -> "This build isn't registered for Google sign-in (error 10). " +
                    "Package/certificate mismatch — the fix is in Google Cloud Console, " +
                    "not on this screen. Registration line: " + oauthIdentity() + "."
                12501 -> "Google sign-in was cancelled — tap LINK to try again."
                12500 -> "Google sign-in failed (12500). If it keeps happening, " +
                    "report it to the developer."
                else -> "Google sign-in failed (${error.statusCode}) — tap LINK to retry."
            }
            else -> "Google sign-in failed — tap LINK to retry."
        }
    }

    companion object {
        /**
         * Bound on the initial `authorize()` answer (60s — the call
         * itself, not the user's picker time: the watchdog stands
         * down the moment the resolution intent launches).
         */
        const val AUTH_TIMEOUT_MS = 60_000L

        /** Failed reason when the authorize watchdog trips (link-oriented: maps to AUTH REQUIRED). */
        const val AUTH_TIMEOUT_REASON = "Google sign-in timed out — tap CONNECT to retry."

        /** Explicit launch (service-safe: NEW_TASK for non-activity callers). */
        fun open(context: android.content.Context): Boolean {
            return try {
                val intent = Intent(context, YouTubeAuthActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
