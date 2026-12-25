package com.jarvis.assistant.control

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * On-device Keystore AES-GCM secret store for the unlock PIN and salted passphrase hash.
 *
 * - Does NOT set `setUserAuthenticationRequired` or `setUnlockedDeviceRequired`,
 *   so the PIN can be decrypted locally while the phone is locked.
 * - Excluded from Android cloud backup via `backup_rules.xml` & `data_extraction_rules.xml`.
 * - Never logs, displays, or transmits raw PIN or passphrase.
 */
class UnlockSecretStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val hasPin: Boolean get() = prefs.getString(KEY_PIN_ENC, null) != null
    val hasAppLockPin: Boolean get() = prefs.getString(KEY_APP_PIN_ENC, null) != null
    val hasPassphrase: Boolean get() = prefs.getString(KEY_PASS_HASH, null) != null
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    fun savePin(pin: String) {
        val cleaned = pin.filter { it.isDigit() }
        if (cleaned.length < 4) return
        val cipher = Cipher.getInstance(AES_MODE)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val enc = Base64.encodeToString(cipher.doFinal(cleaned.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        prefs.edit().putString(KEY_PIN_IV, iv).putString(KEY_PIN_ENC, enc).apply()
    }

    fun readPin(): String? = runCatching {
        val ivB64 = prefs.getString(KEY_PIN_IV, null) ?: return null
        val encB64 = prefs.getString(KEY_PIN_ENC, null) ?: return null
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val enc = Base64.decode(encB64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES_MODE)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(enc), Charsets.UTF_8)
    }.getOrNull()

    fun savePassphrase(passphrase: String) {
        val normalized = normalizePhrase(passphrase)
        if (normalized.length < 3) return
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = sha256(salt + normalized.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(KEY_PASS_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PASS_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
    }

    fun verifyPassphrase(candidate: String): Boolean {
        val saltB64 = prefs.getString(KEY_PASS_SALT, null) ?: return false
        val expectedB64 = prefs.getString(KEY_PASS_HASH, null) ?: return false
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val expected = Base64.decode(expectedB64, Base64.NO_WRAP)
        val actual = sha256(salt + normalizePhrase(candidate).toByteArray(Charsets.UTF_8))
        return MessageDigest.isEqual(expected, actual)
    }

    fun saveAppLockPin(pin: String) {
        val cleaned = pin.filter { it.isDigit() }
        if (cleaned.length < 4) return
        val cipher = Cipher.getInstance(AES_MODE)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val enc = Base64.encodeToString(cipher.doFinal(cleaned.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        prefs.edit().putString(KEY_APP_PIN_IV, iv).putString(KEY_APP_PIN_ENC, enc).apply()
    }

    fun readAppLockPin(): String? = runCatching {
        val ivB64 = prefs.getString(KEY_APP_PIN_IV, null) ?: return null
        val encB64 = prefs.getString(KEY_APP_PIN_ENC, null) ?: return null
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val enc = Base64.decode(encB64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES_MODE)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(enc), Charsets.UTF_8)
    }.getOrNull()

    fun clearScreenPin() {
        prefs.edit().remove(KEY_PIN_IV).remove(KEY_PIN_ENC).apply()
    }

    fun clearAppLockPin() {
        prefs.edit().remove(KEY_APP_PIN_IV).remove(KEY_APP_PIN_ENC).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun normalizePhrase(raw: String): String =
        raw.lowercase(Locale.ROOT).replace(Regex("""[^\w\s]"""), " ").replace(Regex("""\s+"""), " ").trim()

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "jarvis_unlock_pin_key"
        const val AES_MODE = "AES/GCM/NoPadding"
        const val PREFS_NAME = "jarvis_unlock_secrets"
        const val KEY_PIN_IV = "pin_iv"
        const val KEY_PIN_ENC = "pin_enc"
        const val KEY_APP_PIN_IV = "app_pin_iv"
        const val KEY_APP_PIN_ENC = "app_pin_enc"
        const val KEY_PASS_SALT = "pass_salt"
        const val KEY_PASS_HASH = "pass_hash"
        const val KEY_ENABLED = "unlock_enabled"
    }
}
