package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * What a payment that has no category yet was most likely for, so that one tap can file it. It goes by the words in the
 * payee's name that hint at something, by what others you pay are filed under whose payments are as large and at the
 * same time of the day, and by what a payment of that size is mostly for. A bet is never suggested.
 *
 * [all] is everything saved, with its amounts in RWF.
 */
class Likely(all: List<Categorized>) {
    /** Someone you pay, and what for. Each counts once: the shop you go to every day says no more about a new one than others. */
    private class Payee(val category: Category, val person: Boolean, val minor: Double, val atPart: DoubleArray, val weight: Double)

    private val payees: List<Payee> = all
        .filter { it.txn.direction == Direction.DEBIT && it.txn.currency == RWF && it.txn.amountMinor > 0 && it.matchKey != null && saysSomething(it) }
        .groupBy { it.matchKey to it.category.key }
        .values
        .map { payments ->
            Payee(
                category = payments.first().category,
                person = isToPerson(payments.first().txn),
                minor = payments.map { it.txn.amountMinor }.sorted()[payments.size / 2].toDouble(),
                atPart = DoubleArray(PARTS).also { parts -> payments.forEach { parts[partOf(it.txn)] += 1.0 / payments.size } },
                weight = if (payments.any { it.source == CategorySource.YOU || it.source == CategorySource.RULE }) PICKED else KNOWN,
            )
        }

    /** The [count] most likely categories of [payment], the likeliest first. */
    fun of(payment: Categorized, count: Int = 3): List<Category> {
        val t = payment.txn
        val points = LinkedHashMap<Category, Double>()
        fun add(category: Category, more: Double) = points.merge(category, more, Double::plus)

        usually(t).forEach { (category, more) -> add(category, more) }
        // Money put on a card names MTN's own company, and what the card buys on the internet has little to do with the
        // shops you pay by phone.
        val says = !BuiltInRules.isCardTopUp(t)
        // Of "Hair Designers" the first word says more.
        if (says) Hints.of(t.counterparty ?: t.description).forEachIndexed { word, hinted -> hinted.forEach { add(it, if (word == 0) HINTED else HINTED_LATER) } }
        if (says && t.currency == RWF && t.amountMinor > 0) {
            val alike = payees.map { it to alike(it, t) }
            // A few others say little yet; with many of them their shares decide.
            val sum = alike.sumOf { (_, weight) -> weight } + FEW
            alike.forEach { (payee, weight) -> add(payee.category, YOURS * weight / sum) }
        }
        return points.entries.sortedWith(compareByDescending<Map.Entry<Category, Double>> { it.value }.thenBy { Categories.all.indexOf(it.key) })
            .take(count)
            .map { it.key }
    }

    /** How much [payee] says about [t]: most when what they get is as much, at the same time of the day. */
    private fun alike(payee: Payee, t: Txn): Double {
        val asMuch = exp(-abs(ln(t.amountMinor / payee.minor)) / SPREAD)
        val sameTime = 0.5 + payee.atPart[partOf(t)]
        val sameKind = if (payee.person == isToPerson(t)) 1.0 else 0.2
        return payee.weight * asMuch * sameTime * sameKind
    }

