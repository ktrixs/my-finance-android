package app.myfinance.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import app.myfinance.ui.land.Ridge
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.Moving
import app.myfinance.ui.motion.rememberPoints
import app.myfinance.ui.theme.AppColors
import app.myfinance.ui.theme.Sans
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

// What the charts share. Marks follow one set of specs: lines of 2.5dp in ink over a flat tint, what they are measured
// against in round grey dots, columns at most 24dp wide with 6dp rounded ends and a square baseline, hairline gridlines,
// dashed reference lines in the secondary text colour, a ring in the colour of the ground around end dots, and text
// always in text colours, never the series colour. Whatever moves is read while drawing, so a moving chart is drawn
// again but not built again.

/**
 * A round number at or above [value], for the top of an axis whose middle gridline is half of it:
 * 1, 1.2, 1.5, 2, 2.5, 3, 4, 5, 6 or 8 times a power of ten, so the plot fills most of its height.
 */
fun niceCeil(value: Double): Double {
    if (value <= 0) return 1.0
    val exponent = floor(log10(value))
    val fraction = value / 10.0.pow(exponent)
    val nice = NICE_STEPS.first { fraction <= it + 1e-9 }
    return nice * 10.0.pow(exponent)
}

private val NICE_STEPS = listOf(1.0, 1.2, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0)

/**
 * Writes a chart's labels. Each is laid out once, however many frames it is drawn in. They have [grown] with the text size
 * set on the phone, and what a chart leaves free for them has to grow with them.
 */
@Immutable
internal class Labels(private val measurer: TextMeasurer, val quiet: TextStyle, ink: Color, val grown: Float) {
    val quietStrong = quiet.copy(fontWeight = FontWeight.Medium)
    val strong = quiet.copy(color = ink, fontWeight = FontWeight.Medium)
    val strongest = quiet.copy(color = ink, fontWeight = FontWeight.SemiBold)

    fun DrawScope.write(text: String, x: Float, y: Float, style: TextStyle = quiet, align: Align = Align.LEFT) {
        val layout = measurer.measure(text, style)
        val left = when (align) {
            Align.LEFT -> x
            Align.CENTER -> x - layout.size.width / 2f
            Align.RIGHT -> x - layout.size.width
        }
        drawText(layout, topLeft = Offset(left.coerceIn(0f, max(0f, size.width - layout.size.width)), y))
    }

    fun widthOf(text: String): Int = measurer.measure(text, strongest).size.width

    /** The pill at the top of a chart that says what the line at [x] shows. */
    fun DrawScope.tooltip(text: String, x: Float, colors: AppColors) {
        val layout = measurer.measure(text, strong.copy(color = colors.onInk))
        val pill = Size(layout.size.width + 24.dp.toPx(), layout.size.height + 12.dp.toPx())
        val left = (x - pill.width / 2).coerceIn(0f, max(0f, size.width - pill.width))
        drawRoundRect(colors.ink, Offset(left, 0f), pill, CornerRadius(pill.height / 2))
        drawText(layout, topLeft = Offset(left + 12.dp.toPx(), 6.dp.toPx()))
    }

    enum class Align { LEFT, CENTER, RIGHT }
}

@Composable
internal fun rememberLabels(): Labels {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val density = LocalDensity.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    return remember(measurer, density, quiet, ink) {
        with(density) {
            val grown = (LABEL.sp.toDp() / LABEL.dp).coerceIn(1f, MOST_GROWN)
            Labels(measurer, TextStyle(fontFamily = Sans, fontSize = (LABEL * grown).dp.toSp(), color = quiet, fontFeatureSettings = "tnum"), ink, grown)
        }
    }
}

/** How large a chart's labels are, and how much larger at most: past that, those side by side would run into each other. */
private const val LABEL = 12
private const val MOST_GROWN = 1.35f

/** Where a chart draws its figures: above the labels under it and left of those beside it. */
internal class Plot(val right: Float, val top: Float, val bottom: Float) {
    /** How high up a part of the scale is: 0 at the bottom, 1 at the top. */
    fun y(part: Float): Float = bottom - part * (bottom - top)
}

/** What part of a scale up to [top] each value takes. */
internal fun List<Long>.partsOf(top: Double): List<Float> = map { (it.coerceAtLeast(0) / top).toFloat() }

/** Gridlines at nought, half way and the top, each with its value at the right. */
internal fun DrawScope.grid(plot: Plot, colors: AppColors, labels: Labels, value: (Double) -> String) {
    for (i in 0..2) {
        val y = plot.y(i / 2f)
        drawLine(colors.line, Offset(0f, y), Offset(plot.right, y), strokeWidth = 1.dp.toPx())
        with(labels) { write(value(i / 2.0), size.width, y - 7.dp.toPx() * grown, align = Labels.Align.RIGHT) }
    }
}

/** A budget, a goal or an average: dashed, so it doesn't read as data. */
internal fun DrawScope.reference(plot: Plot, y: Float, color: Color) {
    drawLine(
        color, Offset(0f, y), Offset(plot.right, y), strokeWidth = 1.5.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
    )
}

