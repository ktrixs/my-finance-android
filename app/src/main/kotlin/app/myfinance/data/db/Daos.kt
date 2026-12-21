package app.myfinance.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import app.myfinance.parser.Wallet
import kotlinx.coroutines.flow.Flow

@Dao
interface WalletDao {
    @Query("SELECT * FROM wallets ORDER BY id")
    fun observeAll(): Flow<List<WalletEntity>>

    @Query("SELECT * FROM wallets ORDER BY id")
    suspend fun all(): List<WalletEntity>

    @Query("SELECT * FROM wallets WHERE type = :type AND currency = :currency LIMIT 1")
    suspend fun find(type: Wallet, currency: String): WalletEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(wallet: WalletEntity): Long

    @Update
    suspend fun update(wallet: WalletEntity)

    @Query("UPDATE wallets SET enabled = :enabled WHERE type = :type")
    suspend fun setEnabled(type: Wallet, enabled: Boolean)
}

/** The newest stated balance of a wallet, or the overdraft still available. */
data class WalletFigure(
    @androidx.room.ColumnInfo(name = "wallet_id") val walletId: Long,
    @androidx.room.ColumnInfo(name = "value_minor") val valueMinor: Long,
    @androidx.room.ColumnInfo(name = "occurred_at") val occurredAt: Long,
)

/** Money in minus money out (fees included) per wallet, for wallets without stated balances. */
data class WalletNet(
    @androidx.room.ColumnInfo(name = "wallet_id") val walletId: Long,
    @androidx.room.ColumnInfo(name = "net_minor") val netMinor: Long,
)

@Dao
interface TransactionDao {
    /** Returns the new row id, or -1 when the same alert was already saved. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tx: TransactionEntity): Long

    @Query("SELECT * FROM transactions WHERE status != 'VOID' ORDER BY occurred_at DESC, id DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    fun observe(id: Long): Flow<TransactionEntity?>

    @Query(
        """
        SELECT t.wallet_id AS wallet_id, t.balance_after_minor AS value_minor, t.occurred_at AS occurred_at
        FROM transactions t
        WHERE t.status != 'VOID' AND t.id = (
            SELECT t2.id FROM transactions t2
            WHERE t2.wallet_id = t.wallet_id AND t2.balance_after_minor IS NOT NULL AND t2.status != 'VOID'
            ORDER BY t2.occurred_at DESC, t2.id DESC LIMIT 1
        )
        """,
    )
    fun observeLatestBalances(): Flow<List<WalletFigure>>

    @Query(
        """
        SELECT t.wallet_id AS wallet_id, t.overdraft_available_minor AS value_minor, t.occurred_at AS occurred_at
        FROM transactions t
        WHERE t.status != 'VOID' AND t.id = (
            SELECT t2.id FROM transactions t2
            WHERE t2.wallet_id = t.wallet_id AND t2.overdraft_available_minor IS NOT NULL AND t2.status != 'VOID'
            ORDER BY t2.occurred_at DESC, t2.id DESC LIMIT 1
        )
        """,
    )
    fun observeLatestOverdraftAvailable(): Flow<List<WalletFigure>>

    @Query(
        """
        SELECT wallet_id,
               SUM(CASE WHEN direction = 'CREDIT' THEN amount_minor ELSE -(amount_minor + fee_minor) END) AS net_minor
        FROM transactions WHERE status != 'VOID' GROUP BY wallet_id
        """,
    )
    fun observeNetByWallet(): Flow<List<WalletNet>>

    @Query("UPDATE transactions SET status = 'VOID' WHERE id = :id")
    suspend fun markVoid(id: Long)

    @Query("SELECT * FROM transactions WHERE status != 'VOID' ORDER BY occurred_at DESC, id DESC")
    suspend fun allActive(): List<TransactionEntity>

    @Query("UPDATE transactions SET category_key = :categoryKey WHERE id = :id")
    suspend fun setCategory(id: Long, categoryKey: String?)

    @Query("UPDATE transactions SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String?)

    @Query("UPDATE transactions SET loan_with = :name WHERE id = :id")
    suspend fun setLoanWith(id: Long, name: String?)

    @Query("UPDATE transactions SET planned_payment_id = :choice WHERE id = :id")
    suspend fun setPlannedPayment(id: Long, choice: Long?)

    /** A payment to make was removed: its transactions go back to being matched by amount. */
    @Query("UPDATE transactions SET planned_payment_id = NULL WHERE planned_payment_id = :paymentId")
    suspend fun forgetPlannedPayment(paymentId: Long)

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun count(): Int

    /** Every saved transaction, removed ones too, oldest first: what a backup holds. */
    @Query("SELECT * FROM transactions ORDER BY id")
    suspend fun everything(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE dedup_key = :dedupKey LIMIT 1")
    suspend fun findByDedupKey(dedupKey: String): TransactionEntity?

    @Update
    suspend fun update(tx: TransactionEntity)
}

@Dao
interface ReviewItemDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: ReviewItemEntity): Long

    @Query("SELECT * FROM review_items ORDER BY received_at DESC")
    fun observeAll(): Flow<List<ReviewItemEntity>>

    @Query("SELECT COUNT(*) FROM review_items")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM review_items ORDER BY id")
    suspend fun all(): List<ReviewItemEntity>

    @Query("DELETE FROM review_items WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface CategoryRuleDao {
    @Query("SELECT * FROM category_rules ORDER BY label COLLATE NOCASE")
    fun observeAll(): Flow<List<CategoryRuleEntity>>

    @Query("SELECT * FROM category_rules")
    suspend fun all(): List<CategoryRuleEntity>

    @Upsert
    suspend fun upsert(rule: CategoryRuleEntity)

    @Query("DELETE FROM category_rules WHERE match_key = :matchKey")
    suspend fun delete(matchKey: String)
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets ORDER BY created_at")
    fun observeAll(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets ORDER BY created_at")
    suspend fun all(): List<BudgetEntity>

    @Upsert
    suspend fun upsert(budget: BudgetEntity)

    @Query("DELETE FROM budgets WHERE category_key = :categoryKey")
    suspend fun delete(categoryKey: String)
}

@Dao
interface LoanSettlementDao {
    @Query("SELECT * FROM loan_settlements ORDER BY settled_at")
    fun observeAll(): Flow<List<LoanSettlementEntity>>

    @Query("SELECT * FROM loan_settlements ORDER BY settled_at")
    suspend fun all(): List<LoanSettlementEntity>

    @Insert
    suspend fun insert(settlement: LoanSettlementEntity): Long

    @Query("DELETE FROM loan_settlements WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface PlannedPaymentDao {
    @Query("SELECT * FROM planned_payments ORDER BY id")
    fun observeAll(): Flow<List<PlannedPaymentEntity>>

    @Query("SELECT * FROM planned_payments ORDER BY id")
    suspend fun all(): List<PlannedPaymentEntity>

    @Insert
    suspend fun insert(payment: PlannedPaymentEntity): Long

    @Update
    suspend fun update(payment: PlannedPaymentEntity)

    @Query("DELETE FROM planned_payments WHERE id = :id")
    suspend fun delete(id: Long)
}
