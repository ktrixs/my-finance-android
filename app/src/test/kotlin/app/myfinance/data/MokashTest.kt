package app.myfinance.data

import android.app.Application
import androidx.room.Room
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.IngestOutcome
import app.myfinance.ingest.MessageIngestor
import app.myfinance.ingest.imap.SyncScheduler
import app.myfinance.insights.Analytics
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorizerSettings
import app.myfinance.parser.ParserEngine
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Wallet
import app.myfinance.pay.PaymentsRepository
import app.myfinance.ui.TxText
import app.myfinance.ui.activity.ActivityStateBuilder
import app.myfinance.ui.activity.FlowFilter
import app.myfinance.ui.activity.WalletFilter
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeStateBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneOffset

/** Savings on MoKash, from MoMo's and MoKash's messages about them to the figures on screen. All made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MokashTest {
    private val context = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val today = LocalDate.of(2026, 12, 24)
    private val december = YearMonth.from(today)

    private val settings = SettingsRepository(context)
    private val analytics = AnalyticsRepository(
        db.transactions(), db.wallets(), db.categoryRules(), db.budgets(), db.loanSettlements(), db.plannedPayments(), settings, scope,
    )
    private val budgets = BudgetWatcher(context, analytics, settings, scope)
    private val ingestor = MessageIngestor(
        db, ParserEngine.default(), settings, db.wallets(), db.transactions(), db.reviewItems(), budgets,
        PaymentsRepository(db, db.payees(), db.startedPayments(), db.transactions()), SyncScheduler(context),
    ) { error("The widget has no part in this") }
    private val repository = LedgerRepository(db.wallets(), db.transactions(), ingestor, budgets)

    @After
    fun close() {
        scope.cancel()
        db.close()
    }

    private suspend fun sms(sender: String, at: String, body: String): IngestOutcome =
        ingestor.ingest(RawMessage(SourceChannel.SMS, body, sender, receivedAt = OffsetDateTime.parse("$at+02:00")), checkBudgets = false)

    private suspend fun save(day: String, time: String, amount: Int, momo: Int, mokash: Int, reference: Long): IngestOutcome {
        sms(
            "M-Money", "${day}T$time",
            "*164*S*Y'ello, A transaction of $amount RWF by Mokash Savings Account was completed at $day $time. " +
                "Balance:$momo RWF. Fee 0 RWF. FT Id: $reference. ET Id: 7000000001.*EN#",
        )
        // MoKash's own message follows a few seconds later.
        return sms("MoKash", LocalDateTime.parse("${day}T$time").plusSeconds(4).toString(), saved(amount, mokash, reference))
    }

    private fun saved(amount: Int, balance: Int, reference: Long) =
        "Y'ello. Umaze kubitsa RWF $amount kuri Mokash kuva kuri konti yawe ya Mobile Money. Ubu ufite RWF $balance kuri Mokash.Ref $reference"

    private suspend fun december(): Ledger {
        save("2026-12-02", "09:15:20", amount = 10_000, momo = 60_000, mokash = 12_000, reference = 32_800_000_001)
        sms(
            "MoKash", "2026-12-05T08:00:00",
            "Mukiliya mwiza, twishimiye kubamenyesha ko kwizigamira kuri MoKash biguhesha inyungu. Uhawe inyungu ya RWF 40. " +
                "Ubwizigamire bwawe ni RWF 12,040. Komeza kwizigamira tukungukire.",
        )
        // 4,000 comes back out: MoMo says it received it from the user, MoKash that it sent it.
        sms(
            "MoKash", "2026-12-10T18:01:10",
            "Y'ello. Umaze kohereza RWF 4000 kuva kuri konti Mokash tariki 10/12/2026 saa 6:01 PM. Mokash ifiteho amafaranga RWF 8,040. Ref 32800000002",
        )
        sms(
            "M-Money", "2026-12-10T18:01:08",
            "You have received 4000 RWF from SAMPLE OWNER (*********123) at 2026-12-10 18:01:05 . Balance:64000 RWF. FT Id: 32800000002.",
        )
        return AnalyticsRepository.build(
            db.transactions().allActive(), db.wallets().all(), emptyList(),
            settings = CategorizerSettings(ownerNames = listOf("Sample Owner")), today = today,
        )
    }

    @Test
    fun `what is saved is part of the total but not of what can be spent`() = runBlocking {
        val ledger = december()
        val summaries = repository.walletSummaries.first()
        val home = HomeStateBuilder.build(summaries, ledger, emptyList(), 0, today, zone = ZoneOffset.ofHours(2), bank = BankLink.NONE)
        assertEquals(listOf(Wallet.MOMO, Wallet.MOKASH), home.wallets.map { it.type })
        assertEquals(listOf("MoMo", "MoKash"), home.wallets.map { it.name })
        assertEquals(listOf(64_000L, 8_040L), home.wallets.map { it.amountMinor })
        assertEquals(listOf(89, 11), home.wallets.map { it.sharePercent })
        assertEquals(72_040L, home.totalMinor)
        assertTrue(home.totalNote, home.totalNote.startsWith("MoMo + MoKash"))
        assertEquals(72_040L, home.trend.last())
        assertEquals(64_000L, home.safe?.availableMinor)
    }

    @Test
    fun `saving is not spending, and taking it out is not income`() = runBlocking {
        val ledger = december()
        val month = Analytics.month(ledger.categorized, december, "RWF", today)
        assertEquals(0L, month.spentMinor)
        // Only the interest was earned.
        assertEquals(40L, month.incomeMinor)
        assertEquals(6_000L, Analytics.savedBetween(ledger.categorized, december.atDay(1), december.atEndOfMonth(), "RWF"))
        val rows = ledger.rows.sortedBy { it.entity.occurredAt }
        assertEquals(
            listOf("To your MoKash", "From your MoMo", "Interest on your savings", "From your MoKash", "To your MoMo"),
            rows.map(TxText::title),
        )
        assertEquals(
            listOf(Categories.SAVINGS, Categories.TRANSFERS, Categories.OTHER_INCOME, Categories.SAVINGS, Categories.TRANSFERS),
            rows.map { it.categorized.category },
        )
        assertEquals("MoKash SMS", TxText.source(rows[1].entity.source, rows[1].wallet.type))
    }

    @Test
    fun `a message read twice is saved once, and MoKash's notices are not saved`() = runBlocking {
        assertTrue(save("2026-12-02", "09:15:20", 10_000, momo = 60_000, mokash = 12_000, reference = 32_800_000_001) is IngestOutcome.Saved)
        assertEquals(IngestOutcome.Duplicate, sms("MoKash", "2026-12-02T09:15:44", saved(10_000, 12_000, 32_800_000_001)))
        assertTrue(sms("MoKash", "2026-12-03T10:00:00", "Y'ello. Amafaranga ya Mokash ufite ni RWF, 12000 ya tariki 03/12/2026.") is IngestOutcome.Skipped)
        assertEquals(2, db.transactions().allActive().size)
    }

    @Test
    fun `Activity can show MoKash alone, once it is one of your accounts`() = runBlocking {
        val ledger = december()
        val wallets = db.wallets().all()
        val state = ActivityStateBuilder.build(ledger, wallets, "", WalletFilter.MOKASH, FlowFilter.ALL, today)
        assertEquals(listOf(WalletFilter.ALL, WalletFilter.MOMO, WalletFilter.MOKASH), state.walletFilters)
        assertEquals(3, state.count)

        repository.setWalletShown(Wallet.MOKASH, false)
        assertNull(repository.walletSummaries.first().firstOrNull { it.wallet.type == Wallet.MOKASH })
        val hidden = ActivityStateBuilder.build(ledger, db.wallets().all(), "", WalletFilter.MOKASH, FlowFilter.ALL, today)
        assertEquals(WalletFilter.ALL, hidden.wallet)
    }

    @Test
    fun `what MoKash lends and gets back is neither income nor spending`() = runBlocking {
        sms(
            "M-Money", "2026-12-03T10:00:05",
            "You have received 5000 RWF from Mokash Loan Account (*********321) at 2026-12-03 10:00:00 . Message from sender: receivermessage. " +
                "Balance:8000 RWF. FT Id: 32800000011.",
        )
        sms(
            "M-Money", "2026-12-20T10:00:05",
            "*164*S*Y'ello, A transaction of 5450 RWF by Mokash Loan Account was completed at 2026-12-20 10:00:00. Balance:2550 RWF. " +
                "Fee 0 RWF. FT Id: 32800000012. ET Id: loan repayment.*EN#",
        )
        val ledger = december()
        val month = Analytics.month(ledger.categorized, december, "RWF", today)
        assertEquals(0L, month.spentMinor)
        assertEquals(40L, month.incomeMinor)
        assertEquals(
            listOf("Loan from MoKash", "MoKash loan paid back"),
            ledger.rows.filter { it.entity.counterparty == "Mokash Loan Account" }.sortedBy { it.entity.occurredAt }.map(TxText::title),
        )
        assertTrue(ledger.loans.accounts.isEmpty())
    }
}
