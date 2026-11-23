package com.jubersaleem.mobilegamingstreamer

import android.content.Context
import android.util.Base64
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Optional stream-key vault backed by a non-exportable Android Keystore AES-GCM key. */
internal object StreamKeyVault {
    private const val KEY_ALIAS = "glip_stream_key_aes_gcm_v1"
    private const val PREFS_NAME = "mgs_secure_storage"
    private const val GCM_TAG_BITS = 128

    fun save(context: Context, value: String) {
        require(value.isNotBlank()) { "Stream key cannot be blank" }
        saveSecret(context, SECRET_STREAM_KEY, value)
    }

    fun load(context: Context): String? = loadSecret(context, SECRET_STREAM_KEY)

    fun clear(context: Context) {
        clearSecret(context, SECRET_STREAM_KEY)
    }

    /**
     * L2 keyed secret slots: OAuth token bundles ride the same
     * Keystore key + framing as the stream key (which keeps its
     * historical pref key — existing installs unaffected).
     */
    const val SECRET_STREAM_KEY = "encrypted_stream_key"
    const val SECRET_YOUTUBE_TOKENS = "oauth_youtube_tokens_v1"
    const val SECRET_TWITCH_TOKENS = "oauth_twitch_tokens_v1"

    fun saveSecret(context: Context, slot: String, value: String) {
        require(slot.isNotBlank()) { "Secret slot cannot be blank" }
        require(value.isNotBlank()) { "Secret cannot be blank" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val payload = packVaultPayload(cipher.iv, encrypted)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(slot, Base64.encodeToString(payload, Base64.NO_WRAP))
            .apply()
    }

    fun loadSecret(context: Context, slot: String): String? {
        if (slot.isBlank()) return null
        val encoded = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(slot, null) ?: return null
        return try {
            val payload = Base64.decode(encoded, Base64.NO_WRAP)
            val (iv, encrypted) = requireNotNull(unpackVaultPayload(payload)) {
                "Stored secret payload is invalid"
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(encrypted).toString(Charsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            clearSecret(context, slot)
            null
        }
    }

    fun clearSecret(context: Context, slot: String) {
        if (slot.isBlank()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(slot)
            .apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
