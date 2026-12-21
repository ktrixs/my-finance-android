package app.myfinance.data

import app.myfinance.data.db.BudgetDao
import app.myfinance.data.db.BudgetEntity
import app.myfinance.data.db.CategoryRuleDao
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletDao
import app.myfinance.data.db.WalletEntity
import app.myfinance.di.ApplicationScope
import app.myfinance.insights.BalancePoint
import app.myfinance.insights.Budget
import app.myfinance.insights.Categorized
import app.myfinance.insights.Categorizer
import app.myfinance.insights.Names
import app.myfinance.insights.Txn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton

/** A saved transaction with its wallet and the category it ends up in. */
data class LedgerRow(val entity: TransactionEntity, val wallet: WalletEntity, val categorized: Categorized) {
    val id: Long get() = entity.id
}

/** Everything the app knows, categorized: what the insights, budgets and lists are built from. */
data class Ledger(val rows: List<LedgerRow>, val balances: List<BalancePoint>) {
    val categorized: List<Categorized> by lazy { rows.map { it.categorized } }
}

@Singleton
class AnalyticsRepository @Inject constructor(
    private val transactionDao: TransactionDao,
    private val walletDao: WalletDao,
    private val ruleDao: CategoryRuleDao,
    private val budgetDao: BudgetDao,
    @ApplicationScope scope: CoroutineScope,
) {
    /** Newest first. Null until the first read finishes. Wallets you hid are left out. */
    val ledger: StateFlow<Ledger?> = combine(
        transactionDao.observeAll(),
        walletDao.observeAll(),
        ruleDao.observeAll(),
    ) { txs, wallets, rules -> build(txs, wallets, rules) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(30_000), null)

    val budgets: Flow<List<Budget>> = budgetDao.observeAll().map { list -> list.map(::toBudget) }

    val rules: Flow<List<CategoryRuleEntity>> = ruleDao.observeAll()

    /** A one-off read, for work done outside the screens (budget alerts). */
    suspend fun snapshot(): Ledger = build(transactionDao.allActive(), walletDao.all(), ruleDao.all())

    suspend fun budgetsNow(): List<Budget> = budgetDao.all().map(::toBudget)

    /**
     * Puts a transaction in [categoryKey]. With [everyTime], every transaction to or from the same payee
     * goes there too, now and in future; otherwise only this one.
     */
    suspend fun setCategory(row: LedgerRow, categoryKey: String, everyTime: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val key = row.categorized.matchKey
        if (everyTime && key != null) {
            val label = Names.display(row.entity.counterparty?.takeIf { it.isNotBlank() } ?: row.entity.description?.takeIf { it.isNotBlank() } ?: key.substringAfter(':'))
            ruleDao.upsert(CategoryRuleEntity(key, categoryKey, label, nowMs))
            transactionDao.setCategory(row.id, null)
        } else {
            transactionDao.setCategory(row.id, categoryKey)
        }
    }

    /** Files every payment to one payee under [categoryKey] (from "Sort your spending"). */
    suspend fun addRule(matchKey: String, label: String, categoryKey: String, nowMs: Long = System.currentTimeMillis()) =
        ruleDao.upsert(CategoryRuleEntity(matchKey, categoryKey, label, nowMs))

    suspend fun removeRule(matchKey: String) = ruleDao.delete(matchKey)

    suspend fun setNote(id: Long, note: String?) = transactionDao.setNote(id, note?.trim()?.ifEmpty { null })

    suspend fun setBudget(categoryKey: String?, limitMinor: Long, nowMs: Long = System.currentTimeMillis()) =
        budgetDao.upsert(BudgetEntity(categoryKey ?: BudgetEntity.ALL, "RWF", limitMinor, nowMs))

    suspend fun removeBudget(categoryKey: String?) = budgetDao.delete(categoryKey ?: BudgetEntity.ALL)

    private fun toBudget(entity: BudgetEntity) = Budget(
        categoryKey = entity.categoryKey.takeIf { it != BudgetEntity.ALL },
        limitMinor = entity.limitMinor,
        currency = entity.currency,
    )

    companion object {
        fun build(txs: List<TransactionEntity>, wallets: List<WalletEntity>, rules: List<CategoryRuleEntity>): Ledger {
            val walletById = wallets.associateBy { it.id }
            val categorizer = Categorizer(rules.associate { it.matchKey to it.categoryKey })
            val rows = txs.mapNotNull { e ->
                val wallet = walletById[e.walletId]?.takeIf { it.enabled } ?: return@mapNotNull null
                LedgerRow(e, wallet, categorizer.categorize(toTxn(e, wallet)))
            }
            val balances = rows.mapNotNull { row ->
                val balance = row.entity.balanceAfterMinor ?: return@mapNotNull null
                if (row.entity.currency != "RWF") return@mapNotNull null
                BalancePoint(row.wallet.id, row.categorized.txn.at, balance)
            }
            return Ledger(rows, balances)
        }

        fun toTxn(e: TransactionEntity, wallet: WalletEntity) = Txn(
            id = e.id,
            wallet = wallet.type,
            direction = e.direction,
            kind = e.kind,
            template = e.template,
            source = e.source,
            amountMinor = e.amountMinor,
            feeMinor = e.feeMinor,
            currency = e.currency,
            at = Instant.ofEpochMilli(e.occurredAt).atOffset(ZoneOffset.ofTotalSeconds(e.utcOffsetSeconds)).toLocalDateTime(),
            counterparty = e.counterparty,
            counterpartyBank = e.counterpartyBank,
            description = e.description,
            categoryOverride = e.categoryKey,
            note = e.note,
        )
    }
}
