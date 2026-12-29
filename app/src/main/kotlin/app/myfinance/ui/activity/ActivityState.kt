package app.myfinance.ui.activity

import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.data.db.WalletEntity
import app.myfinance.insights.Analytics
import app.myfinance.insights.CategoryType
import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import app.myfinance.ui.TxText
import app.myfinance.ui.components.DayGroup
import app.myfinance.ui.components.asks
import app.myfinance.ui.components.groupByDay
import app.myfinance.ui.components.incomeMinor
import app.myfinance.ui.components.spendingMinor
import app.myfinance.ui.components.toItem
import app.myfinance.ui.payee.PayeeLink
import app.myfinance.ui.payee.PayeeStateBuilder
import java.time.LocalDate
import java.util.Locale

enum class WalletFilter(val label: String, val types: Set<Wallet>?) {
    ALL("All accounts", null),
    MOMO("MoMo", setOf(Wallet.MOMO, Wallet.MOMO_ADVANCE)),
    IM_BANK("I&M Bank", setOf(Wallet.IM_BANK)),
    MOKASH("MoKash", setOf(Wallet.MOKASH)),
    BINANCE("Binance", setOf(Wallet.BINANCE)),
    ;

    companion object {
        /** The one that lists [account], or every account without one. */
        fun of(account: Wallet?): WalletFilter = entries.firstOrNull { it.types?.contains(account) == true } ?: ALL
    }
}

enum class FlowFilter(val label: String) {
    ALL("Everything"),
    /** Money out that has no category yet. */
    TO_SORT("To sort"),
    OUT("Out"),
    IN("In"),
    MOVES("Between accounts"),
}

/** What a day adds up to in RWF: what went out, or what came in or moved where only that is listed. */
data class DaySum(val date: LocalDate, val minor: Long)

data class ActivityUiState(
    val loading: Boolean = true,
    val walletFilters: List<WalletFilter> = listOf(WalletFilter.ALL),
    val wallet: WalletFilter = WalletFilter.ALL,
    val flow: FlowFilter = FlowFilter.ALL,
    val searching: Boolean = false,
    /** The shops and people whose names are looked for. Each has a page of its own. */
    val names: List<PayeeLink> = emptyList(),
    val days: List<DayGroup> = emptyList(),
    val count: Int = 0,
    /** How many of the listed account's payments, with the words that are looked for, have no category yet. */
    val toSort: Int = 0,
    /** Totals of what is listed, in RWF, shown while searching or filtering: the amounts in the list, with their fees. */
    val outMinor: Long = 0,
    val inMinor: Long = 0,
    /** Some of what is listed is in neither of them, and stands in grey. */
    val someUncounted: Boolean = false,
    /** Of what is listed, the last days until today. */
    val lastDays: List<DaySum> = emptyList(),
    val binanceShown: Boolean = false,
    /** None of this is yours yet. */
    val example: Boolean = false,
)

object ActivityStateBuilder {
    const val LAST_DAYS = 14

    /** So many names are listed over the payments, once so many letters are typed. */
    private const val NAMES = 3
    private const val NAME_LETTERS = 2

    /** Those that were [justFiled] are still among the ones to sort: the line that takes it back is under them. */
    fun build(
        ledger: Ledger,
        wallets: List<WalletEntity>,
        query: String,
        wallet: WalletFilter,
        flow: FlowFilter,
        today: LocalDate,
        justFiled: Set<Long> = emptySet(),
    ): ActivityUiState {
        val shownTypes = wallets.filter { it.enabled }.map { it.type }.toSet()
        val filters = WalletFilter.entries.filter { f -> f.types == null || f.types.any { it in shownTypes } }
        val activeWallet = wallet.takeIf { it in filters } ?: WalletFilter.ALL
        val words = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        val found = ledger.rows.filter { row -> (activeWallet.types == null || row.wallet.type in activeWallet.types) && matches(row, words) }
        val rows = found.filter { row -> fits(row, flow) || (flow == FlowFilter.TO_SORT && row.id in justFiled) }
        val asks = ledger.asks(rows, today)
        return ActivityUiState(
            loading = false,
            walletFilters = if (filters.size > 2) filters else listOf(WalletFilter.ALL),
            wallet = activeWallet,
            flow = flow,
            searching = words.isNotEmpty() || flow != FlowFilter.ALL || activeWallet != WalletFilter.ALL,
            names = named(ledger, found, words).map { PayeeStateBuilder.link(ledger, it, today) },
            days = groupByDay(rows, today) { row -> row.toItem().copy(ask = asks[row.id]) },
            count = rows.size,
            toSort = found.count { it.unsorted },
            outMinor = rows.sumOf { it.spendingMinor() },
            inMinor = rows.sumOf { it.incomeMinor() },
            someUncounted = rows.any { !Analytics.counts(it.categorized) },
            lastDays = lastDays(rows, flow, today),
            binanceShown = Wallet.BINANCE in shownTypes,
            example = ledger.example != null,
        )
    }

