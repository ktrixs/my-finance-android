package app.myfinance.ui.land

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.myfinance.ui.components.Labels
import app.myfinance.ui.components.Trend
import app.myfinance.ui.motion.grownTo

/** A figure over the days that the sun goes along: it stands over the last of them, which is today, or over the one that a finger is on. */
@Stable
internal class SunLine(val trend: Trend, private val drawn: State<Float>, private val place: State<Float>) {
    /** Whether there is anything to draw: someone new has no days yet. */
    val known: Boolean get() = trend.size > 1

    /** How far it has come into being the first time it is seen: 1 from then on. */
    val come: Float get() = drawn.value

    /** How far from the left the sun and the last day are, from 0 to 1. */
    val sun: Float get() = trend.at(place.value)
    val end: Float get() = trend.at(trend.size - 1f)

    /** For the hills it is drawn on: what they are to a screen reader, and a finger along them reads the days. */
    fun Modifier.readsDays(description: String): Modifier = with(trend) { reads(TODAY_ASIDE) }.semantics { contentDescription = description }
}

@Composable
internal fun rememberSunLine(trend: Trend): SunLine {
    val land = LocalLandHere.current
    val drawn = grownTo(if (trend.size > 1) 1f else 0f, atOnce = { land?.turnedInto?.invoke() == true })
    val place = sunOver(trend.size, trend.reading.place)
    return remember(trend, drawn, place) { SunLine(trend, drawn, place) }
}

/**
 * Which of so [many] days the sun is over, counted from the first. It goes along with a finger that is on one of them ([read]),
 * and back to the last by itself. That is also where it is when there are days for the first time.
 */
@Composable
internal fun sunOver(many: Int, read: Int?): State<Float> = key(many > 1) {
    animateFloatAsState((read ?: (many - 1)).coerceAtLeast(0).toFloat(), spring(stiffness = 700f), label = "sun")
}

/** The day that the sun is over, as a dot in [ink] that reads on the sun as well. */
internal fun DrawScope.drawDay(sun: Offset, ink: Color) {
    drawCircle(ON_THE_SUN, 6.5.dp.toPx(), sun)
    drawCircle(ink, 4.dp.toPx(), sun)
}

/** What a list of days adds up to by the end of each of them, from nothing before the first. */
internal fun List<Long>.addedUp(): List<Long> = runningFold(0L, Long::plus)

/** The days of a month on the page under its hills, which end [right] of its left side. */
internal fun DrawScope.drawMonthDays(labels: Labels, days: Int, right: Float) = with(labels) {
    listOf(1, 10, 20, days).forEach { day -> write("$day", right * day / days, size.height - 18.dp.toPx() * grown, align = Labels.Align.CENTER) }
}

/** What [drawMonthDays] needs under the hills. */
internal fun Density.monthDaysRoom(labels: Labels): Float = 26.dp.toPx() * labels.grown

/** From the right side of the screen to today, so that the sun over it is whole. */
internal val TODAY_ASIDE = 30.dp

/** How far out the sun over a day goes, and how far under the words above it a line may reach so that it stays clear of them. */
internal val DAY_SUN = 27.dp
internal val UNDER_WORDS = 36.dp
