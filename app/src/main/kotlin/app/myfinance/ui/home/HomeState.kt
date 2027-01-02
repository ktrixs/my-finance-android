package app.myfinance.ui.home

import app.myfinance.data.BinanceState
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.data.MoneyTotal
import app.myfinance.data.WalletSummary
import app.myfinance.data.settings.AppSettings
import app.myfinance.ingest.imap.GmailState
import app.myfinance.ingest.imap.ImapProblem
import app.myfinance.insights.Analytics
import app.myfinance.insights.BalanceHistory
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.Budget
import app.myfinance.insights.FoundSalary
import app.myfinance.insights.LeftToday
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.OverdraftState
import app.myfinance.insights.RecurringDetector
import app.myfinance.insights.RecurringPayment
import app.myfinance.insights.StillUnpaid
import app.myfinance.insights.Untold
import app.myfinance.insights.wholePercents
import app.myfinance.parser.Wallet
import app.myfinance.pay.KnownPayee
import app.myfinance.ui.Format
import app.myfinance.ui.components.Company
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.asks
import app.myfinance.ui.components.spendingMinor
import app.myfinance.ui.components.toItem
import app.myfinance.ui.pay.PayTab
import app.myfinance.ui.plan.CategoryAsk
import app.myfinance.ui.plan.MaybePaid
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/** What tapping an account on Home opens: its own page, or what it needs first, or the page Binance has. */
enum class CardAction { OPEN_ACCOUNT, CONNECT_BANK, OPEN_BINANCE }

/** One account's note on Home. */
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
    val action: CardAction = CardAction.OPEN_ACCOUNT,
    /** For a wallet in another currency (Binance's USDT): what it is worth in RWF; null without a rate. */
    val rwfMinor: Long? = null,
    /** Its share of the total, in percent; null when it isn't in the total. */
    val sharePercent: Int? = null,
    /** How fresh the figure is, where the [note] says more than that ("Synced today 14:02"). */
    val freshness: String? = null,
) {
    /** The [note] where there is room for a few words only. */
    val brief: String get() = if (rwfMinor != null) note.substringBefore(" · ") else note
}

/** One account with what its own page shows. */
data class AccountUi(
    val card: WalletCardUi,
    /** What it held at the end of each of the last 30 days, in its own currency. */
    val trend: List<Long?> = emptyList(),
    val recent: List<TxItem> = emptyList(),
    /** MoMo's overdraft, which is a line on MoMo's note. Null until it has been used. */
    val overdraft: WalletCardUi? = null,
    /** What moved on I&M without an alert, by its balances. */
    val untold: List<Untold> = emptyList(),
)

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

    /** The app [triesAgain] by itself after a connection failed or dropped. A refused password needs you. */
    data class Failed(val message: String, val triesAgain: Boolean) : BankNotice
}

/** What your plan says, for safe to spend: the salary you set, the share it saves, and the next payday if you set it. */
data class PlanSettings(
    val salaryMinor: Long? = null,
    val savePercent: Int = 0,
    val nextPayday: LocalDate? = null,
    val paydaySetOn: LocalDate? = null,
    /** The unpaid payments you don't want to hear of until payday, as [StillUnpaid] calls them. */
    val quiet: Set<String> = emptySet(),
) {
    /** The payday you set, until it has passed or a [salary] came in after you set it. */
    fun payday(salary: FoundSalary?, today: LocalDate): LocalDate? =
        nextPayday?.takeIf { it.isAfter(today) && (salary == null || paydaySetOn == null || !salary.lastDate.isAfter(paydaySetOn)) }

    companion object {
        fun of(settings: AppSettings) =
            PlanSettings(settings.salaryMinor, settings.savePercent, settings.nextPayday, settings.nextPaydaySetOn, settings.unpaidQuiet)
    }
}

/** What is worth setting before the first message comes in, as far as you have. */
data class FirstSteps(
    /** The day you said your next salary comes. */
    val payday: LocalDate? = null,
    /** Your budget for a month. */
    val budgetMinor: Long? = null,
)

/** What friends owe you and what you owe, from the loans you marked. */
data class PeopleUi(val owedToYouMinor: Long, val youOweMinor: Long)

