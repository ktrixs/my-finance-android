package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * A balance at a moment, in USDT's smallest unit: one you read in the Binance app, or one the app read from
 * Binance itself with your read-only key ([synced]).
 */
data class BalanceCheck(val id: Long, val at: LocalDateTime, val balanceMinor: Long, val synced: Boolean = false)

/** Where the USDT rate comes from. */
enum class RateSource {
    /** Your latest buy: what you paid from MoMo or I&M for the USDT you got. */
    YOUR_BUY,

    /** The rate you typed. */
    TYPED,

    /** Your latest Binance P2P order, read from Binance. */
    P2P,
}

/** What 1 USDT is worth in RWF. */
data class UsdtRate(val rwfPerUsdt: BigDecimal, val source: RateSource, val at: LocalDateTime?)

/** USDT bought with money from MoMo or I&M: the payment, and the USDT that arrived on Binance for it. */
data class UsdtBuy(
    val paymentId: Long,
    val usdtTxId: Long,
    val paidFrom: Wallet,
    /** Everything paid for it. */
    val rwfMinor: Long,
    val usdtMinor: Long,
    val at: LocalDateTime,
    /** Every payment that paid for it: a seller can be paid in parts. [paymentId] is one of them. */
    val paymentIds: List<Long> = listOf(paymentId),
) {
    /** RWF per USDT this buy paid. */
    val rate: BigDecimal get() = BigDecimal(rwfMinor).divide(BinanceBook.usdt(usdtMinor), 2, RoundingMode.HALF_UP)
}

/** USDT sold for RWF that arrived on MoMo or I&M: the USDT that left Binance, and the money that came in for it. */
data class UsdtSale(
    val paymentId: Long,
    val usdtTxId: Long,
    val paidTo: Wallet,
    /** Everything that came in for it. */
    val rwfMinor: Long,
    val usdtMinor: Long,
    val at: LocalDateTime,
    /** Every payment that came in for it: a buyer can pay in parts. [paymentId] is one of them. */
    val paymentIds: List<Long> = listOf(paymentId),
) {
    /** RWF per USDT this sale got. */
    val rate: BigDecimal get() = BigDecimal(rwfMinor).divide(BinanceBook.usdt(usdtMinor), 2, RoundingMode.HALF_UP)
}

/** The Binance balance and where it comes from. */
data class BinanceBalance(
    val usdtMinor: Long,
    /** The check it starts from; null when it adds up every entry. */
    val check: BalanceCheck?,
    /** Entries recorded after that check (or all of them, without one). */
    val entriesSince: Int,
    /** The newest thing it reflects: the check or the latest entry. Null when there is nothing at all. */
    val asOf: LocalDateTime?,
)

/**
 * What is on Binance: the balance last read, by the app with your key or by you in the Binance app, with everything
 * after it added. Its RWF value uses your own buys or a rate you typed.
 */
object BinanceBook {
    const val CURRENCY = "USDT"
    private const val USDT_DIGITS = 6

    fun usdt(minor: Long): BigDecimal = BigDecimal.valueOf(minor, USDT_DIGITS)

    fun balance(txns: List<Txn>, checks: List<BalanceCheck>): BinanceBalance {
        val entries = txns.filter { it.wallet == Wallet.BINANCE && it.currency == CURRENCY }
        val check = checks.maxWithOrNull(compareBy<BalanceCheck> { it.at }.thenBy { it.id })
        // An entry dated at or before the check is already in the balance you read.
        val after = if (check == null) entries else entries.filter { it.at.isAfter(check.at) }
        val asOf = listOfNotNull(check?.at, after.maxOfOrNull { it.at }).maxOrNull()
        return BinanceBalance((check?.balanceMinor ?: 0L) + net(after), check, after.size, asOf)
    }

    /**
     * The balance at the end of each day from [from] to [to]: the check and entries known by then. Before the
     * first check it is what that check leaves once the entries in between are taken back. Null for days before
     * anything was recorded.
     */
    fun daily(txns: List<Txn>, checks: List<BalanceCheck>, from: LocalDate, to: LocalDate): List<Long?> {
        val entries = txns.filter { it.wallet == Wallet.BINANCE && it.currency == CURRENCY }
        if (entries.isEmpty() && checks.isEmpty()) return List((to.toEpochDay() - from.toEpochDay() + 1).coerceAtLeast(0).toInt()) { null }
        val first = checks.minWithOrNull(compareBy<BalanceCheck> { it.at }.thenBy { it.id })
        val days = ArrayList<Long?>()
        var day = from
        while (!day.isAfter(to)) {
            val end = day.plusDays(1).atStartOfDay()
            days += if (first != null && !first.at.isBefore(end)) {
                val between = entries.filter { !it.at.isBefore(end) && !it.at.isAfter(first.at) }
                (first.balanceMinor - net(between)).coerceAtLeast(0)
            } else {
                val known = entries.filter { it.at.isBefore(end) }
                val checked = checks.filter { it.at.isBefore(end) }
                if (known.isEmpty() && checked.isEmpty()) null else balance(known, checked).usdtMinor
            }
            day = day.plusDays(1)
        }
        return days
    }

    /** What [entries] added to the balance, their fees taken off. */
    private fun net(entries: List<Txn>): Long =
        entries.sumOf { if (it.direction == Direction.CREDIT) it.amountMinor else -(it.amountMinor + it.feeMinor) }

