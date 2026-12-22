package app.myfinance.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myfinance.data.Money
import app.myfinance.insights.BudgetState
import app.myfinance.insights.MonthFlow
import app.myfinance.insights.SavingsPoint
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Inter
import java.time.YearMonth
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// Chart marks follow one set of specs: 2dp lines, columns at most 24dp wide with 4dp rounded ends and a
// square baseline, hairline solid gridlines, dashed reference lines in the secondary text colour, a 2dp
// ring in the card colour around end dots, and text always in text colours, never the series colour.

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

@Composable
private fun axisTextStyle() = TextStyle(
    fontFamily = Inter,
    fontSize = 11.sp,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    fontFeatureSettings = "tnum",
)

/** Grows a chart in from nothing the first time it shows. Static in previews and screenshots. */
@Composable
private fun rememberReveal(key: Any?): Float {
    if (LocalInspectionMode.current) return 1f
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    return progress.value
}

private fun DrawScope.label(measurer: TextMeasurer, text: String, style: TextStyle, x: Float, y: Float, alignRight: Boolean = false, center: Boolean = false) {
    val layout = measurer.measure(text, style)
    val left = when {
        center -> x - layout.size.width / 2f
        alignRight -> x - layout.size.width
        else -> x
    }
    drawText(layout, topLeft = Offset(left.coerceIn(0f, max(0f, size.width - layout.size.width)), y))
}

