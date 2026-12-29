package app.myfinance.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.myfinance.data.Money
import app.myfinance.insights.BudgetState
import app.myfinance.insights.MonthFlow
import app.myfinance.insights.SavingsPoint
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.grownTo
import app.myfinance.ui.motion.rememberColumns
import app.myfinance.ui.theme.AppTheme
import java.time.YearMonth
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Spending added up day by day this month (the line in ink) against last month (grey dots), with the budget as a
 * dashed line when there is one. Tap a day, or draw a finger along the lines, to read both figures.
 */
@Composable
fun PaceChart(
    daily: List<Long>,
    previousDaily: List<Long>,
    daysElapsed: Int,
    currency: String,
    modifier: Modifier = Modifier,
    budgetMinor: Long? = null,
    height: Dp = 184.dp,
    /** What the budget line is called on the chart. */
    budgetLabel: String = "Budget",
) {
    val colors = AppTheme.colors
    val ground = groundColor()
    val hide = LocalHideAmounts.current
    val labels = rememberLabels()
    val days = daily.size.coerceAtLeast(1)
    val soFar = remember(daily, daysElapsed) { daily.take(daysElapsed).addedUp() }
    // A longer month's last days have no place on a shorter month's chart.
    val before = remember(previousDaily, days) { previousDaily.take(days).addedUp() }
    val top = remember(soFar, before, budgetMinor) { niceCeil(maxOf(soFar.maxOrNull() ?: 0, before.maxOrNull() ?: 0, budgetMinor ?: 0).toDouble() * 1.05) }
    val description = remember(soFar, before, budgetMinor, currency, budgetLabel, hide) {
        if (hide) "Spending added up day by day. $HIDDEN" else buildString {
            append("Spending so far: ${Money.format(soFar.lastOrNull() ?: 0, currency)}.")
            if (before.isNotEmpty()) append(" Last month by the same day: ${Money.format(before.getOrElse(daysElapsed - 1) { before.last() }, currency)}.")
            if (budgetMinor != null) append(" $budgetLabel ${Money.format(budgetMinor, currency)}.")
        }
    }
    fun across(count: Int) = List(count) { it / max(1f, days - 1f) }
    val line = rememberLine(remember(soFar.size, days) { across(soFar.size) }, remember(soFar, top) { soFar.partsOf(top) })
    val context = rememberLine(remember(before.size, days) { across(before.size) }, remember(before, top) { before.partsOf(top) })
    val budget by animateFloatAsState(((budgetMinor ?: 0) / top).toFloat(), Motion.draw(), label = "budget")
    val drawn by grownTo(1f)
    val reading = rememberReading(daily)

    Spacer(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = description }
            .reads(reading) { x -> (x / (size.width - 44.dp.toPx() * labels.grown) * (days - 1)).roundToInt().coerceIn(0, days - 1) }
            .drawWithCache {
                val plot = Plot(right = size.width - 44.dp.toPx() * labels.grown, top = 8.dp.toPx(), bottom = size.height - 20.dp.toPx() * labels.grown)
                val now = DrawnLine(line.on(plot), plot.bottom)
                val then = context.on(plot)
                val thenPath = then.path()
                val stroke = lineStroke()
                val dots = dotted()
                onDrawBehind {
                    grid(plot, colors, labels) { compactOrHidden(hide, (top * it).toLong(), currency) }
                    with(labels) {
                        listOf(0, days / 2, days - 1).distinct().forEach { d ->
                            write("${d + 1}", plot.right * d / max(1, days - 1), plot.bottom + 4.dp.toPx(), align = Labels.Align.CENTER)
                        }
                        if (budgetMinor != null && budgetMinor > 0) {
                            val y = plot.y(budget)
                            reference(plot, y, colors.muted)
                            write(budgetLabel, 2.dp.toPx(), y - 18.dp.toPx() * grown, quietStrong)
                        }
                    }
                    if (then.size > 1) drawPath(thenPath, colors.faint, style = dots)
                    with(now) { draw(drawn, colors.ink, ground, stroke) }
                    reading.place?.let { day ->
                        val x = plot.right * reading.at / max(1, days - 1)
                        marker(x, plot.top, plot.bottom, colors.faint)
                        val value = soFar.getOrNull(day)
                        val last = before.getOrNull(day)
                        if (value != null) dot(Offset(x, now.curve.at(x)), colors.ink, ground)
                        if (last != null) dot(Offset(x, then.at(x)), colors.faint, ground)
                        val text = buildString {
                            append("Day ${day + 1}")
                            if (value != null) append(" · ${compactOrHidden(hide, value, currency)}")
                            if (last != null) append(" · last month ${compactOrHidden(hide, last, currency)}")
                        }
                        with(labels) { tooltip(text, x, colors) }
                    }
                }
            },
    )
}

