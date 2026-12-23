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

data class CartesiaVoicePreset(
    val name: String,
    val voiceId: String,
    val description: String,
)

data class CartesiaConfig(
    val primaryApiKey: String = "",
    val backupApiKey: String = "",
    val voiceId: String = DEFAULT_VOICE_ID,
    val modelId: String = DEFAULT_MODEL_ID,
    val apiVersion: String = DEFAULT_API_VERSION,
) {
    val hasPrimaryKey: Boolean get() = primaryApiKey.isNotBlank()
    val hasBackupKey: Boolean get() = backupApiKey.isNotBlank()
    val hasAnyKey: Boolean get() = hasPrimaryKey || hasBackupKey

    companion object {
        // Verified official Cartesia calm, polished British butler-style male voice ("Benedict").
        const val DEFAULT_VOICE_ID = "3c0f09d6-e0d7-499c-a594-70c5b7b93048"
        const val DEFAULT_MODEL_ID = "sonic-3.6"
        const val DEFAULT_API_VERSION = "2026-08-14"

        val PRESETS = listOf(
            CartesiaVoicePreset(
                name = "Benedict",
                voiceId = "3c0f09d6-e0d7-499c-a594-70c5b7b93048",
                description = "Polished British butler",
            ),
            CartesiaVoicePreset(
                name = "Alistair",
                voiceId = "c8f7835e-28a3-4f0c-80d7-c1302ac62aae",
                description = "Sophisticated British male",
            ),
            CartesiaVoicePreset(
                name = "Clive",
                voiceId = "b24f41fd-00a3-4cd8-992a-a0c9f13f3ef1",
                description = "Calm measured British male",
            ),
        )
    }
}

interface CartesiaConfigStore {
    fun load(): CartesiaConfig
    fun save(config: CartesiaConfig)
}

/**
 * Persists Cartesia primary/backup API keys encrypted at rest using Android Keystore (AES-256-GCM).
 * Secrets are never stored in plaintext or committed to source control.
 */
class KeystoreCartesiaConfigStore(
    context: Context,
) : CartesiaConfigStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): CartesiaConfig {
        val primary = prefs.getString(KEY_PRIMARY_ENC, null)?.let(::decrypt).orEmpty()
        val backup = prefs.getString(KEY_BACKUP_ENC, null)?.let(::decrypt).orEmpty()
        val voiceId = prefs.getString(KEY_VOICE_ID, CartesiaConfig.DEFAULT_VOICE_ID)
            ?.ifBlank { CartesiaConfig.DEFAULT_VOICE_ID }
            ?: CartesiaConfig.DEFAULT_VOICE_ID
        val modelId = prefs.getString(KEY_MODEL_ID, CartesiaConfig.DEFAULT_MODEL_ID)
            ?.ifBlank { CartesiaConfig.DEFAULT_MODEL_ID }
            ?: CartesiaConfig.DEFAULT_MODEL_ID
        val version = prefs.getString(KEY_API_VERSION, CartesiaConfig.DEFAULT_API_VERSION)
            ?.ifBlank { CartesiaConfig.DEFAULT_API_VERSION }
            ?: CartesiaConfig.DEFAULT_API_VERSION

        return CartesiaConfig(
            primaryApiKey = primary,
            backupApiKey = backup,
            voiceId = voiceId,
            modelId = modelId,
            apiVersion = version,
        )
    }

    override fun save(config: CartesiaConfig) {
        val editor = prefs.edit()
            .putString(KEY_VOICE_ID, config.voiceId.trim().ifBlank { CartesiaConfig.DEFAULT_VOICE_ID })
            .putString(KEY_MODEL_ID, config.modelId.trim().ifBlank { CartesiaConfig.DEFAULT_MODEL_ID })
            .putString(KEY_API_VERSION, config.apiVersion.trim().ifBlank { CartesiaConfig.DEFAULT_API_VERSION })

        if (config.primaryApiKey.isBlank()) {
            editor.remove(KEY_PRIMARY_ENC)
        } else {
            editor.putString(KEY_PRIMARY_ENC, encrypt(config.primaryApiKey.trim()))
        }
        if (config.backupApiKey.isBlank()) {
            editor.remove(KEY_BACKUP_ENC)
        } else {
            editor.putString(KEY_BACKUP_ENC, encrypt(config.backupApiKey.trim()))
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
        const val PREFS_NAME = "jarvis_cartesia_config"
        const val KEY_PRIMARY_ENC = "primary_api_key_enc"
        const val KEY_BACKUP_ENC = "backup_api_key_enc"
        const val KEY_VOICE_ID = "voice_id"
        const val KEY_MODEL_ID = "model_id"
        const val KEY_API_VERSION = "api_version"
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "jarvis_cartesia_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
