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
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Hue
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.Key
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.RowLine
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.TileShape
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.markOf
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.grownTo
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import kotlin.math.abs

/**
 * Why the month costs more or less than the one before by the same day: what each category adds to that or takes away, in
 * bars from where nothing changed. The lines add up to the difference, so nothing is left unsaid. The key to the hills above
 * says which month is which, and until when.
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
        ChangeRow(change.category.name, change.minor, page.currency, scale, markOf(change.category.hue), Modifier.opensNext().clickable { page.open(change.category) }) {
            CategoryAvatar(change.category)
        }
    }
    if (difference.rest.isNotEmpty()) {
        ChangeRow("Everything else", difference.restMinor, page.currency, scale, markOf(Hue.GRAY), Modifier.unfolds(page, Folded.REASONS)) {
            Caret(page.isOpen(Folded.REASONS))
        }
        Unfolds(page, Folded.REASONS) {
            difference.rest.forEach { change ->
                PartOfRest(change.category.name, change.minor, page.currency, scale, markOf(change.category.hue), Modifier.opensNext().clickable { page.open(change.category) }) {
                    CategoryAvatar(change.category, size = 32.dp)
                }
            }
        }
    }
    RowLine(Modifier.padding(top = 7.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = PageEdge, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        WordsAndEnd(end = { AmountText(difference.minor, page.currency, style = Figures.row, signed = true, showCurrency = page.currency != "RWF") }) {
            Text(difference.title, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Where on the width of the bars nothing changed, as a part of it, and what the whole width stands for. */
private class Scale(val from: Float, val whole: Float) {
    companion object {
        /** Has room for every bar of [difference], also for those that are folded, so that nothing moves when they unfold. */
        fun of(difference: DifferenceUi): Scale {
            val bars = (difference.shown + difference.rest).map { it.minor } + difference.restMinor
            val less = maxOf(0L, -bars.min()).toFloat()
            val more = maxOf(0L, bars.max()).toFloat()
            return Scale(from = less / (less + more), whole = less + more)
        }
    }
}

@Composable
private fun ChangeRow(name: String, minor: Long, currency: String, scale: Scale, ink: Color, modifier: Modifier, picture: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(modifier).padding(horizontal = PageEdge, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WordsAndEnd(end = { AmountText(minor, currency, style = Figures.row, signed = true, showCurrency = currency != "RWF") }) { RowName(name) }
            }
            Spacer(Modifier.height(5.dp))
            ChangeBar(minor, scale, ink)
        }
    }
}

/** A part of what "Everything else" comes to, smaller than the lines that add up to the whole. */
@Composable
private fun PartOfRest(name: String, minor: Long, currency: String, scale: Scale, ink: Color, modifier: Modifier, picture: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(modifier).padding(horizontal = PageEdge, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) { picture() }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WordsAndEnd(end = { AmountText(minor, currency, style = Figures.small, color = AppTheme.colors.muted, signed = true, showCurrency = currency != "RWF") }) {
                    Text(name, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(3.dp))
            ChangeBar(minor, scale, ink)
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
    val part by grownTo(abs(minor) / scale.whole)
    val still = AppTheme.colors.chartMuted
    Spacer(
        Modifier.fillMaxWidth().height(8.dp).drawBehind {
            val from = size.width * scale.from
            val long = maxOf(size.width * part, 3.dp.toPx())
            drawRoundRect(ink, Offset(if (minor < 0) from - long else from, 0f), Size(long, size.height), CornerRadius(size.height / 2))
            if (scale.from > 0f) drawLine(still, Offset(from, -3.dp.toPx()), Offset(from, size.height + 3.dp.toPx()), 1.5.dp.toPx())
        },
    )
}
