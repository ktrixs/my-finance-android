package app.myfinance.ui.insights

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.myfinance.data.Money
import app.myfinance.insights.Hue
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.Key
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.RowLine
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.TileShape
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.markOf
import app.myfinance.ui.components.moneyNumber
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.grownTo
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import app.myfinance.ui.unbroken
import kotlin.math.abs

/**
 * Why the month costs more or less than the one before by the same day: what each category came to in both, and so what it
 * adds to the difference or takes away, in bars from where nothing changed. A line says "160,000 less" in words: a minus
 * before a figure is what money going out looks like everywhere else, and read as what was spent it agrees with no other
 * page. The lines add up to both months and to the difference, so nothing is left unsaid. The key to the hills above says
 * which month is which, and until when.
 */
@Composable
internal fun DifferencePart(page: MonthPage, difference: DifferenceUi) = PagePart("What made the difference") {
    val colors = AppTheme.colors
    val scale = Scale.of(difference)
    LegendRow(
        listOf(Key(colors.land.months.nearPrint, difference.now), Key(colors.land.months.farPrint, difference.before)),
        Modifier.padding(horizontal = PageEdge).padding(bottom = 5.dp),
        line = false,
    )
    difference.shown.forEach { change ->
        ChangeRow(change.category.name, difference.both(change.nowMinor, change.beforeMinor), page.currency, scale, markOf(change.category.hue), Modifier.opensNext().clickable { page.open(change.category) }) {
            CategoryAvatar(change.category)
        }
    }
    if (difference.rest.isNotEmpty()) {
        ChangeRow("Everything else", difference.both(difference.restNowMinor, difference.restBeforeMinor), page.currency, scale, markOf(Hue.GRAY), Modifier.unfolds(page, Folded.REASONS)) {
            Caret(page.isOpen(Folded.REASONS))
        }
        Unfolds(page, Folded.REASONS) {
            difference.rest.forEach { change ->
                PartOfRest(change.category.name, difference.both(change.nowMinor, change.beforeMinor), page.currency, scale, markOf(change.category.hue), Modifier.opensNext().clickable { page.open(change.category) }) {
                    CategoryAvatar(change.category, size = 32.dp)
                }
            }
        }
    }
    RowLine(Modifier.padding(top = 7.dp))
    val all = difference.both(difference.nowMinor, difference.beforeMinor)
    Column(Modifier.fillMaxWidth().padding(horizontal = PageEdge, vertical = 11.dp).semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WordsAndEnd(end = { ChangeText(all.minor, page.currency, Figures.row) }) { Text("All spending", style = MaterialTheme.typography.titleMedium) }
        }
        BothMonths(all, page.currency, MaterialTheme.typography.bodyMedium)
    }
}

/** What something came to in the month and in the one before, with the short names the two go by: "Nov 40,000 · Oct 200,000". */
@Immutable
internal data class Both(val nowName: String, val nowMinor: Long, val beforeName: String, val beforeMinor: Long) {
    val minor: Long get() = nowMinor - beforeMinor
}

private fun DifferenceUi.both(nowMinor: Long, beforeMinor: Long) = Both(nowShort, nowMinor, beforeShort, beforeMinor)

/** "160,000 less", "25,000 more" or "the same": how far apart the two months are, never with a sign. */
@Composable
internal fun ChangeText(minor: Long, currency: String, style: TextStyle, color: Color = Color.Unspecified) {
    if (minor == 0L) {
        Text("the same", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted, maxLines = 1)
        return
    }
    val hidden = LocalHideAmounts.current
    val which = if (minor < 0) "less" else "more"
    val text = buildAnnotatedString {
        append(if (hidden) "••••••" else Money.number(abs(minor), currency))
        withStyle(SpanStyle(fontSize = style.fontSize * 0.68f, fontWeight = FontWeight.SemiBold, letterSpacing = 0.em)) {
            if (currency != "RWF") append(" $currency")
            append(" $which")
        }
    }
    Text(
        text,
        Modifier.semantics { contentDescription = if (hidden) "Hidden amount $which" else "${Money.format(abs(minor), currency)} $which" },
        style = style,
        color = color,
        maxLines = 1,
    )
}

