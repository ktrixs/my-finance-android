package app.myfinance.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.myfinance.data.Money
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Arriving
import app.myfinance.ui.motion.RollingNumber
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext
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

/** Text that already has amounts in it ("Paid 87,600 RWF, 1,460 RWF per USDT"), with dots for them while they are hidden. A rate may stay. */
@Composable
fun moneyWords(text: String): String = if (LocalHideAmounts.current) text.replace(AMOUNT_IN_WORDS, "•••") else text

private val AMOUNT_IN_WORDS = Regex("""\d[\d,]*(\.\d+)? [A-Z]{3,5}\b(?! per )""")

/** An amount that follows "about": rounded so it doesn't look exact ("about 303,000 RWF"). */
@Composable
fun roughMoneyText(minor: Long, currency: String): String = moneyText(Money.rough(minor, currency), currency)

/** A white (or dark) rounded card on the background. One that can be tapped gives under the finger, and what it opens grows out of it. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier
            .arrives()
            .then(if (onClick != null) Modifier.indication(press, Sinks).opensNext(CARD_CORNER) else Modifier)
            .clip(CardShape)
            .background(AppTheme.colors.card)
            .then(if (onClick != null) Modifier.clickable(press, indication = null, onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

val CARD_CORNER = 24.dp
private val CardShape = RoundedCornerShape(CARD_CORNER)

/** The scrolling part of a screen. Its cards come in one after another once the screen is [ready] with something to show. */
@Composable
fun ArrivingList(
    ready: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    list: LazyListState = rememberLazyListState(),
    gap: Dp = CardGap,
    content: LazyListScope.() -> Unit,
) {
    Arriving(ready) {
        LazyColumn(modifier.fillMaxSize(), list, contentPadding, verticalArrangement = Arrangement.spacedBy(gap), content = content)
    }
}

/** The same for a screen with few enough cards to have them all at hand. */
@Composable
fun ArrivingColumn(modifier: Modifier, ready: Boolean = true, gap: Dp = CardGap, content: @Composable ColumnScope.() -> Unit) {
    Arriving(ready) { Column(modifier, verticalArrangement = Arrangement.spacedBy(gap), content = content) }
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

/**
 * An amount whose digits turn when it changes, for the main figures of a screen. Without [minor] it keeps its
 * place, empty, until the figure is known. [atEnd] is for one set against the right side of its place. Without
 * [counts] it is there at once the first time, and only turns when it changes.
 */
@Composable
fun RollingAmount(
    minor: Long?,
    currency: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.displaySmall,
    color: Color = Color.Unspecified,
    signed: Boolean = false,
    hidden: Boolean = LocalHideAmounts.current,
    showCurrency: Boolean = true,
    currencyScale: Float = 0.5f,
    atEnd: Boolean = false,
    counts: Boolean = true,
) {
    if (minor == null) {
        Text("", modifier, style = style)
        return
    }
    RollingNumber(
        number = if (hidden) "••••••" else Money.number(minor, currency, signed),
        suffix = if (showCurrency) " $currency" else "",
        style = style,
        suffixStyle = SpanStyle(fontSize = style.fontSize * currencyScale, fontWeight = FontWeight.Medium),
        color = color.takeOrElse { LocalContentColor.current },
        description = if (hidden) "Hidden amount" else Money.format(minor, currency, signed),
        modifier = modifier,
        atEnd = atEnd,
        counts = counts,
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

/** A small labelled figure: "Income · 450,000". Where three stand in a row, [showCurrency] is off so that they fit. */
@Composable
fun MiniStat(label: String, minor: Long, currency: String, modifier: Modifier = Modifier, signed: Boolean = false, showCurrency: Boolean = true) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        RollingAmount(minor, currency, style = MaterialTheme.typography.titleMedium, signed = signed, showCurrency = showCurrency, currencyScale = 0.7f)
    }
}

/** A round icon button on a tinted circle, for top bars. */
@Composable
fun CircleIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Box(
            Modifier.size(40.dp).opensNext(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
        }
    }
}

/** "‹ December 2026 ›", or "‹ Dec 2026 ›" where the whole name doesn't fit. The forward arrow stops at the current month. */
@Composable
fun MonthSwitcher(month: YearMonth, current: YearMonth, onChange: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.titleMedium
    val measurer = rememberTextMeasurer()
    val widest = remember(measurer, style) { measurer.measure(YearMonth.of(2026, 9).format(MONTH), style).size.width }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) {
            Icon(AppIcons.ChevronLeft, contentDescription = "Previous month")
        }
        BoxWithConstraints(Modifier.weight(1f, fill = false).widthIn(max = 150.dp).clipToBounds()) {
            val format = if (widest <= constraints.maxWidth) MONTH else SHORT_MONTH
            // The name moves the way time does: later months come in from the right.
            AnimatedContent(
                month,
                transitionSpec = {
                    val way = if (targetState > initialState) 1 else -1
                    val comes = fadeIn(tween(160, delayMillis = 60)) + slideInHorizontally { way * it / 3 }
                    val goes = fadeOut(tween(80)) + slideOutHorizontally { -way * it / 3 }
                    comes togetherWith goes using null
                },
                contentAlignment = Alignment.Center,
                label = "month",
            ) { shown ->
                Text(shown.format(format), style = style, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.fillMaxWidth())
            }
        }
        IconButton(onClick = { onChange(month.plusMonths(1)) }, enabled = month.isBefore(current)) {
            Icon(AppIcons.ChevronRight, contentDescription = "Next month")
        }
    }
}

val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val SHORT_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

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
    /** What says no to it, for something that would otherwise be asked again. */
    refusal: String? = null,
    onRefuse: () -> Unit = {},
) {
    Surface(modifier.fillMaxWidth().arrives().opensNext(20.dp), shape = RoundedCornerShape(20.dp), color = color.copy(alpha = 0.09f)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    NoticeAction(action, color, onAction)
                    refusal?.let { NoticeAction(it, MaterialTheme.colorScheme.onSurfaceVariant, onRefuse) }
                }
            }
        }
    }
}

@Composable
private fun NoticeAction(text: String, color: Color, onClick: () -> Unit) = Text(
    text,
    style = MaterialTheme.typography.labelLarge,
    color = color,
    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
)

/** A friendly line for an empty list. */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, iconSize: Dp = 56.dp) {
    Column(modifier.fillMaxWidth().arrives().padding(horizontal = 32.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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

/** A rounded filter choice: filled in the accent colour when chosen. It can have the logo of a [company] in front. */
@Composable
fun ChoicePill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, company: Company? = null) {
    val scheme = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) scheme.primary else AppTheme.colors.card, tween(180), label = "fill")
    val edge by animateColorAsState(if (selected) scheme.primary else scheme.outlineVariant, tween(180), label = "edge")
    val ink by animateColorAsState(if (selected) scheme.onPrimary else scheme.onSurface, tween(180), label = "ink")
    Row(
        modifier
            .clip(CircleShape)
            .drawBehind {
                val round = CornerRadius(size.height / 2)
                drawRoundRect(fill, cornerRadius = round)
                val line = 1.dp.toPx()
                val inside = Size(size.width - line, size.height - line)
                drawRoundRect(edge, Offset(line / 2, line / 2), inside, CornerRadius(inside.height / 2), style = Stroke(line))
            }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(start = if (company == null) 16.dp else 9.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // No taller than the words, so that every pill in a row is as high.
        company?.let { LogoTile(it, size = 20.dp) }
        BasicText(text, style = MaterialTheme.typography.labelLarge, color = { ink }, maxLines = 1)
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
