package app.myfinance.data

import app.myfinance.data.db.BalanceCheckDao
import app.myfinance.data.db.BalanceCheckEntity
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.di.ApplicationScope
import app.myfinance.insights.BalanceCheck
import app.myfinance.insights.BinanceBalance
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.RateSource
import app.myfinance.insights.UsdtBuy
import app.myfinance.insights.UsdtRate
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton

/** The Binance wallet: what is on it, what that is in RWF, and the buys that filled it. */
data class BinanceState(
    /** Whether you keep a Binance wallet in the app (set up, and not hidden). */
    val shown: Boolean,
    val balance: BinanceBalance,
    val rate: UsdtRate?,
    /** The balance in RWF at [rate]; null without a rate. */
    val rwfMinor: Long?,
    val buys: List<UsdtBuy>,
    /** Binance entries, newest first. */
    val entries: List<LedgerRow>,
    /** Balances you read in the Binance app, newest first. */
    val checks: List<BalanceCheck>,
    /** MoMo or I&M payments filed under Savings & crypto with no USDT recorded for them yet. */
    val waiting: List<LedgerRow>,
    /** Recent MoMo and I&M payments a buy could have been paid with, likeliest first. */
    val payments: List<LedgerRow>,
) {
    companion object {
        val EMPTY = BinanceState(false, BinanceBalance(0, null, 0, null), null, null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    }
}

object BinanceStateBuilder {
    /** How far back a payment can be offered as what paid for a buy. */
    private const val PAYMENT_DAYS = 45L

    /** Where USDT is paid for from: the overdraft only ever moves money into MoMo. */
    private val PAYING_WALLETS = setOf(Wallet.MOMO, Wallet.IM_BANK)

    /** How a Binance P2P seller gets paid: cash handed to an agent, a MoMo transfer, a bank transfer. */
    private val BUY_TEMPLATES = setOf(Template.MOMO_CASH_OUT, Template.MOMO_P2P_SENT, Template.IMBANK_EMAIL_ALERT)

    /** Smaller payments (moto fares, airtime) aren't offered as buys unless filed under Savings & crypto. */
    const val MIN_BUY_RWF = 5_000L

    /** Where a payment to a P2P seller lands when nothing says what it was for. */
    private val OPEN_CATEGORIES = setOf(Categories.SENT_PEOPLE.key, Categories.CASH.key, Categories.OTHER.key)

    /**
     * Whether a payment could be what you paid a Binance P2P seller: a MoMo or I&M debit not linked to any
     * USDT yet that is filed under Savings & crypto, or a cash-out or transfer of [MIN_BUY_RWF] or more that
     * nothing has placed yet (sent to people, cash, other). Rent paid by a rule, a loan or your own money
     * moving is never offered.
     */
    fun couldPayForUsdt(tx: TransactionEntity, wallet: Wallet?, category: Category?): Boolean =
        tx.direction == Direction.DEBIT && tx.currency == "RWF" && tx.conversionId == null && tx.kind != TxKind.REFUND &&
            wallet in PAYING_WALLETS &&
            (
                category?.key == Categories.SAVINGS.key ||
                    (tx.template in BUY_TEMPLATES && tx.amountMinor >= MIN_BUY_RWF && category?.key in OPEN_CATEGORIES)
                )

    fun build(
        ledger: Ledger,
        checks: List<BalanceCheckEntity>,
        typedRate: BigDecimal?,
        typedAtMs: Long?,
        today: LocalDate,
        shown: Boolean = ledger.rows.any { it.wallet.type == Wallet.BINANCE } || checks.isNotEmpty(),
    ): BinanceState {
        val txns = ledger.rows.map { it.categorized.txn }
        val binanceChecks = checks.filter { it.wallet == Wallet.BINANCE }.map { c ->
            BalanceCheck(c.id, Instant.ofEpochMilli(c.checkedAt).atOffset(ZoneOffset.ofTotalSeconds(c.utcOffsetSeconds)).toLocalDateTime(), c.balanceMinor)
        }.sortedWith(compareByDescending<BalanceCheck> { it.at }.thenByDescending { it.id })
        val balance = BinanceBook.balance(txns, binanceChecks)
        val buys = BinanceBook.buys(txns)
        val typed = typedRate?.let { rate ->
            val at = typedAtMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }
            UsdtRate(rate, RateSource.TYPED, at)
        }
        val rate = BinanceBook.rate(buys, typed)
        val since = today.minusDays(PAYMENT_DAYS)
        val candidates = ledger.rows.filter { row ->
            !row.categorized.txn.date.isBefore(since) && couldPayForUsdt(row.entity, row.wallet.type, row.categorized.category)
        }
        val waiting = candidates.filter { it.categorized.category == Categories.SAVINGS }
        val payments = candidates
            .sortedWith(
                compareByDescending<LedgerRow> { it.categorized.category == Categories.SAVINGS }
                    .thenByDescending { it.categorized.txn.template == Template.MOMO_CASH_OUT }
                    .thenByDescending { it.categorized.txn.at },
            )
            .take(30)
        return BinanceState(
            shown = shown,
            balance = balance,
            rate = rate,
            rwfMinor = rate?.let { BinanceBook.toRwf(balance.usdtMinor, it) },
            buys = buys,
            entries = ledger.rows.filter { it.wallet.type == Wallet.BINANCE },
            checks = binanceChecks,
            waiting = waiting,
            payments = payments,
        )
    }
}

