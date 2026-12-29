package app.myfinance.ui.payee

import androidx.compose.runtime.Immutable
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.insights.Analytics
import app.myfinance.insights.Categories
import app.myfinance.insights.Categorized
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.insights.CategoryType
import app.myfinance.insights.LoanAccount
import app.myfinance.insights.LoanEntry
import app.myfinance.insights.LoanStep
import app.myfinance.insights.PersonNames
import app.myfinance.insights.Rhythm
import app.myfinance.insights.ShopNames
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import app.myfinance.pay.PhoneNumbers
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.ask
import app.myfinance.ui.components.toItem
import app.myfinance.ui.pay.PayText
import app.myfinance.ui.pay.payAgain
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** What one month with a shop or a person came to, or all of them. */
@Immutable
data class PayeeSum(
    /** What you spent there, less what came back: below 0 when a betting company gave back more. Of someone who pays you, what they paid. */
    val minor: Long = 0,
    /** How many payments made it. One that came back whole is none. */
    val times: Int = 0,
    /** What came back of these payments, already taken off [minor]. */
    val backMinor: Long = 0,
    /** What else someone you pay sent you. No loans. */
    val cameInMinor: Long = 0,
    /** What you sent someone who pays you. No loans. */
    val wentOutMinor: Long = 0,
) {
    val nothing: Boolean get() = times == 0 && backMinor == 0L && cameInMinor == 0L
}

/** What was lent between you and someone, from the day the open part of it began. */
@Immutable
data class LoanSum(
    /** The loan's own key, which may be another spelling than the page's. */
    val key: String,
    val name: String,
    val currency: String,
    /** Positive: they owe you. Negative: you owe them. Zero: all of it is back. */
    val balanceMinor: Long,
    /** It was you who lent. */
    val youLent: Boolean,
    val since: LocalDate,
    /** All that was lent since then, or borrowed, */
    val lentMinor: Long,
    /** and how much of that is back. */
    val backMinor: Long,
)

/** One line of everything there was: a payment, or a loan settled in cash. */
@Immutable
data class PayeeEntry(
    /** Null for what went by no account. */
    val txnId: Long?,
    /** For a settlement, to take it back. */
    val settlementId: Long?,
    val title: String,
    /** The account it went by, and what that is called. */
    val account: Wallet?,
    val accountName: String?,
    val under: String,
    /** What it counts for, as in every list: with what came back taken off. */
    val signedMinor: Long,
    val currency: String,
    /** What it counts for in RWF, when it is in something else. */
    val rwfMinor: Long? = null,
    /** All of it came back, or it is what did: it is in none of the sums, and grey. */
    val cancelled: Boolean = false,
)

@Immutable
data class PayeeUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val name: String = "",
    /** "Code 05234" or "0780 000 001", where a message tells it. */
    val known: String? = null,
    val person: Boolean = false,
    /** A shop as you walk into, or on the internet. Not a person, and not one that sends bills. */
    val shop: Boolean = false,
    /** They pay you: the months are what came from them. */
    val paysYou: Boolean = false,
    val currency: String = LedgerRow.RWF,
    /** What it is filed under. */
    val category: Category = Categories.OTHER,
    /** You said so for everything there, once and for all. */
    val always: Boolean = false,
    /** The app only guesses it. */
    val guess: Boolean = false,
    /** The payment that all of them are filed by. Null for what can't be filed by its payee. */
    val filedBy: Long? = null,
    /** It asks what they were for, or says what was just made of the answer. */
    val asks: TxItem? = null,
    /** Six months, the oldest first. Empty when there was nothing in any of them. */
    val months: List<Pair<YearMonth, Long>> = emptyList(),
    /** The one of them that [shown] is of; null for everything there ever was. */
    val month: YearMonth? = null,
    val shown: PayeeSum = PayeeSum(),
    /** How often, "every Saturday", as long as it still goes on. */
    val rhythm: String? = null,
    /** What it mostly comes to, */
    val usualMinor: Long? = null,
    /** or always, to the franc. */
    val sameEachTime: Boolean = false,
    /** What is open between you, or if there was nothing else, what was. */
    val loan: LoanSum? = null,
    /** Words for the button that pays there again, and the payment it goes by. */
    val payAgain: String? = null,
    val payAgainId: Long? = null,
    val ever: PayeeSum = PayeeSum(),
    /** Everything that went to them and came from them, loans too, as the list adds up. */
    val outMinor: Long = 0,
    val inMinor: Long = 0,
    val since: LocalDate? = null,
    /** Newest first. */
    val entries: List<PayeeEntry> = emptyList(),
    /** None of this is yours yet, so there is nothing to file, pay or say here. */
    val example: Boolean = false,
) {
    val nothing: Boolean get() = !loading && entries.isEmpty()
}

