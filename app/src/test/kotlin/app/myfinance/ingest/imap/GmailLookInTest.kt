package app.myfinance.ingest.imap

import android.app.Application
import app.myfinance.data.TestLedger
import app.myfinance.ingest.imap.GmailLookIn.End
import app.myfinance.parser.Wallet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

/** Looking at a small mail server while the app isn't open. Names, references and amounts are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class GmailLookInTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }

    /** What the app does while it is open. */
    private val watch = MutableStateFlow(GmailState.OFF)
    private val mailbox = FakeMailbox(listOf(BankAlerts.debit(220_001, "1,000", "90,000", Instant.now().minusSeconds(3_600))))

    @After
    fun close() {
        mailbox.close()
        app.close()
    }

    private fun looking(email: String? = "jean@mail.example", block: suspend CoroutineScope.(GmailLookIn) -> Unit) = runBlocking {
        app.settings.setImapEmail(email)
        block(GmailLookIn(app.settings, { "app password" }, app.alerts(mailbox), app.cardEmails, watch))
    }

    private suspend fun until(what: () -> Boolean) = withTimeout(10.seconds) { while (!what()) delay(10) }

    private suspend fun balance(): Long? = app.ledger.walletSummaries.first().singleOrNull { it.wallet.type == Wallet.IM_BANK }?.balanceMinor

    private suspend fun told(): String? = app.settings.current().imapLastError

    @Test
    fun `it saves what is new and hangs up`() = looking { gmail ->
        assertEquals(End.DONE, gmail.look(lastTry = false))
        assertEquals(90_000L, balance())
        until { mailbox.connections == 0 }
    }

    @Test
    fun `of two that start at the same moment one is enough`() = looking { gmail ->
        mailbox.answerMs = 50
        assertEquals(listOf(End.DONE, End.DONE), List(2) { async(Dispatchers.Default) { gmail.look(lastTry = false) } }.awaitAll())
        assertEquals(1, mailbox.signIns)
        assertEquals(90_000L, balance())
        gmail.look(lastTry = false)
        assertEquals("the next one looks again", 2, mailbox.signIns)
    }

    @Test
    fun `opening the app ends it, because the app looks itself then`() = looking { gmail ->
        mailbox.answerMs = 500
        val look = async(Dispatchers.Default) { gmail.look(lastTry = true) }
        until { mailbox.connections == 1 }
        watch.value = GmailState.LOOKING
        assertEquals(End.DONE, withTimeout(2.seconds) { look.await() })
        until { mailbox.connections == 0 }

        mailbox.asked.clear()
        watch.value = GmailState.WATCHING
        assertEquals(End.DONE, gmail.look(lastTry = true))
        assertEquals(emptyList<String>(), mailbox.asked)
        assertNull("that is no failure", told())
    }

    @Test
    fun `a connection that drops is tried again, and told when that was the last try`() = looking { gmail ->
        mailbox.dropAfter = 0
        assertEquals(End.TRY_AGAIN, gmail.look(lastTry = false))
        assertNull(told())
        assertEquals(End.FAILED, gmail.look(lastTry = true))
        assertEquals("The connection to Gmail dropped while reading your alerts.", told())

        mailbox.dropAfter = null
        assertEquals(End.DONE, gmail.look(lastTry = false))
        assertEquals(90_000L, balance())
        assertNull(told())
    }

    @Test
    fun `a refused password is told at once`() = looking { gmail ->
        mailbox.refusal = FakeMailbox.WRONG_PASSWORD
        assertEquals(End.FAILED, gmail.look(lastTry = false))
        assertEquals(ImapProblem.WRONG_PASSWORD, told())
    }

    @Test
    fun `without a Gmail there is nothing to look at`() = looking(email = null) { gmail ->
        assertEquals(End.DONE, gmail.look(lastTry = false))
        assertEquals(emptyList<String>(), mailbox.asked)
    }
}