/** The two amounts a difference comes from. A line can end between them, never inside one. */
@Composable
internal fun BothMonths(both: Both, currency: String, style: TextStyle, modifier: Modifier = Modifier) {
    val now = if (currency == "RWF") moneyNumber(both.nowMinor, currency) else moneyText(both.nowMinor, currency)
    val before = if (currency == "RWF") moneyNumber(both.beforeMinor, currency) else moneyText(both.beforeMinor, currency)
    Text(
        "${both.nowName} $now".unbroken() + " · " + "${both.beforeName} $before".unbroken(),
        modifier,
        style = style,
        color = AppTheme.colors.muted,
    )
}

/** Where on the width of the bars nothing changed, as a part of it, and what the whole width stands for. */
private class Scale(val from: Float, val whole: Float) {
    companion object {
        /** Has room for every bar of [difference], also for those that are folded, so that nothing moves when they unfold. */
        fun of(difference: DifferenceUi): Scale {
            val bars = (difference.shown + difference.rest).map { it.minor } + difference.restMinor
            val less = maxOf(0L, -bars.min()).toFloat()
            val more = maxOf(0L, bars.max()).toFloat()
            // Two months in which everything cost the same have no bars, and nothing to divide by.
            return if (less + more == 0f) Scale(from = 0f, whole = 0f) else Scale(from = less / (less + more), whole = less + more)
        }
    }
}

@Composable
private fun ChangeRow(name: String, both: Both, currency: String, scale: Scale, ink: Color, modifier: Modifier, picture: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(modifier).padding(horizontal = PageEdge, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WordsAndEnd(end = { ChangeText(both.minor, currency, Figures.row) }) { RowName(name) }
            }
            BothMonths(both, currency, MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(5.dp))
            ChangeBar(both.minor, scale, ink)
        }
    }
}

/** A part of what "Everything else" comes to, smaller than the lines that add up to the whole. */
@Composable
private fun PartOfRest(name: String, both: Both, currency: String, scale: Scale, ink: Color, modifier: Modifier, picture: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(modifier).padding(horizontal = PageEdge, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) { picture() }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WordsAndEnd(end = { ChangeText(both.minor, currency, Figures.small, AppTheme.colors.muted) }) {
                    Text(name, style = MaterialTheme.typography.bodyMedium)
                }
            }
            BothMonths(both, currency, MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(3.dp))
            ChangeBar(both.minor, scale, ink)
        }
    }
}

/** A tile with a caret that turns over once what is under it is there. */
@Composable
private fun Caret(open: Boolean) {
    val colors = AppTheme.colors.hue(Hue.GRAY)
    val turned = animateFloatAsState(if (open) 180f else 0f, label = "turned")
    Box(Modifier.size(44.dp).clip(TileShape).background(colors.field), contentAlignment = Alignment.Center) {
        Icon(AppIcons.CaretDown, contentDescription = null, tint = colors.ink, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turned.value })
    }
}

/** To the right of where nothing changed for what costs more, to the left of it for what costs less. */
@Composable
private fun ChangeBar(minor: Long, scale: Scale, ink: Color) {
    val part by grownTo(if (scale.whole > 0f) abs(minor) / scale.whole else 0f)
    val still = AppTheme.colors.chartMuted
    Spacer(
        Modifier.fillMaxWidth().height(8.dp).drawBehind {
            val from = size.width * scale.from
            val long = maxOf(size.width * part, 3.dp.toPx())
            // What cost the same has no bar: only the line it would start from.
            if (minor != 0L) drawRoundRect(ink, Offset(if (minor < 0) from - long else from, 0f), Size(long, size.height), CornerRadius(size.height / 2))
            if (scale.from > 0f || minor == 0L) drawLine(still, Offset(from, -3.dp.toPx()), Offset(from, size.height + 3.dp.toPx()), 1.5.dp.toPx())
        },
    )
}