/** What leads to the page of a shop or a person from elsewhere. */
@Immutable
data class PayeeLink(
    val payee: String,
    val name: String,
    /** What the page has, as the page of one of the payments says it: "All payments to Hillview Market". */
    val title: String,
    /** How many there are, and what they came to: "25 since July, 382,900 RWF in all". */
    val inShort: String,
    val category: Category,
)

object PayeeStateBuilder {
    const val MONTHS = 6

    /** Fewer payments than these say nothing about what is usual. */
    private const val A_FEW = 3
    private const val LATELY = 15

    /**
     * The page of the shop or person [payee] (see [Ledger.payeeOf]). It opens at the month [asked] for by a list of what you
     * paid, or [picked] on it since, and otherwise at the latest with anything in it. What it says of a month is what that
     * list says, so asked for one it is about what you paid them, also when they sent you more. Where a payment was
     * [justFiled], that is said, and can be taken back, for as long as the page is open.
     */
    fun build(
        ledger: Ledger, payee: String, today: LocalDate, asked: YearMonth? = null, picked: YearMonth? = null,
        currency: String = LedgerRow.RWF, justFiled: Set<Long> = emptySet(),
    ): PayeeUiState {
        val key = ledger.people.of(payee)
        val rows = ledger.byPayee[key].orEmpty()
        if (rows.isEmpty()) return PayeeUiState(loading = false, today = today)
        val accounts = ledger.loans.accounts.filter { ledger.people.of(it.key) == key }
        val sums = Sums(ledger, rows, currency, paid = asked != null)

        val current = YearMonth.from(today)
        val last = if (asked != null && asked < current.minusMonths(MONTHS - 1L)) asked else current
        val six = (MONTHS - 1L downTo 0).map { last.minusMonths(it) }
        val byMonth = six.associateWith { month -> sums.of { it.txn.isIn(month) } }
        val begins = ledger.countedIn(currency).filter { it.txn.currency == currency }.minOfOrNull { it.txn.date }?.let(YearMonth::from)
        val month = (picked ?: asked)?.takeIf { it in byMonth } ?: six.lastOrNull { !byMonth.getValue(it).nothing }
        val ever = sums.of { true }
        val lately = sums.shown.sortedByDescending { it.txn.at }
        val usual = lately.take(LATELY).map { it.countsMinor }.takeIf { it.size >= A_FEW }?.sorted()

        val open = accounts.filter { it.isOpen }.let { open -> open.firstOrNull { it.currency == currency } ?: open.firstOrNull() }
        val settled = accounts.firstOrNull().takeIf { ever.nothing }
        val person = isPerson(rows) || accounts.isNotEmpty()
        val again = rows.firstOrNull { row -> payAgain(row) != null }
        val category = sums.category ?: if (accounts.isNotEmpty()) Categories.LOANS else rows.first().categorized.category
        val sources = rows.filter { it.categorized.category == category }.map { it.categorized.source }

        // The ones that are here because of a loan have another name in their message, or none.
        val own = rows.filter { it.categorized.matchKey?.let(ledger.people::of) == key }
        val example = ledger.example != null
        val asking = own.takeIf { !example }?.let { rows -> rows.firstOrNull { it.id in justFiled } ?: rows.firstOrNull { it.unsorted } }
        val wayOfMost = if (sums.paysYou) Direction.CREDIT else Direction.DEBIT
        return PayeeUiState(
            loading = false,
            today = today,
            name = ledger.nameOf(key),
            known = own.firstNotNullOfOrNull(::known),
            person = person,
            shop = !person && rows.any { it.entity.template in SHOPS },
            paysYou = sums.paysYou,
            currency = currency,
            category = category,
            always = CategorySource.RULE in sources,
            guess = sources.firstOrNull() == CategorySource.GUESS,
            filedBy = if (example) null else asking?.id ?: own.firstOrNull { it.entity.direction == wayOfMost }?.id ?: own.firstOrNull()?.id,
            asks = asking?.toItem(today)?.copy(ask = ledger.ask(asking, today)),
            // Nothing is known of the months before the app's first transaction, so those have no bar.
            months = if (byMonth.values.any { it.times > 0 }) six.filter { begins == null || it >= begins }.map { it to byMonth.getValue(it).minor } else emptyList(),
            month = month,
            shown = month?.let(byMonth::get) ?: ever,
            rhythm = Rhythm.of(lately.map { it.txn.date }, today),
            usualMinor = usual?.let { it[it.size / 2] },
            sameEachTime = usual != null && usual.first() == usual.last(),
            loan = open?.let(::openLoan) ?: settled?.let(::settledLoan),
            payAgain = again?.takeIf { !example }?.let(::payAgain),
            payAgainId = again?.takeIf { !example }?.id,
            ever = ever,
            outMinor = sums.all.filter { it.txn.direction == Direction.DEBIT }.sumOf { it.countsMinor },
            inMinor = sums.all.filter { it.txn.direction == Direction.CREDIT }.sumOf { it.countsMinor },
            since = rows.last().categorized.txn.date,
            entries = entries(ledger, rows, accounts, category, person, today),
            example = example,
        )
    }