private fun List<Long>.addedUp(): List<Long> = if (isEmpty()) this else runningReduce { a, b -> a + b }

/**
 * Savings growing towards a goal over the years (the line in ink), against what was put in without the growth
 * (grey dots), with the goal as a dashed line and a dot where the savings reach it. Tap a year, or draw a finger
 * along the line, to read it.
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
    height: Dp = 184.dp,
) {
    val colors = AppTheme.colors
    val ground = groundColor()
    val hide = LocalHideAmounts.current
    val labels = rememberLabels()
    val end = path.lastOrNull()?.years ?: 0.0
    val grows = remember(path) { path.any { it.savingsMinor > it.putInMinor } }
    val top = remember(path, goalMinor) { niceCeil(maxOf(goalMinor, path.maxOfOrNull { it.savingsMinor } ?: 0).toDouble() * 1.05) }
    val description = buildString {
        append("Your savings from now to ${yearIn(end)}")
        if (!hide && path.isNotEmpty()) append(": from ${Money.about(path.first().savingsMinor, currency)} to ${Money.about(path.last().savingsMinor, currency)}")
        append(if (reached) ", when they reach the goal" else ", still short of the goal")
        append(if (hide) "." else " of ${Money.about(goalMinor, currency)}.")
    }
    // Quick, because the line follows a finger on a slider.
    val across = remember(path) { path.map { if (end > 0) (it.years / end).toFloat() else 0f } }
    val savings = rememberLine(across, remember(path, top) { path.map { it.savingsMinor }.partsOf(top) }, millis = 280)
    val putIn = rememberLine(across, remember(path, top) { path.map { it.putInMinor }.partsOf(top) }, millis = 280)
    val goal by animateFloatAsState((goalMinor / top).toFloat(), Motion.settle(), label = "goal")
    val drawn by grownTo(1f)
    val reading = rememberReading(path)

    Spacer(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = description }
            .reads(reading) { x ->
                val at = (x / (size.width - 44.dp.toPx() * labels.grown) * end).coerceIn(0.0, end.coerceAtLeast(0.0))
                path.indices.minByOrNull { abs(path[it].years - at) }
            }
            .drawWithCache {
                val plot = Plot(right = size.width - 44.dp.toPx() * labels.grown, top = 14.dp.toPx(), bottom = size.height - 20.dp.toPx() * labels.grown)
                val line = DrawnLine(savings.on(plot), plot.bottom)
                val context = putIn.on(plot)
                val contextPath = context.path()
                val stroke = lineStroke()
                val dots = dotted()
                onDrawBehind {
                    if (path.size < 2) return@onDrawBehind
                    grid(plot, colors, labels) { compactOrHidden(hide, (top * it).toLong(), currency) }
                    with(labels) {
                        // The first year, the middle one and the last, once each: a short path has fewer.
                        listOf(0f, 0.5f, 1f).map { yearIn(end * it) to plot.right * it }.distinctBy { it.first }.forEach { (year, x) ->
                            write("$year", x, plot.bottom + 4.dp.toPx(), align = Labels.Align.CENTER)
                        }
                        val y = plot.y(goal)
                        reference(plot, y, colors.muted)
                        write("Goal", 2.dp.toPx(), y - 18.dp.toPx() * grown, quietStrong)
                    }
                    if (grows) drawPath(contextPath, colors.faint, style = dots)
                    with(line) { draw(drawn, colors.ink, ground, stroke) }
                    reading.place?.let { place ->
                        val point = path.getOrNull(place) ?: return@let
                        val left = reading.at.toInt().coerceIn(0, path.lastIndex)
                        val x = plot.right * lerp(across[left], across[minOf(left + 1, path.lastIndex)], reading.at - left)
                        marker(x, plot.top, plot.bottom, colors.faint)
                        if (grows) dot(Offset(x, context.at(x)), colors.faint, ground)
                        dot(Offset(x, line.curve.at(x)), colors.ink, ground)
                        val text = buildString {
                            append("${yearIn(point.years)} · ${compactOrHidden(hide, point.savingsMinor, currency)}")
                            if (grows) append(" · put in ${compactOrHidden(hide, point.putInMinor, currency)}")
                        }
                        with(labels) { tooltip(text, x, colors) }
                    }
                }
            },
    )
}

/** One of the names in the key under a chart, with its colour. [dots] is for a line that is drawn in dots. */
@Immutable
data class Key(val color: Color, val name: String, val dots: Boolean = false)

