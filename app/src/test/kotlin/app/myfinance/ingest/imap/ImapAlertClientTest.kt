package app.myfinance.ingest.imap

import app.myfinance.parser.ParseResult
import app.myfinance.parser.ParserContext
import app.myfinance.parser.ParserEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.math.BigDecimal
import java.net.ServerSocket
import java.net.SocketException
import java.security.KeyStore
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocketFactory
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The app's own way with a mailbox: what it says to it, and how it lets go of it. */
class ImapAlertClientTest {
    @get:Rule val folder = TemporaryFolder()

    private val since = Instant.parse("2026-12-20T00:00:00Z")
    private val alert = BankAlerts.debit(220_417, "15,000.00", "120,000.00", Instant.parse("2026-12-21T07:13:05Z"))
    private val other = alert.copy(from = "friend@mail.example", subject = "Lunch?", body = "At one")

    private fun <T> FakeMailbox.opened(block: suspend CoroutineScope.(AlertMailbox) -> T): T = runBlocking(Dispatchers.IO) {
        ImapAlertClient(server).open("jean@mail.example", "abcd efgh ijkl mnop").use { coroutineScope { block(it) } }
    }

    @Test
    fun `an alert built like I&M's is read in full, balance and all`() = FakeMailbox(listOf(alert)).use { mailbox ->
        val email = mailbox.opened { it.read(it.find(MailSearch.BANK, since)) }.single()
        assertEquals(alert.copy(uid = 501), email)

        val result = ParserEngine.default().parse(AlertEmails.toRawMessage(email), ParserContext(ownerName = "Jean Mugisha"))
        assertTrue("result was $result", result is ParseResult.Parsed)
        val tx = (result as ParseResult.Parsed).transaction
        assertEquals("ALICE UWASE", tx.counterparty)
        assertEquals("2010 / 0220417", tx.externalId)
        assertEquals(0, BigDecimal("120000").compareTo(tx.balanceAfter))
        assertEquals("MUGISHA JEAN", tx.accountHolder)
    }

    @Test
    fun `the password goes without its spaces, and only the bank's emails are fetched`() = FakeMailbox(listOf(other, alert, other)).use { mailbox ->
        val found = mailbox.opened { box -> box.find(MailSearch.BANK, since).also { box.read(it) } }
        assertEquals(listOf(502L), found)
        assertTrue(mailbox.asked.any { it.startsWith("LOGIN") && it.contains("abcdefghijklmnop") })
        val fetched = mailbox.asked.filter { "FETCH" in it }
        assertTrue("$fetched", fetched.size == 2 && fetched.all { it.startsWith("UID FETCH 502 ") })
        assertTrue("reading leaves an email unread", fetched.none { "BODY[" in it })
        assertEquals("""UID SEARCH FROM imbank.co.rw SINCE 20-Dec-2026""", mailbox.asked.single { "SEARCH" in it }.replace("\"", ""))
    }

    @Test
    fun `news is any email that came in since the last look`() = FakeMailbox(listOf(alert)).use { mailbox ->
        mailbox.opened { box ->
            box.find(MailSearch.BANK, since)
            assertFalse(box.awaitNews(0.1.seconds))

            mailbox.deliver(other)
            assertTrue("before it began to wait", box.awaitNews(1.minutes))

            val waiting = async { box.awaitNews(1.minutes) }
            delay(100)
            mailbox.deliver(alert)
            assertTrue("while it waits", withTimeout(5.seconds) { waiting.await() })
            assertEquals(listOf(501L, 503L), box.find(MailSearch.BANK, since))
        }
    }

    @Test
    fun `news comes from a mailbox that says nothing by itself, and from one nobody can wait at`() {
        for (waits in listOf(true, false)) {
            FakeMailbox(listOf(other)).use { mailbox ->
                mailbox.tells = false
                mailbox.waits = waits
                mailbox.opened { box ->
                    val waiting = async { box.awaitNews(0.4.seconds) }
                    delay(100)
                    mailbox.deliver(alert)
                    assertTrue(withTimeout(5.seconds) { waiting.await() })
                }
            }
        }
    }

    @Test
    fun `whoever stops waiting hangs up at once`() = FakeMailbox(listOf(alert)).use { mailbox ->
        runBlocking {
            val waits = CompletableDeferred<Unit>()
            val job = launch(Dispatchers.IO) {
                ImapAlertClient(mailbox.server).open("jean@mail.example", "x").use {
                    waits.complete(Unit)
                    it.awaitNews(5.minutes)
                }
            }
            waits.await()
            delay(200)
            assertEquals(1, mailbox.connections)
            withTimeout(2.seconds) { job.cancelAndJoin() }
            withTimeout(2.seconds) { while (mailbox.connections > 0) delay(10) }
        }
    }

