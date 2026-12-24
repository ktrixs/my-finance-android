package app.myfinance.data

import app.myfinance.data.settings.AppSettings
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.insights.Categories
import app.myfinance.insights.Categorized
import app.myfinance.insights.CategoryType
import app.myfinance.insights.Independence
import app.myfinance.insights.IndependenceBasis
import app.myfinance.insights.IndependenceEstimate
import app.myfinance.insights.PlannedPayment
import app.myfinance.parser.Direction
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** What living off your savings takes from settings: your plan, and the growth you chose. */
data class IndependenceSettings(val salaryMinor: Long? = null, val planPercent: Int = 0, val growthPercent: Int? = null) {
    companion object {
        fun of(settings: AppSettings) = IndependenceSettings(settings.salaryMinor, settings.savePercent, settings.growthPercent)
    }
}

/** Everything the years until you could live off your savings are worked out from. */
data class IndependenceInputs(
    val basis: IndependenceBasis,
    /** Growth a year after inflation, in percent. */
    val growthPercent: Int = Independence.DEFAULT_GROWTH_PERCENT,
    /** Your monthly payments to make. The ones you paid count as spending, though they end one day. */
    val payments: List<PlannedPayment> = emptyList(),
    /** What those payments took in a usual month so far: less than [paymentsMinor] when they are new. */
    val paymentsSeenMinor: Long = 0,
) {
    val paymentsMinor: Long get() = payments.sumOf { it.amountMinor }

    /** At the share you keep now, or your plan's when nothing is kept. Null when no income is known. */
    val start: IndependenceEstimate? get() = basis.estimate(basis.startPercent, growthPercent)

    companion object {
        fun from(
            ledger: Ledger,
            summaries: List<WalletSummary>,
            binance: BinanceState?,
            settings: IndependenceSettings,
            today: LocalDate,
        ): IndependenceInputs {
            val usual = Independence.usualFlow(everydayMoney(ledger), today)
            val payments = ledger.planned.forMonth(YearMonth.from(today)).map { it.payment }.filter { it.monthly }
            return IndependenceInputs(
                basis = IndependenceBasis(
                    usual = usual,
                    salaryMinor = settings.salaryMinor,
                    planPercent = settings.planPercent,
                    haveMinor = MoneyTotal.of(summaries, ledger.overdraft, binance).totalMinor ?: 0L,
                ),
                growthPercent = settings.growthPercent ?: Independence.DEFAULT_GROWTH_PERCENT,
                payments = payments,
                paymentsSeenMinor = paidAMonth(ledger, payments, usual?.months.orEmpty()),
            )
        }

        /** What went to [payments] in an average one of [months]. */
        private fun paidAMonth(ledger: Ledger, payments: List<PlannedPayment>, months: List<YearMonth>): Long {
            if (payments.isEmpty() || months.isEmpty()) return 0
            val ids = payments.map { it.id }.toSet()
            val amounts = payments.map { it.amountMinor }.toSet()
            return ledger.rows
                .filter { YearMonth.from(it.categorized.txn.date) in months && ledger.paysPlanned(it) }
                .filter { row -> row.planned?.let { it.id in ids } ?: (row.entity.amountMinor in amounts) }
                .map { it.inRwf.txn }
                .filter { it.currency == LedgerRow.RWF }
                .sumOf { it.amountMinor } / months.size
        }

        /**
         * Your transactions as a usual month sees them. A payment you make once isn't part of one. A bank
         * loan you pay every month is: that money is gone, also when it is filed under Loans, which otherwise
         * counts as neither spending nor income because friends pay you back. Binance is in RWF.
         */
        private fun everydayMoney(ledger: Ledger): List<Categorized> {
            if (ledger.planned.payments.isEmpty()) return ledger.inRwf
            return ledger.rows.mapNotNull { row ->
                val c = row.inRwf
                when {
                    row.planned?.monthly == false -> null
                    c.category.type == CategoryType.LOAN && row.entity.direction == Direction.DEBIT && ledger.paysPlanned(row) ->
                        c.copy(category = Categories.OTHER)
                    else -> c
                }
            }
        }
    }
}

/** Works out what living off your savings starts from, for every screen that shows it, so they always agree. */
@Singleton
class IndependenceRepository @Inject constructor(
    analytics: AnalyticsRepository,
    ledger: LedgerRepository,
    binance: BinanceRepository,
    settings: SettingsRepository,
) {
    val inputs: Flow<IndependenceInputs> = combine(
        analytics.ledger.filterNotNull(),
        ledger.walletSummaries,
        binance.state,
        settings.settings.map(IndependenceSettings::of).distinctUntilChanged(),
    ) { book, summaries, binanceState, s -> IndependenceInputs.from(book, summaries, binanceState, s, LocalDate.now()) }
        .flowOn(Dispatchers.Default)
}