/** The key under a chart: a short line, two dots or a round mark in each colour, and what it stands for. */
@Composable
fun LegendRow(items: List<Key>, modifier: Modifier = Modifier, line: Boolean = true) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { key ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(
                    Modifier.size(width = if (line) 16.dp else 10.dp, height = 10.dp).drawBehind {
                        val middle = size.height / 2
                        when {
                            !line -> drawCircle(key.color, middle)
                            key.dots -> repeat(3) { drawCircle(key.color, 1.75.dp.toPx(), Offset(2.dp.toPx() + it * 6.dp.toPx(), middle)) }
                            else -> drawLine(key.color, Offset(1.5.dp.toPx(), middle), Offset(size.width - 1.5.dp.toPx(), middle), 3.dp.toPx(), StrokeCap.Round)
                        }
                    },
                )
                Spacer(Modifier.width(7.dp))
                Text(key.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** What went out per day as columns, with the [average] day as a dashed line. Tap a column, or draw a finger along them, to read a day. */
@Composable
fun DailyBars(daily: List<Long>, daysElapsed: Int, average: Long, currency: String, modifier: Modifier = Modifier, height: Dp = 160.dp) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val labels = rememberLabels()
    val days = daily.size.coerceAtLeast(1)
    val shown = remember(daily, daysElapsed) { daily.take(daysElapsed) }
    val top = niceCeil((shown.maxOrNull() ?: 0).toDouble())
    val heights = rememberColumns(remember(shown, top) { shown.partsOf(top) })
    val averageAt by animateFloatAsState((average / top).toFloat(), Motion.draw(), label = "average")
    val reading = rememberReading(daily)
    Spacer(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = "Spending per day. " + if (hide) HIDDEN else "Average ${Money.format(average, currency)} a day." }
            .reads(reading) { x ->
                val day = (x / ((size.width - 40.dp.toPx() * labels.grown) / days)).toInt().coerceIn(0, days - 1)
                day.takeIf { it < daysElapsed }
            }
            .drawBehind {
                val plot = Plot(right = size.width - 40.dp.toPx() * labels.grown, top = 22.dp.toPx() * labels.grown, bottom = size.height - 20.dp.toPx() * labels.grown)
                val slot = plot.right / days
                val half = minOf(24.dp.toPx(), slot * 0.62f) / 2
                grid(plot, colors, labels) { compactOrHidden(hide, (top * it).toLong(), currency) }
                for (d in 0 until heights.size) {
                    val middle = slot * d + slot / 2
                    val color = if (reading.place == null || reading.place == d) colors.ink else colors.chartMuted
                    column(middle - half, middle + half, plot.y(heights[d]), plot.bottom, color)
                }
                if (average > 0) reference(plot, plot.y(averageAt), colors.muted)
                with(labels) {
                    listOf(0, 9, 19, days - 1).filter { it < days }.distinct().forEach { d ->
                        write("${d + 1}", slot * d + slot / 2, plot.bottom + 4.dp.toPx(), align = Labels.Align.CENTER)
                    }
                    val day = reading.place
                    if (day != null) {
                        write("Day ${day + 1}: ${if (hide) "•••" else Money.format(shown.getOrElse(day) { 0 }, currency)}", 0f, 0f, strong)
                    } else {
                        write("Average ${compactOrHidden(hide, average, currency)} a day", 0f, 0f, quietStrong)
                    }
                }
            },
    )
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
    height: Dp = 180.dp,
) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val labels = rememberLabels()
    val top = niceCeil(flows.maxOfOrNull { max(it.incomeMinor, it.spentMinor) }?.toDouble() ?: 0.0)
    val income = rememberColumns(remember(flows, top) { flows.map { it.incomeMinor }.partsOf(top) })
    val spent = rememberColumns(remember(flows, top) { flows.map { it.spentMinor }.partsOf(top) })
    // The light slides from the month that was chosen to the next one.
    val lit by animateFloatAsState(selected.toFloat(), Motion.settle(), label = "month")
    val reading = rememberReading(flows.size)
    Spacer(
        modifier.fillMaxWidth().height(height)
            .semantics {
                contentDescription = if (hide) "Money in and out, month by month. $HIDDEN" else flows.joinToString(". ") {
                    "${monthShort(it.month)}: in ${Money.format(it.incomeMinor, currency)}, out ${Money.format(it.spentMinor, currency)}"
                }
            }
            .reads(reading) { x ->
                if (flows.isEmpty()) return@reads null
                (x / ((size.width - 40.dp.toPx() * labels.grown) / flows.size)).toInt().coerceIn(0, flows.size - 1).also(onSelect)
            }
            .drawBehind {
                if (flows.isEmpty()) return@drawBehind
                val plot = Plot(right = size.width - 40.dp.toPx() * labels.grown, top = 6.dp.toPx(), bottom = size.height - 20.dp.toPx() * labels.grown)
                val slot = plot.right / flows.size
                val bar = minOf(16.dp.toPx(), slot * 0.3f)
                val gap = 1.dp.toPx()
                grid(plot, colors, labels) { compactOrHidden(hide, (top * it).toLong(), currency) }
                flows.forEachIndexed { i, flow ->
                    val middle = slot * i + slot / 2
                    val alpha = lerp(0.32f, 1f, (1f - abs(i - lit)).coerceIn(0f, 1f))
                    column(middle - gap - bar, middle - gap, plot.y(income[i]), plot.bottom, colors.chartIncome.copy(alpha = alpha))
                    column(middle + gap, middle + gap + bar, plot.y(spent[i]), plot.bottom, colors.ink.copy(alpha = alpha))
                    with(labels) {
                        write(monthShort(flow.month), middle, plot.bottom + 4.dp.toPx(), if (i == selected) strongest else quiet, Labels.Align.CENTER)
                    }
                }
            },
    )
}

