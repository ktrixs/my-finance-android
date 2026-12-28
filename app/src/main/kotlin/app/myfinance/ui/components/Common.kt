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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.myfinance.data.Money
import app.myfinance.insights.Hue
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Arriving
import app.myfinance.ui.motion.RollingNumber
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import app.myfinance.ui.theme.TabularNumbers
import app.myfinance.ui.unbroken
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** True while amounts are hidden (the eye on the balance card): figures show as dots. */
val LocalHideAmounts = compositionLocalOf { false }

/** An amount for running text, which no line ends in the middle of. Dots while amounts are hidden. */
@Composable
fun moneyText(minor: Long, currency: String, signed: Boolean = false): String =
    if (LocalHideAmounts.current) "•••" else Money.format(minor, currency, signed).unbroken()

/** Only the number, where its currency is plain from what stands around it. */
@Composable
fun moneyNumber(minor: Long, currency: String = "RWF"): String =
    if (LocalHideAmounts.current) "•••" else Money.number(minor, currency)

/** The same for text that already has amounts in it: "Paid 87,600 RWF, 1,460 RWF per USDT". A rate may stay while they are hidden. */
@Composable
fun moneyWords(text: String): String {
    val hidden = LocalHideAmounts.current
    return text.replace(AMOUNT_IN_WORDS) { if (hidden) "•••" else it.value.unbroken() }
}

private val AMOUNT_IN_WORDS = Regex("""[−+]?\d[\d,]*(\.\d+)? [A-Z]{3,5}\b(?! per )""")

/** An amount that follows "about": rounded so it doesn't look exact ("about 303,000 RWF"). */
@Composable
fun roughMoneyText(minor: Long, currency: String): String = moneyText(Money.rough(minor, currency), currency)

/** The same after an amount that already names the currency. */
@Composable
fun roughMoneyNumber(minor: Long, currency: String = "RWF"): String = moneyNumber(Money.rough(minor, currency), currency)

/** Whether what is drawn here stands on a soft box, and not on the page itself. */
internal val LocalOnBox = compositionLocalOf { false }

/** The colour of something soft where it stands: a box on the page, or a shade deeper on a box. */
@Composable
@ReadOnlyComposable
fun softColor(): Color = if (LocalOnBox.current) AppTheme.colors.boxDeep else AppTheme.colors.box

/** The colour of what is under this: the page, or a box on it. */
@Composable
@ReadOnlyComposable
fun groundColor(): Color = if (LocalOnBox.current) AppTheme.colors.box else AppTheme.colors.page

/**
 * A soft box on the page, for what is pressed or filled in and for a small thing by itself. What only has to be read
 * stands on the page without one (see [PagePart]). One that can be tapped gives under the finger, and what it opens
 * grows out of it.
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    color: Color = AppTheme.colors.box,
    content: @Composable ColumnScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier
            .arrives()
            .then(if (onClick != null) Modifier.indication(press, Sinks).opensNext(CARD_CORNER) else Modifier)
            .clip(CardShape)
            .background(color)
            .then(if (onClick != null) Modifier.clickable(press, indication = null, onClick = onClick) else Modifier)
            .padding(contentPadding),
    ) {
        CompositionLocalProvider(LocalOnBox provides true) { content() }
    }
}

val CARD_CORNER = 24.dp
private val CardShape = RoundedCornerShape(CARD_CORNER)

/**
 * A part of a page: its name in large letters and what belongs to it, straight on the page. The rows in it go from
 * one side of the screen to the other. Anything else in it keeps [PageEdge] from both, or [ScreenPadding] if it is a box.
 */
@Composable
fun PagePart(
    title: String?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: String? = null,
    onAction: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().arrives()) {
        if (title != null) PartTitle(title, Modifier.padding(bottom = 8.dp), subtitle, action, onAction) else Spacer(Modifier.height(PART_ABOVE))
        content()
    }
}

/**
 * What a page about one thing opens with, one payment or one category: its tile, what it is, its [figure] as large as
 * there is room for, and what to know [about] that.
 */
@Composable
fun PageLead(
    mark: @Composable () -> Unit,
    title: String,
    figure: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    about: @Composable ColumnScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth().arrives().padding(horizontal = PageEdge).padding(top = 6.dp, bottom = 20.dp)) {
        mark()
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        figure()
        Spacer(Modifier.height(4.dp))
        about()
    }
}

/** How large the tile on top of such a page is. */
val LeadMark = 60.dp

/** What a part of a page is called, for one whose rows or boxes are items of their own. */
@Composable
fun PartTitle(title: String, modifier: Modifier = Modifier, subtitle: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    SectionHeader(title, modifier.padding(start = PageEdge, end = ScreenPadding, top = PART_ABOVE), subtitle, action, onAction)
}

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

