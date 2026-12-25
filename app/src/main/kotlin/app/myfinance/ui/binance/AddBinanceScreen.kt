package app.myfinance.ui.binance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.BinanceRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.ManualEntry
import app.myfinance.data.Money
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.Categories
import app.myfinance.insights.CategoryType
import app.myfinance.insights.Hue
import app.myfinance.parser.Direction
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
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
enum class EntryType(val label: String, val hint: String, val direction: Direction, val kind: TxKind) {
    SPENT("Spent", "Paid with your Binance card or Binance Pay", Direction.DEBIT, TxKind.EXPENSE),
    RECEIVED("Received", "Someone paid you in USDT", Direction.CREDIT, TxKind.INCOME),
    MOVED_OUT("Sold or moved out", "To your MoMo or bank, through P2P", Direction.DEBIT, TxKind.INTERNAL_TRANSFER),
    MOVED_IN("Moved in", "From your MoMo or bank", Direction.CREDIT, TxKind.INTERNAL_TRANSFER),
    REFUND("Money back", "A refund on a Binance card payment", Direction.CREDIT, TxKind.REFUND),
}

private fun EntryType.icon(): ImageVector = when (this) {
    EntryType.SPENT -> AppIcons.CreditCard
    EntryType.RECEIVED -> AppIcons.CallReceived
    EntryType.MOVED_OUT -> AppIcons.CallMade
    EntryType.MOVED_IN -> AppIcons.SwapHoriz
    EntryType.REFUND -> AppIcons.Undo
}

/** The spending categories offered for a Binance card payment, most likely first. */
private val SPENT_CATEGORIES = listOf(
    Categories.GROCERIES, Categories.EATING_OUT, Categories.ONLINE_PAYMENTS, Categories.SHOPPING, Categories.TRANSPORT,
    Categories.TV_SUBSCRIPTIONS, Categories.ENTERTAINMENT, Categories.BETTING, Categories.HEALTH, Categories.EDUCATION, Categories.OTHER,
)

data class AddBinanceUiState(
    val type: EntryType = EntryType.SPENT,
    val amount: String = "",
    val fee: String = "",
    val note: String = "",
    val categoryKey: String? = null,
    val date: LocalDate = LocalDate.now(),
    val error: String? = null,
    val saving: Boolean = false,
    /** RWF per USDT, to show what the amount is worth; null without a rate. */
    val rate: BigDecimal? = null,
    /** Card payments come in by themselves, from Binance's emails. */
    val cardsRead: Boolean = false,
) {
    /** "≈ 18,250 RWF" under the amount, when there is a rate and a number. */
    val rwfMinor: Long?
        get() {
            val r = rate ?: return null
            val usdt = Money.parseInput(amount) ?: return null
            return usdt.multiply(r).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
        }
}

