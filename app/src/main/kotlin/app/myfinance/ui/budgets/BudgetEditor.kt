package app.myfinance.ui.budgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.myfinance.data.Money
import app.myfinance.insights.Category
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.ChoicePill

/** A sheet to set or change a monthly limit, starting from a suggestion when there is no limit yet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetEditorSheet(
    category: Category?,
    currentMinor: Long?,
    suggestedMinor: Long?,
    averageMinor: Long?,
    onSave: (Long) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val start = currentMinor ?: suggestedMinor
    var text by remember { mutableStateOf(start?.let { Money.number(it, "RWF").replace(",", "") } ?: "") }
    val value = Money.parseInput(text)?.let { Money.toMinor(it, "RWF") }?.takeIf { it > 0 }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (category != null) {
                    CategoryAvatar(category, size = 40.dp)
                    Spacer(Modifier.padding(start = 12.dp))
                }
                Column {
                    Text(
                        if (category == null) "Monthly budget" else "${category.name} budget",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        if (category == null) "A limit for all your spending each month" else "A limit for this category each month",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { new -> text = new.filter { it.isDigit() || it == '.' || it == ',' }.take(12) },
                label = { Text("Limit per month") },
                suffix = { Text("RWF") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            if (suggestedMinor != null || averageMinor != null) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestedMinor?.let { s ->
                        ChoicePill("Suggested ${Money.compact(s, "RWF")}", value == s, onClick = { text = s.toString() })
                    }
                    averageMinor?.takeIf { it > 0 }?.let { a ->
                        ChoicePill("Your average ${Money.compact(a, "RWF")}", value == a, onClick = { text = a.toString() })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "The suggestion is your average over the last three months, plus a little room.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = { value?.let(onSave) }, enabled = value != null, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (currentMinor == null) "Set budget" else "Save")
            }
            if (onRemove != null) {
                TextButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
                    Text("Remove this budget", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
