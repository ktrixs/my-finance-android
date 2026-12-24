package app.myfinance.ingest.binance

import app.myfinance.data.Money
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletDao
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** Something that moved on Binance, valued in USDT, as its entry in the ledger tells it. */
data class BinanceEntry(
    val template: Template,
    val direction: Direction,
    val kind: TxKind,
    val usdt: BigDecimal,
    val atMs: Long,
    val source: SourceChannel,
    /** The same however often it is read. */
    val dedupKey: String,
    val reference: String? = null,
    /** What it cost on top, in USDT. */
    val fee: BigDecimal = BigDecimal.ZERO,
    val with: String? = null,
    val description: String? = null,
)

/**
 * Saves what the app reads about your Binance account besides P2P orders, each thing once. What you had typed in for one
 * is taken over rather than counted twice, with your category, note and links; what you removed stays removed.
 */
class BinanceEntries(
    private val transactions: TransactionDao,
    private val wallets: WalletDao,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    suspend fun knows(dedupKey: String): Boolean = transactions.findByDedupKey(dedupKey) != null

    /** Whether the ledger is different now. */
    suspend fun save(entry: BinanceEntry, nowMs: Long): Boolean {
        val walletId = wallets.find(Wallet.BINANCE, CURRENCY)?.id ?: return false
        val new = toEntity(entry, walletId, nowMs)
        if (new.amountMinor <= 0 || knows(entry.dedupKey) || isReadElsewhere(new)) return false
        val typed = typedFor(new) ?: return transactions.insert(new) != -1L
        transactions.update(
            new.copy(
                id = typed.id,
                // What you said it was, such as USDT you bought, still holds.
                kind = typed.kind,
                conversionId = typed.conversionId,
                categoryKey = typed.categoryKey,
                note = typed.note ?: typed.description?.takeIf { it != new.description },
                loanWith = typed.loanWith,
                plannedPaymentId = typed.plannedPaymentId,
                createdAt = typed.createdAt,
            ),
        )
        return true
    }

    /** What you typed in by hand for [new]: the same way, within a day and 2%, the closest in time. */
    private suspend fun typedFor(new: TransactionEntity): TransactionEntity? = near(new, DAY_MS).filter { typed ->
        typed.source == SourceChannel.MANUAL && sameAmount(typed, new, percent = 2) &&
            // USDT you typed in as bought can arrive as anything; money out has to be what you said it was.
            (typed.kind == new.kind || new.direction == Direction.CREDIT)
    }.minByOrNull { abs(it.occurredAt - new.occurredAt) }

    /** A payment that Binance both sends an email about and has in its history: the first one read stands for both. */
    private suspend fun isReadElsewhere(new: TransactionEntity): Boolean {
        if (new.template !in PURCHASES || new.kind != TxKind.EXPENSE) return false
        return near(new, MINUTES_MS).any { it.template in PURCHASES && it.template != new.template && sameAmount(it, new, percent = 3) }
    }

    private suspend fun near(new: TransactionEntity, withinMs: Long): List<TransactionEntity> =
        transactions.inWindow(listOf(new.walletId), new.direction, new.occurredAt - withinMs, new.occurredAt + withinMs)

    private fun sameAmount(a: TransactionEntity, b: TransactionEntity, percent: Int): Boolean =
        listOf(b.amountMinor, b.amountMinor + b.feeMinor).any { abs(a.amountMinor - it) <= maxOf(it * percent / 100, MIN_GAP_MINOR) }

    private fun toEntity(entry: BinanceEntry, walletId: Long, nowMs: Long) = TransactionEntity(
        walletId = walletId,
        direction = entry.direction,
        kind = entry.kind,
        amountMinor = minor(entry.usdt),
        currency = CURRENCY,
        feeMinor = minor(entry.fee),
        balanceAfterMinor = null,
        occurredAt = entry.atMs,
        utcOffsetSeconds = zone.rules.getOffset(Instant.ofEpochMilli(entry.atMs)).totalSeconds,
        counterparty = entry.with,
        counterpartyPhone = null,
        counterpartyBank = null,
        counterpartyWallet = null,
        description = entry.description,
        source = entry.source,
        template = entry.template,
        externalId = entry.reference,
        dedupKey = entry.dedupKey,
        linkedExternalId = null,
        valueDate = null,
        overdraftAvailableMinor = null,
        token = null,
        createdAt = nowMs,
    )

    private fun minor(usdt: BigDecimal): Long = Money.toMinor(usdt.setScale(6, RoundingMode.HALF_UP), CURRENCY)

    private companion object {
        const val CURRENCY = BinanceOrders.CURRENCY
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val MINUTES_MS = 10L * 60 * 1000

        /** 0.01 USDT, for tiny amounts. */
        const val MIN_GAP_MINOR = 10_000L

        /** What Binance can tell twice about. */
        val PURCHASES = setOf(Template.BINANCE_CARD_PAYMENT, Template.BINANCE_PAY_PURCHASE)
    }
}
