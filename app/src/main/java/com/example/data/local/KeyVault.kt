package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Bóveda local respaldada por Android Keystore (AES-256-GCM).
 * Protege la clave de SQLCipher y la contraseña del keystore TLS sin hardcodear secretos.
 */
class KeyVault(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptAndStore(prefKey: String, plaintext: ByteArray) {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        prefs.edit().putString(prefKey, Base64.encodeToString(combined, Base64.NO_WRAP)).apply()
    }

    private fun readAndDecrypt(prefKey: String): ByteArray? {
        val encoded = prefs.getString(prefKey, null) ?: return null
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size <= GCM_IV_SIZE) return null
        val iv = combined.copyOfRange(0, GCM_IV_SIZE)
        val ciphertext = combined.copyOfRange(GCM_IV_SIZE, combined.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    @Synchronized
    fun getOrCreateDatabasePassphrase(): ByteArray {
        readAndDecrypt(KEY_DB_PASSPHRASE)?.let { return it }
        val raw = ByteArray(32)
        secureRandom.nextBytes(raw)
        // Base64 ASCII limpio para compatibilidad total con SQLCipher en cualquier versión
        val passphrase = Base64.encodeToString(raw, Base64.NO_WRAP).toByteArray(StandardCharsets.UTF_8)
        encryptAndStore(KEY_DB_PASSPHRASE, passphrase)
        raw.fill(0)
        return passphrase
    }

    @Synchronized
    fun getOrCreateTlsKeystorePassword(): CharArray {
        val existing = readAndDecrypt(KEY_TLS_PASSWORD)
        if (existing != null) {
            return String(existing, StandardCharsets.UTF_8).toCharArray()
        }
        val raw = ByteArray(24)
        secureRandom.nextBytes(raw)
        val passwordStr = Base64.encodeToString(raw, Base64.NO_WRAP or Base64.URL_SAFE)
        encryptAndStore(KEY_TLS_PASSWORD, passwordStr.toByteArray(StandardCharsets.UTF_8))
        raw.fill(0)
        return passwordStr.toCharArray()
    }

    fun generateAppId(appName: String): String {
        val slug = appName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "")
            .take(8)
            .ifEmpty { "app" }
        val suffix = ByteArray(4)
        secureRandom.nextBytes(suffix)
        val hex = suffix.joinToString("") { "%02x".format(it) }
        return "${slug}_$hex"
    }

    fun generateSecretToken(): String {
        val bytes = ByteArray(36)
        secureRandom.nextBytes(bytes)
        return "cdb_" + Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    }

    /**
     * Comparación de tiempo constante usando SHA-256 para evitar ataques por temporización.
     */
    fun verifyTokenConstantTime(expected: String, candidate: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        val a = digest.digest(expected.toByteArray(StandardCharsets.UTF_8))
        digest.reset()
        val b = digest.digest(candidate.toByteArray(StandardCharsets.UTF_8))
        return MessageDigest.isEqual(a, b)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "coredb_master_aes256_key"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_SIZE = 12
        private const val PREFS_NAME = "coredb_keystore_vault"
        private const val KEY_DB_PASSPHRASE = "enc_db_passphrase"
        private const val KEY_TLS_PASSWORD = "enc_tls_password"
    }
}