data class HomeUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    /**
     * Everything you have in RWF: MoMo, I&M and MoKash as their latest messages state, Binance at your USDT rate,
     * less what the overdraft owes. Null before any account has a balance.
     */
    val totalMinor: Long? = null,
    /** What the total takes off or leaves out, where it isn't simply what the accounts under it add up to. */
    val totalNote: String? = null,
    /** The total in RWF at the end of each of the last 30 days. */
    val trend: List<Long?> = emptyList(),
    val wallets: List<WalletCardUi> = emptyList(),
    /** The accounts that have a note of their own, from the top of the stack down. */
    val accounts: List<AccountUi> = emptyList(),
    val bankNotice: BankNotice? = null,
    val people: PeopleUi? = null,
    val reviewCount: Int = 0,
    val momoShown: Boolean = false,
    /** Whose logo stands for your own bank where you pay; null when the app has none for it. */
    val payBank: Company? = null,
    val binanceShown: Boolean = false,
    val hasTransactions: Boolean = false,
    /** What brings the first figures in, for someone who has none yet: "MoMo SMS or bank alert". */
    val waitsFor: String? = null,
    val hasPlan: Boolean = false,
    /** This month in RWF. */
    val summary: MonthSummary? = null,
    val upcoming: List<RecurringPayment> = emptyList(),
    val recurringMonthlyMinor: Long = 0,
    val recent: List<TxItem> = emptyList(),
    /** What is left to spend today; null until MoMo or I&M states a balance or there is a budget. */
    val left: LeftToday? = null,
    /** What today cost, payment by payment. */
    val spentToday: List<TxItem> = emptyList(),
    /** A payment from Binance that looks like one of this month's payments to make, for you to say. */
    val maybePaid: MaybePaid? = null,
    /** Whether what is filed under a category is one of this month's payments to make, for you to say. */
    val categoryAsk: CategoryAsk? = null,
    /** Payments to make every month that are still unpaid when they shouldn't be. */
    val unpaid: StillUnpaid? = null,
    /** Set while MoMo and all that comes of it is an example; null once it is yours. */
    val firstSteps: FirstSteps? = null,
) {
    val example: Boolean get() = firstSteps != null

    /** The accounts that what you spend comes from, as far as you keep track of them. Both while there is neither. */
    val spendsFrom: List<String>
        get() = SPENT_FROM.filterKeys { type -> wallets.any { it.type == type } }.ifEmpty { SPENT_FROM }.values.toList()

    /**
     * Says beside I&M's balance what the app is doing about new alerts. Not a part of [HomeStateBuilder.build], which
     * goes through everything you have, because this changes each time you open the app.
     */
    fun with(gmail: GmailState): HomeUiState {
        val doing = when (gmail) {
            GmailState.OFF -> return this
            GmailState.LOOKING -> "checking…"
            GmailState.WATCHING -> "just checked"
            GmailState.OFFLINE -> "no connection"
        }
        val said = { card: WalletCardUi -> if (card.type == Wallet.IM_BANK && card.amountMinor != null) card.copy(note = "${card.note} · $doing") else card }
        return copy(
            // Home has less room than the account's own page, so it goes back to what it says otherwise once all is well.
            wallets = if (gmail == GmailState.WATCHING) wallets else wallets.map(said),
            accounts = accounts.map { it.copy(card = said(it.card)) },
            // What went wrong the last time may be over in a moment.
            bankNotice = bankNotice.takeUnless { gmail != GmailState.OFFLINE && it is BankNotice.Failed && it.triesAgain },
        )
    }
}

private val SPENT_FROM = mapOf(Wallet.MOMO to "MoMo", Wallet.IM_BANK to "I&M")

object HomeStateBuilder {
    private const val CURRENCY = "RWF"

    /** How many of the latest transactions there are of all accounts, among the rest of Home, and of one on its own page. */
    private const val RECENT = 5
    private const val RECENT_OF_ONE = 10

    fun build(
        summaries: List<WalletSummary>,
        ledger: Ledger,
        budgets: List<Budget>,
        reviewCount: Int,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
        bank: BankLink,
        binance: BinanceState? = null,
        plan: PlanSettings = PlanSettings(),
        /** Your own accounts that you pay to from MoMo, the one you used last first. */
        payAccounts: List<KnownPayee> = emptyList(),
    ): HomeUiState {
        val example = ledger.example ?: return of(summaries, ledger, budgets, reviewCount, today, zone, bank, binance, plan, payAccounts)
        // An example is one all through. What you have set already stands beside it, and counts with your own payments.
        val shown = of(example.accounts(summaries), ledger, example.budgets, reviewCount, today, zone, bank, binance, PlanSettings(), payAccounts)
        val said = { card: WalletCardUi -> if (card.type == Wallet.MOMO) card.copy(note = "Example") else card }
        return shown.copy(
            wallets = shown.wallets.map(said),
            accounts = shown.accounts.map { it.copy(card = said(it.card)) },
            firstSteps = FirstSteps(
                payday = plan.nextPayday?.takeIf { it.isAfter(today) },
                budgetMinor = budgets.firstOrNull { it.categoryKey == null && it.currency == CURRENCY }?.limitMinor,
            ),
        )
    }

