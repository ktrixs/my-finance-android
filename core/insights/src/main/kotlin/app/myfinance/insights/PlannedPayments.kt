package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.math.abs

/**
 * Money you must pay out of the salary, such as school fees or a loan. The salary plan sets it aside
 * before anything is spent, and the transaction that pays it is linked to it.
 */
data class PlannedPayment(
    val id: Long,
    val name: String,
    val amountMinor: Long,
    val currency: String = "RWF",
    /** Due every month; otherwise once. */
    val monthly: Boolean,
    /** When you added it. A one-off is matched from then on, a monthly one from the start of that month. */
    val addedAt: LocalDateTime,
)

/** Where one payment to make stands in a month. */
data class PlannedStatus(
    val payment: PlannedPayment,
    /** What this month has to set aside for it: all of it, or what earlier months left of a one-off. */
    val dueMinor: Long,
    /** Paid this month by the transactions linked to it. */
    val paidMinor: Long,
    val lastPaid: LocalDate?,
    /** The transactions that paid it this month, oldest first. */
    val txIds: List<Long>,
    /** Still to pay of it this month. */
    val leftMinor: Long = (dueMinor - paidMinor).coerceAtLeast(0),
) {
    val paid: Boolean get() = leftMinor == 0L
}

/** Your payments to make, and which transactions paid them. */
class PlannedBook(
    val payments: List<PlannedPayment>,
    /** Transaction id to the id of the payment it pays. */
    val links: Map<Long, Long>,
    /** How each link was made: true when you chose it, false when the amount matched. */
    private val yours: Set<Long>,
    private val linked: Map<Long, List<Txn>>,
) {
    private val byId = payments.associateBy { it.id }

    fun paymentFor(txId: Long): PlannedPayment? = links[txId]?.let(byId::get)

    /** True when you linked this transaction yourself; false when the app matched the amount. */
    fun linkedByYou(txId: Long): Boolean = txId in yours

    /** The transactions that pay [payment], oldest first. */
    fun paidBy(payment: PlannedPayment): List<Txn> = linked[payment.id].orEmpty()

    /**
     * The payments [month]'s plan sets aside: every monthly one from the month you added it, and each
     * one-off until it is paid off, including the month it is paid in.
     */
    fun forMonth(month: YearMonth): List<PlannedStatus> = payments.mapNotNull { p ->
        if (month.isBefore(YearMonth.from(p.addedAt))) return@mapNotNull null
        val txs = paidBy(p)
        val inMonth = txs.filter { it.isIn(month) }
        val due = if (p.monthly) {
            p.amountMinor
        } else {
            PlannedPayments.left(p.amountMinor, txs.filter { YearMonth.from(it.date).isBefore(month) }).takeIf { it > 0 } ?: return@mapNotNull null
        }
        PlannedStatus(
            p,
            due,
            inMonth.sumOf { it.amountMinor },
            inMonth.lastOrNull()?.date,
            inMonth.map { it.id },
            leftMinor = PlannedPayments.left(due, inMonth),
        )
    }

    companion object {
        val EMPTY = PlannedBook(emptyList(), emptyMap(), emptySet(), emptyMap())
    }
}

object PlannedPayments {
    /** Your answer when a transaction pays none of your payments to make. */
    const val NONE = 0L

    /** How far what you paid from Binance can be from the planned amount and still be all of it: a tenth. */
    private const val ABOUT = 10

    /**
     * Still to pay of [dueMinor] after [paidBy]. Binance pays in dollars or euros, so what that is in RWF moves with
     * the rate: with one of those among them, the last tenth isn't asked for.
     */
    fun left(dueMinor: Long, paidBy: List<Txn>): Long {
        val left = (dueMinor - paidBy.sumOf { it.amountMinor }).coerceAtLeast(0)
        return if (left * ABOUT <= dueMinor && paidBy.any { it.wallet == Wallet.BINANCE }) 0 else left
    }