/** The box at the top of a chart that says what the line at [x] shows. */
private fun DrawScope.tooltip(measurer: TextMeasurer, text: String, style: TextStyle, x: Float, surface: Color, border: Color) {
    val layout = measurer.measure(text, style)
    val box = Size(layout.size.width + 16.dp.toPx(), layout.size.height + 8.dp.toPx())
    val left = (x - box.width / 2).coerceIn(0f, max(0f, size.width - box.width))
    drawRoundRect(surface, Offset(left, 0f), box, CornerRadius(8.dp.toPx()))
    drawRoundRect(border, Offset(left, 0f), box, CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
    drawText(layout, topLeft = Offset(left + 8.dp.toPx(), 4.dp.toPx()))
}

private fun columnPath(left: Float, top: Float, right: Float, bottom: Float, radius: Float): Path {
    val r = minOf(radius, (right - left) / 2, (bottom - top).coerceAtLeast(0f))
    return Path().apply {
        addRoundRect(
            RoundRect(
                Rect(left, top, right, bottom),
                topLeft = CornerRadius(r, r),
                topRight = CornerRadius(r, r),
                bottomLeft = CornerRadius.Zero,
                bottomRight = CornerRadius.Zero,
            ),
        )
    }
}

/**
 * Spending added up day by day this month (the accent line) against last month (grey), with the
 * budget as a dashed line when there is one. Tap a day to read both figures.
 */
@Composable
fun PaceChart(
    daily: List<Long>,
    previousDaily: List<Long>,
    daysElapsed: Int,
    currency: String,
    modifier: Modifier = Modifier,
    budgetMinor: Long? = null,
    monthLabel: String = "",
    height: Dp = 168.dp,
    /** What the budget line is called on the chart. */
    budgetLabel: String = "Budget",
) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val measurer = rememberTextMeasurer()
    val axis = axisTextStyle()
    val surface = colors.card
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val cumulative = remember(daily, daysElapsed) { daily.take(daysElapsed).runningReduce { a, b -> a + b } }
    val previous = remember(previousDaily) { if (previousDaily.isEmpty()) emptyList() else previousDaily.runningReduce { a, b -> a + b } }
    val days = daily.size.coerceAtLeast(1)
    var selected by remember(daily) { mutableStateOf<Int?>(null) }
    val reveal = rememberReveal(daily)
    val top = niceCeil(maxOf(cumulative.maxOrNull() ?: 0, previous.maxOrNull() ?: 0, budgetMinor ?: 0).toDouble() * 1.05)
    val description = buildString {
        append("Spending so far: ${Money.format(cumulative.lastOrNull() ?: 0, currency)}.")
        if (previous.isNotEmpty()) append(" Last month by the same day: ${Money.format(previous.getOrElse(daysElapsed - 1) { previous.last() }, currency)}.")
        if (budgetMinor != null) append(" $budgetLabel ${Money.format(budgetMinor, currency)}.")
    }

    Canvas(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = description }
            .pointerInput(days) {
                detectTapGestures { offset ->
                    val plotLeft = 0f
                    val plotRight = size.width - 44.dp.toPx()
                    val step = (plotRight - plotLeft) / max(1, days - 1)
                    val day = ((offset.x - plotLeft) / step).roundToInt().coerceIn(0, days - 1)
                    selected = if (selected == day) null else day
                }
            },
    ) {
        val labelBand = 20.dp.toPx()
        val right = size.width - 44.dp.toPx()
        val plotTop = 8.dp.toPx()
        val bottom = size.height - labelBand
        val plotHeight = bottom - plotTop
        fun x(day: Int) = right * day / max(1, days - 1)
        fun y(value: Long) = bottom - (value / top * plotHeight).toFloat()

        // Gridlines with their values at the right.
        for (i in 0..2) {
            val v = top * i / 2
            val gy = bottom - (v / top * plotHeight).toFloat()
            drawLine(if (i == 0) colors.axis else colors.grid, Offset(0f, gy), Offset(right, gy), strokeWidth = 1.dp.toPx())
            label(measurer, compactOrHidden(hide, v.toLong(), currency), axis, size.width, gy - 7.dp.toPx(), alignRight = true)
        }
        // Day labels.
        listOf(0, days / 2, days - 1).distinct().forEach { d ->
            label(measurer, "${d + 1}$monthLabel", axis, x(d), bottom + 4.dp.toPx(), center = true)
        }
        // Budget.
        if (budgetMinor != null && budgetMinor > 0) {
            val by = y(budgetMinor)
            drawLine(
                muted, Offset(0f, by), Offset(right, by), strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
            )
            label(measurer, budgetLabel, axis.copy(fontWeight = FontWeight.Medium), 2.dp.toPx(), by - 16.dp.toPx())
        }
        // Last month, the context series.
        if (previous.size > 1) {
            val path = Path()
            previous.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
            drawPath(path, colors.chartMuted, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        // This month.
        if (cumulative.isNotEmpty()) {
            val shown = (cumulative.size * reveal).roundToInt().coerceIn(1, cumulative.size)
            val line = Path()
            for (i in 0 until shown) {
                val v = cumulative[i]
                if (i == 0) line.moveTo(x(i), y(v)) else line.lineTo(x(i), y(v))
            }
            val area = Path().apply {
                addPath(line)
                lineTo(x(shown - 1), bottom)
                lineTo(x(0), bottom)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(colors.chart.copy(alpha = 0.16f), colors.chart.copy(alpha = 0.02f)), startY = plotTop, endY = bottom))
            drawPath(line, colors.chart, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val endX = x(shown - 1)
            val endY = y(cumulative[shown - 1])
            drawCircle(surface, 6.dp.toPx(), Offset(endX, endY))
            drawCircle(colors.chart, 4.dp.toPx(), Offset(endX, endY))
        }
        // Selection.
        selected?.let { d ->
            val sx = x(d)
            drawLine(colors.axis, Offset(sx, plotTop), Offset(sx, bottom), strokeWidth = 1.dp.toPx())
            val thisValue = cumulative.getOrNull(d)
            val lastValue = previous.getOrNull(d)
            thisValue?.let {
                drawCircle(surface, 6.dp.toPx(), Offset(sx, y(it)))
                drawCircle(colors.chart, 4.dp.toPx(), Offset(sx, y(it)))
            }
            lastValue?.let {
                drawCircle(surface, 6.dp.toPx(), Offset(sx, y(it)))
                drawCircle(colors.chartMuted, 4.dp.toPx(), Offset(sx, y(it)))
            }
            val text = buildString {
                append("Day ${d + 1}")
                thisValue?.let { append(" · ${compactOrHidden(hide, it, currency)}") }
                lastValue?.let { append(" · last month ${compactOrHidden(hide, it, currency)}") }
            }
            tooltip(measurer, text, axis.copy(color = ink, fontWeight = FontWeight.Medium), sx, surface, colors.axis)
        }
    }
}

/**
 * Savings growing towards a goal over the years (the accent line), against what was put in without the growth
 * (grey), with the goal as a dashed line and a dot where the savings reach it. Tap a year to read it.
 */
@Composable
fun SavingsPathChart(
    path: List<SavingsPoint>,
    goalMinor: Long,
    reached: Boolean,
    currency: String,
    /** The calendar year some years from now. */
    yearIn: (Double) -> Int,
    modifier: Modifier = Modifier,
    height: Dp = 168.dp,
) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val measurer = rememberTextMeasurer()
    val axis = axisTextStyle()
    val surface = colors.card
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val end = path.lastOrNull()?.years ?: 0.0
    val grows = remember(path) { path.any { it.savingsMinor > it.putInMinor } }
    var selected by remember(path) { mutableStateOf<Int?>(null) }
    // Drawn in once: moving a slider redraws the line where it is.
    val reveal = rememberReveal(Unit)
    val top = niceCeil(maxOf(goalMinor, path.maxOfOrNull { it.savingsMinor } ?: 0).toDouble() * 1.05)
    val description = buildString {
        append("Your savings from now to ${yearIn(end)}")
        if (!hide && path.isNotEmpty()) append(": from ${Money.about(path.first().savingsMinor, currency)} to ${Money.about(path.last().savingsMinor, currency)}")
        append(if (reached) ", when they reach the goal" else ", still short of the goal")
        append(if (hide) "." else " of ${Money.about(goalMinor, currency)}.")
    }

    Canvas(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = description }
            .pointerInput(path) {
                detectTapGestures { offset ->
                    if (end <= 0) return@detectTapGestures
                    val at = (offset.x / (size.width - 44.dp.toPx()) * end).coerceIn(0.0, end)
                    val nearest = path.indices.minBy { abs(path[it].years - at) }
                    selected = if (selected == nearest) null else nearest
                }
            },
    ) {
        if (path.size < 2) return@Canvas
        val labelBand = 20.dp.toPx()
        val right = size.width - 44.dp.toPx()
        val plotTop = 14.dp.toPx()
        val bottom = size.height - labelBand
        val plotHeight = bottom - plotTop
        fun x(years: Double) = (right * years / end).toFloat()
        fun y(value: Long) = bottom - (value / top * plotHeight).toFloat()

        for (i in 0..2) {
            val v = top * i / 2
            val gy = bottom - (v / top * plotHeight).toFloat()
            drawLine(if (i == 0) colors.axis else colors.grid, Offset(0f, gy), Offset(right, gy), strokeWidth = 1.dp.toPx())
            label(measurer, compactOrHidden(hide, v.toLong(), currency), axis, size.width, gy - 7.dp.toPx(), alignRight = true)
        }
        // The first year, the middle one and the last, once each: a short path has fewer.
        val years = listOf(0.0, end / 2, end).map { yearIn(it) to x(it) }.distinctBy { it.first }
        years.forEach { (year, at) -> label(measurer, "$year", axis, at, bottom + 4.dp.toPx(), center = true) }

        val goalY = y(goalMinor)
        drawLine(
            muted, Offset(0f, goalY), Offset(right, goalY), strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
        )
        label(measurer, "Goal", axis.copy(fontWeight = FontWeight.Medium), 2.dp.toPx(), goalY - 16.dp.toPx())

        fun line(points: List<SavingsPoint>, value: (SavingsPoint) -> Long) = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.years), y(value(p))) else lineTo(x(p.years), y(value(p))) }
        }
        if (grows) drawPath(line(path) { it.putInMinor }, colors.chartMuted, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val shown = path.take((path.size * reveal).roundToInt().coerceIn(1, path.size))
        val savings = line(shown) { it.savingsMinor }
        val area = Path().apply {
            addPath(savings)
            lineTo(x(shown.last().years), bottom)
            lineTo(x(0.0), bottom)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(colors.chart.copy(alpha = 0.16f), colors.chart.copy(alpha = 0.02f)), startY = plotTop, endY = bottom))
        drawPath(savings, colors.chart, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val last = Offset(x(shown.last().years), y(shown.last().savingsMinor))
        drawCircle(surface, 6.dp.toPx(), last)
        drawCircle(colors.chart, 4.dp.toPx(), last)

        selected?.let(path::getOrNull)?.let { point ->
            val sx = x(point.years)
            drawLine(colors.axis, Offset(sx, plotTop), Offset(sx, bottom), strokeWidth = 1.dp.toPx())
            val dots = listOfNotNull((point.putInMinor to colors.chartMuted).takeIf { grows }, point.savingsMinor to colors.chart)
            dots.forEach { (value, color) ->
                drawCircle(surface, 6.dp.toPx(), Offset(sx, y(value)))
                drawCircle(color, 4.dp.toPx(), Offset(sx, y(value)))
            }
            val text = buildString {
                append("${yearIn(point.years)} · ${compactOrHidden(hide, point.savingsMinor, currency)}")
                if (grows) append(" · put in ${compactOrHidden(hide, point.putInMinor, currency)}")
            }
            tooltip(measurer, text, axis.copy(color = ink, fontWeight = FontWeight.Medium), sx, surface, colors.axis)
        }
    }
}