/** What a chart tells a screen reader instead of its figures. */
private const val HIDDEN = "Amounts are hidden."

/** An axis or tooltip figure, or dots while amounts are hidden. */
private fun compactOrHidden(hide: Boolean, minor: Long, currency: String): String = if (hide) "•••" else Money.compact(minor, currency)

fun monthShort(month: YearMonth): String = month.month.getDisplayName(JavaTextStyle.SHORT, Locale.ENGLISH)

/**
 * One series over several months as columns, the [chosen] one in ink and the others in grey, each with its value on it.
 * Without a choice that is the last (current) month. With [onPick] a tap on another month chooses that one. Below 0 more
 * came back than went out, which has no column but is told with a plus.
 */
@Composable
fun MonthBars(
    values: List<Pair<YearMonth, Long>>,
    currency: String,
    modifier: Modifier = Modifier,
    height: Dp = 140.dp,
    chosen: Int = values.lastIndex,
    onPick: ((Int) -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val labels = rememberLabels()
    val amounts = remember(values, currency) { values.map { (_, value) -> if (value < 0) "+" + Money.compact(-value, currency) else Money.compact(value, currency) } }
    val top = niceCeil((values.maxOfOrNull { it.second } ?: 0).toDouble() * 1.15)
    val heights = rememberColumns(remember(values, top) { values.map { it.second }.partsOf(top) })
    // The light slides from the month that was chosen to the next one.
    val lit by animateFloatAsState(chosen.toFloat(), Motion.settle(), label = "month")
    val reading = rememberReading(values.size)
    val picks by rememberUpdatedState(onPick)
    Spacer(
        modifier.fillMaxWidth().height(height)
            .semantics {
                contentDescription = if (hide) "Month by month. $HIDDEN" else values.joinToString(". ") { (month, value) ->
                    "${monthShort(month)}: " + if (value < 0) "${Money.format(-value, currency)} ahead" else Money.format(value, currency)
                }
                if (onPick != null) {
                    customActions = values.mapIndexed { i, (month, _) ->
                        CustomAccessibilityAction("Show ${monthShort(month)}") {
                            onPick(i)
                            true
                        }
                    }
                }
            }
            .then(
                if (onPick == null || values.isEmpty()) {
                    Modifier
                } else {
                    Modifier.reads(reading) { x -> (x / (size.width / values.size)).toInt().coerceIn(0, values.lastIndex).also { picks?.invoke(it) } }
                },
            )
            .drawBehind {
                if (values.isEmpty()) return@drawBehind
                val plot = Plot(right = size.width, top = 4.dp.toPx(), bottom = size.height - 20.dp.toPx() * labels.grown)
                val slot = plot.right / values.size
                val half = minOf(24.dp.toPx(), slot * 0.5f) / 2
                // All of them, as long as they don't run into each other: what a sentence under them adds up can be read off.
                val all = !hide && amounts.all { labels.widthOf(it) <= slot - 2.dp.toPx() }
                drawLine(colors.line, Offset(0f, plot.bottom), Offset(plot.right, plot.bottom), strokeWidth = 1.dp.toPx())
                values.forEachIndexed { i, (month, _) ->
                    val middle = slot * i + slot / 2
                    val y = plot.y(heights[i])
                    val color = when (val light = (1f - abs(i - lit)).coerceIn(0f, 1f)) {
                        0f -> colors.chartMuted
                        1f -> colors.ink
                        else -> lerp(colors.chartMuted, colors.ink, light)
                    }
                    column(middle - half, middle + half, y, plot.bottom, color)
                    with(labels) {
                        if (all || i == chosen) write(if (hide) "•••" else amounts[i], middle, y - 20.dp.toPx() * grown, if (i == chosen) strongest else quiet, Labels.Align.CENTER)
                        write(monthShort(month), middle, plot.bottom + 4.dp.toPx(), if (i == chosen) strongest else quiet, Labels.Align.CENTER)
                    }
                }
            },
    )
}

/** How a figure went, as a line from its lowest value at the bottom to its highest at the top, and where a finger is on it. */
@Stable
internal class Trend(
    /** Where each value is from left to right, from 0 to 1. Gaps have no place. */
    private val across: List<Float>,
    val line: MovingLine,
    val reading: Reading,
) {
    val size: Int get() = across.size

    /** How far from the left the value at [place] is, which may be between two. While there are none, that is the left itself. */
    fun at(place: Float): Float {
        if (across.isEmpty()) return 0f
        val left = place.toInt().coerceIn(0, across.lastIndex)
        return lerp(across[left], across[minOf(left + 1, across.lastIndex)], place - left)
    }

    /** Lets a finger read the line, whose end is [aside] from the right. */
    fun Modifier.reads(aside: Dp): Modifier = reads(reading) { x ->
        val right = size.width - aside.toPx()
        across.indices.minByOrNull { abs(across[it] * right - x) }
    }
}

/** [onRead] hears which of the [values] a finger is on, and null once it is lifted. Gaps (null) are skipped. */
@Composable
internal fun rememberTrend(values: List<Long?>, onRead: (Int?) -> Unit = {}): Trend {
    val points = remember(values) { values.withIndex().mapNotNull { (i, v) -> v?.let { i to it } } }
    val across = remember(values) { points.map { (i, _) -> i / max(1f, values.size - 1f) } }
    val heights = remember(values) { points.map { it.second }.partsOfRange() }
    return rememberTrend(values, across, heights) { place -> onRead(place?.let { points.getOrNull(it)?.first }) }
}

/** How high each of these stands between the lowest and the highest. Where they hardly differ they stay low: a few percent is no cliff. */
internal fun List<Long>.partsOfRange(): List<Float> {
    if (isEmpty()) return emptyList()
    val low = min()
    val span = maxOf(max() - low, maxOf(abs(max()), abs(low)) / 10, 1L).toDouble()
    return map { ((it - low) / span).toFloat() }
}

/** The same for [heights] that are already parts of a scale, from 0 to 1. Reading them starts afresh when the [key] changes. */
@Composable
internal fun rememberTrend(key: Any?, across: List<Float>, heights: List<Float>, onRead: (Int?) -> Unit): Trend {
    val line = rememberLine(across, heights)
    val reading = rememberReading(key)
    val hears by rememberUpdatedState(onRead)
    LaunchedEffect(reading) { snapshotFlow { reading.place }.collect { hears(it) } }
    return remember(across, line, reading) { Trend(across, line, reading) }
}

/**
 * A trend by itself, without axes, from one side to the other of where it stands. A finger drawn along it reads it:
 * [onRead] hears which of the [values] it is on, and null once it is lifted.
 */
@Composable
fun TrendLine(
    values: List<Long?>,
    color: Color,
    ground: Color,
    modifier: Modifier = Modifier,
    height: Dp = 96.dp,
    description: String? = null,
    onRead: ((Int?) -> Unit)? = null,
) {
    val trend = rememberTrend(values, onRead ?: {})
    val drawn by grownTo(1f)
    Spacer(
        modifier.fillMaxWidth().height(height)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .then(if (onRead != null) with(trend) { Modifier.reads(aside = 20.dp) } else Modifier)
            .drawWithCache {
                // The end keeps clear of the side, so that its dot is whole.
                val plot = Plot(right = size.width - 20.dp.toPx(), top = 10.dp.toPx(), bottom = size.height - 14.dp.toPx())
                val now = DrawnLine(trend.line.on(plot), size.height)
                val stroke = lineStroke()
                val tint = fadingTint(color, size.height)
                onDrawBehind {
                    if (now.curve.size < 2) return@onDrawBehind
                    with(now) { draw(drawn, color, ground, stroke, fades = tint) }
                    if (trend.reading.place != null) {
                        val x = plot.right * trend.at(trend.reading.at)
                        marker(x, 0f, size.height, color.copy(alpha = 0.4f))
                        dot(Offset(x, now.curve.at(x)), color, ground)
                    }
                }
            },
    )
}

/** The colour of a budget's bar: ink while it is on track, amber from 80% and red when it is over. */
@Composable
@ReadOnlyComposable
fun budgetColor(state: BudgetState): Color = AppTheme.colors.run {
    when (state) {
        BudgetState.ON_TRACK -> ink
        BudgetState.WATCH -> warning
        BudgetState.OVER -> bad
    }
}

/** A thin bar for ranked lists, whose length compares a row with the others. With [track], the full length shows behind it, for a part of a whole. */
@Composable
fun RankBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = AppTheme.colors.ink,
    height: Dp = 8.dp,
    track: Boolean = false,
) {
    val rest = softColor()
    val part by grownTo(fraction.coerceIn(0f, 1f))
    Spacer(
        modifier.fillMaxWidth().height(height).drawBehind {
            val round = CornerRadius(size.height / 2)
            if (track) drawRoundRect(rest, cornerRadius = round)
            if (part > 0f) drawRoundRect(color, size = Size(maxOf(size.width * part, size.height), size.height), cornerRadius = round)
        },
    )
}

