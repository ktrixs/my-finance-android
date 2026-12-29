package app.myfinance.insights

import app.myfinance.parser.BinanceCardEmail
import app.myfinance.parser.Direction
import app.myfinance.parser.ImBankNames
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.util.Locale

/** Why a transaction has the category it has. */
enum class CategorySource {
    /** You picked it for this transaction. */
    YOU,

    /** A "use this every time" rule you made for this payee, or for a person you lend to. */
    RULE,

    /** The app knew it from the message (cash-out, airtime, a supermarket...). */
    AUTO,

    /** The app had no good guess: it sits in "Other" until you sort it. */
    UNSORTED,

    /** Money to or from someone you have an open loan with, small enough to be paying it back. */
    LOAN,

    /** The app's guess from the amount and who it went to: a small payment to a person is a moto fare. */
    GUESS,
}

data class Categorized(
    val txn: Txn,
    val category: Category,
    val source: CategorySource,
    /** Who the money went to or came from, as rules store it; null when the message names no one. */
    val matchKey: String?,
    /** Set to MoKash on MoMo's side of money moved to or from it, which MoMo's message can't always tell. */
    val otherSide: Wallet? = null,
    /**
     * Betting only: what this added to your winnings of the month. Of money back, the part on top of all that went in;
     * below 0 for a bet that took from them again. See [Betting].
     */
    val wonMinor: Long = 0,
    /** Of a payment, what came back of it. Of money that came back, what it is taken off. See [MoneyBack]. */
    val back: List<Back> = emptyList(),
) {
    val backMinor: Long get() = if (back.isEmpty()) 0 else back.sumOf { it.minor }

    /**
     * What the amount counts for: what a payment cost in the end, or what of the money that came back there was no payment
     * for. The whole amount wherever nothing came back.
     */
    val countsMinor: Long get() = txn.amountMinor - backMinor
}

/** What the app knows besides your rules: your name, and which guesses it may make. */
data class CategorizerSettings(
    /**
     * Your name as you typed it and as I&M's alerts greet you. Money between I&M and MoMo that names
     * you is your own money moving: neither spending nor income.
     */
    val ownerNames: List<String> = emptyList(),
    /** Payments to people in this range (RWF) are guessed to be transport fares. Null: no guessing. */
    val fareRangeMinor: LongRange? = DEFAULT_FARES,
) {
    companion object {
        /** What a moto ride costs, 500 to 3,000 RWF. */
        val DEFAULT_FARES = 500L..3_000L
    }
}

/**
 * Picks each transaction's category: your choice for that transaction first, then your rule for the
 * payee, then your own money moving, MoKash's too, then your rule for a person however their name is spelled, then
 * your own money again when only its other side tells (see [OwnTransfers]), then a payment that came back (see
 * [GivenBack]), then what the app can tell from the message or from who pays your salary, and last its guesses.
 */