    /** The way to the page of [payee], one of [Ledger.byPayee]. */
    fun link(ledger: Ledger, payee: String, today: LocalDate): PayeeLink {
        val rows = ledger.byPayee.getValue(payee)
        val sums = Sums(ledger, rows, LedgerRow.RWF)
        val category = sums.category ?: rows.first().categorized.category
        val name = ledger.nameOf(payee)
        val first = rows.last().categorized.txn.date
        val minor = sums.of { true }.minor
        return PayeeLink(
            payee,
            name,
            title = when {
                sums.paysYou -> "Everything from $name"
                isPerson(rows) || category.type == CategoryType.LOAN || category == Categories.BETTING -> "Everything with $name"
                else -> "All payments to $name"
            },
            inShort = when {
                rows.size == 1 -> "Once, on " + first.format(if (first.year == today.year) DAY else DAY_YEAR)
                minor > 0 -> "${rows.size} ${since(first, today)}, ${Money.format(minor, LedgerRow.RWF)} in all"
                else -> "${rows.size} ${since(first, today)}"
            },
            category,
        )
    }

    private fun isPerson(rows: List<LedgerRow>): Boolean = rows.count { PersonNames.isPerson(it.categorized.txn) } * 2 > rows.size

    /** "since July", "since 3 December" for this month, "since July 2025" for another year. */
    fun since(day: LocalDate, today: LocalDate): String = "since " + when {
        YearMonth.from(day) == YearMonth.from(today) -> day.format(DAY)
        day.year == today.year -> day.format(MONTH_NAME)
        else -> day.format(MONTH_YEAR)
    }

    /** Adds up one payee's [rows] the way the lists do that lead here. For one of what you [paid], that comes first if there is any. */
    private class Sums(private val ledger: Ledger, rows: List<LedgerRow>, currency: String, paid: Boolean = false) {
        val all: List<Categorized> = rows.map { it.countedIn(currency) }.filter { it.txn.currency == currency }
        private val income = all.filter { it.category.type == CategoryType.INCOME && it.txn.direction == Direction.CREDIT && it.countsMinor > 0 }
        private val paidMinor: Long? = place(all)?.let { it.amountMinor + it.backMinor }
        val paysYou: Boolean = (paidMinor == null || !paid) && income.sumOf { it.countsMinor } > (paidMinor ?: 0)

        /** The payments the months are made of. */
        val shown: List<Categorized> =
            if (paysYou) income else all.filter { it.category.type == CategoryType.SPENDING && it.txn.direction == Direction.DEBIT && it.countsMinor > 0 }

        /** What most of these are filed under. */
        val category: Category? = if (paysYou) income.groupingBy { it.category }.eachCount().maxByOrNull { it.value }?.key else place(all)?.category

        fun of(part: (Categorized) -> Boolean): PayeeSum {
            val list = all.filter(part)
            val place = place(list)
            if (paysYou) return income.filter(part).let { came -> PayeeSum(came.sumOf { it.countsMinor }, came.size, wentOutMinor = place?.amountMinor ?: 0) }
            val other = list.filter { it.txn.direction == Direction.CREDIT && it.category.type != CategoryType.LOAN && it.category != Categories.BETTING }
            return PayeeSum(place?.amountMinor ?: 0, place?.count ?: 0, place?.backMinor ?: 0, cameInMinor = other.sumOf { it.countsMinor })
        }

        private fun place(list: List<Categorized>) = Analytics.places(list, ledger.people).firstOrNull()
    }

    /** The code or number of [row]'s payee. */
    private fun known(row: LedgerRow): String? {
        val e = row.entity
        return when (e.template) {
            Template.MOMO_MERCHANT_PAYMENT -> e.counterparty?.let(ShopNames::codeIn)?.let { "Code $it" }
            in NUMBERED -> PhoneNumbers.local(e.counterpartyPhone)?.let(PhoneNumbers::spaced)
            else -> null
        }
    }

