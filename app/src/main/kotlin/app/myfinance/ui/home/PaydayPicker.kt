package app.myfinance.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.myfinance.insights.SafeToSpend
import app.myfinance.ui.components.AppDateDialog
import app.myfinance.ui.components.SmallButton
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** The words that lead to setting the next payday, by what the app goes by now. */
fun paydayAction(safe: SafeToSpend): String = when {
    safe.paydaySetByYou -> "Change the payday you set"
    safe.paydayFromSalary -> "Paid on another day?"
    else -> "Set your next payday"
}

/**
 * The day your next salary comes. Pay days move around, so the day of the last one is only a guess. The day you pick
 * counts until it has passed or a new salary comes in; [onForget] goes back to the guess.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaydayPicker(
    /** Where the calendar begins: what it is now, or null if there is nothing to go by yet. */
    payday: LocalDate?,
    setByYou: Boolean,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
    onForget: () -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = payday?.toUtcMillis(),
        yearRange = today.year..today.year + 1,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis.toUtcDate().isAfter(today)
        },
    )
    AppDateDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            SmallButton("Set", onClick = { state.selectedDateMillis?.let { onPick(it.toUtcDate()) } }, strong = true, enabled = state.selectedDateMillis != null)
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (setByYou) SmallButton("Forget it", onForget)
                SmallButton("Cancel", onDismiss)
            }
        },
    ) {
        DatePicker(
            state = state,
            title = { Text("When does your next salary come?", Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            headline = {
                DatePickerDefaults.DatePickerHeadline(
                    selectedDateMillis = state.selectedDateMillis,
                    displayMode = state.displayMode,
                    dateFormatter = DatePickerDefaults.dateFormatter(),
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
                )
            },
        )
    }
}

private fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