class Categorizer(
    /** The oldest first. */
    rules: Map<String, String> = emptyMap(),
    private val settings: CategorizerSettings = CategorizerSettings(),
    /**
     * Everything saved: a transfer between your accounts is told by its other side, and the fare guess
     * leaves out people who are clearly not moto riders.
     */
    history: List<Txn> = emptyList(),
) {
    private val payeeRules = withShopsOfOldCodes(withPlainBankNames(rules.filterKeys { PersonNames.nameOfRule(it) == null }))

    /** What you filed someone under goes for their name however a message writes it. The latest rule counts. */
    private val samePeople: SamePeople by lazy { SamePeople.among(history) }
    private val rulesOfPeople: Map<String, String> by lazy { payeeRules.mapKeys { (key, _) -> samePeople.of(key) } }
    private val personRules = rules.mapNotNull { (key, category) -> PersonNames.nameOfRule(key)?.let { PersonNames.words(it) to category } }
    private val ownerWords = settings.ownerNames.map(PersonNames::words).filter { it.isNotEmpty() }
    private val ownTransfers: Set<Long> by lazy {
        OwnTransfers.find(history.filter { OwnTransfers.isBetweenBankAndMoMo(it) && mayBeOwn(it) }, ::isYours)
    }
    private val employers: Employers by lazy { Employers(history.filter(::isPayroll)) }

    /** The references of what you took out of MoKash. The same money reaches MoMo as received from yourself. */
    private val takenOutOfMokash: Set<String> by lazy {
        history.filter { it.template == Template.MOKASH_TAKEN_OUT }.mapNotNull { it.linkedReference }.toSet()
    }
    private val givenBack: Map<Long, Txn> by lazy { GivenBack.find(history) }
    private val notRiders: PersonIndex by lazy { PersonIndex(peopleNotRiders(history, settings.fareRangeMinor)) }
    private val riderCheck = HashMap<String, Boolean>()

    /** Each name split into words once: the same few people come up again and again. */
    private val wordsOf = HashMap<String, List<String>>()
    private fun words(name: String): List<String> = wordsOf.getOrPut(name) { PersonNames.words(name) }

    fun categorize(txn: Txn): Categorized {
        val key = MatchKeys.of(txn)
        Categories.byKey(txn.categoryOverride)?.let { return Categorized(txn, it, CategorySource.YOU, key) }
        // This payment bought USDT on Binance, or this money came from selling some: it is still yours,
        // saved rather than spent, and coming back from savings rather than earned.
        if (txn.conversionId != null && txn.wallet != Wallet.BINANCE) {
            return Categorized(txn, Categories.SAVINGS, CategorySource.AUTO, key)
        }
        // The USDT itself, whichever way it came to Binance or left it, is not income or spending either.
        if (txn.conversionId != null && txn.conversionId != txn.id) {
            return Categorized(txn, Categories.TRANSFERS, CategorySource.AUTO, key)
        }
        payeeRule(txn, key)?.let { return Categorized(txn, it, CategorySource.RULE, key) }
        withMokash(txn, key)?.let { return Categorized(txn, it, CategorySource.AUTO, key, otherSide = Wallet.MOKASH) }
        if (isOwnMoneyMoving(txn)) return Categorized(txn, Categories.TRANSFERS, CategorySource.AUTO, key)
        personRule(txn, key)?.let { return Categorized(txn, it, CategorySource.RULE, key) }
        if (txn.id in ownTransfers) return Categorized(txn, Categories.TRANSFERS, CategorySource.AUTO, key)
        // A payment that came back takes itself off what was spent, rather than counting as money earned.
        givenBack[txn.id]?.let { return Categorized(txn, categorize(it).category, CategorySource.AUTO, key) }
        val (category, sure) = BuiltInRules.categorize(txn)
        if (category == Categories.FROM_PEOPLE) {
            employers.categoryOf(txn)?.let { return Categorized(txn, it, CategorySource.AUTO, key) }
        }
        if (category == Categories.SENT_PEOPLE && isFare(txn)) {
            return Categorized(txn, Categories.TRANSPORT, CategorySource.GUESS, key)
        }
        return Categorized(txn, category, if (sure) CategorySource.AUTO else CategorySource.UNSORTED, key)
    }

    fun categorizeAll(txns: List<Txn>): List<Categorized> = txns.map(::categorize)

    /**
     * MoMo's side of money moved to or from MoKash: saved, or back out of what you saved. What MoKash lends goes
     * back to it, so that is neither spending nor income either.
     */
    private fun withMokash(t: Txn, payee: String?): Category? = when {
        t.wallet != Wallet.MOMO || payee == null -> null
        t.direction == Direction.CREDIT && t.reference in takenOutOfMokash -> Categories.SAVINGS
        payee.startsWith("n:MOKASH SAVINGS") -> Categories.SAVINGS
        payee.startsWith("n:MOKASH LOAN") -> Categories.TRANSFERS
        else -> null
    }

    /**
     * Money between your own accounts that names you: an I&M eKash transfer to or from your name (or
     * its reversal), MoMo money received from or sent to your name, or a MoMo transfer to your name at
     * I&M. The parser marks most of these when it knows your name; this also catches ones saved before
     * it did.
     */
    private fun isOwnMoneyMoving(t: Txn): Boolean {
        if (ownerWords.isEmpty()) return false
        val between = when (t.template) {
            Template.IMBANK_EMAIL_ALERT, Template.MOMO_P2P_SENT -> true
            Template.MOMO_RECEIVED, Template.MOMO_RECEIVED_WITH_SENDER_INFO -> true
            Template.MOMO_BANK_TRANSFER -> t.counterpartyBank == null || t.counterpartyBank == IMBANK
            else -> false
        }
        return between && ownerWords.any { names(t, it) }
    }

    /**
     * Whether the money went to or came from [person], however the message spells their name. I&M's lines about
     * mobile money can go on after the name: the reason typed for the transfer, and the bank's own code.
     */
    private fun names(t: Txn, person: List<String>): Boolean {
        val name = words(t.counterparty?.takeIf { it.isNotBlank() } ?: return false)
        return PersonNames.sameWords(person, name) ||
            (t.template == Template.IMBANK_EMAIL_ALERT && PersonNames.startsWith(name, person) && isMobileMoney(t))
    }

    private fun isMobileMoney(t: Txn): Boolean = MOBILE_MONEY.containsMatchIn(t.description ?: t.counterparty.orEmpty())

    /** Known to be your own money moving: your name is on it, or you filed it under your own accounts. */
    private fun isYours(t: Txn): Boolean =
        t.kind == TxKind.INTERNAL_TRANSFER || t.categoryOverride == Categories.TRANSFERS.key || isOwnMoneyMoving(t)

    /** What you placed somewhere else yourself is no transfer between your accounts, nor is what bought USDT. */
    private fun mayBeOwn(t: Txn): Boolean {
        val placed = placedByYou(t)
        if (placed != null) return placed == Categories.TRANSFERS
        return t.conversionId == null && (isOwnMoneyMoving(t) || personRule(t, MatchKeys.of(t)) == null)
    }

    /** Your pick for this transaction, or your rule for its payee. */
    private fun placedByYou(t: Txn): Category? =
        Categories.byKey(t.categoryOverride) ?: payeeRule(t, MatchKeys.of(t))

    /** Your rule for whoever [t] went to or came from, by their [key]. */
    private fun payeeRule(t: Txn, key: String?): Category? =
        if (key == null) null else Categories.byKey(payeeRules[key])?.takeIf { fits(it, t) }

    /** A salary paid into I&M, whose alert says so in words, unless you placed it somewhere else. */
    private fun isPayroll(t: Txn): Boolean = t.template == Template.IMBANK_EMAIL_ALERT && t.direction == Direction.CREDIT &&
        (placedByYou(t) ?: BuiltInRules.categorize(t).first) == Categories.SALARY

    /** Your rule for a person, whichever way the message spells their name: that you lend to them, or else where you filed another spelling. */
    private fun personRule(t: Txn, key: String?): Category? =
        Categories.byKey(lendTo(t) ?: ruleOfTheSamePerson(t, key))?.takeIf { fits(it, t) }

    private fun lendTo(t: Txn): String? =
        if (personRules.isEmpty() || t.template !in PERSON_TEMPLATES) null else personRules.firstOrNull { (person, _) -> names(t, person) }?.second

    private fun ruleOfTheSamePerson(t: Txn, key: String?): String? =
        if (key == null || payeeRules.isEmpty()) null else rulesOfPeople[samePeople.of(key)]?.takeIf { PersonNames.isPerson(t) }

    /**
     * The fare guess: money sent to a person's phone, in the fare range, to someone who isn't clearly a
     * friend. Someone who has sent you money, or got more than a fare from you, is not a moto rider.
     */
    private fun isFare(t: Txn): Boolean {
        val range = settings.fareRangeMinor ?: return false
        if (!wentToAPhone(t) || t.currency != "RWF" || t.amountMinor !in range) return false
        val name = t.counterparty?.takeIf { it.isNotBlank() } ?: return true
        if (ownerWords.any { names(t, it) }) return false
        val known = riderCheck.getOrPut(name) { notRiders.containsWords(words(name)) }
        return !known
    }

    companion object {
        internal const val IMBANK = "IMBANK"

        /** What I&M's lines for a payment made on its website start with, as match keys hold it. */
        private const val FROM_WEBSITE = "IB EKASH TO "

        /**
         * [rules] with one more for each made when the app still took I&M's typed reason, or its website's wording,
         * for part of the name: the rule for "ANGEL RUSARO PAYEE" goes on for "ANGEL RUSARO".
         */
        private fun withPlainBankNames(rules: Map<String, String>): Map<String, String> = rules + rules.mapNotNull { (key, category) ->
            val name = key.removePrefix(MatchKeys.NAME)
            val fromWebsite = name.startsWith(FROM_WEBSITE)
            val plain = when {
                fromWebsite -> ImBankNames.withoutEmptyReason(name.removePrefix(FROM_WEBSITE))
                name.endsWith("EE") -> ImBankNames.withoutEmptyReason(name)
                else -> name
            }
            (MatchKeys.NAME + plain).takeIf { plain != name && it !in rules }?.let { it to category }
        }

        /**
         * [rules] with one more for each made when every till of a shop still was a payee of its own: the rule for
         * "HILLVIEW MARKET 052341" goes on for "HILLVIEW MARKET". The latest of them counts.
         */
        private fun withShopsOfOldCodes(rules: Map<String, String>): Map<String, String> =
            rules.entries.mapNotNull { (key, category) -> MatchKeys.withoutCode(key).takeIf { it != key }?.let { it to category } }.toMap() + rules

        /** How I&M speaks of money going to or coming from a phone: "MB EKASH TO ...", "MOMO", "MOBILE MONEY". */
        private val MOBILE_MONEY = Regex("""\b(?:E-?KASH|MOMO|MOBILE\s*MONEY|WALLET)\b""", RegexOption.IGNORE_CASE)

        /** Layouts where the other side is a person: rules for a person apply to these only. */
        private val PERSON_TEMPLATES = setOf(
            Template.MOMO_P2P_SENT, Template.MOMO_RECEIVED, Template.MOMO_RECEIVED_WITH_SENDER_INFO,
            Template.MOMO_BANK_TRANSFER, Template.IMBANK_EMAIL_ALERT, null,
        )

        /**
         * A rule made from a payment applies to payments, one made from money received applies to
         * money received, so paying your landlord doesn't turn their transfers to you into rent.
         */
        fun fits(category: Category, txn: Txn): Boolean = when (category.type) {
            // Loans run both ways: what you lend comes back, what you borrow goes back.
            CategoryType.TRANSFER, CategoryType.LOAN -> true
            // So does betting: what comes back is taken off what went in.
            CategoryType.SPENDING -> txn.direction == Direction.DEBIT || txn.kind == TxKind.REFUND || category == Categories.BETTING
            CategoryType.INCOME -> txn.direction == Direction.CREDIT
        }

        /** Money sent to someone's phone: by MoMo to an MTN number, or by eKash to an Airtel one. */
        internal fun wentToAPhone(t: Txn): Boolean = t.template == Template.MOMO_P2P_SENT ||
            (t.template == Template.MOMO_BANK_TRANSFER && t.counterpartyBank?.startsWith("AIRTEL") == true)

        /** People who have sent you money, or got more than a fare from you: friends, family, not moto riders. */
        internal fun peopleNotRiders(history: List<Txn>, fares: LongRange?): List<String> {
            if (fares == null) return emptyList()
            return history.asSequence()
                .filter { t ->
                    when (t.direction) {
                        Direction.CREDIT -> t.kind == TxKind.INCOME && t.template in PERSON_TEMPLATES
                        Direction.DEBIT -> t.amountMinor > fares.last && t.currency == "RWF" &&
                            (wentToAPhone(t) || t.template == Template.IMBANK_EMAIL_ALERT)
                    }
                }
                .mapNotNull { it.counterparty?.takeIf(String::isNotBlank) }
                .distinctBy(MatchKeys::normalize)
                .toList()
        }
    }
}

