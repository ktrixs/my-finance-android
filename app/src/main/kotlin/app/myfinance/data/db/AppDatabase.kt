package app.myfinance.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Version 2 adds categories (your pick per transaction, your rules per payee), notes and budgets.
 * Every change so far only adds, so Room migrates from the schema files in app/schemas.
 */
@Database(
    entities = [
        WalletEntity::class,
        TransactionEntity::class,
        ReviewItemEntity::class,
        CategoryRuleEntity::class,
        BudgetEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wallets(): WalletDao

    abstract fun transactions(): TransactionDao

    abstract fun reviewItems(): ReviewItemDao

    abstract fun categoryRules(): CategoryRuleDao

    abstract fun budgets(): BudgetDao
}
