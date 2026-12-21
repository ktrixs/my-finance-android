package app.myfinance.data.backup

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The file is not a My Finance backup, or it was cut short or changed. */
class NotABackupException : Exception("This file isn't a My Finance backup.")

/** The password does not open the backup. */
class WrongPasswordException : Exception("That password doesn't open this backup.")

/** A later version of the app made the backup, in a layout this one can't read. */
class NewerBackupException : Exception("A newer version of My Finance made this backup. Update the app, then try again.")

/**
 * Locks a backup with a password: AES-256-GCM, with the key made from the password by
 * PBKDF2-HMAC-SHA256. The file starts with a header (format, iterations, salt, nonce) that the
 * encryption also covers, so a changed header fails like a wrong password.
 *
 * Layout: "MFBK" | format (1 byte) | iterations (4 bytes) | salt (16) | nonce (12) | ciphertext and tag.
 */
object BackupCipher {
    private val MAGIC = byteArrayOf('M'.code.toByte(), 'F'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    private const val FORMAT: Byte = 1
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val HEADER_BYTES = 4 + 1 + 4 + SALT_BYTES + NONCE_BYTES

    /** OWASP's 2023 advice for PBKDF2-HMAC-SHA256. About a second on a mid-range phone. */
    const val ITERATIONS = 600_000

    /** Shortest password a backup takes. */
    const val MIN_PASSWORD = 8

    fun seal(plain: ByteArray, password: CharArray, iterations: Int = ITERATIONS, random: SecureRandom = SecureRandom()): ByteArray {
        require(iterations in ITERATION_RANGE) { "iterations out of range" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER_BYTES).put(MAGIC).put(FORMAT).putInt(iterations).put(salt).put(nonce).array()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(header)
        return header + cipher.doFinal(plain)
    }

    fun open(sealed: ByteArray, password: CharArray): ByteArray {
        if (!looksLikeBackup(sealed)) throw NotABackupException()
        val buffer = ByteBuffer.wrap(sealed, MAGIC.size, HEADER_BYTES - MAGIC.size)
        if (buffer.get() != FORMAT) throw NewerBackupException()
        val iterations = buffer.getInt()
        if (iterations !in ITERATION_RANGE) throw NotABackupException()
        val salt = ByteArray(SALT_BYTES).also { buffer.get(it) }
        val nonce = ByteArray(NONCE_BYTES).also { buffer.get(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(sealed, 0, HEADER_BYTES)
        return try {
            cipher.doFinal(sealed, HEADER_BYTES, sealed.size - HEADER_BYTES)
        } catch (_: AEADBadTagException) {
            throw WrongPasswordException()
        }
    }

    /** True when [bytes] start like a backup this app wrote (of any format). */
    fun looksLikeBackup(bytes: ByteArray): Boolean =
        bytes.size >= HEADER_BYTES + TAG_BITS / 8 && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /** Fewer is too weak to have come from this app; more would take minutes to open. */
    private val ITERATION_RANGE = 1_000..10_000_000
}
