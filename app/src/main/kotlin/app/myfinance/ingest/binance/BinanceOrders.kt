package app.myfinance.ingest.binance

import app.myfinance.data.Money
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.TxStatus
import app.myfinance.data.db.WalletDao
import app.myfinance.insights.MatchKeys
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

/** What putting one read of P2P orders in the ledger did. */
data class OrdersApplied(
    /** Completed USDT orders read. */
    val orders: Int,
    /** New Binance entries. */
    val added: Int,
    /** Buys or sales you had typed in, now kept up to date from Binance instead of counted twice. */
    val adopted: Int,
    /** Orders linked to the MoMo or I&M payment that paid for them (or that the sale paid into). */
    val matched: Int,
)

/**
 * Puts Binance P2P orders in the ledger. Each completed USDT order becomes one Binance entry, once: a buy adds
 * the USDT that arrived (after any fee), a sale takes away what left. The MoMo or I&M payment that paid the
 * seller, or the money the buyer paid you, is linked to it, in as many parts as it came in, so that it counts as
 * saved rather than spent, or as your savings coming back rather than income. A buy or sale you had already typed
 * in is taken over rather than counted twice, keeping your note and category.
 */
class BinanceOrders(
    private val transactions: TransactionDao,
    private val wallets: WalletDao,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    /**
     * [ownTransfers] are your own moves between I&M and MoMo, which never pay a seller: the money you move to
     * MoMo to buy USDT with is often the same amount as the order, minutes before you pay it.
     */
    suspend fun apply(orders: List<P2pOrder>, nowMs: Long, ownTransfers: Set<Long> = emptySet()): OrdersApplied {
        val usable = orders
            .filter { it.completed && it.asset == CURRENCY && it.amount.signum() > 0 }
            .distinctBy { it.number }
            .sortedBy { it.createdAtMs }
        val binanceId = wallets.find(Wallet.BINANCE, CURRENCY)?.id
        if (usable.isEmpty() || binanceId == null) return OrdersApplied(usable.size, 0, 0, 0)
        val payingIds = PAYING_WALLETS.mapNotNull { wallets.find(it, "RWF")?.id }
        var added = 0
        var adopted = 0
        var matched = 0
        for (order in usable) {
            val existing = transactions.findByDedupKey(dedupKey(order.number))
            if (existing?.status == TxStatus.VOID) continue // You removed it: it stays removed.
            if (existing?.conversionId != null) {
                // Linked to itself: you said no MoMo or I&M payment went with it, so it isn't matched again.
                if (existing.conversionId != existing.id) matched++
                continue
            }
            val payments = if (order.fiat == "RWF") payments(order, payingIds, ownTransfers) else emptyList()
            val payment = payments.firstOrNull()
            // A buy you typed in for this payment ("Bought USDT"), or one typed in by hand near the order.
            val typed = payment?.conversionId?.let { typedEntry(it, binanceId, order) }
                ?: if (existing == null) typedNear(order, binanceId) else null
            val entryId = when {
                existing != null && typed != null -> {
                    // Synced first and typed in afterwards: the synced entry stays, and takes over the typed one.
                    transactions.update(existing.copy(categoryKey = existing.categoryKey ?: typed.categoryKey, note = existing.note ?: typed.note))
                    transactions.setConversion(typed.id, null)
                    transactions.markVoid(typed.id)
                    adopted++
                    existing.id
                }
                existing != null -> existing.id
                typed != null -> {
                    transactions.update(
                        entry(order, binanceId, nowMs).copy(
                            id = typed.id,
                            conversionId = typed.conversionId,
                            categoryKey = typed.categoryKey,
                            note = typed.note,
                            createdAt = typed.createdAt,
                        ),
                    )
                    adopted++
                    typed.id
                }
                else -> transactions.insert(entry(order, binanceId, nowMs)).also { if (it != -1L) added++ }
            }
            if (entryId == -1L) continue
            val linkedTo = transactions.byId(entryId)?.conversionId
            if (linkedTo != null) {
                matched++
                continue
            }
            if (payment != null && (payment.conversionId == null || payment.conversionId == typed?.id)) {
                transactions.setConversion(entryId, payment.id)
                payments.forEach { transactions.setConversion(it.id, entryId) }
                matched++
            }
        }
        return OrdersApplied(usable.size, added, adopted, matched)
    }

    /**
     * The MoMo or I&M money that went with an order: for a buy, a payment of the order's total; for a sale, money
     * in of that total. It must not already go with another synced order, nor be your own money moving. The
     * closest in time wins. Without a payment of the total, it can have come in parts: see [parts]. The largest
     * comes first; empty when nothing fits.
     */
    private suspend fun payments(order: P2pOrder, payingIds: List<Long>, ownTransfers: Set<Long>): List<TransactionEntity> {
        if (payingIds.isEmpty()) return emptyList()
        val total = order.totalPrice.setScale(0, RoundingMode.HALF_UP).toLong()
        if (total <= 0) return emptyList()
        val direction = if (order.buy) Direction.DEBIT else Direction.CREDIT
        val near = transactions.inWindow(payingIds, direction, order.createdAtMs - BEFORE_MS, order.createdAtMs + AFTER_MS)
            // MoMo's old message for a bank deposit names no sender: it may just as well be a buyer paying you.
            .filter { it.currency == "RWF" && (it.template == Template.MOMO_BANK_DEPOSIT || (it.kind != TxKind.INTERNAL_TRANSFER && it.id !in ownTransfers)) }
        val whole = near.filter { abs(it.amountMinor - total) <= ROUNDING_RWF }
            .filter { tx -> tx.conversionId == null || transactions.byId(tx.conversionId)?.source == SourceChannel.MANUAL }
            .minByOrNull { abs(it.occurredAt - order.createdAtMs) }
        if (whole != null) return listOf(whole)
        return parts(near.filter { it.conversionId == null }, total, order.createdAtMs).sortedByDescending { it.amountMinor }
    }

    /**
     * Payments to or from one person that together come to [total]: MoMo's limits, or a careful buyer who tries a
     * little first, split an order's money. The fewest parts win, then the closest in time.
     */
    private fun parts(near: List<TransactionEntity>, total: Long, atMs: Long): List<TransactionEntity> = near
        .filter { !it.counterparty.isNullOrBlank() && it.amountMinor < total }
        .groupBy { MatchKeys.normalize(it.counterparty!!) }
        .values
        .flatMap { fromOne -> sumsTo(fromOne.sortedBy { abs(it.occurredAt - atMs) }.take(MOST_PARTS), total) }
        .minWithOrNull(compareBy({ it.size }, { found -> found.maxOf { abs(it.occurredAt - atMs) } }))
        .orEmpty()

    /** Every choice of two or more of [payments] that comes to [total]. */
    private fun sumsTo(payments: List<TransactionEntity>, total: Long): List<List<TransactionEntity>> =
        (1 until (1 shl payments.size)).filter { Integer.bitCount(it) >= 2 }
            .map { choice -> payments.filterIndexed { i, _ -> choice and (1 shl i) != 0 } }
            .filter { chosen -> abs(chosen.sumOf { it.amountMinor } - total) <= ROUNDING_RWF }

    /** The entry a payment is linked to, when it is a buy (or sale) you typed in that this order is. */
    private suspend fun typedEntry(id: Long, binanceId: Long, order: P2pOrder): TransactionEntity? =
        transactions.byId(id)?.takeIf { typedFor(it, binanceId, order) }

    /** A buy or sale you typed in by hand, unlinked, within a day of the order and close to its amount. */
    private suspend fun typedNear(order: P2pOrder, binanceId: Long): TransactionEntity? {
        val direction = if (order.buy) Direction.CREDIT else Direction.DEBIT
        val amounts = listOf(order.amount, order.amount - order.fee).map { Money.toMinor(it, CURRENCY) }
        return transactions.inWindow(listOf(binanceId), direction, order.createdAtMs - DAY_MS, order.createdAtMs + DAY_MS)
            .filter { typedFor(it, binanceId, order) && it.conversionId == null }
            .filter { tx -> amounts.any { abs(tx.amountMinor - it) <= maxOf(it / 50, MIN_GAP_MINOR) } }
            .minByOrNull { abs(it.occurredAt - order.createdAtMs) }
    }

    private fun typedFor(tx: TransactionEntity, binanceId: Long, order: P2pOrder): Boolean =
        tx.walletId == binanceId && tx.source == SourceChannel.MANUAL && tx.status != TxStatus.VOID &&
            tx.kind == TxKind.INTERNAL_TRANSFER && tx.direction == (if (order.buy) Direction.CREDIT else Direction.DEBIT)

    private fun entry(order: P2pOrder, binanceId: Long, nowMs: Long): TransactionEntity = TransactionEntity(
        walletId = binanceId,
        direction = if (order.buy) Direction.CREDIT else Direction.DEBIT,
        kind = TxKind.INTERNAL_TRANSFER,
        // A buy adds what arrived after the fee; a sale takes away what was sold, and its fee on top.
        amountMinor = Money.toMinor(if (order.buy) order.amount - order.fee else order.amount, CURRENCY),
        currency = CURRENCY,
        feeMinor = if (order.buy) 0 else Money.toMinor(order.fee, CURRENCY),
        balanceAfterMinor = null,
        occurredAt = order.createdAtMs,
        utcOffsetSeconds = zone.rules.getOffset(Instant.ofEpochMilli(order.createdAtMs)).totalSeconds,
        counterparty = order.counterparty,
        counterpartyPhone = null,
        counterpartyBank = null,
        counterpartyWallet = null,
        description = describe(order),
        source = SourceChannel.API,
        template = null,
        externalId = order.number,
        dedupKey = dedupKey(order.number),
        linkedExternalId = null,
        valueDate = null,
        overdraftAvailableMinor = null,
        token = null,
        createdAt = nowMs,
    )

    companion object {
        const val CURRENCY = "USDT"
        private val PAYING_WALLETS = listOf(Wallet.MOMO, Wallet.IM_BANK)

        /** A payment can come a little before the order (clocks differ, or you paid first) and up to 3 hours after. */
        private const val BEFORE_MS = 60L * 60 * 1000
        private const val AFTER_MS = 3L * 60 * 60 * 1000
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** Binance's total can carry decimals the payment rounded away. */
        private const val ROUNDING_RWF = 1L

        /** Payments to one person looked at for the parts of an order: every choice of them is tried. */
        private const val MOST_PARTS = 8

        /** A typed-in amount counts as this order within 2%, or 0.01 USDT for tiny ones. */
        private const val MIN_GAP_MINOR = 10_000L

        fun dedupKey(orderNumber: String) = "BINANCE:p2p:$orderNumber"

        /** "Paid 87,600 RWF, 1,460 RWF per USDT": what the details of the entry say. */
        fun describe(order: P2pOrder): String {
            val fiat = order.fiat.ifBlank { "RWF" }
            val total = Money.format(Money.toMinor(order.totalPrice, fiat), fiat)
            val unit = Money.format(Money.toMinor(order.unitPrice, fiat), fiat)
            val fee = if (order.fee.signum() > 0) ", fee ${Money.format(Money.toMinor(order.fee, CURRENCY), CURRENCY)}" else ""
            return (if (order.buy) "Paid $total" else "Got $total") + ", $unit per USDT$fee"
        }

        /** What one USDT cost in [order], when it was paid in RWF. */
        fun rwfRate(order: P2pOrder): BigDecimal? = order.unitPrice.takeIf { order.fiat == "RWF" && it.signum() > 0 }
    }
}