/** What the app can tell on its own, from the message layout and the payee's name. */
internal object BuiltInRules {
    /** Money put on MoMo's virtual card, which is then spent on the internet. */
    fun isCardTopUp(t: Txn, text: String = searchText(t)): Boolean =
        t.template == Template.MOMO_REQUEST_TO_PAY && t.direction == Direction.DEBIT && text.contains("MOBILE MONEY RWANDA")

    fun categorize(t: Txn): Pair<Category, Boolean> {
        if (t.kind == TxKind.INTERNAL_TRANSFER) return Categories.TRANSFERS to true
        // Winnings, and what was never bet: by who sent it, since a friend can write "bet" as well.
        if (t.direction == Direction.CREDIT && t.counterparty?.let(MatchKeys::normalize)?.let(Keywords::isBetting) == true) {
            return Categories.BETTING to true
        }
        val text = searchText(t)
        return when (t.template) {
            Template.MOMO_ADVANCE_USED, Template.MOMO_ADVANCE_REPAID, Template.MOMO_BANK_DEPOSIT ->
                Categories.TRANSFERS to true
            Template.MOMO_CASH_OUT -> Categories.CASH to true
            Template.MOMO_P2P_SENT, Template.MOMO_BANK_TRANSFER ->
                (Keywords.match(text, Direction.DEBIT) ?: Categories.SENT_PEOPLE) to true
            Template.MOMO_BILL_PAYMENT -> Keywords.match(text, Direction.DEBIT)?.let { it to true }
                ?: (Categories.OTHER to false)
            Template.MOMO_REQUEST_TO_PAY -> when {
                // MTN's own company tops up its virtual card this way. What the card then paid for no message says, so
                // that is asked once: school fees for one, subscriptions for another.
                isCardTopUp(t, text) -> Categories.CARD_PAYMENTS to false
                else -> (Keywords.match(text, Direction.DEBIT) ?: Categories.ONLINE_PAYMENTS) to true
            }
            Template.MOMO_RECEIVED, Template.MOMO_RECEIVED_WITH_SENDER_INFO -> when {
                // Money left on MoMo's virtual card coming back lowers card spending.
                t.kind == TxKind.REFUND && text.contains("CARD OFFLOAD") -> Categories.CARD_PAYMENTS to true
                t.kind == TxKind.REFUND -> Categories.REFUNDS to true
                text.contains("WITHDRAWAL") -> Categories.OTHER_INCOME to true
                else -> (Keywords.match(text, Direction.CREDIT) ?: Categories.FROM_PEOPLE) to true
            }
            Template.MOMO_MERCHANT_PAYMENT -> Keywords.match(text, Direction.DEBIT)?.let { it to true }
                ?: (Categories.OTHER to false)
            Template.MOKASH_SAVED, Template.MOKASH_TAKEN_OUT -> Categories.TRANSFERS to true
            Template.MOKASH_INTEREST -> Categories.OTHER_INCOME to true
            Template.BINANCE_CARD_PAYMENT -> CardShops.categoryOf(t.counterparty)?.let { it to true } ?: (Categories.CARD_PAYMENTS to false)
            Template.BINANCE_PAY_PURCHASE, Template.BINANCE_PAY_TRANSFER -> when {
                t.kind == TxKind.REFUND -> Categories.REFUNDS
                t.direction == Direction.CREDIT -> Categories.FROM_PEOPLE
                t.template == Template.BINANCE_PAY_TRANSFER -> Categories.SENT_PEOPLE
                else -> CardShops.categoryOf(t.counterparty) ?: Categories.ONLINE_PAYMENTS
            } to true
            // Crypto from and to other wallets is a transfer, unless you had typed it in as something else.
            Template.BINANCE_DEPOSIT, Template.BINANCE_WITHDRAWAL, Template.IMBANK_EMAIL_ALERT, null -> generic(t, text)
        }
    }