/** The key under a chart: a short line or dot in each series colour and its name. */
@Composable
fun LegendRow(items: List<Pair<Color, String>>, modifier: Modifier = Modifier, line: Boolean = true) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        items.forEachIndexed { i, (color, name) ->
            if (i > 0) Spacer(Modifier.width(16.dp))
            Box(
                Modifier
                    .size(width = if (line) 14.dp else 8.dp, height = if (line) 3.dp else 8.dp)
                    .clip(if (line) RoundedCornerShape(2.dp) else CircleShape)
                    .background(color),
            )
            Spacer(Modifier.width(6.dp))
            Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Spending per day as columns, with the daily average as a dashed line. Tap a column to read it. */
@Composable
fun DailyBars(daily: List<Long>, daysElapsed: Int, currency: String, modifier: Modifier = Modifier, height: Dp = 140.dp) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val measurer = rememberTextMeasurer()
    val axis = axisTextStyle()
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val shown = daily.take(daysElapsed)
    val average = if (shown.isEmpty()) 0L else shown.sum() / shown.size
    val top = niceCeil((shown.maxOrNull() ?: 0).toDouble())
    var selected by remember(daily) { mutableStateOf<Int?>(null) }
    val reveal = rememberReveal(daily)
    val days = daily.size.coerceAtLeast(1)
    Canvas(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = "Spending per day. Average ${Money.format(average, currency)} a day." }
            .pointerInput(days) {
                detectTapGestures { offset ->
                    val slot = (size.width - 40.dp.toPx()) / days
                    val d = (offset.x / slot).toInt().coerceIn(0, days - 1)
                    selected = if (selected == d || d >= daysElapsed) null else d
                }
            },
    ) {
        val labelBand = 20.dp.toPx()
        val right = size.width - 40.dp.toPx()
        val plotTop = 22.dp.toPx()
        val bottom = size.height - labelBand
        val plotHeight = bottom - plotTop
        val slot = right / days
        val barWidth = minOf(24.dp.toPx(), slot * 0.62f)
        fun y(v: Long) = bottom - (v / top * plotHeight).toFloat() * reveal

        for (i in 0..2) {
            val v = top * i / 2
            val gy = bottom - (v / top * plotHeight).toFloat()
            drawLine(if (i == 0) colors.axis else colors.grid, Offset(0f, gy), Offset(right, gy), strokeWidth = 1.dp.toPx())
            label(measurer, compactOrHidden(hide, v.toLong(), currency), axis, size.width, gy - 7.dp.toPx(), alignRight = true)
        }
        shown.forEachIndexed { d, v ->
            if (v <= 0) return@forEachIndexed
            val cx = slot * d + slot / 2
            val color = if (selected == null || selected == d) colors.chart else colors.chart.copy(alpha = 0.35f)
            drawPath(columnPath(cx - barWidth / 2, y(v), cx + barWidth / 2, bottom, 4.dp.toPx()), color)
        }
        listOf(0, 9, 19, days - 1).filter { it < days }.distinct().forEach { d ->
            label(measurer, "${d + 1}", axis, slot * d + slot / 2, bottom + 4.dp.toPx(), center = true)
        }
        if (average > 0) {
            val ay = bottom - (average / top * plotHeight).toFloat()
            drawLine(
                muted, Offset(0f, ay), Offset(right, ay), strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
            )
        }
        val note = selected?.let { d -> "Day ${d + 1}: ${Money.format(shown.getOrElse(d) { 0 }, currency)}" }
            ?: "Average ${compactOrHidden(hide, average, currency)} a day"
        label(measurer, note, axis.copy(color = if (selected != null) ink else muted, fontWeight = FontWeight.Medium), 0f, 0f)
    }
}

