package app.myfinance.ui.budgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import app.myfinance.ui.components.AppSheet
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.ChoicePill
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.ThousandsSeparators
import app.myfinance.ui.theme.AppTheme

/** A sheet to set or change a monthly limit, starting from a suggestion when there is no limit yet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetEditorSheet(
    category: Category?,
    currentMinor: Long?,
    suggestedMinor: Long?,
    /** What a usual month costs. */
    usualMinor: Long?,
    onSave: (Long) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val start = currentMinor ?: suggestedMinor
    var text by remember { mutableStateOf(start?.let { Money.number(it, "RWF").replace(",", "") } ?: "") }
    val value = Money.parseInput(text)?.let { Money.toMinor(it, "RWF") }?.takeIf { it > 0 }
    AppSheet(onDismiss, state) {
        Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding).padding(bottom = 20.dp).navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = PageEdge - ScreenPadding), verticalAlignment = Alignment.CenterVertically) {
                if (category != null) {
                    CategoryAvatar(category, size = 48.dp)
                    Spacer(Modifier.width(14.dp))
                }
                Column {
                    Text(if (category == null) "Monthly budget" else "${category.name} budget", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (category == null) "A limit for all your spending each month" else "A limit for this category each month",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTheme.colors.muted,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            AppTextField(
                value = text,
                onValueChange = { text = it.filter(Char::isDigit).take(12) },
                label = { Text("Limit per month") },
                suffix = { Text("RWF") },
                singleLine = true,
                visualTransformation = ThousandsSeparators,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            if (suggestedMinor != null || usualMinor != null) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestedMinor?.let { s ->
                        ChoicePill("Suggested ${Money.compact(s, "RWF")}", value == s, onClick = { text = s.toString() })
                    }
                    usualMinor?.takeIf { it > 0 }?.let { u ->
                        ChoicePill("Usual month ${Money.compact(u, "RWF")}", value == u, onClick = { text = u.toString() })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "The suggestion is what a usual month costs you, plus a little room.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.muted,
                    modifier = Modifier.padding(horizontal = PageEdge - ScreenPadding),
                )
            }
            Spacer(Modifier.height(20.dp))
            MainButton(if (currentMinor == null) "Set budget" else "Save", onClick = { value?.let(onSave) }, enabled = value != null)
            if (onRemove != null) {
                TextButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
                    Text("Remove this budget", color = AppTheme.colors.bad)
                }
            }
        }
    }
}