    @Test
    fun `whoever stops waiting doesn't have to see the end of it`() = runBlocking {
        val line = MailLine()
        val lookingUp = CountDownLatch(1)
        val job = launch(Dispatchers.Default) { line.waitFor { lookingUp.await() } }
        delay(100)
        withTimeout(1.seconds) { job.cancelAndJoin() }
        assertThrows("and it can't connect any more", SocketException::class.java) { line.createSocket() }
        lookingUp.countDown()
    }

    @Test
    fun `a connection that goes away while waiting is told`() = FakeMailbox(listOf(alert)).use { mailbox ->
        assertThrows(ImapProblem.Dropped::class.java) {
            mailbox.opened { box ->
                launch {
                    delay(200)
                    mailbox.hangUp()
                }
                box.awaitNews(1.minutes)
            }
        }
        assertEquals("it doesn't sign in again by itself", 1, mailbox.signIns)
    }

    /** Its sockets are the app's own, so this makes sure that JavaMail still encrypts what goes over them. */
    @Test
    fun `nothing is said to Gmail before the connection is encrypted`() = ServerSocket(0).use { socket ->
        val said = CompletableDeferred<ByteArray>()
        thread(isDaemon = true) {
            socket.accept().use { client ->
                client.soTimeout = 3_000
                said.complete(ByteArray(3).also { client.getInputStream().read(it) })
            }
        }
        val problem = assertThrows(ImapProblem.Unreachable::class.java) {
            runBlocking { ImapAlertClient(MailServer("127.0.0.1", socket.localPort, encrypted = true)).open("jean@mail.example", "secret") }
        }
        assertEquals("Could not reach Gmail.", problem.message)
        // A TLS record of the handshake, version 3.x.
        assertEquals(listOf(0x16, 0x03), runBlocking { withTimeout(TimeUnit.SECONDS.toMillis(5)) { said.await() } }.take(2).map { it.toInt() })
    }

    @Test
    fun `the password goes only to a server that proves its name`() {
        val own = certificate("localhost")
        val another = certificate("mail.other.example")
        trusting(own, another) {
            FakeMailbox(listOf(alert), own.server()).use { mailbox ->
                mailbox.opened { box ->
                    assertEquals(listOf(alert.copy(uid = 501)), box.read(box.find(MailSearch.BANK, since)))
                    val waiting = async { box.awaitNews(1.minutes) }
                    delay(100)
                    mailbox.deliver(alert)
                    assertTrue(withTimeout(5.seconds) { waiting.await() })
                    val again = launch { box.awaitNews(1.minutes) }
                    delay(100)
                    withTimeout(2.seconds) { again.cancelAndJoin() }
                    withTimeout(2.seconds) { while (mailbox.connections > 0) delay(10) }
                }
            }
            assertHearsNothing("it goes by another name", another)
        }
        trusting(another) { assertHearsNothing("nobody the phone trusts vouches for it", own) }
    }

    private fun assertHearsNothing(why: String, certificate: KeyStore) = FakeMailbox(listOf(alert), certificate.server()).use { mailbox ->
        assertThrows(ImapProblem.Unreachable::class.java) { mailbox.opened { } }
        assertEquals(why, emptyList<String>(), mailbox.asked)
    }

    /** A key and a certificate for a server of that name, made with the tool that comes with Java. */
    private fun certificate(name: String): KeyStore {
        val file = File(folder.root, "$name.p12")
        val made = ProcessBuilder(
            File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-keyalg", "EC", "-alias", ALIAS, "-dname", "CN=Test",
            "-ext", "san=dns:$name", "-storetype", "PKCS12", "-keystore", file.path, "-storepass", KEEP,
        ).redirectErrorStream(true).start()
        val said = made.inputStream.bufferedReader().readText()
        check(made.waitFor() == 0) { said }
        return file.inputStream().use { stream -> KeyStore.getInstance("PKCS12").apply { load(stream, KEEP.toCharArray()) } }
    }

    private fun KeyStore.server(): SSLServerSocketFactory {
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).also { it.init(this, KEEP.toCharArray()) }
        return SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }.serverSocketFactory
    }

    /** Runs [block] on a computer that trusts these certificates, and no other. */
    private fun trusting(vararg certificates: KeyStore, block: () -> Unit) {
        val known = KeyStore.getInstance("PKCS12").apply { load(null, null) }
        certificates.forEachIndexed { i, it -> known.setCertificateEntry("$i", it.getCertificate(ALIAS)) }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).also { it.init(known) }
        val before = SSLContext.getDefault()
        SSLContext.setDefault(SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) })
        try {
            block()
        } finally {
            SSLContext.setDefault(before)
        }
    }

    private companion object {
        const val ALIAS = "server"
        const val KEEP = "only-for-a-moment"
    }
}
