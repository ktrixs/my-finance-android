package app.myfinance.data

import app.myfinance.data.db.BalanceCheckDao
import app.myfinance.data.db.BalanceCheckEntity
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.isP2pOrder
import app.myfinance.data.settings.AppSettings
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.data.settings.SyncedBalance
import app.myfinance.di.ApplicationScope
import app.myfinance.insights.BalanceCheck
import app.myfinance.insights.BinanceBalance
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.RateSource
import app.myfinance.insights.UsdtBuy
import app.myfinance.insights.UsdtRate
import app.myfinance.insights.UsdtSale
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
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
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** Binance connected with a read-only key, and what its last sync read. */
data class BinanceLink(
    /** The end of the key ("…7Q2x"), to tell keys apart. */
    val keyHint: String,
    val lastSyncAt: LocalDateTime?,
    /** Why the last sync failed; null once one works. */
    val error: String?,
    /** USDT in each Binance wallet (Funding, Spot, Earn…), largest first. */
    val wallets: Map<String, Long>,
    /** P2P orders the last sync read, and how many went with a MoMo or I&M payment. */
    val orders: Int?,
    val matched: Int?,
    /** Why the last sync couldn't read some of the deposits, withdrawals and Binance Pay; null once it read them all. */
    val movesError: String? = null,
)