/** The name of a part, with an optional action on the right. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (action != null) {
            Spacer(Modifier.width(12.dp))
            SmallButton(action, onAction)
        }
    }
}

/**
 * A button beside or under what it is about: soft, or in ink with [strong] where it is the thing to do, once it can be
 * done. The one thing to do next on a page is a [MainButton].
 */
@Composable
fun SmallButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    strong: Boolean = false,
    enabled: Boolean = true,
    fill: Color = if (strong) AppTheme.colors.ink else softColor(),
    ink: Color = if (strong) AppTheme.colors.onInk else AppTheme.colors.ink,
) {
    val press = remember { MutableInteractionSource() }
    val waits = strong && !enabled
    val words = if (waits) AppTheme.colors.muted else ink
    // What it does is easy to hit, however small it looks.
    Box(modifier.minimumInteractiveComponentSize(), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .indication(press, Sinks)
                .opensNext(BUTTON_HEIGHT / 2)
                .clip(CircleShape)
                .background(if (waits) softColor() else fill)
                .clickable(press, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .heightIn(min = BUTTON_HEIGHT)
                .padding(start = if (icon == null) 16.dp else 13.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
                .alpha(if (enabled || waits) 1f else 0.5f),
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let { Icon(it, contentDescription = null, tint = words, modifier = Modifier.size(18.dp)) }
            Text(text, style = MaterialTheme.typography.labelLarge, color = words, textAlign = TextAlign.Center)
        }
    }
}

private val BUTTON_HEIGHT = 40.dp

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
    currencyScale: Float = 0.68f,
    tabular: Boolean = false,
) {
    val number = if (hidden) "••••••" else Money.number(minor, currency, signed)
    val size: TextUnit = style.fontSize
    val text = buildAnnotatedString {
        append(number)
        if (showCurrency) {
            withStyle(SpanStyle(fontSize = size * currencyScale, fontWeight = FontWeight.SemiBold, letterSpacing = 0.em)) { append(" $currency") }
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
 * [counts] it is there at once the first time, and only turns when it changes. A [quick] one keeps up with a finger.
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
    currencyScale: Float = 0.38f,
    atEnd: Boolean = false,
    counts: Boolean = true,
    quick: Boolean = false,
    /** What follows the currency: " a day". */
    per: String = "",
) {
    if (minor == null) {
        Text("", modifier, style = style)
        return
    }
    RollingNumber(
        number = if (hidden) "••••••" else Money.number(minor, currency, signed),
        suffix = if (showCurrency) " $currency$per" else per,
        style = style,
        suffixStyle = SpanStyle(fontSize = style.fontSize * currencyScale, fontWeight = FontWeight.SemiBold, letterSpacing = 0.em),
        color = color.takeOrElse { LocalContentColor.current },
        description = if (hidden) "Hidden amount" else Money.format(minor, currency, signed) + per,
        modifier = modifier,
        atEnd = atEnd,
        counts = counts,
        quick = quick,
    )
}

/** Change against an earlier period: how much in the colour of good or bad news, then what it is measured against. */
@Composable
fun ChangeLine(percent: Int, change: String, against: String, upIsGood: Boolean, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val tint = when {
        percent == 0 -> colors.ink
        (percent > 0) == upIsGood -> colors.moneyIn
        else -> colors.bad
    }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = tint, fontWeight = FontWeight.SemiBold)) { append(change) }
            append(" $against")
        },
        modifier,
        style = MaterialTheme.typography.bodyLarge,
        color = colors.muted,
    )
}

/** A small labelled figure: "Income · 450,000". Where three stand in a row, [showCurrency] is off so that they fit. */
@Composable
fun MiniStat(label: String, minor: Long, currency: String, modifier: Modifier = Modifier, signed: Boolean = false, showCurrency: Boolean = true) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        RollingAmount(minor, currency, style = Figures.row, signed = signed, showCurrency = showCurrency, currencyScale = 0.68f)
    }
}

/** A round button with an icon, for the top of a page and beside a title. */
@Composable
fun CircleIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val press = remember { MutableInteractionSource() }
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .indication(press, Sinks)
            .size(ROUND_BUTTON)
            .opensNext(ROUND_BUTTON / 2)
            .clip(CircleShape)
            .background(softColor())
            .clickable(press, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = AppTheme.colors.ink.copy(alpha = if (enabled) 1f else 0.3f), modifier = Modifier.size(21.dp))
    }
}

private val ROUND_BUTTON = 44.dp

/**
 * The month a page is about, as its title: "December", and "December 2025" once it is another year's. The arrows beside
 * it turn to the one before and the one after, up to the [current] one.
 */