    /**
     * What you paid from Binance in [month] that could be one of the payments still to make: about the amount due,
     * and you haven't said what it was for. The closest amount for each payment, by the payment's id. [all] has
     * Binance in RWF, as for [match].
     */
    fun maybePaid(book: PlannedBook, all: List<Categorized>, month: YearMonth): Map<Long, Categorized> {
        val open = book.forMonth(month).filter { !it.paid && it.paidMinor == 0L }
        if (open.isEmpty()) return emptyMap()
        val paid = all.filter { it.txn.wallet == Wallet.BINANCE && it.txn.isIn(month) && it.txn.id !in book.links && couldPay(it) }
        val taken = HashSet<Long>()
        val found = LinkedHashMap<Long, Categorized>()
        for (status in open.sortedByDescending { it.dueMinor }) {
            val closest = paid.filter { it.txn.currency == status.payment.currency && it.txn.id !in taken }
                .filter { off(it, status) * ABOUT <= status.dueMinor }
                .minByOrNull { off(it, status) } ?: continue
            taken += closest.txn.id
            found[status.payment.id] = closest
        }
        return found
    }

    private fun off(c: Categorized, status: PlannedStatus): Long = abs(c.txn.amountMinor - status.dueMinor)

    /**
     * Links transactions to your payments to make. Your own links come first. Then a payment out of
     * exactly the planned amount is linked by itself: the first one after you added a one-off, and the
     * first in each month for a monthly payment, unless you linked one that month. Money moving between
     * your own accounts, and transactions you said are none of these, are never matched. [all] has Binance in
     * RWF, see [UsdtRates.inRwf]; that is never exactly the amount, so what you paid from it is only linked by you.
     */
    fun match(payments: List<PlannedPayment>, all: List<Categorized>): PlannedBook {
        if (payments.isEmpty()) return PlannedBook.EMPTY
        val ids = payments.map { it.id }.toSet()
        val links = LinkedHashMap<Long, Long>()
        for (c in all) {
            val choice = c.txn.plannedChoice ?: continue
            if (choice != NONE && choice in ids) links[c.txn.id] = choice
        }
        val yours = links.keys.toSet()
        val byTx = all.associateBy { it.txn.id }

        val candidates = all.filter { it.txn.wallet != Wallet.BINANCE && couldPay(it) }
            .sortedWith(compareBy<Categorized> { it.txn.at }.thenBy { it.txn.id })
        for (p in payments.sortedBy { it.id }) {
            val chosen = links.filterValues { it == p.id }.keys.mapNotNull { byTx[it]?.txn }
            val same = candidates.filter { it.txn.currency == p.currency && it.txn.amountMinor == p.amountMinor && it.txn.id !in links }
            if (p.monthly) {
                val from = YearMonth.from(p.addedAt).atDay(1)
                val done = chosen.map { YearMonth.from(it.date) }.toMutableSet()
                for (c in same) {
                    if (c.txn.date.isBefore(from) || c.txn.id in links) continue
                    if (done.add(YearMonth.from(c.txn.date))) links[c.txn.id] = p.id
                }
            } else if (chosen.isEmpty()) {
                same.firstOrNull { !it.txn.at.isBefore(p.addedAt) && it.txn.id !in links }?.let { links[it.txn.id] = p.id }
            }
        }

        val linked = links.entries
            // One that came back pays nothing, and one that came back in part only pays the rest.
            .mapNotNull { (tx, payment) -> byTx[tx]?.takeIf { it.countsMinor > 0 }?.let { payment to it.txn.copy(amountMinor = it.countsMinor) } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, txs) -> txs.sortedWith(compareBy<Txn> { it.at }.thenBy { it.id }) }
        return PlannedBook(payments, links, yours, linked)
    }

    /** Money out that could be paying something: not your own money moving, nor money coming in, nor what came back. */
    private fun couldPay(c: Categorized): Boolean =
        c.txn.direction == Direction.DEBIT && c.countsMinor > 0 && c.txn.plannedChoice == null && c.txn.kind != TxKind.INTERNAL_TRANSFER &&
            (c.category.type == CategoryType.SPENDING || c.category.type == CategoryType.LOAN)
}
