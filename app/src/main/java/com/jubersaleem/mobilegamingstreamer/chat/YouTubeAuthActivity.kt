package com.jubersaleem.mobilegamingstreamer.chat

import android.app.Activity
import android.content.Intent
import android.os.Bundle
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
 * the user backs out or Play services is missing.
 */
class YouTubeAuthActivity : ComponentActivity() {
    private val resolutionLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            try {
                val provider = youTubeProvider()
                if (result.resultCode == Activity.RESULT_OK) {
                    val token = try {
                        Identity.getAuthorizationClient(this)
                            .getAuthorizationResultFromIntent(result.data).accessToken
                    } catch (_: Exception) {
                        null
                    }
                    if (token.isNullOrBlank()) {
                        provider?.onInteractiveFailed("Google sign-in returned no token.")
                        toast("Google sign-in returned no token.")
                    } else {
                        provider?.onInteractiveGrant(token)
                        toast("YouTube chat linked.")
                    }
                } else {
                    provider?.onInteractiveDenied("Sign-in was cancelled.")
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
        if (provider.authState is ChatDeviceAuth.State.Authorized) {
            finish()
            return
        }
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
                    try {
                        if (result.hasResolution()) {
                            val pending = result.pendingIntent
                            if (pending == null) {
                                provider.onInteractiveFailed("Google sign-in unavailable.")
                                toast("Google sign-in unavailable.")
                                finish()
                            } else {
                                resolutionLauncher.launch(
                                    IntentSenderRequest.Builder(pending.intentSender).build()
                                )
                            }
                        } else {
                            val token = result.accessToken
                            if (token.isNullOrBlank()) {
                                provider.onInteractiveFailed("Google sign-in returned no token.")
                                toast("Google sign-in returned no token.")
                            } else {
                                provider.onInteractiveGrant(token)
                                toast("YouTube chat linked.")
                            }
                            finish()
                        }
                    } catch (_: Exception) {
                        try {
                            provider.onInteractiveFailed("Google sign-in failed — tap LINK to retry.")
                        } catch (_: Exception) {
                        }
                        finish()
                    }
                }
                .addOnFailureListener { error ->
                    try {
                        provider.onInteractiveFailed(friendlyError(error))
                        toast(friendlyError(error))
                    } catch (_: Exception) {
                    } finally {
                        finish()
                    }
                }
        } catch (_: Exception) {
            try {
                provider.onInteractiveFailed("Google Play services unavailable.")
                toast("Google Play services unavailable.")
            } catch (_: Exception) {
            }
            finish()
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

    private fun friendlyError(error: Exception): String {
        return when (error) {
            is ApiException -> when (error.statusCode) {
                7 -> "Network error during Google sign-in — tap LINK to retry."
                else -> "Google sign-in failed (${error.statusCode}) — tap LINK to retry."
            }
            else -> "Google sign-in failed — tap LINK to retry."
        }
    }

    companion object {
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