/**
 * Money in and money out per month as pairs of columns. The chosen month's figures are written under
 * the chart; tap another month to read it.
 */
@Composable
fun CashFlowChart(
    flows: List<MonthFlow>,
    currency: String,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 160.dp,
) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val measurer = rememberTextMeasurer()
    val axis = axisTextStyle()
    val ink = MaterialTheme.colorScheme.onSurface
    val reveal = rememberReveal(flows)
    val top = niceCeil(flows.maxOfOrNull { max(it.incomeMinor, it.spentMinor) }?.toDouble() ?: 0.0)
    Canvas(
        modifier.fillMaxWidth().height(height)
            .semantics {
                contentDescription = flows.joinToString(". ") {
                    "${monthShort(it.month)}: in ${Money.format(it.incomeMinor, currency)}, out ${Money.format(it.spentMinor, currency)}"
                }
            }
            .pointerInput(flows.size) {
                detectTapGestures { offset ->
                    val slot = (size.width - 40.dp.toPx()) / flows.size.coerceAtLeast(1)
                    onSelect((offset.x / slot).toInt().coerceIn(0, flows.size - 1))
                }
            },
    ) {
        if (flows.isEmpty()) return@Canvas
        val labelBand = 20.dp.toPx()
        val right = size.width - 40.dp.toPx()
        val plotTop = 6.dp.toPx()
        val bottom = size.height - labelBand
        val plotHeight = bottom - plotTop
        val slot = right / flows.size
        val bar = minOf(16.dp.toPx(), slot * 0.3f)
        val gap = 2.dp.toPx()
        fun y(v: Long) = bottom - (v.coerceAtLeast(0) / top * plotHeight).toFloat() * reveal
        for (i in 0..2) {
            val v = top * i / 2
            val gy = bottom - (v / top * plotHeight).toFloat()
            drawLine(if (i == 0) colors.axis else colors.grid, Offset(0f, gy), Offset(right, gy), strokeWidth = 1.dp.toPx())
            label(measurer, compactOrHidden(hide, v.toLong(), currency), axis, size.width, gy - 7.dp.toPx(), alignRight = true)
        }
        flows.forEachIndexed { i, f ->
            val cx = slot * i + slot / 2
            val dim = if (i == selected) 1f else 0.45f
            drawPath(columnPath(cx - gap / 2 - bar, y(f.incomeMinor), cx - gap / 2, bottom, 4.dp.toPx()), colors.chartIncome.copy(alpha = dim))
            drawPath(columnPath(cx + gap / 2, y(f.spentMinor), cx + gap / 2 + bar, bottom, 4.dp.toPx()), colors.chartSpending.copy(alpha = dim))
            val style = if (i == selected) axis.copy(color = ink, fontWeight = FontWeight.SemiBold) else axis
            label(measurer, monthShort(f.month), style, cx, bottom + 4.dp.toPx(), center = true)
        }
    }
}

