package app.myfinance.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.LedgerRepository
import app.myfinance.data.Money
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletEntity
import app.myfinance.parser.Direction
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.theme.moneyInColor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class TransactionDetail(val tx: TransactionEntity, val wallet: WalletEntity?)

@HiltViewModel
class TransactionViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val ledger: LedgerRepository,
) : ViewModel() {
    private val id: Long = checkNotNull(savedState.get<Long>("id"))

    val detail: StateFlow<TransactionDetail?> = combine(ledger.transaction(id), ledger.wallets) { tx, wallets ->
        tx?.let { TransactionDetail(it, wallets.firstOrNull { w -> w.id == it.walletId }) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun remove(onDone: () -> Unit) {
        viewModelScope.launch {
            ledger.remove(id)
            onDone()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionScreen(onBack: () -> Unit, viewModel: TransactionViewModel = hiltViewModel()) {
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    var confirmRemove by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Transaction") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (detail != null) {
                        IconButton(onClick = { confirmRemove = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove")
                        }
                    }
                },
            )
        },
    ) { padding ->
        val current = detail ?: return@Scaffold
        val tx = current.tx
        val moneyIn = tx.direction == Direction.CREDIT
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                Money.format(if (moneyIn) tx.amountMinor else -tx.amountMinor, tx.currency, signed = true),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (moneyIn) moneyInColor() else MaterialTheme.colorScheme.onSurface,
            )
            Text(TxText.title(tx), style = MaterialTheme.typography.titleLarge)
            Text(TxText.kind(tx.kind), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            SelectionContainer {
                Column {
                    Field("Account", current.wallet?.displayName)
                    Field("When", Format.dateTime(tx.occurredAt, tx.utcOffsetSeconds))
                    if (tx.feeMinor > 0) Field("Fee", Money.format(tx.feeMinor, tx.currency))
                    tx.balanceAfterMinor?.let { Field("Balance after", Money.format(it, tx.currency)) }
                    tx.overdraftAvailableMinor?.let { Field("Overdraft still available", Money.format(it, tx.currency)) }
                    Field(if (moneyIn) "From" else "To", tx.counterparty)
                    Field("Phone", tx.counterpartyPhone)
                    Field("Bank", tx.counterpartyBank)
                    tx.counterpartyWallet?.let { Field("Your other account", TxText.wallet(it)) }
                    Field("Details", tx.description)
                    Field("Reference", tx.externalId)
                    Field("Matching reference", tx.linkedExternalId)
                    tx.valueDate?.let { Field("Value date", runCatching { Format.date(LocalDate.parse(it)) }.getOrDefault(it)) }
                    Field("Token", tx.token)
                    Field("Read from", TxText.source(tx.source))
                }
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove this transaction?") },
            text = {
                Text("It disappears from your lists and totals. If the same alert arrives again it stays removed.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    viewModel.remove(onBack)
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Field(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
    HorizontalDivider()
}
