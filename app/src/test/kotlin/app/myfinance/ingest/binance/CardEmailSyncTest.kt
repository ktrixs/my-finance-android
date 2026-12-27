package app.myfinance.ingest.binance

import android.app.Application
import app.myfinance.data.TestLedger
import app.myfinance.data.db.TransactionEntity
import app.myfinance.ingest.imap.AlertEmail
import app.myfinance.ingest.imap.FakeMailbox
import app.myfinance.ingest.imap.ImapAlertClient
import app.myfinance.ingest.imap.ReadEmails
import app.myfinance.insights.Analytics
import app.myfinance.insights.Categories
import app.myfinance.parser.BinanceCardEmail
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Binance's emails about card payments, from a small mail server to the month's spending. Shops and amounts are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class CardEmailSyncTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }
    private val settings get() = app.settings
    private val now = Instant.parse("2026-12-22T20:00:00Z")

    /** The day's prices, or null while there is no connection. */
    private var prices: Map<String, BigDecimal>? = mapOf("EURUSDT" to BigDecimal("1.17"))
    private val asked = ArrayList<String>()

    @Before
    fun connectGmail() = runBlocking {
        settings.setImapEmail(GMAIL)
        settings.setCardEmails(true)
    }

    @After
    fun close() = app.close()

    private fun check(mailbox: FakeMailbox, at: Instant = now): Boolean = runBlocking {
        val sync = CardEmailSync(
            settings, app.ingestor, app.analytics,
            { symbol, _ ->
                asked += symbol
                (prices ?: throw BinanceProblem("No connection to Binance. The app tries again later.", retry = true))[symbol]
            },
            app.db.transactions(), app.db.wallets(), app.budgets, app.widgets,
        )
        ImapAlertClient(mailbox.server).open(GMAIL, "app password").use { sync.check(it, at) }
    }

    private fun check(vararg emails: AlertEmail, at: Instant = now): Boolean = FakeMailbox(emails.toList()).use { check(it, at) }

    private fun rows(): List<TransactionEntity> = runBlocking { app.db.transactions().allActive() }

    private fun toReview() = runBlocking { app.db.reviewItems().all() }

    private fun current() = runBlocking { settings.current() }

    private fun email(text: String, at: String, what: String = "Transaction Successful", from: String = BinanceCardEmail.SENDER): AlertEmail {
        val paidAt = Instant.parse(at)
        return AlertEmail(
            from,
            "Binance Card - $what - ${TIME.format(paidAt)} (UTC)",
            "<html><body><p>Dear User,</p><p>$text</p><p>View Transactions</p></body></html>",
            paidAt.plusSeconds(20),
        )
    }

    private fun paid(amount: String, shop: String, at: String) =
        email("You&rsquo;ve paid $amount at $shop. If this wasn&rsquo;t you, please contact Customer Support right away.", at)

    private val trinket = paid("12.50 USD", "ZEBRA TRADING", "2026-12-05T16:20:45Z")

    @Test
    fun `nothing is read until you turn it on`() {
        runBlocking { settings.setCardEmails(false) }
        FakeMailbox(listOf(trinket)).use { mailbox ->
            assertFalse(check(mailbox))
            assertTrue(mailbox.sent.isEmpty())
        }
        assertTrue(rows().isEmpty())
        assertNull(current().cardEmailsLastMs)
    }

    @Test
    fun `a payment is on the Binance account once, and in the month's spending in RWF`() {
        runBlocking { settings.setUsdtRate(BigDecimal("1460")) }
        assertFalse(check(trinket, paid("20.00 EUR", "WWW.PORTAL.LAKESIDE.EDU", "2026-12-06T09:30:00Z")))
        val (euros, dollars) = rows()
        assertEquals(12_500_000L, dollars.amountMinor)
        assertEquals("USDT", dollars.currency)
        assertEquals("ZEBRA TRADING", dollars.counterparty)
        assertNull(dollars.description)
        assertEquals(Instant.parse("2026-12-05T16:20:45Z").toEpochMilli(), dollars.occurredAt)
        assertEquals(TxKind.EXPENSE, dollars.kind)
        assertEquals(Template.BINANCE_CARD_PAYMENT, dollars.template)
        assertEquals(SourceChannel.EMAIL, dollars.source)

        assertEquals(23_400_000L, euros.amountMinor)
        assertEquals("portal.lakeside.edu", euros.counterparty)
        assertEquals("Card payment of 20.00 EUR", euros.description)
        assertEquals("dollars need no price", listOf("EURUSDT"), asked)

        val book = runBlocking { app.analytics.snapshot() }
        assertEquals(setOf(Wallet.BINANCE), book.rows.map { it.wallet.type }.toSet())
        val month = Analytics.month(book.inRwf, YearMonth.of(2026, 12), "RWF", LocalDate.of(2026, 12, 22))
        // 12.50 and 23.40 USDT at 1,460.
        assertEquals(18_250L + 34_164L, month.spentMinor)
        assertEquals(month.spentMinor, month.fromBinanceMinor)
        assertEquals(34_164L, month.categories.single { it.category == Categories.EDUCATION }.amountMinor)

        // The next check reads the last days again.
        assertEquals(now.toEpochMilli(), current().cardEmailsLastMs)
        assertFalse(check(trinket, at = Instant.parse("2026-12-06T10:00:00Z")))
        assertEquals(2, rows().size)
    }

    @Test
    fun `francs go by your own rate, and wait in review without one`() {
        val lunch = paid("14,600 RWF", "BLUE LAKE CAFE", "2026-12-21T11:00:00Z")
        assertFalse(check(lunch))
        assertTrue(rows().isEmpty())
        assertEquals("The app has no price for RWF. Add what Binance took under Binance, Spent.", toReview().single().reason)
        assertTrue("Binance has no price for francs", asked.isEmpty())

        runBlocking { settings.setUsdtRate(BigDecimal("1460")) }
        check(paid("14,600 RWF", "KIVU GRILL", "2026-12-22T11:00:00Z"))
        assertEquals(10_000_000L, rows().single().amountMinor)
        assertEquals("Card payment of 14,600 RWF", rows().single().description)
    }

    @Test
    fun `what the app can't count waits in review once, also after you dismissed it`() {
        val unknown = paid("30,000 XYZ", "FAR AWAY SHOP", "2026-12-20T11:00:00Z")
        val changed = email("Your card was used for 5 dollars.", "2026-12-21T11:00:00Z")
        check(unknown, changed)
        assertTrue(rows().isEmpty())
        assertEquals(
            setOf("The app has no price for XYZ. Add what Binance took under Binance, Spent.", "The app couldn't read what was paid."),
            toReview().map { it.reason }.toSet(),
        )
        assertTrue(toReview().all { it.channel == SourceChannel.EMAIL && it.sender == BinanceCardEmail.SENDER })

        check(unknown, changed, at = now.plusSeconds(1_800))
        assertEquals(2, toReview().size)
        runBlocking { toReview().forEach { app.db.reviewItems().delete(it.id) } }
        check(unknown, changed, at = now.plusSeconds(3_600))
        assertTrue(toReview().isEmpty())
        assertNotNull("they stop nothing", current().cardEmailsLastMs)
        assertNull(current().cardEmailsError)
    }

    @Test
    fun `other emails are left alone, whoever they say they are from`() {
        FakeMailbox(
            listOf(
                email("Your payment of 12.50 USD at ZEBRA TRADING failed.", "2026-12-05T16:20:45Z", what = "Transaction Failed"),
                email("Your card balance is low.", "2026-12-05T18:00:00Z", what = "Low Card Balance"),
                paid("12.50 USD", "ZEBRA TRADING", "2026-12-05T16:20:45Z").copy(from = "someone@mail.example"),
                // Gmail would find this one too: the address has Binance's in it.
                paid("12.50 USD", "ZEBRA TRADING", "2026-12-05T16:20:45Z").copy(from = "x${BinanceCardEmail.SENDER}"),
            ),
        ).use { mailbox ->
            assertFalse(check(mailbox))
            assertEquals("only that one is downloaded", listOf(4), mailbox.sent)
        }
        assertTrue(rows().isEmpty())
        assertTrue(toReview().isEmpty())
    }

    private fun one(number: Int) = paid("$number.00 USD", "SHOP $number", "2026-12-${"%02d".format(1 + number / 2)}T${"%02d".format(8 + number % 2)}:00:00Z")

    @Test
    fun `after a connection that drops, the next check goes on from there`() {
        FakeMailbox((1..30).map(::one)).use { mailbox ->
            // Twenty are saved at a time.
            mailbox.dropAfter = 25
            assertTrue("trying again soon can help", check(mailbox))
            assertEquals(20, rows().size)
            assertNotNull(current().cardEmailsError)
            assertNull(current().cardEmailsLastMs)

            mailbox.dropAfter = null
            mailbox.sent.clear()
            assertFalse(check(mailbox))
            assertEquals(30, rows().size)
            assertTrue("not from the start: ${mailbox.sent}", mailbox.sent.min() > 10)
            assertNull(current().cardEmailsError)
            assertNull(current().cardEmailsReachedMs)
        }
    }

    @Test
    fun `without a connection for a price the check stops, and the next one counts it`() {
        val fees = paid("20.00 EUR", "LAKESIDE SCHOOL", "2026-12-06T09:30:00Z")
        val known = prices
        prices = null
        assertTrue(check(trinket, fees))
        assertEquals("what needs no price is saved", 1, rows().size)
        assertEquals("No connection to Binance. The app tries again later.", current().cardEmailsError)
        assertTrue("nothing is given up on", toReview().isEmpty())

        prices = known
        assertFalse(check(trinket, fees))
        assertEquals(2, rows().size)
        assertNull(current().cardEmailsError)
    }

    @Test
    fun `the switch belongs to the Gmail you turned it on for`() = runBlocking {
        settings.setImapEmail(GMAIL)
        assertTrue("the same one again", settings.current().cardEmails)
        settings.recordCardEmails(1_000, ReadEmails(1, setOf(501)))
        settings.setImapEmail("another@mail.example")
        assertFalse(settings.current().cardEmails)
        assertNull(settings.current().cardEmailsLastMs)
        assertEquals("another mailbox has other emails under these numbers", ReadEmails.NONE, settings.current().cardEmailsRead)

        settings.setCardEmails(true)
        settings.setImapEmail(null)
        assertFalse(settings.current().cardEmails)
    }

    private companion object {
        const val GMAIL = "jean@mail.example"
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC)
    }
}
