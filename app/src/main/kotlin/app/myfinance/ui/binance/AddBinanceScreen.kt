package app.myfinance.ui.binance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.LedgerRepository
import app.myfinance.data.ManualEntry
import app.myfinance.data.Money
import app.myfinance.parser.Direction
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject

/** What the entry is, in words a person picks from. */
enum class EntryType(val label: String, val direction: Direction, val kind: TxKind) {
    SPENT("Spent", Direction.DEBIT, TxKind.EXPENSE),
    RECEIVED("Received", Direction.CREDIT, TxKind.INCOME),
    MOVED_OUT("Moved to my MoMo or bank", Direction.DEBIT, TxKind.INTERNAL_TRANSFER),
    MOVED_IN("Moved in from my MoMo or bank", Direction.CREDIT, TxKind.INTERNAL_TRANSFER),
    REFUND("Money back", Direction.CREDIT, TxKind.REFUND),
}

data class AddBinanceUiState(
    val type: EntryType = EntryType.SPENT,
    val amount: String = "",
    val fee: String = "",
    val note: String = "",
    val date: LocalDate = LocalDate.now(),
    val error: String? = null,
    val saving: Boolean = false,
)

@HiltViewModel
class AddBinanceViewModel @Inject constructor(private val ledger: LedgerRepository) : ViewModel() {
    private val _state = MutableStateFlow(AddBinanceUiState())
    val state: StateFlow<AddBinanceUiState> = _state.asStateFlow()

    fun setType(value: EntryType) = _state.update { it.copy(type = value) }

    fun setAmount(value: String) = _state.update { it.copy(amount = value, error = null) }

    fun setFee(value: String) = _state.update { it.copy(fee = value, error = null) }

    fun setNote(value: String) = _state.update { it.copy(note = value) }

    fun setDate(value: LocalDate) = _state.update { it.copy(date = value) }

    fun save(onDone: () -> Unit) {
        val s = _state.value
        val amount = Money.parseInput(s.amount) ?: return _state.update { it.copy(error = "Enter the amount in USDT.") }
        val fee = if (s.fee.isBlank()) BigDecimal.ZERO else s.fee.replace(",", "").trim().toBigDecimalOrNull()
        if (fee == null || fee.signum() < 0) return _state.update { it.copy(error = "The fee must be a number, or empty.") }
        val zone = ZoneId.systemDefault()
        val time = if (s.date == LocalDate.now(zone)) LocalTime.now(zone) else LocalTime.NOON
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            ledger.addManual(
                ManualEntry(
                    wallet = Wallet.BINANCE,
                    currency = "USDT",
                    direction = s.type.direction,
                    kind = s.type.kind,
                    amount = amount,
                    fee = fee,
                    description = s.note,
                    at = s.date.atTime(time).atZone(zone).toOffsetDateTime(),
                ),
            )
            onDone()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddBinanceScreen(onDone: () -> Unit, viewModel: AddBinanceViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pickDate by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Binance entry") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Binance doesn't send alerts the app can read, so type its movements here, such as a payment " +
                    "with your Binance card.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("What happened", style = MaterialTheme.typography.titleSmall)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                EntryType.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { type ->
                            FilterChip(
                                selected = state.type == type,
                                onClick = { viewModel.setType(type) },
                                label = { Text(type.label) },
                            )
                        }
                    }
                }
            }
            OutlinedTextField(
                value = state.amount,
                onValueChange = viewModel::setAmount,
                label = { Text("Amount (USDT)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.fee,
                onValueChange = viewModel::setFee,
                label = { Text("Fee (USDT, optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.note,
                onValueChange = viewModel::setNote,
                label = { Text("What for (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = { pickDate = true }) { Text("Date: " + Format.date(state.date)) }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { viewModel.save(onDone) }, enabled = !state.saving, modifier = Modifier.fillMaxWidth()) {
                Text("Save")
            }
        }
    }

    if (pickDate) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        viewModel.setDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = pickerState)
        }
    }
}
