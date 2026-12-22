package app.myfinance.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import android.system.OsConstants
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Small secrets by name. */
interface Secrets {
    fun get(name: String): ByteArray?

    fun put(name: String, value: ByteArray)
}

/**
 * Small secrets (the database key, the Gmail app password, the Binance read-only key) encrypted with an AES key that
 * never leaves the phone's Android Keystore. Files live in no-backup storage.
 */
@Singleton
class SecretStore @Inject constructor(@ApplicationContext context: Context) : Secrets {
    private val dir = File(context.noBackupFilesDir, "secrets").apply { mkdirs() }

    /** Null when it was never saved, and when what is there can't be a secret: a file cut short or blank. */
    override fun get(name: String): ByteArray? {
        val file = File(dir, name)
        if (!file.isFile) return null
        val blob = file.readBytes()
        return if (blob.size < SMALLEST || blob[0].toInt() != IV_BYTES) null else decrypt(blob)
    }

    /**
     * On the disk for good when this returns. The database's key is kept here: a phone that loses power a moment
     * later must find either the old value or the new one, not the empty file that Android may leave otherwise.
     */
    override fun put(name: String, value: ByteArray) {
        val tmp = File(dir, "$name.tmp")
        FileOutputStream(tmp).use {
            it.write(encrypt(value))
            it.fd.sync()
        }
        Os.rename(tmp.path, File(dir, name).path)
        val names = Os.open(dir.path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(names)
        } finally {
            Os.close(names)
        }
    }

    fun remove(name: String) {
        File(dir, name).delete()
    }

    fun getString(name: String): String? = get(name)?.toString(Charsets.UTF_8)

    fun putString(name: String, value: String) = put(name, value.toByteArray(Charsets.UTF_8))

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
        val iv = blob.copyOfRange(1, 1 + IV_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(8 * TAG_BYTES, iv))
        return cipher.doFinal(blob, 1 + IV_BYTES, blob.size - 1 - IV_BYTES)
    }

    companion object {
        const val IMAP_PASSWORD = "imap_password"
        const val BINANCE_API_KEY = "binance_api_key"
        const val BINANCE_API_SECRET = "binance_api_secret"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "myfinance_secrets"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        /** What the Keystore uses for this. A file is the first of these as one byte, the IV, then the secret and its tag. */
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private const val SMALLEST = 1 + IV_BYTES + TAG_BYTES
    }
}