/** How reading Binance's emails about card payments stands. */
data class CardEmailsState(
    /** You turned it on. */
    val on: Boolean = false,
    /** A Gmail is connected to read them in. */
    val gmail: Boolean = false,
    /** When all of them were last read. */
    val lastReadAt: LocalDateTime? = null,
    /** Why the last check had to stop; null once one gets to the end. */
    val error: String? = null,
)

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
    /** Binance itself, when connected with a read-only key. */
    val link: BinanceLink? = null,
    /** Balances the syncs read, the last of each day, oldest first. */
    val synced: List<BalanceCheck> = emptyList(),
    /** P2P buys read from Binance that no MoMo or I&M payment went with yet, newest first. */
    val unmatched: List<LedgerRow> = emptyList(),
    /** USDT sold for money that came to MoMo or I&M, newest first. */
    val sales: List<UsdtSale> = emptyList(),
    val cards: CardEmailsState = CardEmailsState(),
) {
    /** Everything the balance and its trend start from: what you read, and what the syncs read. */
    val allChecks: List<BalanceCheck> get() = checks + synced

    companion object {
        val EMPTY = BinanceState(false, BinanceBalance(0, null, 0, null), null, null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    }
}

/** What the Binance wallet takes from settings: the rate, and what the syncs read. */
data class BinanceSettings(
    val rate: BigDecimal? = null,
    val rateAtMs: Long? = null,
    val rateFromP2p: Boolean = false,
    val link: BinanceLink? = null,
    val synced: List<SyncedBalance> = emptyList(),
    val cards: CardEmailsState = CardEmailsState(),
) {
    companion object {
        fun of(settings: AppSettings, zone: ZoneId = ZoneId.systemDefault()): BinanceSettings {
            val local = { ms: Long -> Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime() }
            val link = settings.binanceKeyHint?.let { hint ->
                BinanceLink(
                    keyHint = hint,
                    lastSyncAt = settings.binanceLastSyncMs?.let(local),
                    error = settings.binanceLastError,
                    wallets = settings.binanceWallets,
                    orders = settings.binanceLastOrders,
                    matched = settings.binanceLastMatched,
                    movesError = settings.binanceMovesError,
                )
            }
            return BinanceSettings(
                rate = settings.usdtRate,
                rateAtMs = settings.usdtRateAtMs,
                rateFromP2p = settings.usdtRateFromP2p,
                link = link,
                // Once disconnected, what the syncs read no longer stands for the balance.
                synced = if (link == null) emptyList() else settings.binanceBalances,
                cards = CardEmailsState(
                    on = settings.cardEmails,
                    gmail = settings.imapEmail != null,
                    lastReadAt = settings.cardEmailsLastMs?.let(local),
                    error = settings.cardEmailsError,
                ),
            )
        }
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

    /** USDT bought on P2P, as Binance itself says: MoMo or I&M paid for it. */
    fun isP2pBuy(tx: TransactionEntity): Boolean = tx.isP2pOrder && tx.direction == Direction.CREDIT

    /**
     * USDT a MoMo or I&M payment may have paid for: what came to Binance in any way Binance tells of. An agent you hand
     * cash to sends it from their own account, by Binance Pay or from another wallet.
     */
    fun mayBeBought(tx: TransactionEntity): Boolean = tx.source == SourceChannel.API && tx.direction == Direction.CREDIT && tx.kind != TxKind.REFUND

    fun build(
        ledger: Ledger,
        checks: List<BalanceCheckEntity>,
        typedRate: BigDecimal?,
        typedAtMs: Long?,
        today: LocalDate,
        shown: Boolean = ledger.rows.any { it.wallet.type == Wallet.BINANCE } || checks.isNotEmpty(),
        settings: BinanceSettings = BinanceSettings(typedRate, typedAtMs),
        zone: ZoneId = ZoneId.systemDefault(),
    ): BinanceState {
        val txns = ledger.rows.map { it.categorized.txn }
        val binanceChecks = checks.filter { it.wallet == Wallet.BINANCE }.map { c ->
            BalanceCheck(c.id, Instant.ofEpochMilli(c.checkedAt).atOffset(ZoneOffset.ofTotalSeconds(c.utcOffsetSeconds)).toLocalDateTime(), c.balanceMinor)
        }.sortedWith(compareByDescending<BalanceCheck> { it.at }.thenByDescending { it.id })
        // Synced balances get ids below zero, so they never clash with (or are removed as) a check you typed.
        val synced = settings.synced.mapIndexed { i, b ->
            BalanceCheck(-1L - i, Instant.ofEpochMilli(b.atMs).atZone(zone).toLocalDateTime(), b.usdtMinor, synced = true)
        }
        val balance = BinanceBook.balance(txns, binanceChecks + synced)
        val buys = BinanceBook.buys(txns)
        val typed = typedRate?.let { rate ->
            val at = typedAtMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }
            UsdtRate(rate, if (settings.rateFromP2p) RateSource.P2P else RateSource.TYPED, at)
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
        val entries = ledger.rows.filter { it.wallet.type == Wallet.BINANCE }
        val unmatched = entries.filter { row ->
            isP2pBuy(row.entity) && row.entity.conversionId == null && !row.categorized.txn.date.isBefore(since)
        }
        return BinanceState(
            shown = shown || settings.link != null,
            balance = balance,
            rate = rate,
            rwfMinor = rate?.let { BinanceBook.toRwf(balance.usdtMinor, it) },
            buys = buys,
            entries = entries,
            checks = binanceChecks,
            waiting = waiting,
            payments = payments,
            link = settings.link,
            synced = synced,
            unmatched = unmatched,
            sales = BinanceBook.sales(txns),
            cards = settings.cards,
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
        settings.settings.map { BinanceSettings.of(it) }.distinctUntilChanged(),
    ) { book, checks, shown, binance ->
        BinanceStateBuilder.build(book, checks, binance.rate, binance.rateAtMs, LocalDate.now(), shown = shown, settings = binance)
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
     * payment's time, unless a sync already read it, the two are linked, and the payment counts as saved instead of
     * spent. Returns the Binance entry's id, or null when the payment is gone or already linked.
     */
    suspend fun recordBuy(paymentId: Long, usdt: BigDecimal): Long? {
        val payment = transactions.byId(paymentId) ?: return null
        if (payment.conversionId != null || payment.direction != Direction.DEBIT) return null
        readFromBinance(payment, usdt)?.let { read -> return read.id.takeIf { linkPayment(it, paymentId) } }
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

    /** The [usdt] that [payment] bought, when a sync read it before you said so: about as much, within a day, the closest in time. */
    private suspend fun readFromBinance(payment: TransactionEntity, usdt: BigDecimal): TransactionEntity? {
        val binanceId = ledger.binanceId() ?: return null
        val minor = Money.toMinor(usdt, BinanceBook.CURRENCY)
        return transactions.inWindow(listOf(binanceId), Direction.CREDIT, payment.occurredAt - DAY_MS, payment.occurredAt + DAY_MS)
            .filter { BinanceStateBuilder.mayBeBought(it) && it.conversionId == null && abs(it.amountMinor - minor) <= minor / 50 }
            .minByOrNull { abs(it.occurredAt - payment.occurredAt) }
    }

    /**
     * Says the MoMo or I&M payment [paymentId] paid for the USDT [usdtTxId] that a sync read: the two are
     * linked, and the payment counts as saved instead of spent. False when either is gone or already linked.
     */
    suspend fun linkPayment(usdtTxId: Long, paymentId: Long): Boolean {
        val usdt = transactions.byId(usdtTxId) ?: return false
        val payment = transactions.byId(paymentId) ?: return false
        val free = usdt.conversionId == null || usdt.conversionId == usdtTxId
        if (!free || payment.conversionId != null || payment.direction != Direction.DEBIT || payment.currency != "RWF") return false
        transactions.setConversion(usdtTxId, paymentId)
        transactions.setConversion(paymentId, usdtTxId)
        return true
    }

    /**
     * Says a synced buy wasn't paid from MoMo or I&M (cash, or money already on Binance), so it stops asking.
     * The entry is linked to itself: nothing else is, so it never counts as a buy or moves a payment.
     */
    suspend fun notPaidFromAccounts(usdtTxId: Long) {
        val usdt = transactions.byId(usdtTxId) ?: return
        if (usdt.conversionId == null) transactions.setConversion(usdtTxId, usdtTxId)
    }

    /** Undoes a buy: the USDT entry goes, and the payment counts as it did before. */
    suspend fun undoBuy(buy: UsdtBuy) {
        buy.paymentIds.forEach { transactions.setConversion(it, null) }
        if (transactions.byId(buy.usdtTxId)?.source == SourceChannel.API) {
            // A buy read from Binance stays, and the sync doesn't pair it with that payment again.
            transactions.setConversion(buy.usdtTxId, buy.usdtTxId)
        } else {
            transactions.setConversion(buy.usdtTxId, null)
            ledger.remove(buy.usdtTxId)
        }
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