    /**
     * Buys paid from MoMo or I&M: a Binance credit and an RWF debit that point at each other, with any other payment
     * that points at the same credit. Newest first.
     */
    fun buys(txns: List<Txn>): List<UsdtBuy> = exchanged(txns, Direction.CREDIT) { usdt, main, all ->
        UsdtBuy(main.id, usdt.id, main.wallet, all.sumOf { it.amountMinor }, usdt.amountMinor, usdt.at, all.map { it.id })
    }.sortedByDescending { it.at }

    /** Sales paid out to MoMo or I&M: a Binance debit and the RWF credits that go with it, in the same way. Newest first. */
    fun sales(txns: List<Txn>): List<UsdtSale> = exchanged(txns, Direction.DEBIT) { usdt, main, all ->
        UsdtSale(main.id, usdt.id, main.wallet, all.sumOf { it.amountMinor }, usdt.amountMinor, usdt.at, all.map { it.id })
    }.sortedByDescending { it.at }

    /**
     * Every Binance entry that way ([direction]) that was exchanged for RWF: the payment it points at, and all the
     * payments that point back at it, oldest first.
     */
    private fun <T> exchanged(txns: List<Txn>, direction: Direction, make: (usdt: Txn, main: Txn, all: List<Txn>) -> T): List<T> {
        val payments = txns.filter { it.conversionId != null && it.wallet != Wallet.BINANCE && it.currency == "RWF" && it.direction != direction }
            .groupBy { it.conversionId }
        return txns.mapNotNull { usdt ->
            if (usdt.wallet != Wallet.BINANCE || usdt.direction != direction || usdt.amountMinor <= 0) return@mapNotNull null
            val all = payments[usdt.id]?.sortedWith(compareBy<Txn> { it.at }.thenBy { it.id }) ?: return@mapNotNull null
            val main = all.firstOrNull { it.id == usdt.conversionId } ?: return@mapNotNull null
            make(usdt, main, all)
        }
    }

    /**
     * The newest of your latest buy and the rate you typed or Binance gave (your last P2P order). On the
     * same moment the P2P order's own price wins: a buy's rate also carries the seller's rounding.
     */
    fun rate(buys: List<UsdtBuy>, typed: UsdtRate?): UsdtRate? {
        val fromBuy = buys.maxByOrNull { it.at }?.let { UsdtRate(it.rate, RateSource.YOUR_BUY, it.at) }
        return listOfNotNull(fromBuy, typed).maxWithOrNull(
            compareBy<UsdtRate> { it.at ?: LocalDateTime.MIN }.thenBy { if (it.source == RateSource.P2P) 1 else 0 },
        )
    }

    /** USDT in whole RWF at [rate]. */
    fun toRwf(usdtMinor: Long, rate: UsdtRate): Long =
        usdt(usdtMinor).multiply(rate.rwfPerUsdt).setScale(0, RoundingMode.HALF_UP).toLong()

    /** RWF in USDT's smallest unit at [rate]. */
    fun toUsdtMinor(rwf: Long, rate: UsdtRate): Long =
        BigDecimal(rwf).divide(rate.rwfPerUsdt, USDT_DIGITS, RoundingMode.HALF_UP).movePointRight(USDT_DIGITS).toLong()
}

/**
 * What 1 USDT was worth in RWF as time went by: the rate of each of your buys and sales, and the latest one [known].
 * What you pay from Binance is counted in RWF at the rate of that moment, so last month's spending stays what it was
 * when the rate moves.
 */
class UsdtRates(known: List<UsdtRate>) {
    private val oldestFirst = known.filter { it.rwfPerUsdt.signum() > 0 }.sortedBy { it.since }

    /** The latest rate by [time], or else the first one after it. Null when none is known. */
    fun at(time: LocalDateTime): UsdtRate? = oldestFirst.lastOrNull { !it.since.isAfter(time) } ?: oldestFirst.firstOrNull()

    /** [c] in RWF when it is on Binance and a rate is known, otherwise [c] itself. */
    fun inRwf(c: Categorized): Categorized {
        if (c.txn.wallet != Wallet.BINANCE || c.txn.currency != BinanceBook.CURRENCY) return c
        val rate = at(c.txn.at) ?: return c
        val inRwf = c.txn.copy(
            amountMinor = BinanceBook.toRwf(c.txn.amountMinor, rate),
            feeMinor = BinanceBook.toRwf(c.txn.feeMinor, rate),
            currency = "RWF",
        )
        // Part by part of the whole, so that what came back whole in USDT comes back whole in RWF as well.
        var inUsdt = 0L
        val back = c.back.map { part ->
            val before = BinanceBook.toRwf(inUsdt, rate)
            inUsdt += part.minor
            part.copy(minor = BinanceBook.toRwf(inUsdt, rate) - before)
        }
        return c.copy(txn = inRwf, back = back)
    }

    private val UsdtRate.since: LocalDateTime get() = at ?: LocalDateTime.MIN

    companion object {
        val NONE = UsdtRates(emptyList())

        /** From everything on Binance in [txns], and the rate you typed or the newest P2P order gave ([latest]). */
        fun of(txns: List<Txn>, latest: UsdtRate?): UsdtRates = UsdtRates(
            BinanceBook.buys(txns).map { UsdtRate(it.rate, RateSource.YOUR_BUY, it.at) } +
                BinanceBook.sales(txns).map { UsdtRate(it.rate, RateSource.P2P, it.at) } +
                listOfNotNull(latest),
        )
    }
}