    private fun generic(t: Txn, text: String): Pair<Category, Boolean> {
        if (t.direction == Direction.CREDIT) {
            if (t.kind == TxKind.REFUND) return Categories.REFUNDS to true
            Keywords.match(text, Direction.CREDIT)?.let { return it to true }
            return if (t.counterparty != null) Categories.FROM_PEOPLE to true else Categories.OTHER_INCOME to false
        }
        // "SCHOOL FEES" typed as the reason of a transfer you made is no charge of the bank's.
        val madeByYou = madeByYou(t)
        Keywords.match(text, Direction.DEBIT, bankCharges = !madeByYou)?.let { return it to true }
        // "MB EKASH TO <name>" from I&M: money sent to someone's MoMo.
        if (t.source == SourceChannel.EMAIL && t.counterparty != null && (madeByYou || t.description == null)) {
            return Categories.SENT_PEOPLE to true
        }
        return Categories.OTHER to false
    }

    /**
     * The bank or network a transfer went to says where someone keeps their money, not what it was for: money
     * sent to a friend "at AIRTEL", or by I&M's "MB MTN MOMO TO 250780000111", isn't airtime.
     */
    private fun searchText(t: Txn): String {
        val alert = t.template == Template.IMBANK_EMAIL_ALERT
        return listOfNotNull(t.counterparty, t.description, t.counterpartyBank.takeIf { t.template != Template.MOMO_BANK_TRANSFER })
            .joinToString(" ") { MatchKeys.normalize(if (alert) it.replace(TO_A_PHONE, " ") else it) }
    }