    private fun of(
        summaries: List<WalletSummary>,
        ledger: Ledger,
        budgets: List<Budget>,
        reviewCount: Int,
        today: LocalDate,
        zone: ZoneId,
        bank: BankLink,
        binance: BinanceState?,
        plan: PlanSettings,
        payAccounts: List<KnownPayee>,
    ): HomeUiState {
        val overdraft = ledger.overdraft
        val loans = ledger.loans
        val imAlerts = ledger.rows.count { it.wallet.type == Wallet.IM_BANK }
        val people = PeopleUi(loans.owedToYou(CURRENCY), loans.youOwe(CURRENCY)).takeIf { it.owedToYouMinor > 0 || it.youOweMinor > 0 }

        val binanceShown = binance != null && summaries.any { it.wallet.type == Wallet.BINANCE }
        val total = MoneyTotal.of(summaries, overdraft, binance)
        val shares = total.shares
        val owed = total.owedMinor
        val bankMissing = summaries.any { it.wallet.type == Wallet.IM_BANK && it.balanceMinor == null }
        val binanceNeedsRate = binanceShown && binance.rate == null && binance.balance.usdtMinor != 0L
        val missing = listOfNotNull("I&M not in yet".takeIf { bankMissing }, "Binance needs a rate".takeIf { binanceNeedsRate })
        val waitsFor = listOfNotNull(
            "MoMo SMS".takeIf { summaries.any { it.wallet.type == Wallet.MOMO } },
            "bank alert".takeIf { summaries.any { it.wallet.type == Wallet.IM_BANK } },
        ).joinToString(" or ").ifEmpty { null }
        val totalNote = when {
            shares.isEmpty() -> waitsFor?.let { "Shows once a $it states one" }
            else -> (listOfNotNull("Less ${money(owed)} of overdraft".takeIf { owed > 0 }) + missing).joinToString(" · ").ifEmpty { null }
        }
        val percents = shares.map { it.type }.zip(wholePercents(shares.map { it.rwfMinor })).toMap()
        val wallets = summaries.map { summary ->
            val card = card(summary, overdraft, bank, imAlerts, binance, today, zone)
            card.copy(sharePercent = percents[card.type]?.takeIf { shares.any { it.type == card.type && it.rwfMinor > 0 } })
        }
        val bankNotice = when {
            summaries.none { it.wallet.type == Wallet.IM_BANK } -> null
            bank.email == null -> BankNotice.NotConnected
            // A refused password needs you. A connection that failed or dropped is tried again.
            bank.error == ImapProblem.WRONG_PASSWORD -> BankNotice.Failed("${bank.error} Check the app password in Settings.", triesAgain = false)
            bank.error != null -> BankNotice.Failed("${bank.error} The app tries again by itself.", triesAgain = true)
            else -> null
        }

        val recurring = RecurringDetector.detect(ledger.inRwf, today, CURRENCY)
        val maybePaid = MaybePaid.of(ledger, today)
        val categoryAsks = CategoryAsk.of(ledger, today, maybePaid)
        val left = LeftNow.of(summaries, ledger, LeftNow.monthly(budgets, ledger, today), plan, today, binance, recurring)

        return HomeUiState(
            loading = false,
            today = today,
            totalMinor = total.totalMinor,
            totalNote = totalNote,
            trend = trend(ledger, binance?.takeIf { binanceShown }, today),
            wallets = wallets,
            accounts = accounts(wallets, ledger, binance, today),
            bankNotice = bankNotice,
            people = people,
            reviewCount = reviewCount,
            momoShown = summaries.any { it.wallet.type == Wallet.MOMO },
            payBank = PayTab.bank(payAccounts, summaries),
            binanceShown = summaries.any { it.wallet.type == Wallet.BINANCE },
            hasTransactions = ledger.rows.isNotEmpty(),
            waitsFor = waitsFor,
            hasPlan = plan.salaryMinor != null,
            summary = Analytics.month(ledger.inRwf, YearMonth.from(today), CURRENCY, today),
            upcoming = recurring.filter { !it.nextDate.isAfter(today.plusDays(31)) }.sortedBy { it.nextDate }.take(3),
            recurringMonthlyMinor = recurring.sumOf { it.monthlyMinor },
            recent = items(ledger, ledger.rows.take(RECENT), today) { it.toItem(today) },
            left = left,
            spentToday = items(ledger, ledger.rows.filter { it.categorized.txn.date == today && it.spendingMinor() != 0L }, today) { it.toItem() },
            maybePaid = maybePaid.firstOrNull(),
            categoryAsk = categoryAsks.firstOrNull(),
            unpaid = StillUnpaid.of(left?.safe, today, asked = (maybePaid.map { it.paymentId } + categoryAsks.map { it.paymentId }).toSet(), plan.quiet),
        )
    }

