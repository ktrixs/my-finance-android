package app.myfinance.pay

import android.app.Application
import androidx.room.Room
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.LedgerRow
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.IngestOutcome
import app.myfinance.ingest.MessageIngestor
import app.myfinance.ingest.imap.SyncScheduler
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.insights.LoanStep
import app.myfinance.parser.ParserEngine
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.ui.TxText
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** From opening a code to MoMo's message about it, with made-up people, numbers and shops. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PaymentsRepositoryTest {
    private val context = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val settings = SettingsRepository(context)
    private val payments = PaymentsRepository(db, db.payees(), db.startedPayments(), db.transactions())
    private val analytics = AnalyticsRepository(
        db.transactions(), db.wallets(), db.categoryRules(), db.budgets(), db.loanSettlements(), db.plannedPayments(), settings, scope,
    )
    private val ingestor = MessageIngestor(
        db, ParserEngine.default(), settings, db.wallets(), db.transactions(), db.reviewItems(),
        BudgetWatcher(context, analytics, settings, scope), payments, SyncScheduler(context),
    ) { error("The widget has no part in this") }

    private val started = OffsetDateTime.parse("2026-12-21T18:30:00+02:00")

    @After
    fun close() {
        scope.cancel()
        db.close()
    }

    private suspend fun receive(text: String, at: OffsetDateTime = started.plusMinutes(1)): IngestOutcome =
        ingestor.ingest(RawMessage(SourceChannel.SMS, text, sender = "M-Money", receivedAt = at), checkBudgets = false)

    private fun sent(amount: Long, name: String, phone: String = "2507XXXXXXXX", time: String = "18:31:02") =
        "*165*S*$amount RWF transferred to $name ($phone) at 2026-12-21 $time .Fee: 100RWF. Balance: 7400RWF.Dial *182*1*3# and send money abroad *EN#"

    private fun eKash(amount: Long, name: String, bank: String) =
        "TransactionId: 32602282631 Your payment of $amount RWF to $name at $bank with token and ET Id: SUCCESSFUL at " +
            "2026-12-21T18:31:02.415+02:00.Fee: 20 RWF. Balance 10585 RWF."

    private fun shop(amount: Long, name: String) =
        "TxId:32602282632*S*Your payment of $amount RWF to $name was completed at 2026-12-21 18:31:02. Balance: 6200 RWF. Fee 0 RWF.*EN#"

    private suspend fun row(): LedgerRow = analytics.snapshot().rows.single()

    private suspend fun status(id: Long) = db.startedPayments().byId(id)!!.status

    @Test
    fun `money sent to a person is filed as you said, and they are remembered`() = runBlocking {
        val aline = KnownPayee(PayeeKind.NUMBER, "0780000001", given = "My sister")
        val id = payments.start(NewPayment(PayRoute.MOMO_NUMBER, aline, 5_000, Categories.GIFTS.key, " Birthday "), started)
        assertEquals(PaymentStatus.WAITING, status(id))

        receive(sent(5_000, "Aline U."))

        val paid = db.startedPayments().byId(id)!!
        val row = row()
        assertEquals(PaymentStatus.PAID, paid.status)
        assertEquals(row.id, paid.transactionId)
        assertEquals(Categories.GIFTS, row.categorized.category)
        assertEquals("Birthday", row.entity.note)
        assertEquals("the message had it masked", "250780000001", row.entity.counterpartyPhone)

        val saved = payments.saved.first().single()
        assertEquals(listOf("0780000001", "My sister", "Aline U.", null), listOf(saved.digits, saved.name, saved.momoName, saved.network))
        val offered = KnownPayees.people(analytics.snapshot().categorized, listOf(saved)).single()
        assertEquals("My sister", offered.name)
        assertEquals(listOf(5_000L), offered.lastAmounts)
    }

    @Test
    fun `the same message twice changes nothing more`() = runBlocking {
        val aline = KnownPayee(PayeeKind.NUMBER, "0780000001")
        payments.start(NewPayment(PayRoute.MOMO_NUMBER, aline, 5_000), started)
        val again = payments.start(NewPayment(PayRoute.MOMO_NUMBER, aline, 5_000), started.plusSeconds(40))
        receive(sent(5_000, "Aline U."))
        assertEquals(IngestOutcome.Duplicate, receive(sent(5_000, "Aline U.")))
        assertEquals("one message pays one of them", 1, listOf(again - 1, again).count { status(it) == PaymentStatus.PAID })
        assertNull(row().entity.categoryKey)
    }

    @Test
    fun `another amount typed in MTN's window still belongs to the payment, and is what counts`() = runBlocking {
        val aline = KnownPayee(PayeeKind.NUMBER, "0780000001", given = "My sister")
        val id = payments.start(NewPayment(PayRoute.MOMO_NUMBER, aline, 5_000, Categories.GIFTS.key), started)
        assertFalse(payments.wentThrough(id))
        receive(sent(50_000, "ALINE UWASE", phone = "250780000001"))
        assertTrue(payments.wentThrough(id))
        assertEquals("what you filled in stays, to show the difference", 5_000L, db.startedPayments().byId(id)!!.amountMinor)
        assertEquals(50_000L to Categories.GIFTS, row().let { it.entity.amountMinor to it.categorized.category })
    }

    @Test
    fun `money sent to an Airtel number is a payment to a person, not airtime`() = runBlocking {
        val sandrine = KnownPayee(PayeeKind.NUMBER, "0730000001")
        val id = payments.start(NewPayment(PayRoute.EKASH_NUMBER, sandrine, 20_000), started)
        receive(eKash(20_000, "SANDRINE UWERA", "AIRTEL"))
        assertEquals(PaymentStatus.PAID, status(id))
        assertEquals(Categories.SENT_PEOPLE, row().categorized.category)
        val offered = KnownPayees.people(analytics.snapshot().categorized, payments.saved.first()).single()
        assertEquals(listOf("Sandrine Uwera", "0730000001", Network.AIRTEL), listOf(offered.name, offered.digits, offered.network))
    }

    private fun bill(amount: Long, company: String, token: String = "", message: String = "- -. ") =
        "*162*TxId:29081636205*S*Your payment of $amount RWF to $company with token $token and ET Id: 8813 was completed at 2026-12-21 18:31:02. " +
            "Fee 0 RWF. Balance: 900 RWF . Message: $message*EN#"

    @Test
    fun `a meter is remembered from the start, and its electricity says whose it is`() = runBlocking {
        val home = KnownPayee(PayeeKind.METER, "12345678901", given = "Home")
        val id = payments.start(NewPayment(PayRoute.ELECTRICITY, home, 5_000), started)
        val saved = payments.saved.first().single()
        assertEquals("before anything is paid", listOf(PayeeKind.METER, "12345678901", "Home", null), listOf(saved.kind, saved.digits, saved.name, saved.lastUsedAt))

        receive(bill(5_000, "MTN Cash Power", "12345-67890-11111-22222", "- Electricity units: 27.9kwH."))
        assertEquals(PaymentStatus.PAID, status(id))
        val row = row()
        assertEquals(Categories.UTILITIES, row.categorized.category)
        assertEquals("Electricity units: 27.9kwH, meter 12345678901", row.entity.description)
        assertEquals("12345678901", PowerToken.of(row.entity.token, row.entity.description)?.meter)

        val used = KnownPayees.yours(PayeeKind.METER, payments.saved.first()).single()
        assertEquals("the company's name is no name for a meter", listOf("Home", null), listOf(used.name, used.momoName))
        assertNotNull(used.lastAt)
        payments.start(NewPayment(PayRoute.ELECTRICITY, KnownPayee(PayeeKind.METER, "12345678901", given = "My house"), 5_000), started.plusHours(3))
        assertEquals("called something else since", "My house", payments.saved.first().single().name)
    }

    @Test
    fun `airtime for someone else has their number, your own keeps nothing`() = runBlocking {
        payments.start(NewPayment(PayRoute.AIRTIME, KnownPayee(PayeeKind.LINE, "0780000001", given = "My sister"), 1_000), started)
        receive(bill(1_000, "Airtime"))
        val row = row()
        assertEquals("250780000001" to Categories.AIRTIME_DATA, row.entity.counterpartyPhone to row.categorized.category)
        assertEquals(listOf(PayeeKind.LINE, "0780000001", "My sister", null), payments.saved.first().single().let { listOf(it.kind, it.digits, it.name, it.momoName) })
        assertEquals("nobody you sent money to", emptyList<KnownPayee>(), KnownPayees.people(analytics.snapshot().categorized, payments.saved.first()))

        val own = payments.start(NewPayment(PayRoute.AIRTIME, KnownPayee(PayeeKind.LINE, OWN_LINE), 500), started.plusMinutes(20))
        receive(bill(500, "Airtime").replace("29081636205", "29081636206").replace("18:31:02", "18:51:02"), started.plusMinutes(21))
        assertEquals(PaymentStatus.PAID, status(own))
        assertEquals("still only my sister's", 1, payments.saved.first().size)
    }

    @Test
    fun `a bill that MTN says the amount of is known by its company`() = runBlocking {
        val id = payments.start(NewPayment(PayRoute.IREMBO, KnownPayee(PayeeKind.IREMBO, "880000000001"), AMOUNT_AT_MTN), started)
        receive(
            "*164*S*Y'ello, A transaction of 1500 RWF by IREMBO Ltd was completed at 2026-12-21 18:31:02. " +
                "Balance:900 RWF. Fee 0 RWF. FT Id: 29081636207. ET Id: 880000000001.*EN#",
        )
        assertEquals(PaymentStatus.PAID, status(id))
        val row = row()
        assertEquals(1_500L to Categories.TAXES_GOV, row.entity.amountMinor to row.categorized.category)
        assertEquals("Bill 880000000001", row.entity.description)
        assertEquals("another bill the next time", emptyList<SavedPayee>(), payments.saved.first())
    }

    @Test
    fun `a company the app has never read about is still the bill just paid`() = runBlocking {
        val card = KnownPayee(PayeeKind.TV, "20000000001")
        val id = payments.start(NewPayment(PayRoute.TV, card, AMOUNT_AT_MTN), started)
        receive(bill(12_000, "LAKESIDE DECODERS Ltd"))
        assertEquals(PaymentStatus.PAID, status(id))
        assertEquals("Card 20000000001", row().entity.description)
        assertEquals("the card is there the next time", "20000000001", KnownPayees.yours(PayeeKind.TV, payments.saved.first()).single().digits)
    }

    @Test
    fun `an eKash payment MoMo calls a bill gets the name it lacks`() = runBlocking {
        val sandrine = KnownPayee(PayeeKind.NUMBER, "0780000002", momoName = "SANDRINE UWERA", network = Network.AIRTEL)
        payments.start(NewPayment(PayRoute.EKASH_NUMBER, sandrine, 20_000), started)
        receive(
            "*162*TxId:29081636204*S*Your payment of 20000 RWF to eKash with token  and ET Id: 8812 was completed at 2026-12-21 18:31:02. " +
                "Fee 20 RWF. Balance: 900 RWF . Message: - -. *EN#",
        )
        val row = row()
        assertEquals("Sandrine Uwera", TxText.title(row))
        assertEquals(Categories.SENT_PEOPLE, row.categorized.category)
        assertEquals("it says MTN, you said Airtel", Network.AIRTEL, payments.saved.first().single().network)
    }

    @Test
    fun `money to your own bank account is a transfer, even when the app doesn't know your name`() = runBlocking {
        payments.saveYours(PayeeKind.BANK, "12345678002", "I&M Bank")
        val mine = KnownPayees.yours(PayeeKind.BANK, payments.saved.first()).single()
        val id = payments.start(NewPayment(PayRoute.EKASH_ACCOUNT, mine, 50_000), started)
        receive(eKash(50_000, "JEAN MUGISHA", "IMBANK"))
        assertEquals(PaymentStatus.PAID, status(id))
        val row = row()
        assertEquals(Categories.TRANSFERS, row.categorized.category)
        assertEquals(CategorySource.AUTO, row.categorized.source)
        assertEquals(TxKind.INTERNAL_TRANSFER, row.entity.kind)
        assertEquals(Wallet.IM_BANK, row.entity.counterpartyWallet)
        assertEquals("To your I&M", TxText.title(row))
        val account = payments.saved.first().single()
        assertEquals("I&M Bank" to "JEAN MUGISHA", account.name to account.momoName)
    }

    @Test
    fun `your own account at another bank reads as yours too`() = runBlocking {
        payments.saveYours(PayeeKind.BANK, "99990000111122", "Savings account")
        val mine = KnownPayees.yours(PayeeKind.BANK, payments.saved.first()).single()
        payments.start(NewPayment(PayRoute.EKASH_ACCOUNT, mine, 50_000), started)
        receive(eKash(50_000, "JEAN MUGISHA", "BANK OF KIGALI"))
        val row = row()
        assertEquals(Categories.TRANSFERS, row.categorized.category)
        assertEquals("To your own account", TxText.title(row))
        assertNull(row.entity.counterpartyWallet)
    }

    @Test
    fun `a shop's code is remembered with its name`() = runBlocking {
        val shop = KnownPayee(PayeeKind.SHOP, "05234")
        val id = payments.start(NewPayment(PayRoute.MOMO_PAY, shop, 1_200, Categories.GROCERIES.key), started)
        receive(shop(1_200, "KAMALIZA TRADING 05234"))
        assertEquals(PaymentStatus.PAID, status(id))
        assertEquals(Categories.GROCERIES, row().categorized.category)
        val offered = KnownPayees.shops(analytics.snapshot().categorized, payments.saved.first()).single()
        assertEquals("Kamaliza Trading" to "05234", offered.name to offered.digits)
    }

    @Test
    fun `a failed payment says so, and can still go through on another try`() = runBlocking {
        val shop = KnownPayee(PayeeKind.SHOP, "05234")
        val id = payments.start(NewPayment(PayRoute.MOMO_PAY, shop, 1_200), started)
        val failed = "*143*R*Y'ello, the transaction with amount 1200 RWF for KAMALIZA TRADING with message: failed at 2026-12-21 18:30:40 ." +
            "Please Contact MobileMoney HelpLine for Assistance.Thank you for using MTN MobileMoney.*EN#"
        receive(failed)
        assertEquals(PaymentStatus.FAILED, status(id))
        assertTrue(analytics.snapshot().rows.isEmpty())

        payments.startAgain(id, started.plusSeconds(50))
        assertEquals(PaymentStatus.WAITING, status(id))
        // The inbox is read once more now and then. What it says of the first try means nothing for the second.
        ingestor.ingestAll(listOf(RawMessage(SourceChannel.SMS, failed, sender = "M-Money", receivedAt = started.plusMinutes(1))), again = true)
        assertEquals(PaymentStatus.WAITING, status(id))
        receive(shop(1_200, "KAMALIZA TRADING 05234"))
        assertEquals(PaymentStatus.PAID, status(id))
        payments.drop(id)
        assertEquals("paid stays paid", PaymentStatus.PAID, status(id))
    }

    @Test
    fun `paying back a friend closes the loan, whatever their number is registered as`() = runBlocking {
        val patrick = KnownPayee(PayeeKind.NUMBER, "0780000003", given = "Patrick Nshuti")
        payments.start(NewPayment(PayRoute.MOMO_NUMBER, patrick, 5_000, Categories.LOANS.key, loanWith = "Patrick Nshuti"), started)
        receive(sent(5_000, "Odette M."))
        val ledger = analytics.snapshot()
        assertEquals("Patrick Nshuti", ledger.loans.accounts.single().name)
        assertEquals(LoanStep.LENT, ledger.loans.accounts.single().entries.single().step)
    }

    @Test
    fun `a payment made without the app, or long after, is left alone`() = runBlocking {
        val aline = KnownPayee(PayeeKind.NUMBER, "0780000001", given = "My sister")
        val id = payments.start(NewPayment(PayRoute.MOMO_NUMBER, aline, 5_000, Categories.GIFTS.key), started)
        receive(sent(4_000, "Olivier M.", time = "18:32:00"))
        receive(sent(5_000, "Olivier M.", time = "19:10:00"))
        receive(sent(5_000, "Olivier M.", phone = "*********777", time = "18:33:00"))
        assertEquals(PaymentStatus.WAITING, status(id))
        assertTrue(analytics.snapshot().rows.none { it.entity.categoryKey != null || it.entity.note != null })
        assertTrue(payments.saved.first().isEmpty())
    }
}
