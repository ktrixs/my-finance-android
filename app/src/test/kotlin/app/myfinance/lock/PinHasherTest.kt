package app.myfinance.lock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {
    @Test
    fun `the right PIN verifies and a wrong one does not`() {
        val stored = PinHasher.hash("4821")
        assertTrue(PinHasher.verify("4821", stored))
        assertFalse(PinHasher.verify("4822", stored))
        assertFalse(PinHasher.verify("", stored))
    }

    @Test
    fun `the same PIN hashes differently each time because of the salt`() {
        assertNotEquals(PinHasher.hash("4821"), PinHasher.hash("4821"))
        assertTrue(PinHasher.hash("4821").startsWith("pbkdf2-sha256$120000$"))
    }

    @Test
    fun `a damaged stored hash never verifies`() {
        assertFalse(PinHasher.verify("4821", "nonsense"))
        assertFalse(PinHasher.verify("4821", "md5\$1\$abc\$def"))
    }

    @Test
    fun `a PIN is 4 to 8 digits`() {
        assertTrue(PinHasher.isValid("0000"))
        assertTrue(PinHasher.isValid("12345678"))
        assertFalse(PinHasher.isValid("123"))
        assertFalse(PinHasher.isValid("123456789"))
        assertFalse(PinHasher.isValid("12a4"))
    }
}