/**
 * A month's budget as one thick bar, filled up to what is used of it. The mark over it is where the month is [today], as
 * a part of it: a bar that has run ahead of its mark is plain to see. Null leaves the mark out.
 */
@Composable
fun BudgetBar(used: Double, state: BudgetState, today: Float?, modifier: Modifier = Modifier, height: Dp = 26.dp) {
    val colors = AppTheme.colors
    val fill = budgetColor(state)
    val labels = rememberLabels()
    val part by grownTo(used.coerceIn(0.0, 1.0).toFloat())
    val above = if (today == null) 0.dp else 18.dp * labels.grown
    Spacer(
        modifier.fillMaxWidth().height(height + above).drawBehind {
            val top = above.toPx()
            val round = CornerRadius(9.dp.toPx())
            val bar = Path().apply { addRoundRect(RoundRect(Rect(0f, top, size.width, size.height), round)) }
            val end = size.width * part
            drawPath(bar, colors.boxDeep)
            clipPath(bar) { drawRoundRect(fill, Offset(0f, top), Size(end, size.height - top), CornerRadius(3.dp.toPx())) }
            if (today == null) return@drawBehind
            val x = (size.width * today).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx())
            val thick = 2.dp.toPx()
            drawLine(colors.ink, Offset(x, top - 5.dp.toPx()), Offset(x, top), thick)
            drawLine(if (x < end) colors.page else colors.ink, Offset(x, top), Offset(x, size.height), thick)
            with(labels) { write("Today", x, 0f, align = Labels.Align.CENTER) }
        },
    )
}