@Singleton
class BinanceRepository @Inject constructor(
    analytics: AnalyticsRepository,
    private val checkDao: BalanceCheckDao,
    private val transactions: TransactionDao,
    private val ledger: LedgerRepository,
    private val settings: SettingsRepository,
    @ApplicationScope scope: CoroutineScope,
) {
    val state: StateFlow<BinanceState?> = combine(
        analytics.ledger.filterNotNull(),
        checkDao.observeAll(),
        ledger.wallets.map { list -> list.any { it.type == Wallet.BINANCE && it.enabled } }.distinctUntilChanged(),
        settings.settings.map { it.usdtRate to it.usdtRateAtMs }.distinctUntilChanged(),
    ) { book, checks, shown, (rate, rateAt) ->
        BinanceStateBuilder.build(book, checks, rate, rateAt, LocalDate.now(), shown = shown)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(30_000), null)

    /** Records what the Binance app shows now: from here on the balance starts from it. */
    suspend fun checkBalance(usdt: BigDecimal, at: OffsetDateTime = OffsetDateTime.now(), nowMs: Long = System.currentTimeMillis()): Long {
        ledger.ensureWallet(Wallet.BINANCE, BinanceBook.CURRENCY)
        return checkDao.insert(
            BalanceCheckEntity(
                wallet = Wallet.BINANCE,
                currency = BinanceBook.CURRENCY,
                balanceMinor = Money.toMinor(usdt, BinanceBook.CURRENCY),
                checkedAt = at.toInstant().toEpochMilli(),
                utcOffsetSeconds = at.offset.totalSeconds,
                createdAt = nowMs,
            ),
        )
    }

    suspend fun removeCheck(id: Long) = checkDao.delete(id)

    /** Sets the rate you typed (RWF per USDT); null forgets it, so your buys set the rate. */
    suspend fun setRate(rwfPerUsdt: BigDecimal?) = settings.setUsdtRate(rwfPerUsdt)

    /**
     * Says the MoMo or I&M payment [paymentId] bought [usdt] on Binance: the USDT is added to Binance at the
     * payment's time, the two are linked, and the payment counts as saved instead of spent. Returns the
     * Binance entry's id, or null when the payment is gone or already linked.
     */
    suspend fun recordBuy(paymentId: Long, usdt: BigDecimal): Long? {
        val payment = transactions.byId(paymentId) ?: return null
        if (payment.conversionId != null || payment.direction != Direction.DEBIT) return null
        val wallet = ledger.walletOf(payment.walletId)
        val at = Instant.ofEpochMilli(payment.occurredAt).atOffset(ZoneOffset.ofTotalSeconds(payment.utcOffsetSeconds))
        val id = ledger.addManual(
            ManualEntry(
                wallet = Wallet.BINANCE,
                currency = BinanceBook.CURRENCY,
                direction = Direction.CREDIT,
                kind = TxKind.INTERNAL_TRANSFER,
                amount = usdt,
                fee = BigDecimal.ZERO,
                description = if (wallet == Wallet.IM_BANK) "Bought with I&M" else "Bought with MoMo",
                at = at,
            ),
        )
        transactions.setConversion(id, paymentId)
        transactions.setConversion(paymentId, id)
        return id
    }

    /** Undoes a buy: the USDT entry goes, and the payment counts as it did before. */
    suspend fun undoBuy(buy: UsdtBuy) {
        transactions.setConversion(buy.paymentId, null)
        transactions.setConversion(buy.usdtTxId, null)
        ledger.remove(buy.usdtTxId)
    }
}
