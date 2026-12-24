package app.myfinance.di

import android.content.Context
import androidx.room.Room
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.BalanceCheckDao
import app.myfinance.data.db.BudgetDao
import app.myfinance.data.db.CategoryRuleDao
import app.myfinance.data.db.DatabaseFile
import app.myfinance.data.db.DeferredOpenHelper
import app.myfinance.data.db.LoanSettlementDao
import app.myfinance.data.db.PayeeDao
import app.myfinance.data.db.PlannedPaymentDao
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.db.StartedPaymentDao
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.WalletDao
import app.myfinance.ingest.binance.BinanceApi
import app.myfinance.ingest.binance.BinanceClients
import app.myfinance.ingest.binance.BinanceMarket
import app.myfinance.ingest.binance.DailyPrices
import app.myfinance.parser.ParserEngine
import app.myfinance.pay.CodeOpener
import app.myfinance.pay.PhoneCodeOpener
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    /** Built at once, but neither its key nor its native library is touched until the first read. */
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context, file: DatabaseFile): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, DatabaseFile.NAME)
            .openHelperFactory { configuration -> DeferredOpenHelper(configuration, file::opener) }
            .addMigrations(*AppDatabase.MIGRATIONS)
            .build()

    @Provides
    fun wallets(db: AppDatabase): WalletDao = db.wallets()

    @Provides
    fun transactions(db: AppDatabase): TransactionDao = db.transactions()

    @Provides
    fun reviewItems(db: AppDatabase): ReviewItemDao = db.reviewItems()

    @Provides
    fun categoryRules(db: AppDatabase): CategoryRuleDao = db.categoryRules()

    @Provides
    fun budgets(db: AppDatabase): BudgetDao = db.budgets()

    @Provides
    fun loanSettlements(db: AppDatabase): LoanSettlementDao = db.loanSettlements()

    @Provides
    fun plannedPayments(db: AppDatabase): PlannedPaymentDao = db.plannedPayments()

    @Provides
    fun balanceChecks(db: AppDatabase): BalanceCheckDao = db.balanceChecks()

    @Provides
    fun payees(db: AppDatabase): PayeeDao = db.payees()

    @Provides
    fun startedPayments(db: AppDatabase): StartedPaymentDao = db.startedPayments()

    @Provides
    @Singleton
    fun parserEngine(): ParserEngine = ParserEngine.default()

    @Provides
    fun codeOpener(phone: PhoneCodeOpener): CodeOpener = phone

    /** Binance over the network; tests answer with Binance's documented replies instead. */
    @Provides
    fun binanceClients(): BinanceClients = BinanceClients { key, secret -> BinanceApi(key, secret) }

    /** Prices anyone can ask Binance for, to value other coins and currencies in USDT. */
    @Provides
    fun dailyPrices(): DailyPrices = BinanceMarket()

    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
