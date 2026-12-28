package app.myfinance.data

import android.app.Application
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.example.FirstDay
import app.myfinance.ingest.MessageIngestor
import app.myfinance.ingest.binance.CardEmailSync
import app.myfinance.ingest.imap.FakeMailbox
import app.myfinance.ingest.imap.GmailSync
import app.myfinance.ingest.imap.ImapAlertClient
import app.myfinance.ingest.imap.SyncScheduler
import app.myfinance.parser.ParserEngine
import app.myfinance.pay.PaymentsRepository
import app.myfinance.reminders.PaymentQuestions
import app.myfinance.ui.InFront
import app.myfinance.ui.home.HomeNow
import app.myfinance.ui.pay.PayBook
import app.myfinance.widget.WidgetUpdater
import java.io.Closeable
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.job
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * The app's own ledger with nothing in it yet: the database in memory, settings in [folder], and what reads and saves
 * them put together as the app does. One for each test, closed after it.
 */
class TestLedger(folder: File, context: Application = RuntimeEnvironment.getApplication()) : Closeable {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

    /** Its own file: the app's is made once for all tests, in a folder that goes with the first of them. */
    val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { File(folder, "settings.preferences_pb") })
    val analytics = AnalyticsRepository(
        db.transactions(), db.wallets(), db.categoryRules(), db.budgets(), db.loanSettlements(), db.plannedPayments(), settings, scope,
    )
    val budgets = BudgetWatcher(context, analytics, settings, scope)
    val payments = PaymentsRepository(db, db.payees(), db.startedPayments(), db.transactions())
    val ingestor: MessageIngestor = MessageIngestor(
        db, ParserEngine.default(), settings, db.wallets(), db.transactions(), db.reviewItems(), budgets, payments, SyncScheduler(context),
    ) { widgets }
    val ledger = LedgerRepository(db.wallets(), db.transactions(), ingestor, budgets)
    val binance = BinanceRepository(analytics, db.balanceChecks(), db.transactions(), ledger, settings, scope)
    val payBook = PayBook(analytics, ledger, binance, payments, settings, scope)
    val home = HomeNow(ledger, analytics, binance, settings)
    val firstDay = FirstDay(analytics, ledger, binance, settings)
    val widgets: WidgetUpdater by lazy { WidgetUpdater(context, home, settings, scope) }
    val inFront = InFront()
    val questions by lazy { PaymentQuestions(context, analytics, settings, home, widgets, inFront, scope) }

    /** Reads Binance's emails about card payments, with no rates for other currencies than its own. */
    val cardEmails by lazy {
        CardEmailSync(settings, ingestor, analytics, { _, _ -> null }, db.transactions(), db.wallets(), budgets, widgets)
    }

    /** Reads I&M's alerts in [mailbox]. */
    fun alerts(mailbox: FakeMailbox) = GmailSync(settings, ImapAlertClient(mailbox.server), ingestor)

    /**
     * What still reads or saves something ends first: nothing may ask for more once the database is closed. Some of it takes
     * the main thread to end, which is this one, so that goes on meanwhile.
     */
    override fun close() {
        val job = scope.coroutineContext.job
        job.cancel()
        while (!job.isCompleted) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(1)
        }
        db.close()
    }
}