    /**
     * The total at the end of each of the last 30 days: what MoMo, I&M and MoKash stated, less what the overdraft
     * owed then, plus Binance at today's rate.
     */
    private fun trend(ledger: Ledger, binance: BinanceState?, today: LocalDate): List<Long?> {
        val from = today.minusDays(29)
        val rwf = BalanceHistory.daily(ledger.balances, from, today, ledger.overdraft.history)
        val rate = binance?.rate ?: return rwf
        val txns = ledger.rows.map { it.categorized.txn }
        val usdt = BinanceBook.daily(txns, binance.allChecks, from, today)
        return rwf.zip(usdt) { r, u -> if (r == null) null else r + (u?.let { BinanceBook.toRwf(it, rate) } ?: 0L) }
    }

    /** A short list of [rows], which asks what those were for that have no category yet. */
    private fun items(ledger: Ledger, rows: List<LedgerRow>, today: LocalDate, item: (LedgerRow) -> TxItem): List<TxItem> {
        val asks = ledger.asks(rows, today)
        return rows.map { row -> item(row).copy(ask = asks[row.id]) }
    }

    private fun accounts(wallets: List<WalletCardUi>, ledger: Ledger, binance: BinanceState?, today: LocalDate): List<AccountUi> {
        val from = today.minusDays(29)
        return wallets.filter { it.type != Wallet.MOMO_ADVANCE }.map { card ->
            val own = if (card.type == Wallet.MOMO) setOf(Wallet.MOMO, Wallet.MOMO_ADVANCE) else setOf(card.type)
            AccountUi(
                card,
                trend = if (card.type == Wallet.BINANCE) {
                    binance?.let { BinanceBook.daily(ledger.rows.map { row -> row.categorized.txn }, it.allChecks, from, today) }.orEmpty()
                } else {
                    BalanceHistory.daily(ledger.balances.filter { it.walletId == card.id }, from, today)
                },
                recent = items(ledger, ledger.rows.asSequence().filter { it.wallet.type in own }.take(RECENT_OF_ONE).toList(), today) { it.toItem(today, within = card.type) },
                overdraft = wallets.firstOrNull { it.type == Wallet.MOMO_ADVANCE }?.takeIf { card.type == Wallet.MOMO && ledger.overdraft.used },
                untold = if (card.type == Wallet.IM_BANK) ledger.untold(today) else emptyList(),
            )
        }
    }

    private fun card(
        summary: WalletSummary,
        overdraft: OverdraftState,
        bank: BankLink,
        imAlerts: Int,
        binance: BinanceState?,
        today: LocalDate,
        zone: ZoneId,
    ): WalletCardUi {
        val wallet = summary.wallet
        val base = WalletCardUi(wallet.id, wallet.type, wallet.displayName, null, wallet.currency, "")
        return when {
            wallet.type == Wallet.MOMO_ADVANCE -> overdraftCard(base.copy(name = "Overdraft"), overdraft)
            wallet.type == Wallet.BINANCE && binance != null -> binanceCard(base, binance, today)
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
    private fun binanceCard(base: WalletCardUi, state: BinanceState, today: LocalDate): WalletCardUi {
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
            freshness = fresh.replaceFirstChar { it.uppercase() }.takeIf { state.rwfMinor != null },
        )
    }

    /** What is owed comes first; what is still available goes underneath. */
    private fun overdraftCard(base: WalletCardUi, state: OverdraftState): WalletCardUi {
        val available = state.availableMinor?.let(::money)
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

    private fun money(minor: Long): String = Money.format(minor, CURRENCY)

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
}
