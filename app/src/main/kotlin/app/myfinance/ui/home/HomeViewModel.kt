package app.myfinance.ui.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.example.FirstDay
import app.myfinance.ingest.AccountsCheck
import app.myfinance.ingest.AccountsNews
import app.myfinance.ingest.imap.GmailConnection
import app.myfinance.insights.StillUnpaid
import app.myfinance.insights.Untold
import app.myfinance.pay.KnownPayees
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PaymentsRepository
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.plan.CategoryAsk
import app.myfinance.ui.plan.MaybePaid
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val ledger: LedgerRepository,
    private val analytics: AnalyticsRepository,
    firstDay: FirstDay,
    binance: BinanceRepository,
    reviewItems: ReviewItemDao,
    payments: PaymentsRepository,
    gmail: GmailConnection,
    private val settings: SettingsRepository,
    val sms: SmsFeature,
    private val accounts: AccountsCheck,
) : ViewModel() {
    val state: StateFlow<HomeUiState> = combine(
        ledger.walletSummaries,
        firstDay.ledger,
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

    /** What there is to say about [check]. */
    val news: StateFlow<AccountsNews?> = accounts.news

    /** Asks every account for what is new there. */
    fun check() = accounts.ask()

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

    /** Sets the budget for a month, or takes it away with null. */
    fun setBudget(limitMinor: Long?) {
        viewModelScope.launch { if (limitMinor == null) analytics.removeBudget(null) else analytics.setBudget(null, limitMinor) }
    }

    /** Has the app count [money] that no alert told of, and hands over the payment it has become. */
    fun count(money: Untold, onCounted: (Long) -> Unit) {
        viewModelScope.launch { onCounted(ledger.count(money)) }
    }

    /** Reads the MoMo SMS that are in the inbox already, for whoever has just let the app read them. */
    fun readInbox() {
        viewModelScope.launch {
            try {
                sms.importInbox()
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                // Settings offers it as well, and says what went wrong.
                Log.w(TAG, "Can't read the SMS inbox", e)
            }
        }
    }

    /** Whether you want to hear of a budget that runs out. */
    val budgetAlerts: StateFlow<Boolean> = settings.settings.map { it.budgetAlerts }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setBudgetAlerts(on: Boolean) {
        viewModelScope.launch { settings.setBudgetAlerts(on) }
    }

    /** You don't want to hear of [unpaid] until payday. */
    fun quiet(unpaid: StillUnpaid) {
        viewModelScope.launch { settings.setUnpaidQuiet(unpaid.payments.map(unpaid::key), LocalDate.now()) }
    }

    fun answer(maybe: MaybePaid, yes: Boolean) {
        viewModelScope.launch { analytics.answer(maybe.txId, maybe.paymentId, yes) }
    }

    fun answer(ask: CategoryAsk, yes: Boolean) {
        viewModelScope.launch { analytics.setPlannedCategory(ask.paymentId, ask.answer(yes)) }
    }

    private companion object {
        const val TAG = "Home"
    }
}
