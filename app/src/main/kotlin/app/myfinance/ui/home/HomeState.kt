package app.myfinance.ui.home

import app.myfinance.data.BinanceState
import app.myfinance.data.Ledger
import app.myfinance.data.Money
import app.myfinance.data.WalletSummary
import app.myfinance.insights.Analytics
import app.myfinance.insights.BalanceHistory
import app.myfinance.insights.BinanceBook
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
import app.myfinance.insights.SafeToSpend
import app.myfinance.insights.SafeToSpendCalculator
import app.myfinance.insights.SalaryPlanner
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.toItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** What tapping a card on Home does. */
enum class CardAction { NONE, CONNECT_BANK, OPEN_BINANCE }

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
    /** For a wallet in another currency (Binance's USDT): what it is worth in RWF; null without a rate. */
    val rwfMinor: Long? = null,
    /** Its share of the total, in percent; null when it isn't in the total. */
    val sharePercent: Int? = null,
)

/** One account's part of the total, in RWF, for the bar on Home. */
data class MoneyShare(val type: Wallet, val rwfMinor: Long)

/** Whether the app can read I&M's alert emails, as Settings has it. */
data class BankLink(
    val email: String?,
    val lastSyncMs: Long?,
    val error: String?,
    /** I&M alerts saved without their details, which the next check fills in. */
    val missingDetails: Int = 0,
    /** Whether Gmail was already read again to fill them in. */
    val detailsReread: Boolean = false,
) {
    companion object {
        val NONE = BankLink(null, null, null)
    }
}

/** Why the bank balance is missing, when it is. */
sealed interface BankNotice {
    data object NotConnected : BankNotice

    data class Failed(val message: String) : BankNotice
}

/** What your plan says, for safe to spend: the salary you set and the share it saves. */
data class PlanSettings(val salaryMinor: Long? = null, val savePercent: Int = 0)

/** The words of the safe-to-spend card. */
object SafeText {
    /** "until payday on 25 Dec (4 days)", or "until the end of December (11 days)" without a salary. */
    fun until(safe: SafeToSpend, today: LocalDate): String {
        val days = if (safe.daysLeft == 1) "1 day" else "${safe.daysLeft} days"
        return if (safe.paydayFromSalary) {
            "until payday on ${Format.dayMonth(safe.payday)} ($days)"
        } else {
            "until the end of ${safe.payday.minusDays(1).month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ($days)"
        }
    }

    /** "Set aside first: 380,000 RWF of payments to make (Bank loan, Phone repair), 17,000 RWF of bills due and 40,000 RWF still to save." */
    fun setAside(safe: SafeToSpend, hideAmounts: Boolean): String? {
        val money = { minor: Long -> if (hideAmounts) "•••" else Money.format(minor, "RWF") }
        val parts = listOfNotNull(
            safe.paymentsMinor.takeIf { it > 0 }?.let { "${money(it)} of payments to make (${safe.payments.joinToString(", ") { p -> p.name }})" },
            safe.billsMinor.takeIf { it > 0 }?.let { "${money(it)} of bills due" },
            safe.savingMinor.takeIf { it > 0 }?.let { "${money(it)} still to save" },
        )
        if (parts.isEmpty()) return null
        val joined = if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
        return "Set aside first: $joined."
    }
}

/** The loans card: what friends owe you and what you owe. */
data class LoansCardUi(val owedToYouMinor: Long, val youOweMinor: Long, val people: Int)