    private companion object {
        const val RWF = "RWF"

        /** What you picked yourself says most: the app found nothing in those names either. */
        const val PICKED = 1.0
        const val KNOWN = 0.3
        const val HINTED = 3.0
        const val HINTED_LATER = 1.5
        const val YOURS = 6.0
        const val FEW = 1.5

        /** Of two payees the one that gets 2.7 times as much, or as little, counts for a quarter. */
        const val SPREAD = 0.7

        /** Above this a payment is rent, fees or something that lasts, rather than a day's shopping. */
        const val LARGE = 60_000L

        /** The night, the morning, around noon, the afternoon and the evening. */
        const val PARTS = 5
        const val NIGHT = 0
        const val MORNING = 1
        const val NOON = 2
        const val EVENING = 4

        fun partOf(t: Txn): Int = when (t.at.hour) {
            in 5..10 -> MORNING
            in 11..14 -> NOON
            in 15..17 -> 3
            in 18..21 -> EVENING
            else -> NIGHT
        }

        /** Money sent to a person, rather than paid to a shop. */
        fun isToPerson(t: Txn): Boolean = t.template == Template.MOMO_P2P_SENT || t.template == Template.MOMO_BANK_TRANSFER

        /** What is never suggested: what says nothing, and a bet. */
        private val NEVER = setOf(Categories.OTHER, Categories.FEES, Categories.CARD_PAYMENTS, Categories.BETTING)

        /** What the app always knows by the payee's name, so that a name it doesn't know is hardly one of these. */
        private val ALWAYS_KNOWN = setOf(Categories.AIRTIME_DATA, Categories.UTILITIES, Categories.TV_SUBSCRIPTIONS, Categories.CASH, Categories.SENT_PEOPLE, Categories.ONLINE_PAYMENTS)

        fun saysSomething(c: Categorized): Boolean = when {
            c.category in NEVER || c.category.type == CategoryType.INCOME || c.category.type == CategoryType.TRANSFER -> false
            c.source == CategorySource.YOU || c.source == CategorySource.RULE -> true
            else -> c.source == CategorySource.AUTO && c.category.type == CategoryType.SPENDING && c.category !in ALWAYS_KNOWN
        }

        /** What a payment of this size, at this time of the day, is mostly for in Rwanda. */
        fun usually(t: Txn): List<Pair<Category, Double>> = buildList {
            if (BuiltInRules.isCardTopUp(t)) {
                // One answer goes for all that was put on the card, so the size of this one says little: shops and
                // subscriptions on the internet, or the fees of a school or a course. A large one is fees more often.
                val fees = t.amountMinor > LARGE
                add(Categories.EDUCATION to if (fees) 2.1 else 1.8)
                add(Categories.SHOPPING to 2.0)
                add(Categories.TV_SUBSCRIPTIONS to 1.9)
                add(Categories.ONLINE_PAYMENTS to 1.0)
                return@buildList
            }
            if (t.template == Template.BINANCE_CARD_PAYMENT || t.currency != RWF) {
                // A card is mostly for shops on the internet, whatever they take.
                add(Categories.SHOPPING to 2.0)
                add(Categories.ONLINE_PAYMENTS to 1.9)
                add(Categories.TV_SUBSCRIPTIONS to 1.7)
                add(Categories.EATING_OUT to 1.0)
                return@buildList
            }
            val toPerson = isToPerson(t)
            when {
                t.amountMinor <= 1_500 -> {
                    add(Categories.TRANSPORT to 2.0)
                    add(Categories.GROCERIES to 1.9)
                    add(Categories.EATING_OUT to 1.6)
                    add(Categories.SHOPPING to 1.1)
                }
                t.amountMinor <= 5_000 -> {
                    add(Categories.EATING_OUT to 2.0)
                    add(Categories.GROCERIES to 1.9)
                    add(Categories.TRANSPORT to 1.6)
                    add(Categories.SHOPPING to 1.1)
                    add(Categories.PERSONAL_CARE to 1.0)
                }
                t.amountMinor <= 20_000 -> {
                    add(Categories.GROCERIES to 2.0)
                    add(Categories.EATING_OUT to 1.9)
                    add(Categories.SHOPPING to 1.6)
                    add(Categories.PERSONAL_CARE to 1.0)
                    add(Categories.HEALTH to 1.0)
                }
                t.amountMinor <= LARGE -> {
                    add(Categories.SHOPPING to 2.0)
                    add(Categories.GROCERIES to 1.8)
                    add(Categories.EATING_OUT to 1.5)
                    add(Categories.HOME_RENT to 1.2)
                }
                else -> {
                    add(Categories.HOME_RENT to 2.0)
                    add(Categories.SHOPPING to 1.9)
                    add(Categories.EDUCATION to 1.7)
                    add(Categories.HEALTH to 1.1)
                }
            }
            if (toPerson) add(Categories.GIFTS to 1.8)
            // Nobody has "Ltd" on the back of a motorcycle.
            if (Hints.isCompany(t.counterparty)) add(Categories.TRANSPORT to -1.0)
            when (partOf(t)) {
                NIGHT -> {
                    add(Categories.ENTERTAINMENT to 1.8)
                    add(Categories.EATING_OUT to 0.6)
                }
                MORNING -> add(Categories.TRANSPORT to 0.4)
                NOON, EVENING -> add(Categories.EATING_OUT to 0.5)
            }
        }
    }
}

/**
 * Words that say what a shop may be selling without being sure of it: "Trading" sells food as often as clothes. What is
 * certain is with the [Categorizer] already.
 */
internal object Hints {
    private class Entry(val category: Category, vararg val beginnings: String) {
        fun isIn(word: String): Boolean = beginnings.any { word.startsWith(it) || (word.length >= LONG && it.length >= TELLING && it in word) }
    }

