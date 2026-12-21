package app.myfinance.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.sms.SmsFeature
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    ledger: LedgerRepository,
    analytics: AnalyticsRepository,
    reviewItems: ReviewItemDao,
    settings: SettingsRepository,
    val sms: SmsFeature,
) : ViewModel() {
    val state: StateFlow<HomeUiState> = combine(
        ledger.walletSummaries,
        analytics.ledger.filterNotNull(),
        analytics.budgets,
        reviewItems.observeCount(),
        settings.settings.map { it.hideAmounts to BankLink(it.imapEmail, it.imapLastSyncMs, it.imapLastError) }.distinctUntilChanged(),
    ) { summaries, book, budgets, reviewCount, (hide, bank) ->
        HomeStateBuilder.build(summaries, book, budgets, reviewCount, LocalDate.now(), hideAmounts = hide, bank = bank)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())
}
