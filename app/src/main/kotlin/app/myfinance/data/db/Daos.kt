package app.myfinance.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import app.myfinance.pay.PayeeKind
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

/** A balance that a message stated, and what its transaction had added to it (below zero: taken away). */
data class StatedBalance(
    @androidx.room.ColumnInfo(name = "wallet_id") val walletId: Long,
    @androidx.room.ColumnInfo(name = "balance_minor") val balanceMinor: Long,
    @androidx.room.ColumnInfo(name = "change_minor") val changeMinor: Long,
    @androidx.room.ColumnInfo(name = "occurred_at") val occurredAt: Long,
)

/** How much of the overdraft a message said is still available. */
data class StatedOverdraft(
    @androidx.room.ColumnInfo(name = "wallet_id") val walletId: Long,
    @androidx.room.ColumnInfo(name = "available_minor") val availableMinor: Long,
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

    /**
     * The newest balance stated for each wallet; all of them, the last saved at the end, where several transactions have
     * that time, because I&M's has no seconds. Goes through the table once: Home waits for this, and a look for the
     * newest at every row takes seconds once there are thousands.
     */
    @Query(
        """
        SELECT t.wallet_id AS wallet_id, t.balance_after_minor AS balance_minor, t.occurred_at AS occurred_at,
               CASE WHEN t.direction = 'CREDIT' THEN t.amount_minor ELSE -(t.amount_minor + t.fee_minor) END AS change_minor
        FROM (
            SELECT wallet_id, MAX(occurred_at) AS occurred_at FROM transactions
            WHERE balance_after_minor IS NOT NULL AND status != 'VOID' GROUP BY wallet_id
        ) AS newest
        JOIN transactions t ON t.wallet_id = newest.wallet_id AND t.occurred_at = newest.occurred_at
        WHERE t.balance_after_minor IS NOT NULL AND t.status != 'VOID'
        ORDER BY t.id
        """,
    )
    fun observeLatestBalances(): Flow<List<StatedBalance>>

    /** With MAX, SQLite takes the other columns from the row that has it. */
    @Query(
        """
        SELECT wallet_id, overdraft_available_minor AS available_minor, MAX(occurred_at) AS occurred_at FROM transactions
        WHERE overdraft_available_minor IS NOT NULL AND status != 'VOID' GROUP BY wallet_id
        """,
    )
    fun observeLatestOverdraftAvailable(): Flow<List<StatedOverdraft>>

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

    /**
     * I&M alerts saved from their subject alone, with no reference, description or balance, near a time:
     * see EarlierAlerts. Removed ones are included, so they stay removed once completed.
     */
    @Query(
        """
        SELECT * FROM transactions
        WHERE wallet_id = :walletId AND direction = :direction AND amount_minor = :amountMinor
          AND template = 'IMBANK_EMAIL_ALERT' AND external_id IS NULL AND description IS NULL
          AND balance_after_minor IS NULL AND occurred_at BETWEEN :fromMs AND :toMs
        """,
    )
    suspend fun alertsMissingDetails(walletId: Long, direction: Direction, amountMinor: Long, fromMs: Long, toMs: Long): List<TransactionEntity>

    /** Whether an I&M alert of this amount was saved with its details around a time. Removed ones count. */
    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM transactions
            WHERE wallet_id = :walletId AND direction = :direction AND amount_minor = :amountMinor
              AND template = 'IMBANK_EMAIL_ALERT' AND external_id IS NOT NULL AND occurred_at BETWEEN :fromMs AND :toMs
        )
        """,
    )
    suspend fun hasFullAlert(walletId: Long, direction: Direction, amountMinor: Long, fromMs: Long, toMs: Long): Boolean

    /** Shown transactions in some wallets, one direction, between two moments: where a P2P order's payment is. */
    @Query(
        """
        SELECT * FROM transactions
        WHERE status != 'VOID' AND wallet_id IN (:walletIds) AND direction = :direction
          AND occurred_at BETWEEN :fromMs AND :toMs
        ORDER BY occurred_at
        """,
    )
    suspend fun inWindow(walletIds: List<Long>, direction: Direction, fromMs: Long, toMs: Long): List<TransactionEntity>

    /** When the oldest I&M alert saved without its details happened; null when there is none. */
    @Query(
        """
        SELECT MIN(occurred_at) FROM transactions
        WHERE template = 'IMBANK_EMAIL_ALERT' AND external_id IS NULL AND description IS NULL AND balance_after_minor IS NULL
        """,
    )
    suspend fun oldestAlertMissingDetails(): Long?

    /** How many shown I&M alerts still lack their details. */
    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE template = 'IMBANK_EMAIL_ALERT' AND external_id IS NULL AND description IS NULL
          AND balance_after_minor IS NULL AND status != 'VOID'
        """,
    )
    fun observeAlertsMissingDetails(): Flow<Int>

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

    /** The keys of all messages you counted yourself, removed ones too. The index on the keys finds them without reading a row. */
    @Query("SELECT dedup_key FROM transactions WHERE dedup_key >= 'hand:' AND dedup_key < 'hand;'")
    suspend fun countedByHand(): List<String>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun byId(id: Long): TransactionEntity?

    @Query("UPDATE transactions SET conversion_id = :otherId WHERE id = :id")
    suspend fun setConversion(id: Long, otherId: Long?)

    @Query("UPDATE transactions SET conversion_id = :otherId WHERE id = :id AND conversion_id IS NULL")
    suspend fun setConversionIfNone(id: Long, otherId: Long)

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

    @Query("DELETE FROM review_items WHERE fingerprint = :fingerprint")
    suspend fun deleteByFingerprint(fingerprint: String)

    /** Takes out the ones you counted yourself. */
    @Query("DELETE FROM review_items WHERE 'hand:' || fingerprint IN (SELECT dedup_key FROM transactions)")
    suspend fun deleteCounted()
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

