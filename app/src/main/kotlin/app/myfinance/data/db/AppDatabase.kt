package app.myfinance.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Version 2 adds categories (your pick per transaction, your rules per payee), notes and budgets.
 * Version 3 adds loans: who a loan is with, and loans settled outside the app's accounts.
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
    ],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wallets(): WalletDao

    abstract fun transactions(): TransactionDao

    abstract fun reviewItems(): ReviewItemDao

    abstract fun categoryRules(): CategoryRuleDao

    abstract fun budgets(): BudgetDao

    abstract fun loanSettlements(): LoanSettlementDao
}
