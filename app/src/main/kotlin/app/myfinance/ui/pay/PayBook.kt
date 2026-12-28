package app.myfinance.ui.pay

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.di.ApplicationScope
import app.myfinance.pay.PaymentsRepository
import app.myfinance.ui.home.PlanSettings
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/**
 * What paying needs to know, put together once for every page that shows it. The Pay tab reads it as soon as it is made,
 * so that the page of a payment has everything the moment it opens.
 */
@Singleton
class PayBook @Inject constructor(
    analytics: AnalyticsRepository,
    ledger: LedgerRepository,
    binance: BinanceRepository,
    payments: PaymentsRepository,
    settings: SettingsRepository,
    @ApplicationScope scope: CoroutineScope,
) {
    /** Null until it was put together once. With nothing reading it for a while, it can be behind for the moment it takes to catch up. */
    val data: StateFlow<PayData?> = combine(
        combine(analytics.ledger.filterNotNull(), ledger.walletSummaries, ::Pair),
        combine(analytics.rules, analytics.budgets, ::Pair),
        combine(payments.saved, payments.waiting, ::Pair),
        // Most settings, like hiding amounts, have nothing to do with paying.
        settings.settings.distinctUntilChangedBy { Triple(it.categorizerSettings(), PlanSettings.of(it), it.codeWays) },
        binance.state,
    ) { (book, summaries), (rules, budgets), (saved, waiting), s, onBinance ->
        PayData(summaries, book, rules, s.categorizerSettings(), saved, waiting, PlanSettings.of(s), onBinance, s::codeWay, budgets)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)
}
