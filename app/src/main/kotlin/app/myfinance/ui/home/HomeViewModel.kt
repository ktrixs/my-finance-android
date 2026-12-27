package app.myfinance.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.imap.GmailConnection
import app.myfinance.pay.KnownPayees
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PaymentsRepository
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.plan.MaybePaid
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    ledger: LedgerRepository,
    private val analytics: AnalyticsRepository,
    binance: BinanceRepository,
    reviewItems: ReviewItemDao,
    payments: PaymentsRepository,
    gmail: GmailConnection,
    private val settings: SettingsRepository,
    val sms: SmsFeature,
) : ViewModel() {
    val state: StateFlow<HomeUiState> = combine(
        ledger.walletSummaries,
        analytics.ledger.filterNotNull(),
        combine(analytics.budgets, reviewItems.observeCount(), payments.saved.map { KnownPayees.yours(PayeeKind.BANK, it) }.distinctUntilChanged(), ::Triple),
        binance.state,
        combine(settings.settings, ledger.alertsMissingDetails) { s, missing ->
            Pair(BankLink(s.imapEmail, s.imapLastSyncMs, s.imapLastError, missing, s.alertsUpToDate), PlanSettings.of(s))
        }.distinctUntilChanged(),
    ) { summaries, book, (budgets, reviewCount, payAccounts), binanceState, (bank, plan) ->
        HomeStateBuilder.build(
            summaries, book, budgets, reviewCount, LocalDate.now(), bank = bank, binance = binanceState, plan = plan, payAccounts = payAccounts,
        )
    }
        .combine(gmail.state, HomeUiState::with)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private val _toTop = MutableStateFlow(false)

    /** Whether Home should go back to its top, where the balances are, until it has. */
    val toTop: StateFlow<Boolean> = _toTop.asStateFlow()

    /** A payment went through: back on Home, the balance it came from turns down in sight. */
    fun paid() {
        _toTop.value = true
    }

    fun atTop() {
        _toTop.value = false
    }

    /** Sets the day the next salary comes; null goes back to the day of the last one. */
    fun setPayday(date: LocalDate?) {
        viewModelScope.launch { settings.setNextPayday(date, LocalDate.now()) }
    }

    fun answer(maybe: MaybePaid, yes: Boolean) {
        viewModelScope.launch { analytics.answer(maybe.txId, maybe.paymentId, yes) }
    }
}
