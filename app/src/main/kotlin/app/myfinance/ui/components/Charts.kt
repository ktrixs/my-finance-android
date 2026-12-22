package app.myfinance.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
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
 * Spending added up day by day this month (the accent line) against last month (grey), with the budget as a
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
    height: Dp = 168.dp,
    /** What the budget line is called on the chart. */
    budgetLabel: String = "Budget",
) {
    val colors = AppTheme.colors
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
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
            .reads(reading) { x -> (x / (size.width - 44.dp.toPx()) * (days - 1)).roundToInt().coerceIn(0, days - 1) }
            .drawWithCache {
                val plot = Plot(right = size.width - 44.dp.toPx(), top = 8.dp.toPx(), bottom = size.height - 20.dp.toPx())
                val now = DrawnLine(line.on(plot), plot.bottom)
                val then = context.on(plot)
                val thenPath = then.path()
                val fill = fillUnder(colors.chart, plot)
                val stroke = lineStroke()
                onDrawBehind {
                    grid(plot, colors, labels) { compactOrHidden(hide, (top * it).toLong(), currency) }
                    with(labels) {
                        listOf(0, days / 2, days - 1).distinct().forEach { d ->
                            write("${d + 1}", plot.right * d / max(1, days - 1), plot.bottom + 4.dp.toPx(), align = Labels.Align.CENTER)
                        }
                        if (budgetMinor != null && budgetMinor > 0) {
                            val y = plot.y(budget)
                            reference(plot, y, muted)
                            write(budgetLabel, 2.dp.toPx(), y - 16.dp.toPx(), quietStrong)
                        }
                    }
                    if (then.size > 1) drawPath(thenPath, colors.chartMuted, style = stroke)
                    with(now) { draw(drawn, colors.chart, fill, colors.card, stroke) }
                    reading.place?.let { day ->
                        val x = plot.right * reading.at / max(1, days - 1)
                        drawLine(colors.axis, Offset(x, plot.top), Offset(x, plot.bottom), strokeWidth = 1.dp.toPx())
                        val value = soFar.getOrNull(day)
                        val last = before.getOrNull(day)
                        if (value != null) dot(Offset(x, now.curve.at(x)), colors.chart, colors.card)
                        if (last != null) dot(Offset(x, then.at(x)), colors.chartMuted, colors.card)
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
 * Savings growing towards a goal over the years (the accent line), against what was put in without the growth
 * (grey), with the goal as a dashed line and a dot where the savings reach it. Tap a year, or draw a finger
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
    height: Dp = 168.dp,
) {
    val colors = AppTheme.colors
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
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
                val at = (x / (size.width - 44.dp.toPx()) * end).coerceIn(0.0, end.coerceAtLeast(0.0))
                path.indices.minByOrNull { abs(path[it].years - at) }
            }
            .drawWithCache {
                val plot = Plot(right = size.width - 44.dp.toPx(), top = 14.dp.toPx(), bottom = size.height - 20.dp.toPx())
                val line = DrawnLine(savings.on(plot), plot.bottom)
                val context = putIn.on(plot)
                val contextPath = context.path()
                val fill = fillUnder(colors.chart, plot)
                val stroke = lineStroke()
                onDrawBehind {
                    if (path.size < 2) return@onDrawBehind
                    grid(plot, colors, labels) { compactOrHidden(hide, (top * it).toLong(), currency) }
                    with(labels) {
                        // The first year, the middle one and the last, once each: a short path has fewer.
                        listOf(0f, 0.5f, 1f).map { yearIn(end * it) to plot.right * it }.distinctBy { it.first }.forEach { (year, x) ->
                            write("$year", x, plot.bottom + 4.dp.toPx(), align = Labels.Align.CENTER)
                        }
                        val y = plot.y(goal)
                        reference(plot, y, muted)
                        write("Goal", 2.dp.toPx(), y - 16.dp.toPx(), quietStrong)
                    }
                    if (grows) drawPath(contextPath, colors.chartMuted, style = stroke)
                    with(line) { draw(drawn, colors.chart, fill, colors.card, stroke) }
                    reading.place?.let { place ->
                        val point = path.getOrNull(place) ?: return@let
                        val left = reading.at.toInt().coerceIn(0, path.lastIndex)
                        val x = plot.right * lerp(across[left], across[minOf(left + 1, path.lastIndex)], reading.at - left)
                        drawLine(colors.axis, Offset(x, plot.top), Offset(x, plot.bottom), strokeWidth = 1.dp.toPx())
                        if (grows) dot(Offset(x, context.at(x)), colors.chartMuted, colors.card)
                        dot(Offset(x, line.curve.at(x)), colors.chart, colors.card)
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

/** Spending per day as columns, with the daily average as a dashed line. Tap a column, or draw a finger along them, to read a day. */
@Composable
fun DailyBars(daily: List<Long>, daysElapsed: Int, currency: String, modifier: Modifier = Modifier, height: Dp = 140.dp) {
    val colors = AppTheme.colors
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val hide = LocalHideAmounts.current
    val labels = rememberLabels()
    val days = daily.size.coerceAtLeast(1)
    val shown = remember(daily, daysElapsed) { daily.take(daysElapsed) }
    val average = if (shown.isEmpty()) 0L else shown.sum() / shown.size
    val top = niceCeil((shown.maxOrNull() ?: 0).toDouble())
    val heights = rememberColumns(remember(shown, top) { shown.partsOf(top) })
    val averageAt by animateFloatAsState((average / top).toFloat(), Motion.draw(), label = "average")
    val reading = rememberReading(daily)
    Spacer(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = "Spending per day. " + if (hide) HIDDEN else "Average ${Money.format(average, currency)} a day." }
            .reads(reading) { x ->
                val day = (x / ((size.width - 40.dp.toPx()) / days)).toInt().coerceIn(0, days - 1)
                day.takeIf { it < daysElapsed }
            }
            .drawBehind {
                val plot = Plot(right = size.width - 40.dp.toPx(), top = 22.dp.toPx(), bottom = size.height - 20.dp.toPx())
                val slot = plot.right / days
                val half = minOf(24.dp.toPx(), slot * 0.62f) / 2
                grid(plot, colors, labels) { compactOrHidden(hide, (top * it).toLong(), currency) }
                for (d in 0 until heights.size) {
                    val middle = slot * d + slot / 2
                    val color = if (reading.place == null || reading.place == d) colors.chart else colors.chart.copy(alpha = 0.35f)
                    column(middle - half, middle + half, plot.y(heights[d]), plot.bottom, color)
                }
                if (average > 0) reference(plot, plot.y(averageAt), muted)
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
    height: Dp = 160.dp,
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
                (x / ((size.width - 40.dp.toPx()) / flows.size)).toInt().coerceIn(0, flows.size - 1).also(onSelect)
            }
            .drawBehind {
                if (flows.isEmpty()) return@drawBehind
                val plot = Plot(right = size.width - 40.dp.toPx(), top = 6.dp.toPx(), bottom = size.height - 20.dp.toPx())
                val slot = plot.right / flows.size
                val bar = minOf(16.dp.toPx(), slot * 0.3f)
                val gap = 1.dp.toPx()
                grid(plot, colors, labels) { compactOrHidden(hide, (top * it).toLong(), currency) }
                flows.forEachIndexed { i, flow ->
                    val middle = slot * i + slot / 2
                    val alpha = lerp(0.45f, 1f, (1f - abs(i - lit)).coerceIn(0f, 1f))
                    column(middle - gap - bar, middle - gap, plot.y(income[i]), plot.bottom, colors.chartIncome.copy(alpha = alpha))
                    column(middle + gap, middle + gap + bar, plot.y(spent[i]), plot.bottom, colors.chartSpending.copy(alpha = alpha))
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
 * One series over several months as columns, the last (current) month in the accent colour and the
 * others in grey, with the current value on its column.
 */
@Composable
fun MonthBars(values: List<Pair<YearMonth, Long>>, currency: String, modifier: Modifier = Modifier, height: Dp = 140.dp) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val labels = rememberLabels()
    val top = niceCeil((values.maxOfOrNull { it.second } ?: 0).toDouble() * 1.15)
    val heights = rememberColumns(remember(values, top) { values.map { it.second }.partsOf(top) })
    Spacer(
        modifier.fillMaxWidth().height(height)
            .semantics {
                contentDescription = if (hide) "Month by month. $HIDDEN" else values.joinToString(". ") { "${monthShort(it.first)}: ${Money.format(it.second, currency)}" }
            }
            .drawBehind {
                if (values.isEmpty()) return@drawBehind
                val plot = Plot(right = size.width, top = 4.dp.toPx(), bottom = size.height - 20.dp.toPx())
                val slot = plot.right / values.size
                val half = minOf(24.dp.toPx(), slot * 0.5f) / 2
                drawLine(colors.axis, Offset(0f, plot.bottom), Offset(plot.right, plot.bottom), strokeWidth = 1.dp.toPx())
                values.forEachIndexed { i, (month, value) ->
                    val middle = slot * i + slot / 2
                    val last = i == values.lastIndex
                    val y = plot.y(heights[i])
                    column(middle - half, middle + half, y, plot.bottom, if (last) colors.chart else colors.chartMuted)
                    with(labels) {
                        if (last && value > 0) write(compactOrHidden(hide, value, currency), middle, y - 18.dp.toPx(), strongest, Labels.Align.CENTER)
                        write(monthShort(month), middle, plot.bottom + 4.dp.toPx(), if (last) strongest else quiet, Labels.Align.CENTER)
                    }
                }
            },
    )
}

/** A small trend line without axes, for the balance card. Gaps (null) are skipped. */
@Composable
fun Sparkline(values: List<Long?>, color: Color, modifier: Modifier = Modifier, height: Dp = 56.dp) {
    val points = remember(values) { values.withIndex().mapNotNull { (i, v) -> v?.let { i to it } } }
    val across = remember(values) { points.map { (i, _) -> i / max(1f, values.size - 1f) } }
    val heights = remember(values) {
        val low = points.minOfOrNull { it.second } ?: 0
        val span = ((points.maxOfOrNull { it.second } ?: 0) - low).coerceAtLeast(1).toDouble()
        points.map { (_, v) -> ((v - low) / span).toFloat() }
    }
    val line = rememberLine(across, heights)
    val drawn by grownTo(1f)
    Spacer(
        modifier.fillMaxWidth().height(height).drawWithCache {
            val plot = Plot(right = size.width, top = 6.dp.toPx(), bottom = size.height - 6.dp.toPx())
            val now = DrawnLine(line.on(plot), size.height)
            val fill = fillUnder(color, Plot(size.width, 0f, size.height), strength = 0.22f)
            val stroke = lineStroke()
            onDrawBehind { if (now.curve.size >= 2) with(now) { draw(drawn, color, fill, color.copy(alpha = 0.3f), stroke) } }
        },
    )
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
    val part by grownTo(used.coerceIn(0.0, 1.0).toFloat())
    Spacer(
        modifier.fillMaxWidth().height(height).clip(CircleShape).drawBehind {
            drawRect(fill.copy(alpha = 0.16f))
            if (part > 0f) drawRoundRect(fill, size = Size(maxOf(size.width * part, size.height), size.height), cornerRadius = CornerRadius(size.height / 2))
        },
    )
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
    val part by grownTo(fraction.coerceIn(0f, 1f))
    Spacer(
        modifier.fillMaxWidth().height(height).then(if (track) Modifier.clip(CircleShape) else Modifier).drawBehind {
            if (track) drawRect(color.copy(alpha = 0.16f))
            val width = (size.width * part).coerceAtLeast(if (fraction > 0f) 2.dp.toPx() else 0f)
            if (width <= 0f) return@drawBehind
            val round = CornerRadius(minOf(size.height / 2, width))
            drawPath(Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, width, size.height), topRight = round, bottomRight = round)) }, color)
        },
    )
}

/** Parts of a whole side by side in one bar, each as long as its share; a 2dp gap keeps them apart. */
@Composable
fun ShareBar(shares: List<Pair<Color, Long>>, description: String, modifier: Modifier = Modifier, height: Dp = 12.dp) {
    val total = shares.sumOf { it.second }.coerceAtLeast(1).toDouble()
    val parts = List(shares.size) { i -> grownTo((shares[i].second / total).toFloat()) }
    Spacer(
        modifier.fillMaxWidth().height(height).semantics { contentDescription = description }.drawBehind {
            val gap = 2.dp.toPx()
            val room = size.width - gap * (shares.size - 1)
            // Even the smallest share stays visible, at the cost of the others.
            val widths = parts.map { maxOf(3.dp.toPx(), room * it.value) }
            val fit = minOf(1f, room / widths.sum())
            val round = CornerRadius(size.height / 2)
            var x = 0f
            shares.forEachIndexed { i, (color, _) ->
                val width = widths[i] * fit
                val left = if (i == 0) round else CornerRadius.Zero
                val right = if (i == shares.lastIndex) round else CornerRadius.Zero
                val box = RoundRect(Rect(x, 0f, x + width, size.height), topLeft = left, bottomLeft = left, topRight = right, bottomRight = right)
                drawPath(Path().apply { addRoundRect(box) }, color)
                x += width + gap
            }
        },
    )
}
