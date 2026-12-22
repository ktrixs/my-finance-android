package app.myfinance.data.security

import java.io.DataInputStream
import java.io.File
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The bytes SQLCipher opens the database with.
 *
 * Given a passphrase, SQLCipher stretches it into the real key with 256,000 rounds of hashing, again for every
 * connection it opens. That is there for passphrases people make up. The app's was always 32 random bytes, which
 * stretching makes no harder to guess, only slower to use. SQLCipher also takes the finished key, written
 * `x'<64 hex digits>'`, and then opens at once.
 *
 * New databases get a random key of that kind. A database made before v0.4.0 keeps the key it has: [finish] does
 * the stretching one last time to work out what that key is. The database itself is never changed.
 */
object DatabaseKey {
    /** The key to open the database at [file] with: the finished one, or the passphrase until that is known. */
    fun forOpening(file: File, secrets: Secrets): ByteArray {
        finished(secrets)?.let { return written(it) }
        if (file.length() > 0) secrets.get(PASSPHRASE)?.let { return it }
        val key = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
        secrets.put(KEY, key)
        return written(key)
    }

    /**
     * Works out the finished key of a database that is still opened with a passphrase, for the next time the app
     * starts. It takes a second or two, so it is for when nothing is waiting. [opens] says whether a key opens the
     * database; one that doesn't is not kept.
     */
    fun finish(file: File, secrets: Secrets, opens: (ByteArray) -> Boolean) {
        if (finished(secrets) != null) return
        val passphrase = secrets.get(PASSPHRASE) ?: return
        val key = stretch(passphrase, saltOf(file) ?: return)
        if (opens(written(key))) secrets.put(KEY, key)
    }

    /** The finished key. One that is damaged counts as none while there is a passphrase to work it out from again. */
    private fun finished(secrets: Secrets): ByteArray? = try {
        secrets.get(KEY)
    } catch (e: GeneralSecurityException) {
        if (secrets.get(PASSPHRASE) == null) throw e
        null
    }

    /** The way SQLCipher wants a finished key written, so it doesn't take it for a passphrase. */
    fun written(key: ByteArray): ByteArray = key.joinToString("", "x'", "'") { "%02x".format(it) }.toByteArray(Charsets.US_ASCII)

    /**
     * What SQLCipher 4 makes of a passphrase: PBKDF2 with HMAC-SHA512, the first 32 bytes. Written out because
     * Android's own takes a passphrase of characters, and this one is bytes.
     */
    fun stretch(passphrase: ByteArray, salt: ByteArray, rounds: Int = ROUNDS): ByteArray {
        val mac = Mac.getInstance(HMAC).apply { init(SecretKeySpec(passphrase, HMAC)) }
        // The number of the block being made, which is always the first: one is longer than the key.
        var last = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val sum = last.copyOf()
        repeat(rounds - 1) {
            last = mac.doFinal(last)
            for (i in sum.indices) sum[i] = (sum[i].toInt() xor last[i].toInt()).toByte()
        }
        return sum.copyOf(KEY_BYTES)
    }

    /** SQLCipher starts the file with the 16 random bytes its passphrase is stretched with; null before there is a database. */
    private fun saltOf(file: File): ByteArray? {
        if (file.length() < SALT_BYTES) return null
        return ByteArray(SALT_BYTES).also { salt -> DataInputStream(file.inputStream()).use { it.readFully(salt) } }
    }

    /** The passphrase of a database made before v0.4.0. */
    const val PASSPHRASE = "db_key"

    /** The finished key. */
    const val KEY = "db_raw_key"

    private const val HMAC = "HmacSHA512"
    private const val ROUNDS = 256_000
    private const val KEY_BYTES = 32
    private const val SALT_BYTES = 16
}