/** Parts of a whole side by side in one thick bar, each as long as its share, a gap between them. */
@Composable
fun ShareBar(shares: List<Pair<Color, Long>>, description: String, modifier: Modifier = Modifier, height: Dp = 26.dp) {
    val total = shares.sumOf { it.second }.coerceAtLeast(1).toDouble()
    val parts = List(shares.size) { i -> grownTo((shares[i].second / total).toFloat()) }
    Spacer(
        modifier.fillMaxWidth().height(height).semantics { contentDescription = description }.drawBehind {
            val gap = 3.dp.toPx()
            val room = size.width - gap * (shares.size - 1)
            // Even the smallest share stays visible, at the cost of the others.
            val widths = parts.map { maxOf(5.dp.toPx(), room * it.value) }
            val fit = minOf(1f, room / widths.sum())
            val round = CornerRadius(9.dp.toPx())
            val small = CornerRadius(3.dp.toPx())
            var x = 0f
            shares.forEachIndexed { i, (color, _) ->
                val width = widths[i] * fit
                val left = if (i == 0) round else small
                val right = if (i == shares.lastIndex) round else small
                val box = RoundRect(Rect(x, 0f, x + width, size.height), topLeft = left, bottomLeft = left, topRight = right, bottomRight = right)
                drawPath(Path().apply { addRoundRect(box) }, color)
                x += width + gap
            }
        },
    )
}