@Dao
interface BalanceCheckDao {
    @Query("SELECT * FROM balance_checks ORDER BY checked_at DESC, id DESC")
    fun observeAll(): Flow<List<BalanceCheckEntity>>

    @Query("SELECT * FROM balance_checks ORDER BY id")
    suspend fun all(): List<BalanceCheckEntity>

    @Insert
    suspend fun insert(check: BalanceCheckEntity): Long

    @Query("DELETE FROM balance_checks WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface PayeeDao {
    @Query("SELECT * FROM payees ORDER BY id")
    fun observeAll(): Flow<List<PayeeEntity>>

    @Query("SELECT * FROM payees ORDER BY id")
    suspend fun all(): List<PayeeEntity>

    @Query("SELECT * FROM payees WHERE kind = :kind AND digits = :digits LIMIT 1")
    suspend fun find(kind: PayeeKind, digits: String): PayeeEntity?

    @Insert
    suspend fun insert(payee: PayeeEntity): Long

    @Update
    suspend fun update(payee: PayeeEntity)

    @Query("DELETE FROM payees WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface StartedPaymentDao {
    @Query("SELECT * FROM started_payments WHERE id = :id")
    fun observe(id: Long): Flow<StartedPaymentEntity?>

    @Query("SELECT * FROM started_payments WHERE id = :id")
    suspend fun byId(id: Long): StartedPaymentEntity?

    /** Payments MoMo has said nothing about, the last one first. */
    @Query("SELECT * FROM started_payments WHERE status = 'WAITING' ORDER BY started_at DESC, id DESC")
    fun observeWaiting(): Flow<List<StartedPaymentEntity>>

    /** Payments not known to have gone through, started between two moments: what a message can be about. */
    @Query("SELECT * FROM started_payments WHERE status != 'PAID' AND started_at BETWEEN :fromMs AND :toMs")
    suspend fun unpaid(fromMs: Long, toMs: Long): List<StartedPaymentEntity>

    @Insert
    suspend fun insert(payment: StartedPaymentEntity): Long

    @Update
    suspend fun update(payment: StartedPaymentEntity)

    @Query("DELETE FROM started_payments WHERE started_at < :beforeMs")
    suspend fun forgetBefore(beforeMs: Long)
}
