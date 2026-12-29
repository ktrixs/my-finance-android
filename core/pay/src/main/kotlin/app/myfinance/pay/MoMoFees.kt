package app.myfinance.pay

import app.myfinance.insights.Txn
import app.myfinance.parser.Template
import java.time.LocalDate

/** What MoMo charges on top of a payment. */
object MoMoFees {
    private class Band(val upTo: Long, val fee: Long)

    /** MTN's fees for sending to another MTN number, as published in October 2026. */
    private val toMtn = listOf(
        Band(1_000, 20), Band(10_000, 100), Band(150_000, 250), Band(2_000_000, 1_500), Band(5_000_000, 3_000), Band(10_000_000, 5_000),
    )

    /** MTN's fees for paying taxes, as published in December 2026. */
    private val taxes = listOf(Band(999, 30), Band(5_000, 100), Band(40_000, 600), Band(300_000, 1_500), Band(Long.MAX_VALUE, 5_000))

    /** The most eKash may cost between two institutions, whatever the amount (National Bank of Rwanda, July 2026). */
    private const val EKASH = 20L

    /** MTN's fee for a water bill, as published in December 2026. */
    private const val WATER = 300L

    /** Older messages than this may still charge what MoMo no longer does. */
    private const val RECENT_DAYS = 90L

    /** How many of the newest payments have a say in what the next one costs. */
    private const val NEWEST = 5

    /**
     * About what sending [amount] will cost. MoMo's own messages know better than any table: what most of the newest
     * payments of the same kind and in the same band cost, the newest of them where it is a draw. So a change of its
     * fees is picked up by itself, and one payment that paid for USSD on top doesn't say what the next one costs.
     * Where MoMo charges, those that cost nothing went to a company's account or were a gift of the day: only when
     * all of the newest were free is the next one, too.
     */
    fun estimate(route: PayRoute, amount: Long, history: List<Txn>, today: LocalDate): Long {
        val from = today.minusDays(RECENT_DAYS)
        val alike = history.filter { t ->
            t.currency == "RWF" && !t.date.isBefore(from) && costsLike(route, t) && band(route, t.amountMinor) == band(route, amount)
        }
        val listed = listed(route, amount)
        val newest = alike.sortedByDescending { it.at }.take(NEWEST).map { it.feeMinor }
        val telling = if (listed > 0) newest.filter { it > 0 }.ifEmpty { newest } else newest
        // Of groups of one size the first is the one with the newest payment, as a map keeps the order things came in.
        return telling.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: listed
    }

    private fun listed(route: PayRoute, amount: Long): Long = when (route) {
        PayRoute.EKASH_NUMBER, PayRoute.EKASH_ACCOUNT -> EKASH
        PayRoute.WATER -> WATER
        else -> bands(route)?.get(band(route, amount))?.fee ?: 0
    }

    /** The kinds of payment whose fee depends on the amount. */
    private fun bands(route: PayRoute): List<Band>? = when (route) {
        PayRoute.MOMO_NUMBER -> toMtn
        PayRoute.TAXES -> taxes
        else -> null
    }

    /** eKash costs the same to a number and to an account; the others have fees of their own. */
    private fun costsLike(route: PayRoute, t: Txn): Boolean = when (route) {
        PayRoute.MOMO_NUMBER -> t.template == Template.MOMO_P2P_SENT
        PayRoute.EKASH_NUMBER, PayRoute.EKASH_ACCOUNT -> t.template == Template.MOMO_BANK_TRANSFER
        PayRoute.MOMO_PAY -> t.template == Template.MOMO_MERCHANT_PAYMENT
        else -> route in PaymentMatch.routesOf(t)
    }

    private fun band(route: PayRoute, amount: Long): Int {
        val bands = bands(route) ?: return 0
        return bands.indexOfFirst { amount <= it.upTo }.takeIf { it >= 0 } ?: bands.lastIndex
    }
}
