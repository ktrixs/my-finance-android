package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime

/** A balance you read in the Binance app at a moment, in USDT's smallest unit. */
data class BalanceCheck(val id: Long, val at: LocalDateTime, val balanceMinor: Long)

/** Where the USDT rate comes from. */
enum class RateSource {
    /** Your latest buy: what you paid from MoMo or I&M for the USDT you got. */
    YOUR_BUY,

    /** The rate you typed. */
    TYPED,
}

/** What 1 USDT is worth in RWF. */
data class UsdtRate(val rwfPerUsdt: BigDecimal, val source: RateSource, val at: LocalDateTime?)

/** USDT bought with money from MoMo or I&M: the payment, and the USDT that arrived on Binance for it. */
data class UsdtBuy(
    val paymentId: Long,
    val usdtTxId: Long,
    val paidFrom: Wallet,
    val rwfMinor: Long,
    val usdtMinor: Long,
    val at: LocalDateTime,
) {
    /** RWF per USDT this buy paid. */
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
 * Binance sends no alerts the app can read, so its balance is what you last read in the Binance app plus what
 * you recorded after that, and its RWF value uses your own buys or a rate you typed.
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
        val net = after.sumOf { if (it.direction == Direction.CREDIT) it.amountMinor else -(it.amountMinor + it.feeMinor) }
        val asOf = listOfNotNull(check?.at, after.maxOfOrNull { it.at }).maxOrNull()
        return BinanceBalance((check?.balanceMinor ?: 0L) + net, check, after.size, asOf)
    }

    /**
     * The balance at the end of each day from [from] to [to]: the check and entries known by then. Null for
     * days before anything was recorded.
     */
    fun daily(txns: List<Txn>, checks: List<BalanceCheck>, from: LocalDate, to: LocalDate): List<Long?> {
        val entries = txns.filter { it.wallet == Wallet.BINANCE && it.currency == CURRENCY }
        if (entries.isEmpty() && checks.isEmpty()) return List((to.toEpochDay() - from.toEpochDay() + 1).coerceAtLeast(0).toInt()) { null }
        val days = ArrayList<Long?>()
        var day = from
        while (!day.isAfter(to)) {
            val end = day.plusDays(1).atStartOfDay()
            val known = entries.filter { it.at.isBefore(end) }
            val checked = checks.filter { it.at.isBefore(end) }
            days += if (known.isEmpty() && checked.isEmpty()) null else balance(known, checked).usdtMinor
            day = day.plusDays(1)
        }
        return days
    }

    /**
     * Buys paid from MoMo or I&M: a Binance credit and an RWF debit that point at each other. Newest first.
     */
    fun buys(txns: List<Txn>): List<UsdtBuy> {
        val byId = txns.associateBy { it.id }
        return txns.mapNotNull { usdt ->
            if (usdt.wallet != Wallet.BINANCE || usdt.direction != Direction.CREDIT) return@mapNotNull null
            val payment = usdt.conversionId?.let(byId::get) ?: return@mapNotNull null
            if (payment.direction != Direction.DEBIT || payment.currency != "RWF" || payment.conversionId != usdt.id) return@mapNotNull null
            if (usdt.amountMinor <= 0) return@mapNotNull null
            UsdtBuy(payment.id, usdt.id, payment.wallet, payment.amountMinor, usdt.amountMinor, usdt.at)
        }.sortedByDescending { it.at }
    }

    /** The newer of your latest buy and the rate you typed. */
    fun rate(buys: List<UsdtBuy>, typed: UsdtRate?): UsdtRate? {
        val fromBuy = buys.maxByOrNull { it.at }?.let { UsdtRate(it.rate, RateSource.YOUR_BUY, it.at) }
        return listOfNotNull(fromBuy, typed).maxByOrNull { it.at ?: LocalDateTime.MIN }
    }

    /** USDT in whole RWF at [rate]. */
    fun toRwf(usdtMinor: Long, rate: UsdtRate): Long =
        usdt(usdtMinor).multiply(rate.rwfPerUsdt).setScale(0, RoundingMode.HALF_UP).toLong()

    /** RWF in USDT's smallest unit at [rate]. */
    fun toUsdtMinor(rwf: Long, rate: UsdtRate): Long =
        BigDecimal(rwf).divide(rate.rwfPerUsdt, USDT_DIGITS, RoundingMode.HALF_UP).movePointRight(USDT_DIGITS).toLong()
}
