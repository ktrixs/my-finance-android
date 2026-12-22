package app.myfinance.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Small secrets (the database key, the Gmail app password, the Binance read-only key) encrypted with an AES key that
 * never leaves the phone's Android Keystore. Files live in no-backup storage.
 */
@Singleton
class SecretStore @Inject constructor(@ApplicationContext context: Context) {
    private val dir = File(context.noBackupFilesDir, "secrets").apply { mkdirs() }

    fun get(name: String): ByteArray? {
        val file = File(dir, name)
        if (!file.isFile) return null
        return decrypt(file.readBytes())
    }

    fun put(name: String, value: ByteArray) {
        val file = File(dir, name)
        val tmp = File(dir, "$name.tmp")
        tmp.writeBytes(encrypt(value))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    fun remove(name: String) {
        File(dir, name).delete()
    }

    fun getString(name: String): String? = get(name)?.toString(Charsets.UTF_8)

    fun putString(name: String, value: String) = put(name, value.toByteArray(Charsets.UTF_8))

    /** The secret stored under [name], created from [size] random bytes the first time. */
    @Synchronized
    fun getOrCreateRandom(name: String, size: Int = 32): ByteArray =
        get(name) ?: ByteArray(size).also { SecureRandom().nextBytes(it); put(name, it) }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        return byteArrayOf(iv.size.toByte()) + iv + cipher.doFinal(plain)
    }

    private fun decrypt(blob: ByteArray): ByteArray {
        val ivLength = blob[0].toInt()
        val iv = blob.copyOfRange(1, 1 + ivLength)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return cipher.doFinal(blob, 1 + ivLength, blob.size - 1 - ivLength)
    }

    companion object {
        const val DB_KEY = "db_key"
        const val IMAP_PASSWORD = "imap_password"
        const val BINANCE_API_KEY = "binance_api_key"
        const val BINANCE_API_SECRET = "binance_api_secret"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "myfinance_secrets"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