data class HomeUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    /**
     * Everything you have in RWF: MoMo and I&M as their latest alerts state, Binance at your USDT rate, less
     * what the overdraft owes. Null before any account has a balance.
     */
    val totalMinor: Long? = null,
    val totalNote: String = "",
    /** The accounts in the total, for the bar that shows each one's share. */
    val shares: List<MoneyShare> = emptyList(),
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
    /** What can be spent a day until payday; null until MoMo or I&M states a balance. */
    val safe: SafeToSpend? = null,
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
        binance: BinanceState? = null,
        plan: PlanSettings = PlanSettings(),
    ): HomeUiState {
        val overdraft = ledger.overdraft
        val loans = ledger.loans
        val money: (Long) -> String = { if (hideAmounts) "•••" else Money.format(it, CURRENCY) }
        val imAlerts = ledger.rows.count { it.wallet.type == Wallet.IM_BANK }
        val loansCard = LoansCardUi(loans.owedToYou(CURRENCY), loans.youOwe(CURRENCY), loans.open.count { it.currency == CURRENCY })
            .takeIf { it.people > 0 }

        val counted = summaries.filter {
            it.wallet.currency == CURRENCY && it.wallet.type in RWF_WALLETS && it.balanceMinor != null
        }
        val binanceShown = binance != null && summaries.any { it.wallet.type == Wallet.BINANCE }
        val binanceRwf = binance?.rwfMinor?.takeIf { binanceShown }
        val shares = counted.map { MoneyShare(it.wallet.type, it.balanceMinor!!) } +
            listOfNotNull(binanceRwf?.let { MoneyShare(Wallet.BINANCE, it) })
        // MoMo shows a balance of 0 while the overdraft is in use: what is owed comes off the total.
        val owed = overdraft.owedMinor.takeIf { summaries.any { it.wallet.type == Wallet.MOMO_ADVANCE } } ?: 0L
        val total = shares.takeIf { it.isNotEmpty() }?.sumOf { it.rwfMinor }?.minus(owed)
        val latest = counted.mapNotNull { it.balanceAt }.maxOrNull()
        val bankMissing = summaries.any { it.wallet.type == Wallet.IM_BANK && it.balanceMinor == null }
        val binanceNeedsRate = binanceShown && binance.rate == null && binance.balance.usdtMinor != 0L
        val missing = listOfNotNull("I&M not in yet".takeIf { bankMissing }, "Binance needs a rate".takeIf { binanceNeedsRate })
        val totalNote = when {
            shares.isEmpty() -> "Shows once a MoMo SMS or bank alert states a balance"
            else -> shares.joinToString(" + ") { shortName(it.type) } +
                (if (owed > 0) " − overdraft" else "") +
                (if (missing.isNotEmpty()) " · " + missing.joinToString(" · ") else latest?.let { " · " + asOf(it, today, zone) } ?: "")
        }
        val positive = shares.filter { it.rwfMinor > 0 }.sumOf { it.rwfMinor }
        val shareOf = { minor: Long? -> minor?.takeIf { positive > 0 && it > 0 }?.let { ((it * 100.0) / positive).roundToInt() } }
        val wallets = summaries.map { card(it, overdraft, bank, imAlerts, binance, money, today, zone) }
            .map { card -> card.copy(sharePercent = if (card.type == Wallet.BINANCE) shareOf(card.rwfMinor) else shareOf(card.amountMinor.takeIf { card.type in RWF_WALLETS })) }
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
        // Spendable money is MoMo and I&M less what the overdraft owes; Binance is savings.
        val safe = counted.takeIf { it.isNotEmpty() }?.let { accounts ->
            SafeToSpendCalculator.compute(
                availableMinor = accounts.sumOf { it.balanceMinor!! } - owed,
                all = categorized,
                planned = ledger.planned,
                recurring = recurring,
                salary = SalaryPlanner.findSalary(categorized, today, CURRENCY),
                monthlySaveMinor = plan.salaryMinor?.let { SalaryPlanner.saving(it, plan.savePercent) } ?: 0L,
                today = today,
                currency = CURRENCY,
            )
        }

        return HomeUiState(
            loading = false,
            today = today,
            totalMinor = total,
            totalNote = totalNote,
            shares = shares,
            trend = trend(ledger, binance?.takeIf { binanceShown }, today),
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
            safe = safe,
        )
    }

    /**
     * The total at the end of each of the last 30 days: what MoMo and I&M stated, plus Binance at today's rate.
     */
    private fun trend(ledger: Ledger, binance: BinanceState?, today: LocalDate): List<Long?> {
        val from = today.minusDays(29)
        val rwf = BalanceHistory.daily(ledger.balances, from, today)
        val rate = binance?.rate ?: return rwf
        val txns = ledger.rows.map { it.categorized.txn }
        val usdt = BinanceBook.daily(txns, binance.allChecks, from, today)
        return rwf.zip(usdt) { r, u -> if (r == null) null else r + (u?.let { BinanceBook.toRwf(it, rate) } ?: 0L) }
    }

    private fun card(
        summary: WalletSummary,
        overdraft: OverdraftState,
        bank: BankLink,
        imAlerts: Int,
        binance: BinanceState?,
        money: (Long) -> String,
        today: LocalDate,
        zone: ZoneId,
    ): WalletCardUi {
        val wallet = summary.wallet
        val base = WalletCardUi(wallet.id, wallet.type, wallet.displayName, null, wallet.currency, "")
        return when {
            wallet.type == Wallet.MOMO_ADVANCE -> overdraftCard(base.copy(name = "Overdraft"), overdraft, money)
            wallet.type == Wallet.BINANCE && binance != null -> binanceCard(base, binance, money, today)
            wallet.type == Wallet.BINANCE -> base.copy(amountMinor = summary.trackedMinor ?: 0L, note = "From your entries", action = CardAction.OPEN_BINANCE)
            summary.balanceMinor != null ->
                base.copy(amountMinor = summary.balanceMinor, note = asOf(summary.balanceAt ?: 0, today, zone).replaceFirstChar { it.uppercase() })
            wallet.type == Wallet.IM_BANK -> when {
                bank.email == null -> base.copy(headline = "Not connected", note = "Tap to connect Gmail", action = CardAction.CONNECT_BANK)
                bank.error != null -> base.copy(headline = "Can't read", note = "Gmail sign-in failed", action = CardAction.CONNECT_BANK)
                bank.lastSyncMs == null -> base.copy(note = "Checking your Gmail…")
                bank.missingDetails > 0 && !bank.detailsReread ->
                    base.copy(note = "Reading your alerts again for the balance…", action = CardAction.CONNECT_BANK)
                imAlerts > 0 -> base.copy(note = "Your alerts don't state a balance yet", action = CardAction.CONNECT_BANK)
                else -> base.copy(note = "No I&M alerts found yet", action = CardAction.CONNECT_BANK)
            }
            else -> base.copy(note = "No alerts yet")
        }
    }

    /** USDT first, then what it is worth in RWF and how fresh the balance is. */
    private fun binanceCard(base: WalletCardUi, state: BinanceState, money: (Long) -> String, today: LocalDate): WalletCardUi {
        val fresh = state.balance.check?.let { (if (it.synced) "synced " else "checked ") + asOfLocal(it.at, today) } ?: "from your entries"
        val note = when {
            state.rwfMinor != null -> "≈ ${money(state.rwfMinor)} · $fresh"
            state.balance.usdtMinor == 0L -> "Tap to add your balance"
            else -> "Tap to set the USDT rate"
        }
        return base.copy(
            amountMinor = state.balance.usdtMinor,
            currency = BinanceBook.CURRENCY,
            note = note,
            action = CardAction.OPEN_BINANCE,
            rwfMinor = state.rwfMinor,
        )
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
    private fun asOf(epochMs: Long, today: LocalDate, zone: ZoneId): String =
        asOfLocal(Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDateTime(), today)

    fun asOfLocal(at: LocalDateTime, today: LocalDate): String {
        val time = "%02d:%02d".format(at.hour, at.minute)
        return when (at.toLocalDate()) {
            today -> "today $time"
            today.minusDays(1) -> "yesterday $time"
            else -> Format.dayMonth(at.toLocalDate())
        }
    }

    /** Accounts whose alerts state a balance in RWF. */
    private val RWF_WALLETS = setOf(Wallet.MOMO, Wallet.IM_BANK)
}
