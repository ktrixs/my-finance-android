package app.myfinance.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.myfinance.data.Money
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.TabularNumbers
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** True while amounts are hidden (the eye on the balance card): figures show as dots. */
val LocalHideAmounts = compositionLocalOf { false }

/** An amount for running text, or dots while amounts are hidden. */
@Composable
fun moneyText(minor: Long, currency: String, signed: Boolean = false): String =
    if (LocalHideAmounts.current) "•••" else Money.format(minor, currency, signed)

/** An amount that follows "about": rounded so it doesn't look exact ("about 303,000 RWF"). */
@Composable
fun roughMoneyText(minor: Long, currency: String): String = moneyText(Money.rough(minor, currency), currency)

/** A white (or dark) rounded card on the background. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .clip(shape)
            .background(AppTheme.colors.card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/** A card's title, with an optional action on the right. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (action != null) {
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(action, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * An amount with its currency set smaller after it: "12,500 RWF". With [hidden], dots stand in for
 * the digits.
 */
@Composable
fun AmountText(
    minor: Long,
    currency: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = Color.Unspecified,
    signed: Boolean = false,
    hidden: Boolean = LocalHideAmounts.current,
    showCurrency: Boolean = true,
    currencyScale: Float = 0.62f,
    tabular: Boolean = false,
) {
    val number = if (hidden) "••••••" else Money.number(minor, currency, signed)
    val size: TextUnit = style.fontSize
    val text = buildAnnotatedString {
        append(number)
        if (showCurrency) {
            withStyle(SpanStyle(fontSize = size * currencyScale, fontWeight = FontWeight.Medium)) { append(" $currency") }
        }
    }
    Text(
        text,
        modifier = modifier.semantics { contentDescription = if (hidden) "Hidden amount" else Money.format(minor, currency, signed) },
        style = if (tabular) style.merge(TabularNumbers) else style,
        color = color,
        maxLines = 1,
    )
}

/** Change against an earlier period: an arrow and words, coloured by whether it is good news. */
@Composable
fun DeltaChip(percent: Int, text: String, upIsGood: Boolean, modifier: Modifier = Modifier, onDark: Boolean = false) {
    val good = if (percent == 0) null else (percent > 0) == upIsGood
    val colors = AppTheme.colors
    val tint = when {
        onDark -> colors.onHero
        good == null -> MaterialTheme.colorScheme.onSurfaceVariant
        good -> if (colors.dark) Color(0xFF6FD69A) else Color(0xFF0E7A44)
        else -> if (colors.dark) Color(0xFFF59A6A) else Color(0xFFB4441A)
    }
    val icon = when {
        kotlin.math.abs(percent) < 3 -> AppIcons.TrendingFlat
        percent > 0 -> AppIcons.TrendingUp
        else -> AppIcons.TrendingDown
    }
    Row(
        modifier
            .clip(CircleShape)
            .background(if (onDark) Color.White.copy(alpha = 0.16f) else tint.copy(alpha = 0.10f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small labelled figure: "Income · 450,000". */
@Composable
fun MiniStat(label: String, minor: Long, currency: String, modifier: Modifier = Modifier, signed: Boolean = false, hidden: Boolean = LocalHideAmounts.current) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        AmountText(minor, currency, style = MaterialTheme.typography.titleMedium, signed = signed, hidden = hidden, currencyScale = 0.7f)
    }
}

/** A round icon button on a tinted circle, for top bars. */
@Composable
fun CircleIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
        }
    }
}

/** "‹ December 2026 ›". The forward arrow stops at the current month. */
@Composable
fun MonthSwitcher(month: YearMonth, current: YearMonth, onChange: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) {
            Icon(AppIcons.ChevronLeft, contentDescription = "Previous month")
        }
        Text(
            month.format(MONTH),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(150.dp),
        )
        IconButton(onClick = { onChange(month.plusMonths(1)) }, enabled = month.isBefore(current)) {
            Icon(AppIcons.ChevronRight, contentDescription = "Next month")
        }
    }
}

val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

/** A card that asks for something, with one action. */
@Composable
fun NoticeCard(
    title: String,
    text: String,
    action: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = AppIcons.Info,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = color.copy(alpha = 0.09f)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text(
                    action,
                    style = MaterialTheme.typography.labelLarge,
                    color = color,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onAction)
                        .padding(vertical = 4.dp),
                )
            }
        }
    }
}

/** A friendly line for an empty list. */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, iconSize: Dp = 56.dp) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(iconSize + 24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(iconSize * 0.6f))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** A rounded filter choice: filled in the accent colour when chosen. */
@Composable
fun ChoicePill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(CircleShape)
            .background(if (selected) scheme.primary else AppTheme.colors.card)
            .then(if (selected) Modifier else Modifier.border(1.dp, scheme.outlineVariant, CircleShape))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) scheme.onPrimary else scheme.onSurface, maxLines = 1)
    }
}

/** Space between cards in a scrolling screen. */
val CardGap = 12.dp

/** Default spacing between the screen edge and cards. */
val ScreenPadding = 16.dp

@Composable
fun Gap(height: Dp = CardGap) = Spacer(Modifier.height(height))

/** Lays children in a row with even gaps. */
@Composable
fun SpacedRow(modifier: Modifier = Modifier, gap: Dp = 12.dp, content: @Composable () -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) { content() }
}
