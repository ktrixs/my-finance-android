package app.myfinance.pay

import app.myfinance.insights.MatchKeys

/** The amount of a payment where MTN is the one to ask how much, or to say what a bill comes to. */
const val AMOUNT_AT_MTN = 0L

/**
 * The companies behind MTN's menus for airtime and bills, by the names MoMo's messages give them. MoMo names the
 * company and never the meter, card or line it was for.
 */
object Billers {
    private class Biller(
        /** As MoMo writes it, where a message has been seen; otherwise the name the company itself goes by. */
        val name: String,
        /** Words that only this company has in its name, written as [MatchKeys.normalize] does. */
        vararg val known: String,
        /** What MTN may call it, when that is the whole name: shops have these words in theirs too. */
        val alone: Set<String> = emptySet(),
    )

    private val billers = mapOf(
        PayRoute.AIRTIME to Biller("Airtime", "AIRTIME"),
        PayRoute.ELECTRICITY to Biller("MTN Cash Power", "CASH POWER", "CASHPOWER", "ELECTRICITY", "EUCL", "REG"),
        PayRoute.WATER to Biller("WASAC", "WASAC", alone = setOf("WATER", "WATER BILL")),
        PayRoute.IREMBO to Biller("IREMBO Ltd", "IREMBO"),
        // Ahead of TV: "Canal Box" is internet, "Canal" alone is CANAL+.
        PayRoute.CANALBOX to Biller("CanalBox", "CANALBOX", "CANAL BOX"),
        PayRoute.TV to Biller("Canalplus", "CANALPLUS", "CANAL", "STARTIMES", "STAR TIMES", "DSTV", alone = setOf("TV")),
        PayRoute.BUNDLES to Biller("Data Bundle MTN", "BUNDLE", "BUNDLES"),
        PayRoute.TAXES to Biller("RRA", "RRA", "REVENUE AUTHORITY", alone = setOf("TAX", "TAXES")),
    )

    /** Bills whose company MoMo may call something else than expected: no message about one has been seen, or of only one of the companies. */
    val UNSEEN = setOf(PayRoute.WATER, PayRoute.TV, PayRoute.CANALBOX, PayRoute.TAXES)

    /** What MoMo calls the company that [route] pays; null for a payment to a person, a shop or a bank. */
    fun nameOf(route: PayRoute): String? = billers[route]?.name

    /** Which meter, card or bill it was, "meter 12345678901", for a payment that MoMo's message says that of nowhere. */
    fun numberFor(kind: PayeeKind, digits: String): String? = when (kind) {
        PayeeKind.METER -> "meter $digits"
        PayeeKind.WATER -> "customer $digits"
        PayeeKind.IREMBO -> "bill $digits"
        PayeeKind.TV -> "card $digits"
        PayeeKind.CANALBOX -> "router $digits"
        PayeeKind.TAXES -> "declaration $digits"
        else -> null
    }?.takeIf { digits.isNotEmpty() }

    /** The bill that a payment to [name] is for; null when it is to anyone else. */
    fun routeOf(name: String?): PayRoute? {
        val whole = MatchKeys.normalize(name ?: return null)
        val words = " $whole "
        return billers.entries.firstOrNull { (_, biller) -> whole in biller.alone || biller.known.any { " $it " in words } }?.key
    }
}
