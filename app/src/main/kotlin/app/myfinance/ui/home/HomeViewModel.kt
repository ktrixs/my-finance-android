package app.myfinance.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.data.LedgerRepository
import app.myfinance.data.Money
import app.myfinance.data.WalletSummary
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.parser.Direction
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

enum class WalletFilter(val label: String, val types: Set<Wallet>?) {
    ALL("All", null),
    MOMO("MoMo", setOf(Wallet.MOMO, Wallet.MOMO_ADVANCE)),
    IM_BANK("I&M Bank", setOf(Wallet.IM_BANK)),
    BINANCE("Binance", setOf(Wallet.BINANCE)),
}

data class TxRow(
    val id: Long,
    val title: String,
    val subtitle: String,
    val amount: String,
    val moneyIn: Boolean,
)

data class DaySection(val title: String, val rows: List<TxRow>)

data class HomeUiState(
    val loading: Boolean = true,
    val wallets: List<WalletSummary> = emptyList(),
    val filters: List<WalletFilter> = listOf(WalletFilter.ALL),
    val filter: WalletFilter = WalletFilter.ALL,
    val days: List<DaySection> = emptyList(),
    val reviewCount: Int = 0,
) {
    val momoShown: Boolean get() = wallets.any { it.wallet.type == Wallet.MOMO }
    val binanceShown: Boolean get() = wallets.any { it.wallet.type == Wallet.BINANCE }
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    ledger: LedgerRepository,
    reviewItems: ReviewItemDao,
    val sms: SmsFeature,
) : ViewModel() {
    private val filter = MutableStateFlow(WalletFilter.ALL)

    val state: StateFlow<HomeUiState> = combine(
        ledger.walletSummaries,
        ledger.wallets,
        ledger.transactions,
        reviewItems.observeCount(),
        filter,
    ) { summaries, wallets, transactions, reviewCount, chosen ->
        val walletById = wallets.associateBy { it.id }
        val shownTypes = summaries.map { it.wallet.type }.toSet()
        val filters = WalletFilter.entries.filter { f -> f.types == null || f.types.any { it in shownTypes } }
        val active = chosen.takeIf { it in filters } ?: WalletFilter.ALL
        val today = LocalDate.now()
        val rows = transactions.mapNotNull { tx ->
            val wallet = walletById[tx.walletId] ?: return@mapNotNull null
            if (!wallet.enabled) return@mapNotNull null
            if (active.types != null && wallet.type !in active.types) return@mapNotNull null
            val moneyIn = tx.direction == Direction.CREDIT
            val notes = buildList {
                add(wallet.displayName)
                add(Format.time(tx.occurredAt, tx.utcOffsetSeconds))
                if (tx.kind == TxKind.INTERNAL_TRANSFER || tx.kind == TxKind.REFUND) add(TxText.kind(tx.kind))
                if (tx.feeMinor > 0) add("fee " + Money.format(tx.feeMinor, tx.currency))
            }
            val day = Format.at(tx.occurredAt, tx.utcOffsetSeconds).toLocalDate()
            day to TxRow(
                id = tx.id,
                title = TxText.title(tx),
                subtitle = notes.joinToString(" · "),
                amount = Money.format(if (moneyIn) tx.amountMinor else -tx.amountMinor, tx.currency, signed = true),
                moneyIn = moneyIn,
            )
        }
        val days = rows.groupBy({ it.first }, { it.second }).map { (day, dayRows) ->
            DaySection(Format.dayHeader(day, today), dayRows)
        }
        HomeUiState(
            loading = false,
            wallets = summaries,
            filters = filters,
            filter = active,
            days = days,
            reviewCount = reviewCount,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun setFilter(value: WalletFilter) {
        filter.value = value
    }
}
