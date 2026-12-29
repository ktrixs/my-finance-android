package app.myfinance.ui.activity

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.myfinance.ui.components.Labels
import app.myfinance.ui.components.Reading
import app.myfinance.ui.components.rememberReading
import app.myfinance.ui.land.LocalLandHere
import app.myfinance.ui.land.RISEN_ASIDE
import app.myfinance.ui.land.RISEN_UNDER
import app.myfinance.ui.land.Ridge
import app.myfinance.ui.land.Scenery
import app.myfinance.ui.land.Standing
import app.myfinance.ui.land.SunAt
import app.myfinance.ui.land.SunRise
import app.myfinance.ui.land.TODAY_ASIDE
import app.myfinance.ui.land.sunOver
import app.myfinance.ui.motion.Moving
import app.myfinance.ui.motion.rememberColumns
import app.myfinance.ui.theme.AppColors
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** The last days as a row of peaks, each as high as what the day adds up to, with the sun over today or over the one that a finger is on. */
@Stable
internal class DayPeaks(
    val days: List<DaySum>,
    /** What part of the highest each day is, and how much of that has come up. */
    val parts: List<Float>,
    private val risen: Moving,
    private val reading: Reading,
    private val place: State<Float>,
) {
    fun height(day: Int): Float = if (day in 0 until risen.size) risen[day] else 0f

    /** The day that a finger is on. */
    val read: DaySum? get() = reading.place?.let(days::getOrNull)

    /** Which day the sun is over, on its way from one to another. */
    val sun: Float get() = place.value

    /** How wide a peak is when today's stands [right] of the left side. */
    fun each(right: Float): Float = right / (days.size - 0.5f)

    /** A tap on a peak, or a finger drawn along them and lifted there, goes to that day. */
    @Composable
    fun Modifier.goesTo(description: String, onDay: (DaySum) -> Unit): Modifier {
        val goes by rememberUpdatedState(onDay)
        return this
            .semantics { contentDescription = description }
            .pointerInput(days) { detectTapGestures { goes(days[dayAt(it.x, size.width - TODAY_ASIDE.toPx())]) } }
            .pointerInput(days) {
                val right = size.width - TODAY_ASIDE.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { reading.follow(dayAt(it.x, right)) },
                    onDragEnd = {
                        read?.let(goes)
                        reading.follow(null)
                    },
                    onDragCancel = { reading.follow(null) },
                ) { change, _ ->
                    change.consume()
                    reading.follow(dayAt(change.position.x, right))
                }
            }
    }

    private fun dayAt(x: Float, right: Float) = (x / each(right) - 0.5f).roundToInt().coerceIn(0, days.lastIndex)
}

@Composable
internal fun rememberDayPeaks(days: List<DaySum>): DayPeaks {
    val parts = remember(days) { (days.maxOfOrNull { it.minor } ?: 0).coerceAtLeast(1).toDouble().let { top -> days.map { (it.minor / top).toFloat() } } }
    val land = LocalLandHere.current
    val risen = rememberColumns(parts, atOnce = { land?.turnedInto?.invoke() == true })
    val reading = rememberReading(days.lastOrNull()?.date)
    val place = sunOver(days.size, reading.place)
    return remember(days, risen, reading, place) { DayPeaks(days, parts, risen, reading, place) }
}

/** Draws [DayPeaks] from [top] down to the page, with the days of the week under them. */
internal class PeaksLand(
    density: Density,
    private val size: Size,
    top: Float,
    private val peaks: DayPeaks,
    private val colors: AppColors,
    private val labels: Labels,
    private val rise: SunRise,
) : Scenery, Density by density {
    private val right = size.width - TODAY_ASIDE.toPx()
    private val each = peaks.each(right)
    private val foot = size.height - 24.dp.toPx() * labels.grown
    private val high = foot - top - SUN.toPx() * 1.3f
    private val up = Offset(size.width - RISEN_ASIDE.toPx(), top + RISEN_UNDER.toPx())

    private fun middle(day: Float) = (day + 0.5f) * each

    /** Where the tip of a peak is that is [part] of the highest. One of anything at all can be seen. */
    private fun tip(part: Float): Float = foot - if (part > 0f) maxOf(part * high, minOf(3.dp.toPx(), part * high * 20)) else 0f

    private fun sun(part: (Int) -> Float): SunAt {
        val at = if (peaks.days.isEmpty()) {
            Offset(right, foot)
        } else {
            val day = peaks.sun.toInt()
            Offset(middle(peaks.sun), lerp(tip(part(day)), tip(part(minOf(day + 1, peaks.days.lastIndex))), peaks.sun - day))
        }
        return rise.raised(SunAt(at, SUN.toPx()), to = up)
    }

    private fun edge(part: (Int) -> Float): Ridge {
        val corners = peaks.days.indices.flatMap { listOf(it * each to foot, middle(it.toFloat()) to tip(part(it))) } + listOf(peaks.days.size * each to foot, size.width to foot)
        return Ridge(floatArrayOf(-each), floatArrayOf(foot)).goingOn(*corners.toTypedArray())
    }

    override fun standing() = Standing(sun(peaks.parts::get), edge(peaks.parts::get))

    override fun DrawScope.sun() = sun(peaks::height)

    override fun DrawScope.hills() {
        val edge = edge(peaks::height)
        drawPath(edge.ground(size.height), colors.page)
        val band = edge.band(BAND.toPx())
        repeat(BANDS) { translate(top = 2 * BAND.toPx() * it) { drawPath(band, colors.print) } }
        drawRect(colors.page, Offset(0f, foot), Size(size.width, size.height - foot))
        val chosen = peaks.sun.roundToInt()
        with(labels) {
            peaks.days.forEachIndexed { i, day ->
                val letter = day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.ENGLISH)
                write(letter, middle(i.toFloat()), size.height - 19.dp.toPx() * grown, if (i == chosen) strongest else quiet, Labels.Align.CENTER)
            }
        }
    }

    companion object {
        val HIGH = 112.dp
        private val SUN = 19.dp
        private val BAND = 7.dp
        private const val BANDS = 5
    }
}