@HiltViewModel
class AddBinanceViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val ledger: LedgerRepository,
    binance: BinanceRepository,
) : ViewModel() {
    private val form = MutableStateFlow(
        AddBinanceUiState(type = savedState.get<String>("type")?.let { name -> EntryType.entries.firstOrNull { it.name == name } } ?: EntryType.SPENT),
    )
    val state: StateFlow<AddBinanceUiState> = combine(form, binance.state) { f, b ->
        f.copy(rate = b?.rate?.rwfPerUsdt, cardsRead = b?.cards?.let { it.on && it.gmail } == true)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), form.value)

    fun setType(value: EntryType) = form.update { it.copy(type = value, error = null) }

    fun setAmount(value: String) = form.update { it.copy(amount = value, error = null) }

    fun setFee(value: String) = form.update { it.copy(fee = value, error = null) }

    fun setNote(value: String) = form.update { it.copy(note = value) }

    fun setCategory(key: String?) = form.update { it.copy(categoryKey = key) }

    fun setDate(value: LocalDate) = form.update { it.copy(date = value) }

    fun save(onDone: () -> Unit) {
        val s = form.value
        val amount = Money.parseInput(s.amount) ?: return form.update { it.copy(error = "Enter the amount in USDT.") }
        val fee = if (s.fee.isBlank()) BigDecimal.ZERO else s.fee.replace(",", "").trim().toBigDecimalOrNull()
        if (fee == null || fee.signum() < 0) return form.update { it.copy(error = "The fee must be a number, or empty.") }
        val zone = ZoneId.systemDefault()
        val time = if (s.date == LocalDate.now(zone)) LocalTime.now(zone) else LocalTime.NOON
        form.update { it.copy(saving = true) }
        viewModelScope.launch {
            ledger.addManual(
                ManualEntry(
                    wallet = Wallet.BINANCE,
                    currency = BinanceBook.CURRENCY,
                    direction = s.type.direction,
                    kind = s.type.kind,
                    amount = amount,
                    fee = fee,
                    description = s.note,
                    at = s.date.atTime(time).atZone(zone).toOffsetDateTime(),
                    categoryKey = s.categoryKey.takeIf { s.type == EntryType.SPENT },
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
    AddBinanceContent(
        state,
        onBack = onDone,
        onType = viewModel::setType,
        onAmount = viewModel::setAmount,
        onFee = viewModel::setFee,
        onNote = viewModel::setNote,
        onCategory = viewModel::setCategory,
        onPickDate = { pickDate = true },
        onSave = { viewModel.save(onDone) },
    )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddBinanceContent(
    state: AddBinanceUiState,
    onBack: () -> Unit = {},
    onType: (EntryType) -> Unit = {},
    onAmount: (String) -> Unit = {},
    onFee: (String) -> Unit = {},
    onNote: (String) -> Unit = {},
    onCategory: (String?) -> Unit = {},
    onPickDate: () -> Unit = {},
    onSave: () -> Unit = {},
) {
    Scaffold(
        topBar = { AppTopBar("Binance entry", subtitle = "Something your balance should know", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingColumn(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding, vertical = 4.dp),
            gap = 12.dp,
        ) {
            AppCard {
                Text("What happened", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EntryType.entries.forEach { type -> TypeRow(type, selected = state.type == type, onClick = { onType(type) }) }
                }
                if (state.cardsRead && state.type == EntryType.SPENT) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Card payments come in by themselves from Binance's emails. Type one in only if it's missing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            AppCard {
                OutlinedTextField(
                    value = state.amount,
                    onValueChange = onAmount,
                    label = { Text("Amount (USDT)") },
                    singleLine = true,
                    isError = state.error != null,
                    supportingText = {
                        val rwf = state.rwfMinor
                        Text(state.error ?: if (rwf != null) "≈ ${Money.format(rwf, "RWF")} at your rate" else "Set a rate on the Binance screen to see RWF")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.fee,
                    onValueChange = onFee,
                    label = { Text("Fee (USDT, optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = state.note,
                    onValueChange = onNote,
                    label = { Text(if (state.type == EntryType.SPENT) "Where or what for (optional)" else "Note (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onPickDate) { Text("Date: " + Format.date(state.date)) }
            }
            if (state.type == EntryType.SPENT) {
                AppCard {
                    Text("Category", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "So it lands in your spending and budgets with the rest.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SPENT_CATEGORIES.filter { it.type == CategoryType.SPENDING }.forEach { category ->
                            FilterChip(
                                selected = state.categoryKey == category.key,
                                onClick = { onCategory(if (state.categoryKey == category.key) null else category.key) },
                                label = { Text(category.name) },
                            )
                        }
                    }
                }
            }
            Button(onClick = onSave, enabled = !state.saving, modifier = Modifier.fillMaxWidth()) { Text("Save") }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun TypeRow(type: EntryType, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, border, shape)
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.06f) else AppTheme.colors.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HueAvatar(type.icon(), if (type.direction == Direction.DEBIT) Hue.ORANGE else Hue.AQUA, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(type.label, style = MaterialTheme.typography.bodyLarge)
            Text(type.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