/** A column with round ends at the top, standing square on the baseline. */
internal fun DrawScope.column(left: Float, right: Float, top: Float, bottom: Float, color: Color) {
    if (bottom - top < 0.5f) return
    val r = minOf(6.dp.toPx(), (right - left) / 2, bottom - top)
    val path = Path().apply {
        addRoundRect(RoundRect(Rect(left, top, right, bottom), topLeft = CornerRadius(r), topRight = CornerRadius(r)))
    }
    drawPath(path, color)
}

internal fun Density.lineStroke() = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

/** The line of what a figure is measured against: round dots. */
internal fun Density.dotted() = Stroke(
    3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round,
    pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 6.5.dp.toPx())),
)

/** How strong the flat tint under a line is. */
internal const val TINT = 0.07f

/** The tint under a line with no baseline to stand on: it is gone by the [bottom], so that it has no edge there. */
internal fun fadingTint(color: Color, bottom: Float): Brush =
    Brush.verticalGradient(0f to color.copy(alpha = 0.11f), 1f to color.copy(alpha = 0f), startY = 0f, endY = bottom)

internal fun DrawScope.dot(at: Offset, color: Color, ring: Color) {
    drawCircle(ring, 8.dp.toPx(), at)
    drawCircle(color, 5.dp.toPx(), at)
}

/** Where a chart is being read: a hairline from top to bottom. */
internal fun DrawScope.marker(x: Float, top: Float, bottom: Float, color: Color) =
    drawLine(color, Offset(x, top), Offset(x, bottom), strokeWidth = 1.5.dp.toPx())

/** A line ready to draw: itself and what is under it, worked out once for as long as it stands still. */
internal class DrawnLine(val curve: Curve, bottom: Float) {
    private val line = curve.path()
    private val area = curve.area(bottom)

    /**
     * Draws it from its start up to [part] of the way over a flat [tint], or one that [fades], with a dot where it ends.
     * A ring runs out from the dot as it gets there.
     */
    fun DrawScope.draw(part: Float, color: Color, ring: Color, stroke: Stroke, tint: Float = TINT, fades: Brush? = null) {
        if (curve.size == 0) return
        val x = lerp(curve.start, curve.end, part)
        clipRect(right = if (part >= 1f) size.width else x) {
            if (fades != null) drawPath(area, fades) else drawPath(area, color, alpha = tint)
            drawPath(line, color, style = stroke)
        }
        val end = Offset(x, curve.at(x))
        val ripple = ((part - 0.9f) / 0.1f).coerceIn(0f, 1f)
        if (ripple > 0f && ripple < 1f) drawCircle(color, (6 + 12 * ripple).dp.toPx(), end, alpha = 0.3f * (1 - ripple))
        dot(end, color, ring)
    }
}

/** A line over evenly spaced [places], or at the given ones, whose points move to where new figures put them. */
@Stable
internal class MovingLine(private val xs: Moving, private val ys: Moving) {
    fun on(plot: Plot) = Curve(FloatArray(xs.size) { plot.right * xs[it] }, FloatArray(ys.size) { plot.y(ys[it]) })

    /** The same as the edge of a hill, straight from day to day and after the last one level until [end]. */
    fun ridge(plot: Plot, end: Float): Ridge {
        val last = xs.size - 1
        return Ridge(FloatArray(xs.size + 1) { if (it > last) end else plot.right * xs[it] }, FloatArray(xs.size + 1) { plot.y(ys[minOf(it, last)]) })
    }
}

/** [heights] and [positions] are parts of the plot's height and width, from 0 to 1. */
@Composable
internal fun rememberLine(positions: List<Float>, heights: List<Float>, millis: Int = 700): MovingLine {
    val xs = rememberPoints(positions, millis)
    val ys = rememberPoints(heights, millis)
    return remember(xs, ys) { MovingLine(xs, ys) }
}

/** The place on a chart (a day, a month, a year) that is being read, by a tap or under a moving finger. */
@Stable
internal class Reading(private val scope: CoroutineScope, private val haptics: HapticFeedback) {
    var place by mutableStateOf<Int?>(null)
        private set

    /** Where the marker is drawn, on its way to [place]. */
    private val marker = Animatable(0f)
    val at: Float get() = marker.value

    fun follow(next: Int?) {
        val before = place
        if (next == before) return
        place = next
        if (next == null) return
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (before == null) marker.snapTo(next.toFloat()) else marker.animateTo(next.toFloat(), Motion.settle())
        }
    }

    fun tap(next: Int?) = follow(if (next == place) null else next)
}

/** Starts afresh when [key] changes, such as when another month is shown. */
@Composable
internal fun rememberReading(key: Any?): Reading {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    return remember(key) { Reading(scope, haptics) }
}

/**
 * Lets a finger read a chart: a tap picks a place and a second tap lets go of it; drawn sideways, the finger reads
 * along for as long as it is down. [place] says what is at a distance from the left.
 */
internal fun Modifier.reads(reading: Reading, place: PointerInputScope.(Float) -> Int?): Modifier = this
    .pointerInput(reading) { detectTapGestures { reading.tap(place(it.x)) } }
    .pointerInput(reading) {
        detectHorizontalDragGestures(
            onDragStart = { reading.follow(place(it.x)) },
            onDragEnd = { reading.follow(null) },
            onDragCancel = { reading.follow(null) },
        ) { change, _ ->
            change.consume()
            reading.follow(place(change.position.x))
        }
    }