    /** I&M starts a transfer made in its phone app with "MB", and one made on its website with "IB". */
    private fun madeByYou(t: Txn): Boolean = t.description?.let(MADE_BY_YOU::containsMatchIn) == true

    private val TO_A_PHONE = Regex("""^(?:MB|IB)\s+\w+\s+(?:MOMO|MONEY)\s+TO\s+\d+""", RegexOption.IGNORE_CASE)
    private val MADE_BY_YOU = Regex("""^(?:\d+\s+)?(?:MB|IB)\s""", RegexOption.IGNORE_CASE)
}

/**
 * What a payment with the Binance card or Binance Pay was for, by the shop. Those are mostly online and abroad, so this
 * goes by web addresses too, and by names that mean something else on MoMo: there, "CLAUDE" is a person.
 */
internal object CardShops {
    fun categoryOf(shop: String?): Category? {
        if (shop.isNullOrBlank()) return null
        return (if (BinanceCardEmail.isWebAddress(shop)) byAddress(shop) else null) ?: Keywords.matchShop(MatchKeys.normalize(shop))
    }

    /** Universities have addresses in ".edu" or ".ac.uk", governments in ".gov", ".gouv.fr" or ".go.ke". */
    private fun byAddress(address: String): Category? {
        val labels = address.lowercase(Locale.ROOT).trimEnd('/').split('.')
        val inCountry = labels.size > 2 && labels.last().length == 2
        val kind = if (inCountry) labels[labels.size - 2] else labels.last()
        return when {
            kind == "edu" || (inCountry && kind == "ac") -> Categories.EDUCATION
            kind == "gov" || (inCountry && (kind == "gouv" || kind == "go")) -> Categories.TAXES_GOV
            else -> null
        }
    }
}

