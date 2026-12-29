package app.myfinance.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryType
import app.myfinance.parser.Direction
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.theme.AppTheme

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
 * A sheet of category tiles, the [likely] ones first. When [payee] is given, a switch (on by default) makes the choice a
 * rule for every payment to or from that payee. Loans are always one payment; with [canAlwaysLoan] (a payment between
 * people) the sheet says how to make every payment with that person a loan.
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
    subtitle: String? = null,
    likely: List<Category> = emptyList(),
    forceEveryTime: Boolean = false,
    canAlwaysLoan: Boolean = false,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AppSheet(onDismiss, state) {
        CategoryPickerContent(
            current, direction, payee, onPick,
            modifier = Modifier.navigationBarsPadding(),
            title = title,
            subtitle = subtitle,
            likely = likely,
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
    subtitle: String? = null,
    likely: List<Category> = emptyList(),
    forceEveryTime: Boolean = false,
    canAlwaysLoan: Boolean = false,
) {
    var everyTime by remember { mutableStateOf(true) }
    val across = if (tightRows()) 2 else 3
    // No word is broken over two lines: with large text all names get smaller alike.
    val words = remember(direction) { pickerSections(direction).flatMap { (_, categories) -> categories.flatMap { it.name.split(' ') } } }
    val style = rememberFitting(words, MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), roomBeside(across, apart = 24.dp))
    LazyVerticalGrid(
        columns = GridCells.Fixed(across),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = modifier,
    ) {
        val toOrFrom = if (direction == Direction.DEBIT) "paid to" else "from"
        whole {
            SheetTitle(title, subtitle = subtitle ?: "Everything $toOrFrom $payee goes there, past and future.".takeIf { payee != null && forceEveryTime })
        }
        if (likely.isNotEmpty()) {
            whole {
                val large = rememberFitting(likely.flatMap { it.name.split(' ') }, MaterialTheme.typography.titleMedium, roomBeside(across, apart = LIKELY_GAP + LIKELY_EDGE * 2))
                Column {
                    Heading("Likely", above = 4.dp)
                    Row(
                        Modifier.padding(horizontal = ScreenPadding).padding(bottom = 10.dp).height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(LIKELY_GAP),
                    ) {
                        likely.take(across).forEach { category ->
                            LikelyTile(category, large, Modifier.weight(1f).fillMaxHeight()) { onPick(category, forceEveryTime || everyTime) }
                        }
                    }
                }
            }
        }
        if (payee != null && !forceEveryTime) {
            whole {
                SwitchRow(
                    if (direction == Direction.DEBIT) "Every payment to $payee" else "Everything from $payee",
                    "Past and future ones too. Turn off to change only this one.",
                    everyTime,
                    onChange = { everyTime = it },
                )
            }
        }
        pickerSections(direction).forEach { (heading, categories) ->
            whole {
                // The switch above doesn't apply to loans: say so where it matters.
                val oneByOne = canAlwaysLoan && payee != null && !forceEveryTime && everyTime && categories.any { it.type == CategoryType.LOAN }
                Heading(heading, below = "Only this payment. To make everything with $payee a loan, turn on Always a loan after you pick.".takeIf { oneByOne })
            }
            items(categories, key = { it.key }) { category ->
                // A loan is one payment: what comes back is matched to it, so no rule for the person.
                val asRule = forceEveryTime || (everyTime && category.type != CategoryType.LOAN)
                CategoryTile(category, style, selected = category == current) { onPick(category, asRule) }
            }
        }
    }
}

/** Something as wide as the sheet, between the tiles. */
private fun LazyGridScope.whole(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun Heading(text: String, below: String? = null, above: Dp = 16.dp) = Column(Modifier.padding(horizontal = PageEdge).padding(top = above, bottom = 6.dp)) {
    Text(text, style = MaterialTheme.typography.titleLarge)
    below?.let { Text(it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted) }
}

/** One that it probably is: larger than the others, all of it in the category's colour. */
@Composable
private fun LikelyTile(category: Category, style: TextStyle, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val hue = AppTheme.colors.hue(category.hue)
    Column(
        modifier
            .indication(press, Sinks)
            .clip(ChosenShape)
            .background(hue.field)
            .clickable(press, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = LIKELY_EDGE, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(categoryIcon(category), contentDescription = null, tint = hue.icon, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(8.dp))
        Text(category.name, style = style, color = hue.ink, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
private fun CategoryTile(category: Category, style: TextStyle, selected: Boolean, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val colors = AppTheme.colors
    Column(
        Modifier
            .padding(horizontal = 4.dp, vertical = 1.dp)
            .indication(press, Sinks)
            .then(if (selected) Modifier.border(2.5.dp, colors.ink, ChosenShape) else Modifier)
            .selectable(selected, press, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(top = 12.dp, bottom = 8.dp, start = 6.dp, end = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CategoryAvatar(category, size = 54.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            category.name,
            style = style,
            fontWeight = if (selected) FontWeight.Bold else MaterialTheme.typography.labelMedium.fontWeight,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
        )
    }
}

private val ChosenShape = RoundedCornerShape(24.dp)
private val LIKELY_GAP = 8.dp
private val LIKELY_EDGE = 6.dp
