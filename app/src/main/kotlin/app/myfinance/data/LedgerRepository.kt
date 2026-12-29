package app.myfinance.data

import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.db.StatedBalance
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletDao
import app.myfinance.data.db.WalletEntity
import app.myfinance.ingest.MessageIngestor
import app.myfinance.ingest.TransactionMapper
import app.myfinance.insights.BalanceHistory
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.Untold
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** A wallet with the figure its card shows. */
data class WalletSummary(
    val wallet: WalletEntity,
    /** The balance the provider last stated (an SMS from MoMo or MoKash, an I&M alert). */
    val balanceMinor: Long?,
    val balanceAt: Long?,
    /** Money in minus money out, for Binance, whose entries are typed in by hand. */
    val trackedMinor: Long?,
    /** For MoMo's overdraft: what MoMoAdvance last said is still available. */
    val overdraftAvailableMinor: Long?,
    val overdraftAt: Long?,
)

/** A transaction that no message brought: typed in for Binance, or counted from I&M's balances. */
data class ManualEntry(
    val wallet: Wallet,
    val currency: String,
    val direction: Direction,
    val kind: TxKind,
    val amount: BigDecimal,
    val fee: BigDecimal,
    val description: String?,
    val at: OffsetDateTime,
    /** The category picked when typing it in; null lets the app decide. */
    val categoryKey: String? = null,
)

@Singleton
class LedgerRepository @Inject constructor(
    private val walletDao: WalletDao,
    private val transactionDao: TransactionDao,
    private val ingestor: MessageIngestor,
    private val budgets: BudgetWatcher,
) {
    val wallets: Flow<List<WalletEntity>> = walletDao.observeAll()

    val transactions: Flow<List<TransactionEntity>> = transactionDao.observeAll()

    /** I&M alerts saved without their details, which the next Gmail check fills in. */
    val alertsMissingDetails: Flow<Int> = transactionDao.observeAlertsMissingDetails()

    fun transaction(id: Long): Flow<TransactionEntity?> = transactionDao.observe(id)

    val walletSummaries: Flow<List<WalletSummary>> = combine(
        walletDao.observeAll(),
        transactionDao.observeLatestBalances(),
        transactionDao.observeLatestOverdraftAvailable(),
        transactionDao.observeNetByWallet(),
    ) { wallets, balances, overdrafts, nets ->
        val balanceBy = balances.groupBy { it.walletId }
            .mapValues { (_, same) -> BalanceHistory.newest(same, StatedBalance::balanceMinor, StatedBalance::changeMinor) }
        val overdraftBy = overdrafts.associateBy { it.walletId }
        val netBy = nets.associateBy { it.walletId }
        wallets.filter { it.enabled }.sortedBy { ORDER.indexOf(it.type) }.map { wallet ->
            WalletSummary(
                wallet = wallet,
                balanceMinor = balanceBy[wallet.id]?.balanceMinor,
                balanceAt = balanceBy[wallet.id]?.occurredAt,
                trackedMinor = if (wallet.type == Wallet.BINANCE) netBy[wallet.id]?.netMinor ?: 0L else null,
                overdraftAvailableMinor = overdraftBy[wallet.id]?.availableMinor,
                overdraftAt = overdraftBy[wallet.id]?.occurredAt,
            )
        }
    }

    /** Creates the wallets chosen during setup and shows or hides each one. */
    suspend fun setUpWallets(momo: Boolean, imBank: Boolean, binance: Boolean) {
        val choices = mapOf(Wallet.MOMO to momo, Wallet.IM_BANK to imBank, Wallet.BINANCE to binance)
        for ((type, enabled) in choices) {
            ingestor.walletId(type, TransactionMapper.defaultCurrency(type))
            walletDao.setEnabled(type, enabled)
        }
        walletDao.setEnabled(Wallet.MOMO_ADVANCE, momo)
    }

    suspend fun setWalletShown(type: Wallet, shown: Boolean) {
        walletDao.setEnabled(type, shown)
        if (type == Wallet.MOMO) walletDao.setEnabled(Wallet.MOMO_ADVANCE, shown)
    }

    /** Makes sure the wallet row exists (and is shown), for a first Binance balance check. */
    suspend fun ensureWallet(type: Wallet, currency: String) {
        ingestor.walletId(type, currency)
        walletDao.setEnabled(type, true)
    }

    /** The wallet row of what is on Binance; null before there is one. */
    suspend fun binanceId(): Long? = walletDao.find(Wallet.BINANCE, BinanceBook.CURRENCY)?.id

    /** Which kind of account a wallet row is. */
    suspend fun walletOf(walletId: Long): Wallet? = walletDao.all().firstOrNull { it.id == walletId }?.type

    suspend fun addManual(entry: ManualEntry, nowMs: Long = System.currentTimeMillis()): Long {
        val walletId = ingestor.walletId(entry.wallet, entry.currency)
        val id = transactionDao.insert(
            TransactionEntity(
                walletId = walletId,
                direction = entry.direction,
                kind = entry.kind,
                amountMinor = Money.toMinor(entry.amount, entry.currency),
                currency = entry.currency,
                feeMinor = Money.toMinor(entry.fee, entry.currency),
                balanceAfterMinor = null,
                occurredAt = entry.at.toInstant().toEpochMilli(),
                utcOffsetSeconds = entry.at.offset.totalSeconds,
                counterparty = null,
                counterpartyPhone = null,
                counterpartyBank = null,
                counterpartyWallet = null,
                description = entry.description?.trim()?.takeIf { it.isNotEmpty() },
                source = SourceChannel.MANUAL,
                template = null,
                externalId = null,
                dedupKey = "${entry.wallet.name}:manual:${UUID.randomUUID()}",
                linkedExternalId = null,
                valueDate = null,
                overdraftAvailableMinor = null,
                token = null,
                createdAt = nowMs,
                categoryKey = entry.categoryKey,
            ),
        )
        if (entry.direction == Direction.DEBIT) budgets.checkSoon()
        return id
    }

    /**
     * Saves [money] that no I&M alert told of as a payment, or as money in, on the day the bank's balance first showed it. It
     * names no one, so the app asks what it was for.
     */
    suspend fun count(money: Untold): Long = addManual(
        ManualEntry(
            wallet = Wallet.IM_BANK,
            currency = "RWF",
            direction = if (money.minor < 0) Direction.DEBIT else Direction.CREDIT,
            kind = if (money.minor < 0) TxKind.EXPENSE else TxKind.INCOME,
            amount = Money.fromMinor(abs(money.minor), "RWF"),
            fee = BigDecimal.ZERO,
            description = null,
            at = money.before.atOffset(KIGALI),
        ),
    )

    /** Hides a transaction from lists and totals. It stays in the database, so the same alert is not saved again. */
    suspend fun remove(id: Long) = transactionDao.markVoid(id)

    private companion object {
        /** How accounts follow each other wherever they are listed: money to spend, then savings, then what is owed. */
        val ORDER = listOf(Wallet.MOMO, Wallet.IM_BANK, Wallet.MOKASH, Wallet.BINANCE, Wallet.MOMO_ADVANCE)

        /** The time in I&M's alerts. */
        val KIGALI: ZoneOffset = ZoneOffset.ofHours(2)
    }
}
