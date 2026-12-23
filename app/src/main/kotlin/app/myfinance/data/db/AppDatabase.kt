package app.myfinance.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Version 2 adds categories (your pick per transaction, your rules per payee), notes and budgets.
 * Version 3 adds loans: who a loan is with, and loans settled outside the app's accounts.
 * Version 4 adds payments to make (school fees, a loan) and which transaction pays each.
 * Version 5 adds balance checks: the balance you read in an app the alerts don't cover (Binance).
 * Version 6 adds paying from the app: who you paid, and payments waiting for MoMo's message about them.
 * Every change so far only adds, so Room migrates from the schema files in app/schemas.
 */
@Database(
    entities = [
        WalletEntity::class,
        TransactionEntity::class,
        ReviewItemEntity::class,
        CategoryRuleEntity::class,
        BudgetEntity::class,
        LoanSettlementEntity::class,
        PlannedPaymentEntity::class,
        BalanceCheckEntity::class,
        PayeeEntity::class,
        StartedPaymentEntity::class,
    ],
    version = 6,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wallets(): WalletDao

    abstract fun transactions(): TransactionDao

    abstract fun reviewItems(): ReviewItemDao

    abstract fun categoryRules(): CategoryRuleDao

    abstract fun budgets(): BudgetDao

    abstract fun loanSettlements(): LoanSettlementDao

    abstract fun plannedPayments(): PlannedPaymentDao

    abstract fun balanceChecks(): BalanceCheckDao

    abstract fun payees(): PayeeDao

    abstract fun startedPayments(): StartedPaymentDao
}