    private fun payAgain(row: LedgerRow): String? = row.payAgain?.let(PayText::again)

    /** The stretch since the balance was last at zero, or went from one side to the other. */
    private fun openLoan(account: LoanAccount): LoanSum {
        val owesYou = account.balanceMinor > 0
        val stretch = account.entries.takeLastWhile { if (owesYou) it.balanceAfterMinor > 0 else it.balanceAfterMinor < 0 }
        return loan(account, stretch)
    }

    /** All there was, the last time it was open. */
    private fun settledLoan(account: LoanAccount): LoanSum {
        val before = account.entries.dropLast(1).indexOfLast { it.balanceAfterMinor == 0L }
        return loan(account, account.entries.drop(before + 1))
    }

    private fun loan(account: LoanAccount, stretch: List<LoanEntry>): LoanSum {
        var before = 0L
        var lent = 0L
        var back = 0L
        for (entry in stretch) {
            val now = abs(entry.balanceAfterMinor)
            if (now > before) lent += now - before else back += before - now
            before = now
        }
        return LoanSum(
            account.key, account.name, account.currency, account.balanceMinor,
            youLent = stretch.first().balanceAfterMinor > 0, since = stretch.first().at.toLocalDate(), lentMinor = lent, backMinor = back,
        )
    }

    private fun entries(
        ledger: Ledger, rows: List<LedgerRow>, accounts: List<LoanAccount>, category: Category, person: Boolean, today: LocalDate,
    ): List<PayeeEntry> {
        val paid = rows.map { row ->
            val txn = row.categorized.txn
            val step = ledger.loans.entryFor(row.id)
            val item = row.toItem(today)
            val day = Format.dayHeader(txn.date, today)
            txn.at to PayeeEntry(
                txnId = row.id,
                settlementId = null,
                title = when {
                    step != null -> said(step.step)
                    !person -> day
                    txn.direction == Direction.DEBIT -> "You sent"
                    else -> "Sent to you"
                },
                account = row.wallet.type,
                accountName = row.wallet.displayName,
                under = listOfNotNull(
                    if (person) day else Format.time(row.entity.occurredAt, row.entity.utcOffsetSeconds),
                    TxText.cameBack(row)?.replaceFirstChar { it.lowercase() },
                    // What it is filed under goes without saying, unless that is something else than the rest.
                    row.categorized.category.name.takeIf { step == null && row.categorized.category != category && row.categorized.back.isEmpty() },
                    "matched by the app".takeIf { step?.matched == true },
                    row.entity.note,
                    // Where the line is too long for one, the dot stays behind.
                ).joinToString("\u00A0· "),
                signedMinor = item.signedMinor,
                currency = item.currency,
                rwfMinor = item.rwfMinor,
                cancelled = row.categorized.countsMinor == 0L,
            )
        }
        val settled = accounts.flatMap { account ->
            account.entries.filter { it.settlementId != null }.map { entry ->
                entry.at to PayeeEntry(
                    txnId = null,
                    settlementId = entry.settlementId,
                    title = said(entry.step),
                    account = null,
                    accountName = null,
                    under = Format.dayHeader(entry.at.toLocalDate(), today),
                    signedMinor = entry.amountMinor,
                    currency = account.currency,
                )
            }
        }
        return if (settled.isEmpty()) paid.map { it.second } else (paid + settled).sortedByDescending { it.first }.map { it.second }
    }

    private fun said(step: LoanStep): String = when (step) {
        LoanStep.LENT -> "You lent"
        LoanStep.BORROWED -> "You borrowed"
        LoanStep.PAID_YOU_BACK -> "Paid you back"
        LoanStep.YOU_PAID_BACK -> "You paid back"
        LoanStep.SETTLED -> "Settled in cash, or let go"
    }

    private val SHOPS = setOf(Template.MOMO_MERCHANT_PAYMENT, Template.MOMO_REQUEST_TO_PAY, Template.BINANCE_CARD_PAYMENT, Template.BINANCE_PAY_PURCHASE)
    private val NUMBERED = setOf(Template.MOMO_P2P_SENT, Template.MOMO_RECEIVED, Template.MOMO_RECEIVED_WITH_SENDER_INFO, Template.MOMO_BANK_TRANSFER)
    private val DAY = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)
    private val DAY_YEAR = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
    private val MONTH_NAME = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)
    private val MONTH_YEAR = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
}
