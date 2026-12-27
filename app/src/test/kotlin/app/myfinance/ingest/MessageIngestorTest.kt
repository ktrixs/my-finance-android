package app.myfinance.ingest

import android.app.Application
import androidx.room.Room
import androidx.room.withTransaction
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.WalletDao
import app.myfinance.data.db.WalletEntity
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.imap.SyncScheduler
import app.myfinance.parser.ParserEngine
import app.myfinance.parser.Wallet
import app.myfinance.pay.PaymentsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MessageIngestorTest {
    private val context = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

    @After
    fun close() {
        scope.cancel()
        db.close()
    }

    private fun ingestor(wallets: WalletDao): MessageIngestor {
        val settings = SettingsRepository(context)
        val analytics = AnalyticsRepository(
            db.transactions(), db.wallets(), db.categoryRules(), db.budgets(), db.loanSettlements(), db.plannedPayments(), settings, scope,
        )
        val budgets = BudgetWatcher(context, analytics, settings, scope)
        val payments = PaymentsRepository(db, db.payees(), db.startedPayments(), db.transactions())
        return MessageIngestor(
            db, ParserEngine.default(), settings, wallets, db.transactions(), db.reviewItems(), budgets, payments, SyncScheduler(context),
        ) { error("The widget has no part in this") }
    }

    @Test
    fun `a message that comes in during the first import doesn't freeze it`() = runBlocking {
        val importing = CompletableDeferred<Unit>()
        val looked = CompletableDeferred<Unit>()
        // The message finds no wallet yet, and is about to add one when the import starts writing.
        val message = ingestor(
            object : WalletDao by db.wallets() {
                override suspend fun find(type: Wallet, currency: String): WalletEntity? {
                    if (looked.isCompleted) return db.wallets().find(type, currency)
                    return db.wallets().find(type, currency).also {
                        looked.complete(Unit)
                        importing.await()
                    }
                }
            },
        )
        val both = listOf(
            scope.async { message.walletId(Wallet.MOMO, "RWF") },
            scope.async {
                looked.await()
                db.withTransaction {
                    importing.complete(Unit)
                    message.walletId(Wallet.MOMO, "rwf")
                }
            },
        )
        val ids = withTimeoutOrNull(10_000) { both.awaitAll() }
        assertNotNull("the message and the import are waiting for each other", ids)

        val saved = db.wallets().all().single().id
        assertEquals("both get the one wallet there is", listOf(saved, saved), ids)
    }
}