/** Words in payee names and bank descriptions that give the category away. Whole words only. */
internal object Keywords {
    internal class Entry(val category: Category, val words: List<String>)

    /**
     * MoMo names the company behind a betting site rather than the site: Fidotech runs Winner, Cheza Rwanda Games
     * runs Gorilla Games and Choplife runs betPawa.
     */
    private val betting = Entry(
        Categories.BETTING,
        listOf(
            "BET", "BETS", "BETTING", "BOOKMAKER", "CASINO", "JACKPOT", "LOTTO", "LOTTERY",
            "FIDOTECH", "WINNER RWANDA", "CHEZA RWANDA GAMES", "CHEZA GAMES", "GORILLA GAMES", "CHOPLIFE", "BETPAWA",
            "FORTEBET", "ELEPHANTBET", "BETWAY", "PREMIERBET", "FORZZA", "MOJA RWANDA",
            "SPORTYBET", "SPORTPESA", "BET365", "1XBET", "22BET", "MELBET", "BETWINNER", "PARIPESA", "HELABET", "LINEBET",
            "BETFAIR", "BWIN", "UNIBET", "POKERSTARS", "DRAFTKINGS", "FANDUEL",
        ),
    )

    // First match wins, so the narrower lists come first.
    internal val debit = listOf(
        Entry(
            Categories.FEES,
            listOf(
                "CHARGE", "CHARGES", "COMMISSION", "FEE", "FEES", "EXCISE", "LEDGER FEE", "SMS ALERT",
                "MAINTENANCE", "SERVICE CHARGE", "STAMP DUTY", "VAT COMPONENT",
                // I&M's charge for sending to a phone by its number.
                "MOBILE PAYMENT MTN", "MOBILE PAYMENT AIRTEL",
            ),
        ),
        Entry(Categories.CASH, listOf("ATM", "CASH WITHDRAWAL", "WITHDRAWAL")),
        Entry(
            Categories.SAVINGS,
            listOf("BINANCE", "EJO HEZA", "SAVINGS", "SACCO", "INVESTMENT", "INVEST", "TREASURY BOND"),
        ),
        Entry(
            Categories.UTILITIES,
            listOf(
                "CASH POWER", "CASHPOWER", "ELECTRICITY", "REG", "EUCL", "WASAC", "WATER", "BBOXX", "MOBISOL",
                "ENGIE", "SOLAR",
            ),
        ),
        Entry(
            Categories.AIRTIME_DATA,
            listOf(
                "AIRTIME", "BUNDLE", "BUNDLES", "INTERNET", "DATA", "MTN", "AIRTEL", "WIFI", "FIBER", "FIBRE",
                "CANALBOX", "LIQUID",
            ),
        ),
        Entry(
            Categories.TV_SUBSCRIPTIONS,
            listOf(
                "CANAL", "CANALPLUS", "CANAL PLUS", "DSTV", "GOTV", "STARTIMES", "STAR TIMES", "NETFLIX", "SHOWMAX",
                "SPOTIFY", "YOUTUBE", "APPLE", "ICLOUD", "GOOGLE", "PRIME VIDEO", "DISNEY", "OPENAI", "CHATGPT",
            ),
        ),
        Entry(
            Categories.GROCERIES,
            listOf(
                "SUPERMARKET", "SUPERMARCHE", "SUPER MARKET", "MARKET", "MARCHE", "ALIMENTATION", "GROCERY",
                "GROCERIES", "BUTCHERY", "BUTCHER", "BOUCHERIE", "MINIMARKET", "MINI MARKET", "SIMBA", "T2000",
                "CARREFOUR", "FRESH", "DAIRY",
            ),
        ),
        Entry(
            Categories.EATING_OUT,
            listOf(
                "RESTAURANT", "RESTO", "CAFE", "COFFEE", "KAWA", "BAR", "PUB", "GRILL", "PIZZA", "PIZZERIA", "BURGER",
                "BURGERS", "CHICKEN", "KFC", "JAVA HOUSE", "BAKERY", "PATISSERIE", "BOULANGERIE", "BISTRO",
                "BRASSERIE", "LOUNGE", "CANTEEN", "CANTINE", "BROCHETTE", "KITCHEN", "EATERY", "SNACK", "SNACKS",
                "FOOD", "FOODS", "ICE CREAM",
            ),
        ),
        Entry(
            Categories.TRANSPORT,
            listOf(
                "FUEL", "PETROL", "PETROLEUM", "SERVICE STATION", "FILLING STATION", "ENGEN", "KOBIL", "MERU",
                "RUBIS", "TOTALENERGIES", "TOTAL ENERGIES", "GULF", "OILCOM", "TAXI", "CAB", "MOTO", "YEGO", "MOVE",
                "UBER", "BOLT", "VOLKSWAGEN", "BUS", "RITCO", "VOLCANO", "TAP & GO", "TAP AND GO", "AC GROUP",
                "PARKING", "CAR WASH", "GARAGE", "RWANDAIR", "AIRLINE", "AIRLINES", "AIRWAYS", "FLIGHT", "TRANSPORT",
            ),
        ),
        Entry(
            Categories.HEALTH,
            listOf(
                "PHARMACY", "PHARMACIE", "PHARMA", "CLINIC", "CLINIQUE", "HOSPITAL", "HOPITAL", "POLYCLINIC",
                "POLYCLINIQUE", "DENTAL", "DENTIST", "MEDICAL", "HEALTH", "HEALTHCARE", "LABORATORY", "LABORATOIRE",
                "OPTICAL", "OPTIQUE", "DOCTOR", "KING FAISAL", "CHUK",
            ),
        ),
        Entry(
            Categories.EDUCATION,
            listOf(
                "SCHOOL", "SCHOOLS", "ECOLE", "ACADEMY", "ACADEMIE", "UNIVERSITY", "UNIVERSITE", "COLLEGE", "INSTITUTE",
                "INSTITUT", "TRAINING", "BOOKSHOP", "LIBRAIRIE", "BOOKS", "TUITION", "NURSERY", "KINDERGARTEN", "LYCEE",
                "COURSERA", "UDEMY",
            ),
        ),
        Entry(
            Categories.PERSONAL_CARE,
            listOf(
                "SALON", "BARBER", "BARBERSHOP", "BEAUTY", "SPA", "COSMETICS", "COSMETIQUE", "GYM", "FITNESS",
                "WELLNESS", "MASSAGE", "NAILS",
            ),
        ),
        betting,
        Entry(
            Categories.ENTERTAINMENT,
            listOf(
                "CINEMA", "MOVIES", "GAMES", "GAMING", "CLUB", "NIGHTCLUB", "EVENT", "EVENTS", "TICKET", "TICKETS",
                "CONCERT", "ZOO", "MUSEUM", "PLAYSTATION", "STEAM",
            ),
        ),
        Entry(
            Categories.INSURANCE,
            listOf(
                "INSURANCE", "ASSURANCE", "ASSURANCES", "SANLAM", "RADIANT", "BRITAM", "SONARWA", "MUA", "MUTUELLE",
                "RSSB", "OLD MUTUAL",
            ),
        ),
        Entry(
            Categories.TAXES_GOV,
            listOf(
                "IREMBO", "RRA", "REVENUE AUTHORITY", "TAX", "TAXES", "IMPOT", "GOVERNMENT", "MINISTRY", "DISTRICT",
                "CITY OF KIGALI", "RURA", "NIDA", "PASSPORT", "IMMIGRATION", "POLICE", "COURT", "NOTARY",
            ),
        ),
        Entry(
            Categories.GIFTS,
            listOf(
                "CHURCH", "EGLISE", "PARISH", "PAROISSE", "MOSQUE", "DONATION", "DONATIONS", "CHARITY", "FOUNDATION",
                "OFFERING", "TITHE", "WEDDING", "UBUKWE", "INKUNGA", "BIRTHDAY",
            ),
        ),
        Entry(
            Categories.HOME_RENT,
            listOf(
                "RENT", "LOYER", "RENTAL", "HOUSING", "REAL ESTATE", "ESTATE", "APARTMENT", "APARTMENTS", "PROPERTY",
                "FURNITURE", "MEUBLES", "HARDWARE", "QUINCAILLERIE", "GAZ", "COOKING GAS", "LPG",
            ),
        ),
        Entry(
            Categories.SHOPPING,
            listOf(
                "BOUTIQUE", "SHOP", "SHOPS", "STORE", "STORES", "MALL", "FASHION", "CLOTHING", "CLOTHES", "SHOES",
                "ELECTRONICS", "PHONES", "JUMIA", "AMAZON", "ALIEXPRESS", "SHEIN", "TEMU", "KIKUU", "IKEA",
            ),
        ),
    )