/** An axis or tooltip figure, or dots while amounts are hidden. */
private fun compactOrHidden(hide: Boolean, minor: Long, currency: String): String = if (hide) "•••" else Money.compact(minor, currency)

fun monthShort(month: YearMonth): String = month.month.getDisplayName(JavaTextStyle.SHORT, Locale.ENGLISH)

/**
 * One series over several months as columns, the last (current) month in the accent colour and the
 * others in grey, with the current value on its column.
 */
@Composable
fun MonthBars(values: List<Pair<YearMonth, Long>>, currency: String, modifier: Modifier = Modifier, height: Dp = 140.dp) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val measurer = rememberTextMeasurer()
    val axis = axisTextStyle()
    val ink = MaterialTheme.colorScheme.onSurface
    val reveal = rememberReveal(values)
    val top = niceCeil((values.maxOfOrNull { it.second } ?: 0).toDouble() * 1.15)
    Canvas(
        modifier.fillMaxWidth().height(height).semantics {
            contentDescription = values.joinToString(". ") { "${monthShort(it.first)}: ${Money.format(it.second, currency)}" }
        },
    ) {
        if (values.isEmpty()) return@Canvas
        val labelBand = 20.dp.toPx()
        val bottom = size.height - labelBand
        val plotTop = 4.dp.toPx()
        val plotHeight = bottom - plotTop
        val slot = size.width / values.size
        val bar = minOf(24.dp.toPx(), slot * 0.5f)
        drawLine(colors.axis, Offset(0f, bottom), Offset(size.width, bottom), strokeWidth = 1.dp.toPx())
        values.forEachIndexed { i, (month, v) ->
            val cx = slot * i + slot / 2
            val last = i == values.lastIndex
            val h = (v.coerceAtLeast(0) / top * plotHeight).toFloat() * reveal
            if (v > 0) drawPath(columnPath(cx - bar / 2, bottom - h, cx + bar / 2, bottom, 4.dp.toPx()), if (last) colors.chart else colors.chartMuted)
            if (last && v > 0) {
                label(measurer, compactOrHidden(hide, v, currency), axis.copy(color = ink, fontWeight = FontWeight.SemiBold), cx, bottom - h - 18.dp.toPx(), center = true)
            }
            label(measurer, monthShort(month), if (last) axis.copy(color = ink, fontWeight = FontWeight.SemiBold) else axis, cx, bottom + 4.dp.toPx(), center = true)
        }
    }
}

