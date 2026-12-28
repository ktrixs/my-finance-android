package app.myfinance.lock

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Stores a PIN as a salted PBKDF2 hash: "pbkdf2-sha256$iterations$salt$hash". */
object PinHasher {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PREFIX = "pbkdf2-sha256"
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun hash(pin: String, salt: ByteArray = randomSalt(), iterations: Int = ITERATIONS): String {
        val derived = derive(pin, salt, iterations)
        val b64 = Base64.getEncoder()
        return "$PREFIX$$iterations$${b64.encodeToString(salt)}$${b64.encodeToString(derived)}"
    }

    fun verify(pin: String, stored: String): Boolean {
        val parts = stored.split('$')
        if (parts.size != 4 || parts[0] != PREFIX) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        val b64 = Base64.getDecoder()
        val salt = b64.decode(parts[2])
        val expected = b64.decode(parts[3])
        return MessageDigest.isEqual(derive(pin, salt, iterations), expected)
    }

    /** The most digits a PIN has. */
    const val LONGEST = 8

    /** A PIN is 4 to 8 digits. */
    fun isValid(pin: String): Boolean = pin.length in 4..LONGEST && pin.all { it in '0'..'9' }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun randomSalt(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }
}
