package app.myfinance.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryType
import app.myfinance.parser.Direction

/** The categories a transaction can go in, grouped the way the picker shows them. */
fun pickerSections(direction: Direction): List<Pair<String, List<Category>>> =
    if (direction == Direction.DEBIT) {
        listOf(
            "Spending" to Categories.of(CategoryType.SPENDING),
            "Not spending" to Categories.of(CategoryType.TRANSFER),
            "Lent, or paying back" to Categories.of(CategoryType.LOAN),
        )
    } else {
        listOf(
            "Money in" to Categories.of(CategoryType.INCOME),
            "Back from betting" to listOf(Categories.BETTING),
            "Not income" to Categories.of(CategoryType.TRANSFER),
            "Borrowed, or paid back to you" to Categories.of(CategoryType.LOAN),
        )
    }

/**
 * A sheet of category tiles. When [payee] is given, a switch (on by default) makes the choice a rule
 * for every payment to or from that payee. Loans are always one payment; with [canAlwaysLoan] (a
 * payment between people) the sheet says how to make every payment with that person a loan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPickerSheet(
    current: Category?,
    direction: Direction,
    payee: String?,
    onPick: (Category, Boolean) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Choose a category",
    forceEveryTime: Boolean = false,
    canAlwaysLoan: Boolean = false,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        CategoryPickerContent(
            current, direction, payee, onPick,
            modifier = Modifier.navigationBarsPadding(),
            title = title,
            forceEveryTime = forceEveryTime,
            canAlwaysLoan = canAlwaysLoan,
        )
    }
}

/** What the sheet shows: the payee switch and the category tiles. */
@Composable
fun CategoryPickerContent(
    current: Category?,
    direction: Direction,
    payee: String?,
    onPick: (Category, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Choose a category",
    forceEveryTime: Boolean = false,
    canAlwaysLoan: Boolean = false,
) {
    var everyTime by remember { mutableStateOf(true) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                if (payee != null && !forceEveryTime) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .clickable { everyTime = !everyTime }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (direction == Direction.DEBIT) "Every payment to $payee" else "Everything from $payee",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "Past and future ones too. Turn off to change only this one.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = everyTime, onCheckedChange = { everyTime = it })
                    }
                } else if (payee != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Everything ${if (direction == Direction.DEBIT) "paid to" else "from"} $payee goes there, past and future.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        pickerSections(direction).forEach { (heading, categories) ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(start = 4.dp, top = 12.dp)) {
                    Text(
                        heading,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // The switch above doesn't apply to loans: say so where it matters.
                    if (canAlwaysLoan && payee != null && !forceEveryTime && everyTime && categories.any { it.type == CategoryType.LOAN }) {
                        Text(
                            "Only this payment. To make everything with $payee a loan, turn on Always a loan after you pick.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
            items(categories, key = { it.key }) { category ->
                // A loan is one payment: what comes back is matched to it, so no rule for the person.
                val asRule = forceEveryTime || (everyTime && category.type != CategoryType.LOAN)
                CategoryTile(category, selected = category == current) { onPick(category, asRule) }
            }
        }
    }
}

@Composable
private fun CategoryTile(category: Category, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), shape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CategoryAvatar(category, size = 44.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            category.name,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
        )
    }
}
