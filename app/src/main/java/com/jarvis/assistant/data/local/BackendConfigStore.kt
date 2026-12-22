package com.jarvis.assistant.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class BackendConfig(
    val endpointUrl: String = DEFAULT_ENDPOINT_URL,
    val headerName: String = DEFAULT_HEADER_NAME,
    val authToken: String = "",
    val sessionId: String = DEFAULT_SESSION_ID,
) {
    val isConfigured: Boolean
        get() = endpointUrl.trim().startsWith("https://") &&
            headerName.isNotBlank() &&
            authToken.isNotBlank()

    companion object {
        const val DEFAULT_ENDPOINT_URL = "https://n8n.worksync.dpdns.org/webhook/jarvis-voice"
        const val DEFAULT_HEADER_NAME = "X-Jarvis-Key"
        const val DEFAULT_SESSION_ID = "jarvis-android"
    }
}

interface BackendConfigStore {
    fun load(): BackendConfig
    fun save(config: BackendConfig)
}

/**
 * Persists n8n backend configuration locally.
 *
 * The auth token is encrypted at rest using Android Keystore (AES-256-GCM)
 * so secrets are never stored in plaintext or embedded in the APK.
 */
class KeystoreBackendConfigStore(
    context: Context,
) : BackendConfigStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): BackendConfig {
        val url = prefs.getString(KEY_URL, BackendConfig.DEFAULT_ENDPOINT_URL)
            ?.ifBlank { BackendConfig.DEFAULT_ENDPOINT_URL }
            ?: BackendConfig.DEFAULT_ENDPOINT_URL
        val header = prefs.getString(KEY_HEADER, BackendConfig.DEFAULT_HEADER_NAME)
            ?.ifBlank { BackendConfig.DEFAULT_HEADER_NAME }
            ?: BackendConfig.DEFAULT_HEADER_NAME
        val sessionId = prefs.getString(KEY_SESSION, BackendConfig.DEFAULT_SESSION_ID)
            ?.ifBlank { BackendConfig.DEFAULT_SESSION_ID }
            ?: BackendConfig.DEFAULT_SESSION_ID
        val encrypted = prefs.getString(KEY_TOKEN_ENC, null)
        val token = encrypted?.let(::decrypt).orEmpty()

        return BackendConfig(
            endpointUrl = url,
            headerName = header,
            authToken = token,
            sessionId = sessionId,
        )
    }

    override fun save(config: BackendConfig) {
        val editor = prefs.edit()
            .putString(KEY_URL, config.endpointUrl.trim())
            .putString(KEY_HEADER, config.headerName.trim().ifBlank { BackendConfig.DEFAULT_HEADER_NAME })
            .putString(KEY_SESSION, config.sessionId.trim().ifBlank { BackendConfig.DEFAULT_SESSION_ID })

        if (config.authToken.isBlank()) {
            editor.remove(KEY_TOKEN_ENC)
        } else {
            editor.putString(KEY_TOKEN_ENC, encrypt(config.authToken.trim()))
        }
        editor.apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(payload: String): String? = runCatching {
        val parts = payload.split(":")
        if (parts.size != 2) return null
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }.getOrNull()

    private companion object {
        const val PREFS_NAME = "jarvis_backend_config"
        const val KEY_URL = "endpoint_url"
        const val KEY_HEADER = "header_name"
        const val KEY_SESSION = "session_id"
        const val KEY_TOKEN_ENC = "auth_token_enc"
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "jarvis_backend_token_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
