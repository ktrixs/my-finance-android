package app.myfinance.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [WalletEntity::class, TransactionEntity::class, ReviewItemEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wallets(): WalletDao

    abstract fun transactions(): TransactionDao

    abstract fun reviewItems(): ReviewItemDao
}
