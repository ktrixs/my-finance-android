package app.myfinance.ui

import app.myfinance.data.BinanceState
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.data.WalletSummary
import app.myfinance.insights.Analytics
import app.myfinance.insights.Budget
import app.myfinance.insights.Categories
import app.myfinance.insights.CategoryType
import app.myfinance.insights.MonthSummary
import app.myfinance.parser.Wallet
import app.myfinance.ui.activity.ActivityStateBuilder
import app.myfinance.ui.activity.FlowFilter
import app.myfinance.ui.activity.WalletFilter
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.category.CategoryStateBuilder
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.LeftText
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.loans.LoansStateBuilder
import app.myfinance.ui.payee.PayeeStateBuilder
import app.myfinance.widget.WidgetContent
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import kotlin.math.abs

/**
 * Goes through every page the way someone with a pencil would: adds up its rows, compares that with what it says over them,
 * and compares pages that say the same thing with each other. Whatever doesn't agree is told in words, all of it at once.
 */
internal class PagesAddUp(
    private val ledger: Ledger,
    private val summaries: List<WalletSummary>,
    private val budgets: List<Budget>,
    private val today: LocalDate,
    private val plan: PlanSettings = PlanSettings(),
    private val binance: BinanceState? = null,
) {
    private val wrong = ArrayList<String>()
    private val thisMonth = YearMonth.from(today)

    private fun same(what: String, says: Long?, comesTo: Long?) {
        if (says != comesTo) wrong += "$what: says $says, comes to $comesTo"
    }

    /** What doesn't add up on any page, for any month there is something of. */
    fun disagreements(): List<String> {
        for (currency in Analytics.currencies(ledger.categorized)) {
            val first = ledger.countedIn(currency).filter { it.txn.currency == currency }.minOf { YearMonth.from(it.txn.date) }
            generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= thisMonth }.forEach { insights(it, currency) }
        }
        payees()
        activity()
        home()
        loans()
        return wrong
    }

    /** What a row's black amount and the fee beside it say went out, in RWF. */
    private fun black(item: TxItem): Long = (if (item.counts && item.signedMinor < 0) worth(item) else 0) + (item.fee?.takeIf { it.currency == LedgerRow.RWF }?.minor ?: 0)

    /** What a row's green amount says came in, in RWF. */
    private fun green(item: TxItem): Long = if (item.counts && item.signedMinor > 0) worth(item) else 0

    private fun worth(item: TxItem): Long = if (item.currency == LedgerRow.RWF) abs(item.signedMinor) else item.rwfMinor ?: 0

    private fun insights(month: YearMonth, currency: String) {
        val page = InsightsStateBuilder.build(ledger, budgets, month, currency, today)
        val m = page.summary!!
        val at = "Insights, $month in $currency"
        same("$at, its categories", m.spentMinor, m.categories.sumOf { it.amountMinor })
        same("$at, its days", m.spentMinor, m.dailySpent.sum())
        same("$at, its bars less what betting gave back", m.spentMinor, m.dailyOut.sum() - m.betBackMinor)
        same("$at, what came in", m.incomeMinor, m.incomeCategories.sumOf { it.amountMinor })
        if (m.categories.any { it.amountMinor > 0 }) same("$at, its shares", 100, m.categories.sumOf { it.percent.toLong() })
        same("$at, its fees", m.categories.firstOrNull { it.category == Categories.FEES }?.amountMinor ?: 0, m.fees.sumOf { it.amountMinor })
        page.difference?.let { d ->
            same("$at, what made the difference", d.minor, d.shown.sumOf { it.minor } + d.restMinor)
            same("$at, the difference", d.minor, m.spentMinor - m.previousSpentSameDayMinor)
        }
        for ((name, flow) in listOf("the list of months" to page.months.first { it.month == month }, "six months" to page.flows.last())) {
            same("$at, spent in $name", flow.spentMinor, m.spentMinor)
            same("$at, came in in $name", flow.incomeMinor, m.incomeMinor)
        }
        same("$at, the month before in six months", page.flows[page.flows.size - 2].spentMinor, m.previousSpentMinor)
        page.overallBudget?.let { same("$at, the budget with what was set aside", m.spentMinor, it.spentMinor + page.paymentsSpentMinor) }
        if (budgets.none { it.countsIn(month) }) page.insights.filter { "budget" in it.title }.forEach { wrong += "$at: \"${it.title}\", and there was no budget yet" }
        m.places.forEach { place ->
            val shop = PayeeStateBuilder.build(ledger, place.matchKey!!, today, asked = month, currency = currency)
            same("$at, ${place.name} on its own page", place.amountMinor, shop.shown.minor)
            same("$at, how often ${place.name} was paid", place.count.toLong(), shop.shown.times.toLong())
        }
        val keys = m.categories.map { it.category.key } + m.incomeCategories.map { it.category.key } + m.changes.map { it.category.key }
        keys.distinct().forEach { category(it, month, currency, m) }
    }

    /** A row's amount as its page counts it, below 0 for money out; nothing for one in grey. */
    private fun counted(item: TxItem, currency: String): Long = when {
        !item.counts -> 0
        item.currency == currency -> item.signedMinor
        currency == LedgerRow.RWF -> if (item.signedMinor < 0) -(item.rwfMinor ?: 0) else item.rwfMinor ?: 0
        else -> 0
    }

    private fun category(key: String, month: YearMonth, currency: String, m: MonthSummary) {
        val page = CategoryStateBuilder.build(ledger, budgets, key, month, currency, today)
        val at = "${Categories.byKey(key)!!.name}, $month in $currency"
        val out = page.category!!.type == CategoryType.SPENDING
        val total = (m.categories + m.incomeCategories).firstOrNull { it.category.key == key }?.amountMinor ?: 0
        val items = page.days.flatMap { it.items }
        val betting = page.betting
        same("$at, in Insights", page.totalMinor, total)
        if (betting != null) {
            same("$at, put in", betting.month.putInMinor, items.sumOf { (-counted(it, currency)).coerceAtLeast(0) })
            same("$at, came back", betting.month.cameBackMinor, items.sumOf { counted(it, currency).coerceAtLeast(0) })
            same("$at, its pair of bars", betting.month.costMinor, -betting.flows.last().netMinor)
            same("$at, company by company", betting.month.costMinor, page.places.sumOf { it.amountMinor })
            same("$at, how many payments", betting.month.payments.toLong(), page.count.toLong())
            same("$at, the month before", betting.monthBefore.costMinor, -betting.flows[betting.flows.size - 2].netMinor)
        } else {
            val spent = items.sumOf { (-counted(it, currency)).coerceAtLeast(0) + if (key == Categories.FEES.key) it.fee?.minor ?: 0 else 0 }
            val came = items.sumOf { counted(it, currency).coerceAtLeast(0) }
            val onlyIn = !out || page.onlyCameIn
            same("$at, its rows", page.totalMinor, if (onlyIn) came else spent)
            same("$at, what came in", m.incomeCategories.firstOrNull { it.category.key == key }?.amountMinor ?: 0, came)
            if (out) same("$at, what it says came in", page.cameInMinor, came)
            same("$at, how many payments", page.count.toLong(), items.count { counted(it, currency).let { minor -> if (onlyIn) minor > 0 else minor < 0 } }.toLong())
            if (items.any { key != Categories.FEES.key && it.fee != null }) wrong += "$at: a row has a fee that isn't in its sum"
        }
        if (out) {
            page.days.forEach { day ->
                same("$at, ${day.date}", day.spentMinor, day.items.sumOf { (-counted(it, currency)).coerceAtLeast(0) + if (key == Categories.FEES.key) it.fee?.minor ?: 0 else 0 })
            }
            if (betting == null) same("$at, its bar", if (page.onlyCameIn) 0 else page.totalMinor, page.history.last().second)
            if (betting == null) same("$at, the month before", page.previousMinor, page.history[page.history.size - 2].second)
            if (betting == null) page.history.filter { it.second < 0 }.forEach { wrong += "$at: ${it.first} is below nothing" }
        }
        if (page.places.isNotEmpty() && betting == null) {
            same("$at, where you paid", page.totalMinor, page.places.sumOf { it.amountMinor })
            same("$at, how often in all places", page.count.toLong(), page.places.sumOf { it.count }.toLong())
        }
        page.averageMinor?.let { average ->
            val bars = page.history.filter { it.first in page.averageOf }.map { it.second }
            same("$at, the average of ${page.averageOf}", average, bars.sum() / bars.size)
            if (bars.size != page.averageOf.size) wrong += "$at: a month of its average has no bar"
        }
        page.budget?.let { b ->
            same("$at, left of the budget", b.leftMinor, b.limitMinor - b.spentMinor)
            same("$at, the budget with what it leaves out", page.totalMinor, b.spentMinor + page.plannedMinor)
        }
        page.places.forEach { place ->
            val shop = PayeeStateBuilder.build(ledger, place.matchKey ?: return@forEach, today, asked = month, currency = currency)
            if (shop.shown.minor < place.amountMinor) wrong += "$at, ${place.name} on its own page: says ${shop.shown.minor}, here ${place.amountMinor}"
        }
    }

    private fun payees() {
        for (payee in ledger.byPayee.keys) {
            val page = PayeeStateBuilder.build(ledger, payee, today)
            val at = "The page of ${page.name}"
            val moved = page.entries.filter { it.txnId != null && !it.cancelled }
            same("$at, all that went out", page.outMinor, -moved.filter { it.signedMinor < 0 }.sumOf { rwf(it.signedMinor, it.currency, it.rwfMinor) })
            same("$at, all that came in", page.inMinor, moved.filter { it.signedMinor > 0 }.sumOf { rwf(it.signedMinor, it.currency, it.rwfMinor) })
            for ((month, minor) in page.months) {
                val that = PayeeStateBuilder.build(ledger, payee, today, picked = month)
                same("$at, $month picked", minor, that.shown.minor)
            }
        }
    }

    private fun rwf(signed: Long, currency: String, rwf: Long?): Long =
        if (currency == LedgerRow.RWF) signed else (rwf ?: 0).let { if (signed < 0) -it else it }

    private fun activity() {
        for (wallet in WalletFilter.entries) for (flow in FlowFilter.entries) {
            val page = ActivityStateBuilder.build(ledger, summaries.map { it.wallet }, "", wallet, flow, today)
            if (page.wallet != wallet) continue
            val at = "Activity, ${wallet.label}, ${flow.label}"
            same("$at, how many", page.count.toLong(), page.days.sumOf { it.items.size }.toLong())
            same("$at, what went out", page.outMinor, page.days.sumOf { day -> day.items.sumOf(::black) })
            same("$at, what came in", page.inMinor, page.days.sumOf { day -> day.items.sumOf(::green) })
            page.days.forEach { day -> same("$at, ${day.date}", day.spentMinor, day.items.sumOf(::black)) }
            if (!page.someUncounted && page.days.any { day -> day.items.any { !it.counts } }) wrong += "$at: nothing says what is grey"
            for (sum in page.lastDays) {
                val items = page.days.firstOrNull { it.date == sum.date }?.items.orEmpty()
                if (flow != FlowFilter.MOVES) same("$at, the peak of ${sum.date}", sum.minor, items.sumOf(if (flow == FlowFilter.IN) ::green else ::black))
            }
        }
        // Every day in the list of all, month by month, against the bars and the income of the month in Insights.
        val all = ActivityStateBuilder.build(ledger, summaries.map { it.wallet }, "", WalletFilter.ALL, FlowFilter.ALL, today)
        for ((month, days) in all.days.groupBy { YearMonth.from(it.date) }) {
            val m = Analytics.month(ledger.inRwf, month, LedgerRow.RWF, today)
            days.forEach { day -> same("Activity, ${day.date} in Insights", day.spentMinor, m.dailyOut[day.date.dayOfMonth - 1]) }
            same("Activity, what came in in $month", days.sumOf { day -> day.items.sumOf(::green) }, m.incomeMinor + m.betBackMinor)
        }
    }

    private fun home() {
        val home = HomeStateBuilder.build(summaries, ledger, budgets, 0, today, zone = ZoneOffset.ofHours(2), bank = BankLink.NONE, binance = binance, plan = plan)
        val notes = home.wallets.sumOf { w -> if (w.currency == LedgerRow.RWF) w.amountMinor ?: 0 else w.rwfMinor ?: 0 }
        same("Home, the total", home.totalMinor ?: 0, notes)
        same("Home, the end of its line", home.trend.lastOrNull { it != null }, home.totalMinor)
        if (notes > 0) same("Home, shares of the total", 100, home.wallets.mapNotNull { it.sharePercent }.sum().toLong())
        same("Home, spent today", home.left?.spentMinor ?: 0, home.spentToday.sumOf(::black))
        val page = BudgetsStateBuilder.build(ledger, budgets, true, today, plan, summaries, binance)
        same("Budgets, left today", home.left?.leftMinor, page.left?.leftMinor)
        page.overall?.let {
            same("Budgets, left of the month", it.leftMinor, it.limitMinor - it.spentMinor)
            same("Budgets, spent", it.spentMinor, page.summary!!.spentMinor)
            same("Budgets, spent with what was set aside", home.summary!!.spentMinor, it.spentMinor + ledger.rows.filter { row -> row.planned != null && row.inRwf.txn.isIn(thisMonth) }.sumOf { row -> Analytics.spent(row.inRwf) })
        }
        same("Budgets, categories with and without one", page.summary!!.spentMinor, page.categories.sumOf { it.spentMinor } + page.candidates.sumOf { it.spentMinor })
        val widget = WidgetContent.from(home, hideAmounts = false, today.atTime(21, 0))
        same("The widget, left today", 0, if (home.left == null || widget.today == Money.number(abs(LeftText.figure(home.left!!)), LedgerRow.RWF)) 0 else 1)
        val people = home.people
        val loans = LoansStateBuilder.build(ledger)
        same("Home, what people owe you", people?.owedToYouMinor ?: 0, loans.owedToYouMinor)
        same("Home, what you owe people", people?.youOweMinor ?: 0, loans.youOweMinor)
        home.accounts.forEach { account ->
            same("${account.card.name}, the end of its line", account.trend.lastOrNull { it != null }, account.card.amountMinor)
        }
    }

    private fun loans() {
        val page = LoansStateBuilder.build(ledger)
        same("Loans, owed to you", page.owedToYouMinor, page.open.filter { it.balanceMinor > 0 && it.currency == LedgerRow.RWF }.sumOf { it.balanceMinor })
        same("Loans, you owe", page.youOweMinor, page.open.filter { it.balanceMinor < 0 && it.currency == LedgerRow.RWF }.sumOf { -it.balanceMinor })
        for (person in page.open + page.settled) {
            val own = ledger.loans.accounts.first { it.key == person.key && it.currency == person.currency }
            val back = PayeeStateBuilder.build(ledger, person.key, today, currency = person.currency).loan ?: continue
            if (person.balanceMinor != 0L) same("Loans, ${person.name}", own.balanceMinor, (back.lentMinor - back.backMinor).let { if (back.youLent) it else -it })
        }
    }

    /** For every account whose messages state a balance: where one balance and the next message don't lead to the next balance. */
    fun gaps(wallet: Wallet): List<String> {
        val points = ledger.balances.filter { p -> summaries.any { it.wallet.id == p.walletId && it.wallet.type == wallet } }.sortedWith(compareBy({ it.at }, { it.id }))
        return points.zipWithNext().mapNotNull { (a, b) ->
            val expected = a.balanceMinor + b.changeMinor
            if (expected == b.balanceMinor) null else "${b.at}: ${a.balanceMinor} and ${b.changeMinor} make $expected, the message says ${b.balanceMinor} (${b.balanceMinor - expected})"
        }
    }
}