    /**
     * What a word begins with: names are spelled in many ways, in three languages. The longer of these also count in the
     * middle of a long word, for names written in one, such as "Nezapharma".
     */
    private val entries = listOf(
        Entry(
            Categories.GROCERIES,
            "ALIMENT", "SUPERM", "EPICER", "MAGASIN", "DEPOT", "WHOLESALE", "DISTRIBUT", "TRADING", "TRADERS", "ENTERPRISE", "AGRO", "FARM",
            "FRUIT", "VEGETABLE", "LEGUME", "MILK", "AMATA", "ISOKO", "IDUKA", "FISH", "MEAT", "VIANDE",
        ),
        Entry(
            Categories.EATING_OUT,
            "RESTAU", "HOTEL", "MOTEL", "RESORT", "LODGE", "GARDEN", "TERRACE", "ROOFTOP", "CUISINE", "TAST", "DELI", "JUICE", "SMOOTHIE",
            "COFFEE", "WINE", "DRINK", "BEVERAGE", "LIQUOR", "BREW", "PATISS", "BOULANG", "CATER", "CHEF", "GOURMET",
        ),
        Entry(
            Categories.TRANSPORT,
            "TRANSPORT", "MOTOR", "AUTO", "SPARE", "TYRE", "LOGISTIC", "TRAVEL", "TOURS", "EXPRESS", "STATION", "ENERGIES", "OIL", "LUBRICANT", "RIDE", "DRIVER",
        ),
        Entry(
            Categories.SHOPPING,
            "COLLECTION", "DESIGN", "TAILOR", "COUTURE", "TEXTILE", "FABRIC", "COMPUTER", "TECH", "PLAZA", "WEAR", "SHOE", "SNEAKER", "JEWEL",
            "GADGET", "BUSINESS", "TRADING", "TRADERS", "ENTERPRISE",
        ),
        Entry(
            Categories.HOME_RENT,
            "CONSTRUCT", "BUILD", "CERAMIC", "PAINT", "DECOR", "INTERIOR", "PLUMB", "PROPERT", "RESIDENC", "MATTRESS", "MATELAS", "WOOD", "CARPENT", "QUINCA",
        ),
        Entry(Categories.HEALTH, "PHARM", "MEDIC", "DIAGNOS", "CLINI", "NURSING", "PHYSIO", "THERAP", "SANTE", "OPTI", "DENT"),
        Entry(Categories.PERSONAL_CARE, "HAIR", "COIFF", "COSMET", "BEAUT", "CUTS", "LAUNDR", "CLEANERS", "PRESSING", "SAUNA", "BARB", "SKIN", "PERFUME", "PARFUM"),
        Entry(Categories.EDUCATION, "EDUC", "LEARN", "STATIONER", "PAPETER", "PRINT", "ACADEM", "UNIVERS", "EXAM", "DRIVING"),
        Entry(Categories.ENTERTAINMENT, "ENTERTAIN", "SPORT", "ARENA", "MUSIC", "FESTIVAL", "PISCINE", "POOL", "STUDIO"),
        Entry(Categories.GIFTS, "FLOWER", "FLORIST", "GIFT", "MINISTRIES", "CHRIST"),
        Entry(Categories.ONLINE_PAYMENTS, "DIGITAL", "SOFTWARE", "SOLUTION", "ONLINE", "HOSTING"),
        Entry(Categories.INSURANCE, "ASSUR", "INSUR"),
    )

    private val COMPANY = setOf("LTD", "LIMITED", "LT", "SARL", "PLC", "CO", "COMPANY", "ENTERPRISE", "ENTERPRISES", "GROUP", "INC", "COOPERATIVE")

    /** What the words of [name] hint at, word by word; those that hint at nothing are left out. */
    fun of(name: String?): List<Set<Category>> {
        val words = name?.let(MatchKeys::normalize)?.split(' ')?.filter { it.isNotEmpty() }.orEmpty()
        // MTN stops after so many letters, in the middle of a word: "HILLVIEW GARDENS AND RESTAURAN".
        val cut = words.lastOrNull()?.takeIf { it.length >= 3 && name.orEmpty().trim().length >= CUT_AT }
        return words.map { word ->
            val hinted = entries.filter { it.isIn(word) }.mapTo(LinkedHashSet()) { it.category }
            if (word === cut) Keywords.beginningWith(word)?.let(hinted::add)
            hinted
        }.filter { it.isNotEmpty() }
    }

    fun isCompany(name: String?): Boolean = name != null && MatchKeys.normalize(name).split(' ').any { it in COMPANY }

    private const val CUT_AT = 30
    private const val LONG = 8
    private const val TELLING = 5
}