    internal val credit = listOf(
        Entry(Categories.SALARY, listOf("SALARY", "SALAIRE", "PAYROLL", "WAGES", "WAGE", "PAY", "STIPEND")),
        Entry(Categories.REFUNDS, listOf("REFUND", "REVERSAL", "REVERSED", "CASHBACK")),
        Entry(Categories.SAVINGS, listOf("BINANCE", "EJO HEZA", "SACCO")),
    )

    /** What only the name of a shop paid by card can say; a payment on MoMo with these words is something else. */
    private val shops = listOf(
        Entry(
            Categories.TV_SUBSCRIPTIONS,
            listOf(
                "SUB", "SUBSCR", "SUBSCRIPTION", "SUBSCRIPTIONS", "MEMBERSHIP", "ADOBE", "ANTHROPIC", "AUDIBLE", "CANVA",
                "CLAUDE", "DROPBOX", "GITHUB", "LINKEDIN", "MICROSOFT", "NOTION", "PATREON", "SUBSTACK", "TRADINGVIEW",
            ),
        ),
        Entry(Categories.ENTERTAINMENT, listOf("STEAMGAMES", "NINTENDO", "XBOX")),
    )

    private val debitIndex = Index(debit)
    private val paymentIndex = Index(debit.filter { it.category != Categories.FEES })
    private val shopIndex = Index(shops + debit.filter { it.category != Categories.FEES })
    private val creditIndex = Index(credit)
    private val bettingIndex = Index(listOf(betting))

