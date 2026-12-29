package app.myfinance.ingest.imap

import android.app.Application
import app.myfinance.data.TestLedger
import app.myfinance.data.settings.AppSettings
import app.myfinance.parser.BinanceCardEmail
import app.myfinance.parser.Wallet
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Keeping up with a small mail server while the app is open. Names, references and amounts are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class GmailWatchTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }
    private val inFront = MutableStateFlow(false)
    private val network = MutableStateFlow<Any?>("Wi-Fi")
    private val left = CopyOnWriteArrayList<Boolean>()

    @After
    fun close() = app.close()

    /** Runs [block] beside a watch on [mailbox] that has the times of [pace]. */
    private fun watching(
        mailbox: FakeMailbox,
        email: String? = GMAIL,
        pace: GmailWatch.Pace = GmailWatch.Pace(look = 1.minutes, lookAgain = 50.milliseconds, retry = listOf(10.milliseconds)),
        block: suspend CoroutineScope.(GmailWatch) -> Unit,
    ) = mailbox.use {
        runBlocking {
            app.settings.setImapEmail(email)
            val watch = GmailWatch(app.settings, { "app password" }, app.alerts(mailbox), app.cardEmails, network, { left += it }, pace)
            val job = launch(Dispatchers.Default) { watch.follow(inFront) }
            try {
                block(watch)
            } finally {
                job.cancelAndJoin()
            }
        }
    }

    private suspend fun GmailWatch.gets(to: GmailState) = withTimeout(10.seconds) { state.first { it == to } }

    private suspend fun balanceIs(minor: Long, within: Duration = 10.seconds) = withTimeout(within) {
        app.ledger.walletSummaries.first { all -> all.any { it.wallet.type == Wallet.IM_BANK && it.balanceMinor == minor } }
    }

    private suspend fun until(what: () -> Boolean) = withTimeout(10.seconds) { while (!what()) delay(10) }

    private suspend fun now(): AppSettings = app.settings.current()

    /** The [number]th alert, one a minute: it leaves [balance]. */
    private fun alert(number: Int, balance: String) =
        BankAlerts.debit(220_000 + number, "1,000", balance, Instant.now().minusSeconds(3_600L - 60 * number))

    private val lunch = AlertEmail("friend@mail.example", "Lunch?", "At one", Instant.now())

    @Test
    fun `opening the app reads what is new, and every time you come back`() = watching(FakeMailbox(listOf(alert(1, "90,000")))) { watch ->
        delay(100)
        assertEquals(GmailState.OFF, watch.state.value)
        inFront.value = true
        balanceIs(90_000)
        watch.gets(GmailState.WATCHING)
        inFront.value = false
        watch.gets(GmailState.OFF)
    }

    @Test
    fun `an alert that comes in while the app is open shows by itself`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        watching(mailbox) { watch ->
            inFront.value = true
            watch.gets(GmailState.WATCHING)
            mailbox.asked.clear()
            mailbox.deliver(alert(2, "80,000"))
            balanceIs(80_000, within = 5.seconds)

            mailbox.sent.clear()
            mailbox.deliver(lunch)
            mailbox.deliver(alert(3, "70,000"))
            balanceIs(70_000, within = 5.seconds)
            assertEquals("no other email is ever fetched", listOf(4), mailbox.sent)
            assertEquals("over the same connection", 0, mailbox.signIns)
            assertEquals(GmailState.WATCHING, watch.state.value)
        }
    }

    @Test
    fun `an alert that the search doesn't find yet is looked for again soon`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        mailbox.searchesBehind = 2
        watching(mailbox) { watch ->
            inFront.value = true
            watch.gets(GmailState.WATCHING)
            mailbox.deliver(alert(2, "80,000"))
            balanceIs(80_000, within = 5.seconds)
        }
    }

    @Test
    fun `a mailbox that says nothing by itself is asked now and then`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        mailbox.tells = false
        watching(mailbox, pace = GmailWatch.Pace(look = 200.milliseconds)) { watch ->
            inFront.value = true
            watch.gets(GmailState.WATCHING)
            mailbox.deliver(alert(2, "80,000"))
            balanceIs(80_000, within = 5.seconds)
        }
    }

    @Test
    fun `asked to look, it says so once everything there is has been read`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        // It would hear of nothing by itself before a minute is over.
        mailbox.tells = false
        mailbox.answerMs = 20
        watching(mailbox) { watch ->
            inFront.value = true
            watch.gets(GmailState.WATCHING)
            mailbox.deliver(alert(2, "80,000"))
            assertTrue(watch.look())
            balanceIs(80_000, within = 1.seconds)
        }
    }

    @Test
    fun `asked to look where it can't, it says that as well`() {
        val soon = GmailWatch.Pace(look = 1.minutes, retry = listOf(10.milliseconds), starts = 200.milliseconds)
        watching(FakeMailbox(listOf(alert(1, "90,000"))), pace = soon) { watch ->
            inFront.value = true
            watch.gets(GmailState.WATCHING)
            network.value = null
            watch.gets(GmailState.OFFLINE)
            assertFalse(watch.look())
        }
    }

    @Test
    fun `leaving the app hangs up, and says whether it was still reading`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        watching(mailbox) { watch ->
            inFront.value = true
            watch.gets(GmailState.WATCHING)
            inFront.value = false
            until { mailbox.connections == 0 }
            until { left == listOf(false) }

            mailbox.answerMs = 500
            inFront.value = true
            watch.gets(GmailState.LOOKING)
            until { mailbox.connections == 1 }
            inFront.value = false
            until { mailbox.connections == 0 }
            until { left == listOf(false, true) }
            assertNull("that is no failure", now().imapLastError)
        }
    }

    @Test
    fun `a connection that drops is made again, with what came in meanwhile`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        watching(mailbox) { watch ->
            inFront.value = true
            watch.gets(GmailState.WATCHING)
            mailbox.refusal = "[UNAVAILABLE] Temporary System Error"
            mailbox.hangUp()
            until { mailbox.signIns == 2 }
            mailbox.deliver(alert(2, "80,000"))
            mailbox.refusal = null
            balanceIs(80_000)
            watch.gets(GmailState.WATCHING)
            assertNull("nothing to tell once it works again", now().imapLastError)
        }
    }

    @Test
    fun `Gmail that stays away is told after a few tries`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        mailbox.refusal = "[UNAVAILABLE] Temporary System Error"
        watching(mailbox) { watch ->
            inFront.value = true
            watch.gets(GmailState.OFFLINE)
            assertEquals("Could not reach Gmail.", now().imapLastError)
            mailbox.refusal = null
            watch.gets(GmailState.WATCHING)
            assertNull(now().imapLastError)
        }
    }

    @Test
    fun `without a network it waits for one`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        network.value = null
        watching(mailbox) { watch ->
            inFront.value = true
            watch.gets(GmailState.OFFLINE)
            delay(200)
            assertEquals(0, mailbox.signIns)
            assertNull(now().imapLastError)

            network.value = "Wi-Fi"
            watch.gets(GmailState.WATCHING)
            // From Wi-Fi to mobile data: the old connection is of no use any more.
            network.value = "Mobile data"
            until { mailbox.signIns == 2 && mailbox.connections == 1 }
            watch.gets(GmailState.WATCHING)
        }
    }

    @Test
    fun `a refused password is told at once, and tried again only when you ask`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        mailbox.refusal = FakeMailbox.WRONG_PASSWORD
        watching(mailbox) { watch ->
            inFront.value = true
            until { mailbox.signIns == 1 }
            withTimeout(5.seconds) { app.settings.settings.first { it.imapLastError == ImapProblem.WRONG_PASSWORD } }
            watch.gets(GmailState.OFF)
            delay(200)
            assertEquals(1, mailbox.signIns)

            mailbox.refusal = null
            watch.lookNow()
            balanceIs(90_000)
            watch.gets(GmailState.WATCHING)
            assertNull(now().imapLastError)
        }
    }

    @Test
    fun `reading all again starts at once`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        watching(mailbox) { watch ->
            inFront.value = true
            watch.gets(GmailState.WATCHING)
            mailbox.sent.clear()
            app.settings.rereadAllAlerts()
            watch.lookNow()
            until { mailbox.sent == listOf(1) }
            watch.gets(GmailState.WATCHING)
        }
    }

    @Test
    fun `it begins as soon as Gmail is connected, and ends when you disconnect it`() {
        val mailbox = FakeMailbox(listOf(alert(1, "90,000")))
        watching(mailbox, email = null) { watch ->
            inFront.value = true
            delay(100)
            assertEquals(GmailState.OFF, watch.state.value)
            app.settings.setImapEmail(GMAIL)
            balanceIs(90_000)
            app.settings.setImapEmail(null)
            until { mailbox.connections == 0 }
            watch.gets(GmailState.OFF)
        }
    }

    @Test
    fun `Binance's card emails are read over the same connection once you turned them on`() {
        val payment = { shop: String ->
            AlertEmail(
                BinanceCardEmail.SENDER, "Binance Card - Transaction Successful - 2026-12-22 16:20:45 (UTC)",
                "<html><body><p>You&rsquo;ve paid 12.50 USD at $shop. If this wasn&rsquo;t you, please contact Customer Support right away.</p></body></html>",
                Instant.now(),
            )
        }
        val mailbox = FakeMailbox(listOf(alert(1, "90,000"), payment("ZEBRA TRADING")))
        watching(mailbox) { watch ->
            app.settings.setCardEmails(true)
            val shops = { runBlocking { app.db.transactions().allActive() }.map { it.counterparty } }
            inFront.value = true
            until { "ZEBRA TRADING" in shops() }
            watch.gets(GmailState.WATCHING)
            mailbox.deliver(payment("KIVU GRILL").copy(subject = "Binance Card - Transaction Successful - 2026-12-22 18:20:45 (UTC)"))
            until { "KIVU GRILL" in shops() }
            assertTrue(shops().size == 3 && mailbox.signIns == 1)
        }
    }

    private companion object {
        const val GMAIL = "jean@mail.example"
    }
}
