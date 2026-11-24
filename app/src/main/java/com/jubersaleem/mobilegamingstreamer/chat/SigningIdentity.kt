package com.jubersaleem.mobilegamingstreamer.chat

import android.content.Context
import android.content.pm.PackageManager
import java.security.MessageDigest

/**
 * The value Google Play services matches against a registered
 * Android OAuth client: the app's package name + the SHA-1 of its
 * signing certificate.
 *
 * Why this exists: AuthorizationClient is *backendless* — it sends
 * no OAuth client ID at all. Play services identifies the app by
 * package + signature and looks that pair up in the Google Cloud
 * project of the account being chosen. When the installed APK's
 * package or signing certificate is NOT registered for that package
 * (`com.jubersaleem.mobilegamingstreamer`, and `.debug` for debug
 * builds), sign-in fails with `ApiException` 10 (DEVELOPER_ERROR)
 * and NO account can ever connect — the classic "Google sign-in
 * works everywhere except this app" bug.
 *
 * The CI publishes APKs signed with the repository's pinned debug
 * key, so this fingerprint is what must be registered in Google
 * Cloud Console → APIs & Services → Credentials → OAuth 2.0 Client
 * IDs → Android client. Surfacing it on screen (and in the
 * diagnostics report) is the only phone-only way to fix a
 * registration mismatch without adb/logcat.
 *
 * Every method is defensive: a failure returns null/unknown and
 * never breaks a sign-in attempt.
 */
object SigningIdentity {
    private const val MAX_CERTS = 4

    /** Package name the OAuth Android client must be registered for. */
    fun packageName(context: Context): String {
        return try {
            context.packageName ?: "unknown"
        } catch (_: Exception) {
            "unknown"
        }
    }

    /**
     * Current signing certificate SHA-1s, one uppercase colon-
     * separated line per signer (empty list when unavailable).
     * Mirrors `keytool -list -v ... | grep SHA1`.
     */
    fun signingSha1s(context: Context): List<String> {
        return try {
            val pm = context.packageManager ?: return emptyList()
            val info = try {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
            } catch (_: Exception) {
                // Older/odd devices: fall back to the legacy flag.
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            }
            val signatures = try {
                info?.signingInfo?.apkContentsSigners
            } catch (_: Exception) {
                null
            } ?: try {
                @Suppress("DEPRECATION")
                info?.signatures
            } catch (_: Exception) {
                null
            }
            signatures.orEmpty()
                .mapNotNull { signature -> sha1Of(signature?.toByteArray()) }
                .filter { it.isNotBlank() }
                .distinct()
                .take(MAX_CERTS)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** First signing SHA-1 (or "unknown"). */
    fun primarySha1(context: Context): String =
        signingSha1s(context).firstOrNull() ?: "unknown"

    /**
     * The one-line identity a developer must register in Google
     * Cloud Console, copied verbatim into the diagnostics report.
     */
    fun oauthClientLine(context: Context): String {
        val sha1 = signingSha1s(context)
        val shas = if (sha1.isEmpty()) "unknown" else sha1.joinToString(" | ")
        return "package=" + packageName(context) + " sha1=" + shas
    }

    /** Uppercase colon-separated SHA-1 of raw certificate bytes (null when unavailable). */
    fun sha1Of(bytes: ByteArray?): String? {
        if (bytes == null || bytes.isEmpty()) return null
        return try {
            val digest = MessageDigest.getInstance("SHA-1").digest(bytes)
            digest.joinToString(":") { byte ->
                String.format("%02X", byte.toInt() and 0xFF)
            }
        } catch (_: Exception) {
            null
        }
    }
}