    /**
     * Whose name, or code, has all of the [words] in it, of those with payments in [found]. First the ones with a word that
     * begins like that, and of these whoever you paid last.
     */
    private fun named(ledger: Ledger, found: List<LedgerRow>, words: List<String>): List<String> {
        if (words.sumOf { it.length } < NAME_LETTERS) return emptyList()
        val names = HashMap<String, String>()
        val hits = LinkedHashMap<String, Boolean>()
        for (row in found) {
            val payee = ledger.payeeOf(row) ?: continue
            if (payee in hits) continue
            val name = names.getOrPut(payee) { ledger.nameOf(payee).lowercase(Locale.ROOT) }
            val said = row.entity.counterparty.orEmpty().takeIf { row.categorized.matchKey?.let(ledger.people::of) == payee }.orEmpty().lowercase(Locale.ROOT)
            if (words.all { it in name || it in said }) hits[payee] = words.all { word -> name.split(' ').any { it.startsWith(word) } }
        }
        return hits.entries.sortedByDescending { it.value }.take(NAMES).map { it.key }
    }

    private fun lastDays(rows: List<LedgerRow>, flow: FlowFilter, today: LocalDate): List<DaySum> {
        val first = today.minusDays(LAST_DAYS - 1L)
        val byDay = rows.filter { it.categorized.txn.date >= first }.groupBy { it.categorized.txn.date }
        return List(LAST_DAYS) { i ->
            val day = first.plusDays(i.toLong())
            DaySum(day, dayTotal(byDay[day].orEmpty(), flow))
        }
    }

    private fun dayTotal(rows: List<LedgerRow>, flow: FlowFilter): Long = when (flow) {
        FlowFilter.IN -> rows.sumOf { it.incomeMinor() }
        // Both accounts list what went from one to the other, unless only one of them sent an alert.
        FlowFilter.MOVES -> rows.map { it.inRwf.txn }.filter { it.currency == LedgerRow.RWF }.groupBy { it.direction }.values.maxOfOrNull { side -> side.sumOf { it.amountMinor } } ?: 0
        else -> rows.sumOf { it.spendingMinor() }
    }

    private fun fits(row: LedgerRow, flow: FlowFilter): Boolean {
        val transfer = row.categorized.category.type == CategoryType.TRANSFER
        val credit = row.entity.direction == Direction.CREDIT
        return when (flow) {
            FlowFilter.ALL -> true
            FlowFilter.TO_SORT -> row.unsorted
            FlowFilter.OUT -> !transfer && !credit
            FlowFilter.IN -> !transfer && credit
            FlowFilter.MOVES -> transfer
        }
    }

    /** Every word must appear in the payee, details, note, category, account or amount. */
    private fun matches(row: LedgerRow, words: List<String>): Boolean {
        if (words.isEmpty()) return true
        val e = row.entity
        val text = listOfNotNull(
            TxText.title(row),
            e.counterparty,
            e.description,
            e.note,
            row.categorized.category.name,
            row.planned?.name,
            row.wallet.displayName,
            Money.number(e.amountMinor, e.currency),
            Money.fromMinor(e.amountMinor, e.currency).toPlainString(),
        ).joinToString(" ").lowercase(Locale.ROOT)
        return words.all { it in text }
    }
}