    /**
     * [text] must already be normalized (see [MatchKeys.normalize]). [bankCharges] tells whether the line can be one
     * the bank wrote for a charge of its own; MoMo states its fees with the payment, never as a payment.
     */
    fun match(text: String, direction: Direction, bankCharges: Boolean = false): Category? = when {
        direction == Direction.CREDIT -> creditIndex
        bankCharges -> debitIndex
        else -> paymentIndex
    }.match(text)

    /** As [match], for the name of a shop paid by card. */
    fun matchShop(name: String): Category? = shopIndex.match(name)

    /** Whether [name] is a betting company's. */
    fun isBetting(name: String): Boolean = bettingIndex.match(name) != null

    /** The category of the words that begin like [word], for a name a message cut short in the middle of one. */
    fun beginningWith(word: String): Category? = debit
        .firstOrNull { entry -> entry.category != Categories.FEES && entry != betting && entry.words.any { it.startsWith(word) } }
        ?.category

    /** The words of [entries] by their first word, so a text is read once however many words there are. */
    private class Index(private val entries: List<Entry>) {
        /** A word or phrase, and the place of its category in the list. */
        private class Phrase(val text: String, val place: Int)

        private val byFirstWord: Map<String, List<Phrase>> = entries
            .flatMapIndexed { place, entry -> entry.words.map { Phrase(it, place) } }
            .groupBy { phrase -> phrase.text.takeWhile(MatchKeys::isKeyLetter) }

        fun match(text: String): Category? {
            var best = entries.size
            var start = 0
            while (start < text.length) {
                if (!MatchKeys.isKeyLetter(text[start])) {
                    start++
                    continue
                }
                var end = start + 1
                while (end < text.length && MatchKeys.isKeyLetter(text[end])) end++
                byFirstWord[text.substring(start, end)]?.forEach { phrase ->
                    if (phrase.place < best && phrase.isAt(text, start)) best = phrase.place
                }
                start = end
            }
            return entries.getOrNull(best)?.category
        }

        private fun Phrase.isAt(whole: String, start: Int): Boolean {
            val end = start + text.length
            return whole.startsWith(text, start) && (end == whole.length || !MatchKeys.isKeyLetter(whole[end]))
        }
    }
}
