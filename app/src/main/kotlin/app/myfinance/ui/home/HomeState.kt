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
import app.myfinance.insights.OverdraftState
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

/** What tapping a card on Home does. */
enum class CardAction { NONE, CONNECT_BANK }

/** One account's card on Home. */
data class WalletCardUi(
    val id: Long,
    val type: Wallet,
    val name: String,
    /** The balance; for the overdraft what is owed (negative) or available. Null when no alert has said yet. */
    val amountMinor: Long?,
    val currency: String,
    val note: String,
    /** Words shown instead of an amount ("Nothing owed"). */
    val headline: String? = null,
    val action: CardAction = CardAction.NONE,
)

/** Whether the app can read I&M's alert emails, as Settings has it. */
data class BankLink(val email: String?, val lastSyncMs: Long?, val error: String?) {
    companion object {
        val NONE = BankLink(null, null, null)
    }
}

/** Why the bank balance is missing, when it is. */
sealed interface BankNotice {
    data object NotConnected : BankNotice

    data class Failed(val message: String) : BankNotice
}

/** The loans card: what friends owe you and what you owe. */
data class LoansCardUi(val owedToYouMinor: Long, val youOweMinor: Long, val people: Int)

data class HomeUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    /** Balances in RWF added up, from the latest alert of each account. Null before any alert states one. */
    val totalMinor: Long? = null,
    val totalNote: String = "",
    /** The RWF total at the end of each of the last 30 days. */
    val trend: List<Long?> = emptyList(),
    val wallets: List<WalletCardUi> = emptyList(),
    val bankNotice: BankNotice? = null,
    val loans: LoansCardUi? = null,
    val reviewCount: Int = 0,
    val momoShown: Boolean = false,
    val binanceShown: Boolean = false,
    val hasTransactions: Boolean = false,
    /** This month in RWF. */
    val summary: MonthSummary? = null,
    val comparison: Comparison? = null,
    val overallBudget: BudgetStatus? = null,
    /** Spending this month that went to payments to make: in the total, left out of the budget. */
    val paymentsSpentMinor: Long = 0,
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
        bank: BankLink,
    ): HomeUiState {
        val overdraft = ledger.overdraft
        val loans = ledger.loans
        val money: (Long) -> String = { if (hideAmounts) "•••" else Money.format(it, CURRENCY) }
        val wallets = summaries.map { card(it, overdraft, bank, money, today, zone) }
        val loansCard = LoansCardUi(loans.owedToYou(CURRENCY), loans.youOwe(CURRENCY), loans.open.count { it.currency == CURRENCY })
            .takeIf { it.people > 0 }

        val counted = summaries.filter {
            it.wallet.currency == CURRENCY && it.wallet.type != Wallet.MOMO_ADVANCE && it.wallet.type != Wallet.BINANCE &&
                it.balanceMinor != null
        }
        // MoMo shows a balance of 0 while the overdraft is in use: what is owed comes off the total.
        val owed = overdraft.owedMinor.takeIf { summaries.any { it.wallet.type == Wallet.MOMO_ADVANCE } } ?: 0L
        val total = counted.takeIf { it.isNotEmpty() }?.sumOf { it.balanceMinor!! }?.minus(owed)
        val latest = counted.mapNotNull { it.balanceAt }.maxOrNull()
        val bankMissing = summaries.any { it.wallet.type == Wallet.IM_BANK && it.balanceMinor == null }
        val totalNote = when {
            counted.isEmpty() -> "Shows once a MoMo SMS or bank alert states a balance"
            else -> counted.joinToString(" + ") { shortName(it.wallet.type) } +
                (if (owed > 0) " − overdraft" else "") +
                (if (bankMissing) " · I&M not in yet" else latest?.let { " · " + asOf(it, today, zone) } ?: "")
        }
        val bankNotice = when {
            summaries.none { it.wallet.type == Wallet.IM_BANK } -> null
            bank.email == null -> BankNotice.NotConnected
            bank.error != null -> BankNotice.Failed(bank.error)
            else -> null
        }

        val categorized = ledger.categorized
        val summary = Analytics.month(categorized, YearMonth.from(today), CURRENCY, today)
        val budgetSummary = ledger.budgetMonth(YearMonth.from(today), CURRENCY, today, summary)
        val statuses = budgets.filter { it.currency == CURRENCY }.map { BudgetMath.status(it, budgetSummary) }
        val writer = InsightWriter { if (hideAmounts) "•••" else Money.format(it, CURRENCY) }
        val recurring = RecurringDetector.detect(categorized, today, CURRENCY)

        return HomeUiState(
            loading = false,
            today = today,
            totalMinor = total,
            totalNote = totalNote,
            trend = BalanceHistory.daily(ledger.balances, today.minusDays(29), today),
            wallets = wallets,
            bankNotice = bankNotice,
            loans = loansCard,
            reviewCount = reviewCount,
            momoShown = summaries.any { it.wallet.type == Wallet.MOMO },
            binanceShown = summaries.any { it.wallet.type == Wallet.BINANCE },
            hasTransactions = ledger.rows.isNotEmpty(),
            summary = summary,
            comparison = writer.comparison(summary),
            overallBudget = statuses.firstOrNull { it.budget.categoryKey == null },
            paymentsSpentMinor = (summary.spentMinor - budgetSummary.spentMinor).coerceAtLeast(0),
            insights = writer.write(summary, statuses),
            topCategories = summary.categories.take(4),
            upcoming = recurring.filter { !it.nextDate.isAfter(today.plusDays(31)) }.sortedBy { it.nextDate }.take(3),
            recurringMonthlyMinor = recurring.sumOf { it.monthlyMinor },
            recent = ledger.rows.take(5).map { it.toItem(today) },
        )
    }

    private fun card(
        summary: WalletSummary,
        overdraft: OverdraftState,
        bank: BankLink,
        money: (Long) -> String,
        today: LocalDate,
        zone: ZoneId,
    ): WalletCardUi {
        val wallet = summary.wallet
        val base = WalletCardUi(wallet.id, wallet.type, wallet.displayName, null, wallet.currency, "")
        return when {
            wallet.type == Wallet.MOMO_ADVANCE -> overdraftCard(base.copy(name = "Overdraft"), overdraft, money)
            wallet.type == Wallet.BINANCE -> base.copy(amountMinor = summary.trackedMinor ?: 0L, note = "From your entries")
            summary.balanceMinor != null ->
                base.copy(amountMinor = summary.balanceMinor, note = asOf(summary.balanceAt ?: 0, today, zone).replaceFirstChar { it.uppercase() })
            wallet.type == Wallet.IM_BANK -> when {
                bank.email == null -> base.copy(headline = "Not connected", note = "Tap to connect Gmail", action = CardAction.CONNECT_BANK)
                bank.error != null -> base.copy(headline = "Can't read", note = "Gmail sign-in failed", action = CardAction.CONNECT_BANK)
                bank.lastSyncMs == null -> base.copy(note = "Checking your Gmail…")
                else -> base.copy(note = "No I&M alerts found yet", action = CardAction.CONNECT_BANK)
            }
            else -> base.copy(note = "No alerts yet")
        }
    }

    /** What is owed comes first; what is still available goes underneath. */
    private fun overdraftCard(base: WalletCardUi, state: OverdraftState, money: (Long) -> String): WalletCardUi {
        val available = state.availableMinor?.let(money)
        return when {
            !state.used -> base.copy(headline = "Not used", note = "Nothing owed")
            state.owedMinor > 0 -> base.copy(
                amountMinor = -state.owedMinor,
                note = available?.let { "Owed · $it left" } ?: "Owed · repaid from new money",
            )
            available != null -> base.copy(headline = "Nothing owed", note = "$available available")
            else -> base.copy(headline = "Nothing owed", note = "All paid back")
        }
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
