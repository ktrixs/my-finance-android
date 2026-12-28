package app.myfinance.ui.home

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceRepository
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRepository
import app.myfinance.data.settings.SettingsRepository
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Home as it stands at this moment, for what says its figures outside the app: the widget, and the question about a payment. */
@Singleton
class HomeNow @Inject constructor(
    private val ledger: LedgerRepository,
    private val analytics: AnalyticsRepository,
    private val binance: BinanceRepository,
    private val settings: SettingsRepository,
) {
    /** [book] is for who has just read it. */
    suspend fun read(today: LocalDate = LocalDate.now(), book: Ledger? = null): HomeUiState {
        val current = settings.current()
        return HomeStateBuilder.build(
            summaries = ledger.walletSummaries.first(),
            ledger = book ?: analytics.snapshot(),
            budgets = analytics.budgetsNow(),
            reviewCount = 0,
            today = today,
            bank = BankLink(current.imapEmail, current.imapLastSyncMs, current.imapLastError, detailsReread = current.alertsUpToDate),
            binance = withTimeoutOrNull(BINANCE_WAIT_MS) { binance.state.filterNotNull().first() },
            plan = PlanSettings.of(current),
        )
    }

    private companion object {
        const val BINANCE_WAIT_MS = 5_000L
    }
}
