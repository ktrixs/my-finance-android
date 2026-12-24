package app.myfinance.ingest.imap

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.TxStatus
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.MessageIngestor
import app.myfinance.parser.ParserEngine
import app.myfinance.pay.PaymentsRepository
import app.myfinance.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** A Gmail check against a small mail server, with made-up names, references and amounts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class GmailSyncTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val settings by lazy {
        SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "settings.preferences_pb") })
    }
    private val template = requireNotNull(javaClass.getResource("/fixtures/imbank/alert_layout_2026_12.html")).readText()
    private val now = Instant.parse("2026-12-22T20:00:00Z")

    @After
    fun close() {
        scope.cancel()
        db.close()
    }

    private val ingestor by lazy {
        val analytics = AnalyticsRepository(
            db.transactions(), db.wallets(), db.categoryRules(), db.budgets(), db.loanSettlements(), db.plannedPayments(), settings, scope,
        )
        val budgets = BudgetWatcher(context, analytics, settings, scope)
        lateinit var widgets: WidgetUpdater
        val ingestor = MessageIngestor(
            db, ParserEngine.default(), settings, db.wallets(), db.transactions(), db.reviewItems(), budgets,
            PaymentsRepository(db, db.payees(), db.startedPayments(), db.transactions()),
        ) { widgets }
        val ledger = LedgerRepository(db.wallets(), db.transactions(), ingestor, budgets)
        val binance = BinanceRepository(analytics, db.balanceChecks(), db.transactions(), ledger, settings, scope)
        widgets = WidgetUpdater(context, ledger, analytics, binance, settings, scope)
        ingestor
    }

    private fun sync(mailbox: FakeMailbox) = GmailSync(settings, ImapAlertClient(mailbox.server), ingestor)

    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    private fun alert(number: Int, amount: String, balance: String, sentAt: Instant, payee: String = "ALICE UWASE"): AlertEmail {
        val body = mapOf(
            "BANNER" to "Debit", "GREETING_NAME" to "MUGISHA JEAN", "ACCOUNT" to "1234*****56",
            "REFERENCE" to "2010 / 0$number", "BRANCH" to "KIGALI HQ", "DESCRIPTION" to "MB EKASH TO $payee PDF",
            "AMOUNT" to amount, "CURRENCY" to "RWF", "VALUE_DATE" to "22-12-2026",
            "AS_AT" to clock.format(sentAt.atOffset(ZoneOffset.ofHours(2))), "BALANCE" to balance,
        ).entries.fold(template) { acc, (k, v) -> acc.replace("{{$k}}", v) }
        return FakeMailbox.alert(sentAt, "IMBank RW Transaction Alert [Debit: $amount RWF]", body)
    }

    private fun alerts(count: Int) =
        (1..count).map { alert(220_500 + it, "${it},000", "${500 - it},000", now.minusSeconds(3_600L * 24 * (count - it) + 40)) }

    @Test
    fun `every alert is read in full, once`() = runBlocking {
        FakeMailbox(alerts(3)).use { mailbox ->
            val first = sync(mailbox).run("jean@mail.example", "app password", now)
            assertEquals(3, first.saved)
            val rows = db.transactions().everything()
            assertEquals(listOf(1_000L, 2_000L, 3_000L), rows.map { it.amountMinor }.sorted())
            assertTrue(rows.all { it.counterparty == "ALICE UWASE" && it.balanceAfterMinor != null })
            assertTrue(settings.current().alertsUpToDate)
            assertEquals(now.toEpochMilli(), settings.current().imapLastSyncMs)

            val second = sync(mailbox).run("jean@mail.example", "app password", now.plusSeconds(1_800))
            assertEquals(0, second.saved)
            assertEquals(3, db.transactions().count())
        }
    }

    @Test
    fun `a connection that drops saves nothing by halves, and the next check goes on from there`() = runBlocking {
        FakeMailbox(alerts(50)).use { mailbox ->
            // The first 20 alerts are saved together; the connection goes away in the middle of the second lot.
            mailbox.dropAfter = 27
            assertThrows(ImapProblem.Dropped::class.java) { runBlocking { sync(mailbox).run("jean@mail.example", "app password", now) } }
            assertEquals(20, db.transactions().count())
            assertTrue(db.transactions().everything().all { it.externalId != null })
            assertNull("the check didn't get to the end", settings.current().imapLastSyncMs)
            assertFalse(settings.current().alertsUpToDate)

            mailbox.dropAfter = null
            mailbox.sent.clear()
            sync(mailbox).run("jean@mail.example", "app password", now.plusSeconds(60))
            // From two days before the 20th alert, not from the start.
            assertEquals((18..50).toList(), mailbox.sent.sorted())
            assertEquals(50, db.transactions().count())
            assertTrue(db.transactions().everything().all { it.externalId != null && it.status == TxStatus.ACTIVE })
            assertNull(settings.current().imapReachedMs)
        }
    }

    @Test
    fun `an email that really is empty is saved from its subject, once, until its details come`() = runBlocking {
        val full = alert(220_501, "15,000", "120,000", now.minusSeconds(7_200))
        FakeMailbox(listOf(full.copy(body = ""))).use { mailbox ->
            assertEquals(1, sync(mailbox).run("jean@mail.example", "app password", now).saved)
            assertEquals(0, sync(mailbox).run("jean@mail.example", "app password", now.plusSeconds(1_800)).saved)
        }
        FakeMailbox(listOf(full)).use { mailbox ->
            assertEquals(1, sync(mailbox).run("jean@mail.example", "app password", now.plusSeconds(3_600)).completed)
        }
        val row = db.transactions().everything().single()
        assertEquals("ALICE UWASE", row.counterparty)
        assertEquals(120_000L, row.balanceAfterMinor)
    }

    /** What 0.5.3 left on a phone after a dropped connection: each payment, and a copy of it without a payee. */
    @Test
    fun `after the update, payments saved twice are read again and left once`() = runBlocking {
        val payments = alerts(6)
        FakeMailbox(payments).use { sync(it).run("jean@mail.example", "app password", now) }
        val byHand = db.transactions().everything().first { it.amountMinor == 2_000L }
        for (row in db.transactions().everything()) {
            val email = payments.single { it.subject!!.contains(" ${row.amountMinor / 1_000},000 ") }
            db.transactions().insert(
                row.copy(
                    id = 0, counterparty = null, description = null, externalId = null, balanceAfterMinor = null, valueDate = null,
                    occurredAt = email.sentAt.toEpochMilli(), dedupKey = "IM_BANK:h:${row.id}",
                    categoryKey = if (row.id == byHand.id) "groceries" else null,
                ),
            )
        }
        assertEquals(12, db.transactions().allActive().size)
        settings.rereadAllAlerts() // As after an update from 0.5.3.

        FakeMailbox(payments).use { mailbox ->
            val summary = sync(mailbox).run("jean@mail.example", "app password", now.plusSeconds(1_800))
            assertEquals(6, summary.merged)
            assertEquals(0, summary.saved)
            assertEquals(6, settings.current().imapLastMerged)
        }
        val left = db.transactions().allActive()
        assertEquals(listOf(1_000L, 2_000L, 3_000L, 4_000L, 5_000L, 6_000L), left.map { it.amountMinor }.sorted())
        assertTrue(left.all { it.counterparty == "ALICE UWASE" })
        assertEquals("groceries", left.single { it.id == byHand.id }.categoryKey)
    }
}