/** A small trend line without axes, for the balance card. Gaps (null) are skipped. */
@Composable
fun Sparkline(values: List<Long?>, color: Color, modifier: Modifier = Modifier, height: Dp = 56.dp) {
    val points = values.withIndex().filter { it.value != null }
    val reveal = rememberReveal(values)
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (points.size < 2) return@Canvas
        val min = points.minOf { it.value!! }.toDouble()
        val maxV = points.maxOf { it.value!! }.toDouble()
        val span = (maxV - min).takeIf { it > 0 } ?: 1.0
        val pad = 6.dp.toPx()
        fun x(i: Int) = size.width * i / (values.size - 1).coerceAtLeast(1)
        fun y(v: Long) = (size.height - pad - ((v - min) / span) * (size.height - 2 * pad)).toFloat()
        val count = (points.size * reveal).roundToInt().coerceIn(2, points.size)
        val line = Path()
        points.take(count).forEachIndexed { n, p -> if (n == 0) line.moveTo(x(p.index), y(p.value!!)) else line.lineTo(x(p.index), y(p.value!!)) }
        val last = points[count - 1]
        val area = Path().apply {
            addPath(line)
            lineTo(x(last.index), size.height)
            lineTo(x(points.first().index), size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f))))
        drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color.copy(alpha = 0.3f), 7.dp.toPx(), Offset(x(last.index), y(last.value!!)))
        drawCircle(color, 4.dp.toPx(), Offset(x(last.index), y(last.value!!)))
    }
}

/** A budget's bar: the fill turns amber at 80% and red when over; the track is a light step of the same colour. */
@Composable
fun Meter(used: Double, state: BudgetState, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val colors = AppTheme.colors
    val fill = when (state) {
        BudgetState.ON_TRACK -> colors.chart
        BudgetState.WATCH -> colors.warning
        BudgetState.OVER -> colors.critical
    }
    val target = used.coerceIn(0.0, 1.0).toFloat()
    val animated by animateFloatAsState(target, tween(700, easing = FastOutSlowInEasing), label = "meter")
    val fraction = if (LocalInspectionMode.current) target else animated
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(fill.copy(alpha = 0.16f))) {
        if (fraction > 0f) {
            Box(Modifier.fillMaxWidth(fraction).height(height).clip(CircleShape).background(fill))
        }
    }
}

/**
 * A thin horizontal bar for ranked lists: square where it starts, rounded at its end. One colour for
 * every row; the length is the only thing that changes. With [track], the full length shows behind it,
 * for a part of a whole.
 */
@Composable
fun RankBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = AppTheme.colors.chart,
    height: Dp = 6.dp,
    track: Boolean = false,
) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing), label = "rank")
    val f = if (LocalInspectionMode.current) fraction.coerceIn(0f, 1f) else animated
    Canvas(modifier.fillMaxWidth().height(height).then(if (track) Modifier.clip(CircleShape).background(color.copy(alpha = 0.16f)) else Modifier)) {
        val w = (size.width * f).coerceAtLeast(if (fraction > 0f) 2.dp.toPx() else 0f)
        if (w <= 0f) return@Canvas
        val r = minOf(size.height / 2, w)
        drawPath(
            Path().apply {
                addRoundRect(
                    RoundRect(
                        Rect(0f, 0f, w, size.height),
                        topLeft = CornerRadius.Zero,
                        bottomLeft = CornerRadius.Zero,
                        topRight = CornerRadius(r, r),
                        bottomRight = CornerRadius(r, r),
                    ),
                )
            },
            color,
        )
    }
}