@Composable
fun MonthTitle(month: YearMonth, current: YearMonth, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.headlineLarge) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        // The name moves the way time does: later months come in from the right.
        AnimatedContent(
            month,
            transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                val comes = fadeIn(tween(160, delayMillis = 60)) + slideInHorizontally { way * it / 3 }
                val goes = fadeOut(tween(80)) + slideOutHorizontally { -way * it / 3 }
                comes togetherWith goes using null
            },
            label = "month",
        ) { shown ->
            val year = shown.year != current.year
            val whole = shown.format(if (year) MONTH else MONTH_NAME)
            val fits = remember(whole, style, constraints.maxWidth) { measurer.measure(whole, style).size.width <= constraints.maxWidth }
            Text(if (fits) whole else shown.format(if (year) SHORT_MONTH else SHORT_NAME), style = style, maxLines = 1)
        }
    }
}

/** The arrows that go with it. */
@Composable
fun MonthArrows(month: YearMonth, current: YearMonth, onChange: (YearMonth) -> Unit) {
    CircleIconButton(AppIcons.CaretLeft, "Previous month", onClick = { onChange(month.minusMonths(1)) })
    CircleIconButton(AppIcons.CaretRight, "Next month", onClick = { onChange(month.plusMonths(1)) }, enabled = month.isBefore(current))
}

val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val SHORT_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
private val MONTH_NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)
private val SHORT_NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

/**
 * Something the app has to say or to ask, with one thing to do about it, or none if there is nothing to do. How serious
 * it is shows in the [hue] of its icon.
 */
@Composable
fun NoticeCard(
    title: String,
    text: String,
    action: String?,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = AppIcons.Info,
    hue: Hue = Hue.GRAY,
    /** What says no to it, for something that would otherwise be asked again. */
    refusal: String? = null,
    onRefuse: () -> Unit = {},
) {
    AppCard(modifier.fillMaxWidth().opensNext(CARD_CORNER), contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            HueAvatar(icon, hue, size = 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted)
                if (action != null) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallButton(action, onAction, strong = true)
                        refusal?.let { SmallButton(it, onRefuse) }
                    }
                }
            }
        }
    }
}

/** One that has nothing to tap. */
@Composable
fun NoticeCard(title: String, text: String, modifier: Modifier = Modifier, icon: ImageVector = AppIcons.Info, hue: Hue = Hue.GRAY) =
    NoticeCard(title, text, action = null, onAction = {}, modifier, icon, hue)

/** A friendly line for an empty list. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    hue: Hue = Hue.YELLOW,
    iconSize: Dp = 84.dp,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(modifier.fillMaxWidth().arrives().padding(horizontal = 32.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HueAvatar(icon, hue, size = iconSize)
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) SmallButton(action, onAction, Modifier.padding(top = 18.dp))
    }
}

/**
 * A rounded choice: in ink when chosen. It can have the logo of a [company] in front. With [onClear] another tap on the
 * chosen one lets go of it, which the cross on it says.
 */
@Composable
fun ChoicePill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, company: Company? = null, onClear: (() -> Unit)? = null) {
    val colors = AppTheme.colors
    val fill by animateColorAsState(if (selected) colors.ink else softColor(), tween(180), label = "fill")
    val ink by animateColorAsState(if (selected) colors.onInk else colors.ink, tween(180), label = "ink")
    Row(
        modifier
            .clip(CircleShape)
            .drawBehind { drawRect(fill) }
            .selectable(selected, role = if (onClear == null) Role.RadioButton else Role.Checkbox) { if (selected && onClear != null) onClear() else onClick() }
            .padding(start = if (company == null) 16.dp else 9.dp, end = if (selected && onClear != null) 12.dp else 16.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // No taller than the words, so that every pill in a row is as high.
        company?.let { LogoTile(it, size = 20.dp) }
        BasicText(text, style = MaterialTheme.typography.labelLarge, color = { ink }, maxLines = 1)
        if (selected && onClear != null) Icon(AppIcons.Close, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp))
    }
}

/** How something stands: an icon and a word in a colour, never the colour alone. */
@Composable
fun StateLabel(icon: ImageVector, text: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** On or off. */
@Composable
fun AppSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) = Switch(
    checked, onCheckedChange, modifier,
    enabled = enabled,
    colors = SwitchDefaults.colors(uncheckedBorderColor = Color.Transparent, uncheckedTrackColor = AppTheme.colors.boxDeep, uncheckedThumbColor = AppTheme.colors.muted),
)

/** Space between boxes in a scrolling screen. */
val CardGap = 10.dp

/** What a part of a page has above it, besides that. */
private val PART_ABOVE = 22.dp

/** How far boxes and buttons stay from the sides of the screen. */
val ScreenPadding = 16.dp

/** How far words and rows on the page do. They stand a little further in than the boxes, whose corners are round. */
val PageEdge = 20.dp

/** Between two sentences that are texts of their own, so that their lines stand as far apart as those within one. */
val NextSentence = 2.dp
