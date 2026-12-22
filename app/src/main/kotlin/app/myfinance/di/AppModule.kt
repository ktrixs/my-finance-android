package app.myfinance.di

import android.content.Context
import androidx.room.Room
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.BalanceCheckDao
import app.myfinance.data.db.BudgetDao
import app.myfinance.data.db.CategoryRuleDao
import app.myfinance.data.db.LoanSettlementDao
import app.myfinance.data.db.PlannedPaymentDao
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.WalletDao
import app.myfinance.data.security.SecretStore
import app.myfinance.ingest.binance.BinanceApi
import app.myfinance.ingest.binance.BinanceClients
import app.myfinance.parser.ParserEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    /** The database is encrypted with SQLCipher; its random key is wrapped by the Android Keystore. */
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context, secrets: SecretStore): AppDatabase {
        System.loadLibrary("sqlcipher")
        val key = secrets.getOrCreateRandom(SecretStore.DB_KEY)
        return Room.databaseBuilder(context, AppDatabase::class.java, "myfinance.db")
            .openHelperFactory(SupportOpenHelperFactory(key))
            .build()
    }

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
    @Singleton
    fun parserEngine(): ParserEngine = ParserEngine.default()

    /** Binance over the network; tests answer with Binance's documented replies instead. */
    @Provides
    fun binanceClients(): BinanceClients = BinanceClients { key, secret -> BinanceApi(key, secret) }

    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
