package app.myfinance.data.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.AEADBadTagException
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class DatabaseKeyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val secrets = object : Secrets {
        val saved = mutableMapOf<String, ByteArray>()
        val damaged = mutableSetOf<String>()

        override fun get(name: String) = if (name in damaged) throw AEADBadTagException() else saved[name]

        override fun put(name: String, value: ByteArray) {
            saved[name] = value
            damaged -= name
        }
    }

    private val passphrase = ByteArray(32) { (it * 7 - 90).toByte() }

    /** A file that starts like SQLCipher's: 16 bytes of salt, then the encrypted pages. */
    private fun database(name: String = "made-before.db"): File =
        folder.newFile(name).apply { writeBytes(ByteArray(4096) { (it * 31).toByte() }) }

    @Test
    fun `stretching gives the published results`() {
        fun stretched(rounds: Int) = DatabaseKey.stretch("password".toByteArray(), "salt".toByteArray(), rounds).toHexString()
        assertEquals("867f70cf1ade02cff3752599a3a53dc4af34c7a669815ae5d513554e1c8cf252", stretched(1))
        assertEquals("e1d9c16aa681708a45f5c7c4e215ceb66e011a2e9f0040713f18aefdb866d53c", stretched(2))
        assertEquals("d197b1b33db0143e018b12f3d1d1479e6cdebdcc97c5c0f87f6902e072f457b5", stretched(4096))
    }

    @Test
    fun `stretching agrees with Java's own`() {
        val salt = ByteArray(16) { (it * 11 + 3).toByte() }
        val java = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(PBEKeySpec("neza neza".toCharArray(), salt, 256_000, 256))
        assertArrayEquals(java.encoded, DatabaseKey.stretch("neza neza".toByteArray(), salt))
    }

    @Test
    fun `a finished key is written the way SQLCipher reads one`() {
        assertEquals("x'00ff107f80'", String(DatabaseKey.written(byteArrayOf(0, -1, 16, 127, -128)), Charsets.US_ASCII))
        assertEquals(67, DatabaseKey.written(ByteArray(32)).size)
    }

    @Test
    fun `a new database gets a random key that stays`() {
        val key = DatabaseKey.forOpening(File(folder.root, "none.db"), secrets)
        assertTrue(Regex("x'[0-9a-f]{64}'").matches(String(key, Charsets.US_ASCII)))
        assertNull(secrets.get(DatabaseKey.PASSPHRASE))
        assertArrayEquals(key, DatabaseKey.forOpening(database(), secrets))
        DatabaseKey.finish(database("again.db"), secrets) { fail("already finished"); false }
        assertArrayEquals(key, DatabaseKey.forOpening(database("later.db"), secrets))
    }

    @Test
    fun `an older database opens with its passphrase until its key is worked out, once`() {
        val file = database()
        val before = file.readBytes()
        secrets.put(DatabaseKey.PASSPHRASE, passphrase)
        assertArrayEquals(passphrase, DatabaseKey.forOpening(file, secrets))

        val expected = DatabaseKey.written(DatabaseKey.stretch(passphrase, before.copyOf(16)))
        val tried = mutableListOf<ByteArray>()
        DatabaseKey.finish(file, secrets) { tried += it; true }
        assertArrayEquals(expected, tried.single())
        assertArrayEquals(expected, DatabaseKey.forOpening(file, secrets))

        DatabaseKey.finish(file, secrets) { fail("already finished"); false }
        assertArrayEquals("the passphrase is kept", passphrase, secrets.get(DatabaseKey.PASSPHRASE))
        assertArrayEquals("the database isn't touched", before, file.readBytes())
    }

    @Test
    fun `the passphrase stays in use when the worked-out key doesn't open the database`() {
        val file = database()
        secrets.put(DatabaseKey.PASSPHRASE, passphrase)
        DatabaseKey.finish(file, secrets) { false }
        assertNull(secrets.get(DatabaseKey.KEY))
        assertArrayEquals(passphrase, DatabaseKey.forOpening(file, secrets))
    }

    @Test
    fun `a finished key that got damaged is worked out again from the passphrase`() {
        val file = database()
        secrets.put(DatabaseKey.PASSPHRASE, passphrase)
        DatabaseKey.finish(file, secrets) { true }
        val key = DatabaseKey.forOpening(file, secrets)

        secrets.damaged += DatabaseKey.KEY
        assertArrayEquals(passphrase, DatabaseKey.forOpening(file, secrets))
        DatabaseKey.finish(file, secrets) { true }
        assertArrayEquals(key, DatabaseKey.forOpening(file, secrets))
    }

    @Test
    fun `a damaged key that nothing else can replace is never written over`() {
        val key = DatabaseKey.forOpening(File(folder.root, "none.db"), secrets)
        secrets.damaged += DatabaseKey.KEY
        val file = database()
        assertThrows(AEADBadTagException::class.java) { DatabaseKey.forOpening(file, secrets) }
        assertThrows(AEADBadTagException::class.java) { DatabaseKey.finish(file, secrets) { true } }

        secrets.damaged.clear()
        assertArrayEquals(key, DatabaseKey.forOpening(file, secrets))
    }

    @Test
    fun `a passphrase left from a database that is gone isn't used for a new one`() {
        secrets.put(DatabaseKey.PASSPHRASE, passphrase)
        val key = DatabaseKey.forOpening(File(folder.root, "none.db"), secrets)
        assertArrayEquals(DatabaseKey.written(secrets.get(DatabaseKey.KEY)!!), key)
    }
}
