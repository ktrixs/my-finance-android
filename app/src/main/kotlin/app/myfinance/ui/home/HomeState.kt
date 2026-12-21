package app.myfinance.ui.home

import app.myfinance.data.Ledger
import app.myfinance.data.Money
import app.myfinance.data.WalletSummary
import app.myfinance.insights.Analytics
import app.myfinance.insights.BalanceHistory
import app.myfinance.insights.Budget
import app.myfinance.insights.BudgetMath
import app.myfinance.insights.BudgetStatus
import app.myfinance.insights.CategoryTotal
import app.myfinance.insights.Comparison
import app.myfinance.insights.Insight
import app.myfinance.insights.InsightWriter
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.RecurringDetector
import app.myfinance.insights.RecurringPayment
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.toItem
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** One account's card on Home. */
data class WalletCardUi(
    val id: Long,
    val type: Wallet,
    val name: String,
    /** The balance, or for the overdraft what is still available. Null when no alert has said yet. */
    val amountMinor: Long?,
    val currency: String,
    val note: String,
)

data class HomeUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    /** Balances in RWF added up, from the latest alert of each account. Null before any alert states one. */
    val totalMinor: Long? = null,
    val totalNote: String = "",
    /** The RWF total at the end of each of the last 30 days. */
    val trend: List<Long?> = emptyList(),
    val wallets: List<WalletCardUi> = emptyList(),
    val reviewCount: Int = 0,
    val momoShown: Boolean = false,
    val binanceShown: Boolean = false,
    val hasTransactions: Boolean = false,
    /** This month in RWF. */
    val summary: MonthSummary? = null,
    val comparison: Comparison? = null,
    val overallBudget: BudgetStatus? = null,
    val insights: List<Insight> = emptyList(),
    val topCategories: List<CategoryTotal> = emptyList(),
    val upcoming: List<RecurringPayment> = emptyList(),
    val recurringMonthlyMinor: Long = 0,
    val recent: List<TxItem> = emptyList(),
)

object HomeStateBuilder {
    private const val CURRENCY = "RWF"

    fun build(
        summaries: List<WalletSummary>,
        ledger: Ledger,
        budgets: List<Budget>,
        reviewCount: Int,
        today: LocalDate,
        hideAmounts: Boolean = false,
        zone: ZoneId = ZoneId.systemDefault(),
    ): HomeUiState {
        val wallets = summaries.map { card(it, today, zone) }
        val counted = summaries.filter {
            it.wallet.currency == CURRENCY && it.wallet.type != Wallet.MOMO_ADVANCE && it.wallet.type != Wallet.BINANCE &&
                it.balanceMinor != null
        }
        val total = counted.takeIf { it.isNotEmpty() }?.sumOf { it.balanceMinor!! }
        val latest = counted.mapNotNull { it.balanceAt }.maxOrNull()
        val totalNote = when {
            counted.isEmpty() -> "Shows once a MoMo SMS or bank alert states a balance"
            else -> counted.joinToString(" + ") { shortName(it.wallet.type) } +
                (latest?.let { " · " + asOf(it, today, zone) } ?: "")
        }

        val categorized = ledger.categorized
        val summary = Analytics.month(categorized, YearMonth.from(today), CURRENCY, today)
        val statuses = budgets.filter { it.currency == CURRENCY }.map { BudgetMath.status(it, summary) }
        val writer = InsightWriter { if (hideAmounts) "•••" else Money.format(it, CURRENCY) }
        val recurring = RecurringDetector.detect(categorized, today, CURRENCY)

        return HomeUiState(
            loading = false,
            today = today,
            totalMinor = total,
            totalNote = totalNote,
            trend = BalanceHistory.daily(ledger.balances, today.minusDays(29), today),
            wallets = wallets,
            reviewCount = reviewCount,
            momoShown = summaries.any { it.wallet.type == Wallet.MOMO },
            binanceShown = summaries.any { it.wallet.type == Wallet.BINANCE },
            hasTransactions = ledger.rows.isNotEmpty(),
            summary = summary,
            comparison = writer.comparison(summary),
            overallBudget = statuses.firstOrNull { it.budget.categoryKey == null },
            insights = writer.write(summary, statuses),
            topCategories = summary.categories.take(4),
            upcoming = recurring.filter { !it.nextDate.isAfter(today.plusDays(31)) }.sortedBy { it.nextDate }.take(3),
            recurringMonthlyMinor = recurring.sumOf { it.monthlyMinor },
            recent = ledger.rows.take(5).map { it.toItem(today) },
        )
    }

    private fun card(summary: WalletSummary, today: LocalDate, zone: ZoneId): WalletCardUi {
        val wallet = summary.wallet
        val (amount, note) = when {
            wallet.type == Wallet.MOMO_ADVANCE -> summary.overdraftAvailableMinor to
                (summary.overdraftAt?.let { "Available · " + asOf(it, today, zone) } ?: "Not used yet")
            wallet.type == Wallet.BINANCE -> (summary.trackedMinor ?: 0L) to "From your entries"
            summary.balanceMinor != null -> summary.balanceMinor to asOf(summary.balanceAt ?: 0, today, zone).replaceFirstChar { it.uppercase() }
            else -> null to "No alerts yet"
        }
        val name = if (wallet.type == Wallet.MOMO_ADVANCE) "Overdraft" else wallet.displayName
        return WalletCardUi(wallet.id, wallet.type, name, amount, wallet.currency, note)
    }

    private fun shortName(type: Wallet) = when (type) {
        Wallet.MOMO -> "MoMo"
        Wallet.IM_BANK -> "I&M"
        Wallet.MOMO_ADVANCE -> "Overdraft"
        Wallet.BINANCE -> "Binance"
    }

    /** "today 14:20", "yesterday 09:05" or "19 Dec". */
    private fun asOf(epochMs: Long, today: LocalDate, zone: ZoneId): String {
        val at = Instant.ofEpochMilli(epochMs).atZone(zone)
        val time = "%02d:%02d".format(at.hour, at.minute)
        return when (at.toLocalDate()) {
            today -> "today $time"
            today.minusDays(1) -> "yesterday $time"
            else -> Format.dayMonth(at.toLocalDate())
        }
    }
}
