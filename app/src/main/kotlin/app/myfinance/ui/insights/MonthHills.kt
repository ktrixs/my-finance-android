package app.myfinance.ui.insights

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.myfinance.insights.MonthSummary
import app.myfinance.ui.components.Labels
import app.myfinance.ui.components.MovingLine
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.Plot
import app.myfinance.ui.components.lineStroke
import app.myfinance.ui.components.partsOf
import app.myfinance.ui.components.reference
import app.myfinance.ui.components.rememberLine
import app.myfinance.ui.components.rememberTrend
import app.myfinance.ui.land.DAY_SUN
import app.myfinance.ui.land.Ridge
import app.myfinance.ui.land.Scenery
import app.myfinance.ui.land.Standing
import app.myfinance.ui.land.SunAt
import app.myfinance.ui.land.SunLine
import app.myfinance.ui.land.TODAY_ASIDE
import app.myfinance.ui.land.UNDER_WORDS
import app.myfinance.ui.land.addedUp
import app.myfinance.ui.land.drawDay
import app.myfinance.ui.land.drawMonthDays
import app.myfinance.ui.land.monthDaysRoom
import app.myfinance.ui.land.rememberSunLine
import app.myfinance.ui.land.zigzags
import app.myfinance.ui.theme.AppColors

/** What was spent by the end of each day of a month and of the one before, both from nothing before the first. */
@Stable
internal class Months(
    val soFar: List<Long>,
    val before: List<Long>,
    val days: Int,
    val isOver: Boolean,
    val now: SunLine,
    val last: MovingLine,
    /** Where on their scale the budget is, and what it is called. */
    val budget: Float?,
    val budgetName: String,
)

/** [onRead] hears which day a finger is on, and null once it is lifted. */
@Composable
internal fun rememberMonths(summary: MonthSummary?, budgetMinor: Long?, budgetName: String, onRead: (Int?) -> Unit): Months {
    val days = summary?.daysInMonth ?: 1
    val soFar = remember(summary) { summary?.dailySpent?.take(summary.daysElapsed)?.addedUp().orEmpty() }
    // A longer month's last days have no place beside a shorter month's.
    val before = remember(summary) { summary?.previousDailySpent?.take(days)?.addedUp().orEmpty() }
    val top = maxOf(soFar.maxOrNull() ?: 0, before.maxOrNull() ?: 0, budgetMinor ?: 0, 1).toDouble()
    fun across(count: Int) = List(count) { it / days.toFloat() }
    val trend = rememberTrend(
        summary,
        remember(soFar, days) { across(soFar.size) },
        remember(soFar, top) { soFar.partsOf(top) },
        // The place before the first day is nobody's day.
        onRead = { onRead(it?.coerceAtLeast(1)) },
    )
    val last = rememberLine(remember(before, days) { across(before.size) }, remember(before, top) { before.partsOf(top) })
    val now = rememberSunLine(trend)
    return Months(soFar, before, days, isOver = summary?.isCurrent == false, now, last, budgetMinor?.takeIf { it > 0 }?.let { (it / top).toFloat() }, budgetName)
}

/**
 * A month's spending, added up day by day, as a hill that ends where the month is now. The sun stands there, between this
 * hill and the one of the month before. The budget is a dashed line across the sky.
 */
internal class MonthHills(density: Density, private val size: Size, top: Float, private val months: Months, private val colors: AppColors, private val labels: Labels) :
    Scenery, Density by density {
    private val room = monthDaysRoom(labels)
    private val plot = Plot(right = size.width - TODAY_ASIDE.toPx(), top = top + UNDER_WORDS.toPx(), bottom = size.height - room - 6.dp.toPx())
    private val stroke = lineStroke()
    private val past = size.width + stroke.width
    private val edge = if (months.now.known) months.now.trend.line.ridge(plot, end = if (months.isOver) past else plot.right * months.now.end) else level()
    private val now = Hill(edge, colors.land.months.near, colors.land.months.nearPrint)
    private val before = Hill(if (months.before.size > 1) months.last.ridge(plot, end = past) else level(), colors.land.months.far, colors.land.months.farPrint)
    private val line = edge.line()
    private val hem = zigzags(size.width, wave = 52.dp.toPx(), rise = 13.dp.toPx(), shift = 0f, top = size.height - room - 16.dp.toPx())
    private val page = hem.ground(size.height)

    private fun level() = Ridge(floatArrayOf(0f, past), floatArrayOf(plot.bottom, plot.bottom))

    /** What a hill is drawn from. Its bands are drawn over again as far down as the ground of the page. */
    private inner class Hill(edge: Ridge, val paper: Color, val ink: Color) {
        val ground: Path = edge.ground(size.height)
        val band: Path = edge.band(BAND.toPx())
    }

    private fun DrawScope.draw(hill: Hill) {
        drawPath(hill.ground, hill.paper)
        repeat(BANDS) { translate(top = 2 * BAND.toPx() * it) { drawPath(hill.band, hill.ink) } }
    }

    /** The sun comes from the first day the first time, with this month's hill behind it. */
    private fun at(come: Float = months.now.come): Offset = if (months.now.known) (plot.right * months.now.sun * come).let { Offset(it, edge.at(it)) } else Offset(0f, plot.bottom)

    override fun standing() = Standing(SunAt(at(come = 1f), DAY_SUN.toPx()), hem)

    override fun DrawScope.sun() = SunAt(at(), DAY_SUN.toPx())

    override fun DrawScope.behind() {
        months.budget?.let { budget ->
            val y = plot.y(budget)
            val ink = colors.land.ink.copy(alpha = 0.7f)
            reference(Plot(size.width, plot.top, plot.bottom), y, ink)
            with(labels) { write(months.budgetName, PageEdge.toPx(), y - 19.dp.toPx() * grown, strong.copy(color = colors.land.ink)) }
        }
        scale(1f, months.now.come, Offset(0f, plot.bottom)) { draw(before) }
    }

    override fun DrawScope.hills() {
        // The app can open on this page, which is then drawn before there is a month to show.
        if (months.now.known) {
            clipRect(right = if (months.now.come == 1f) past else plot.right * months.now.end * months.now.come) {
                draw(now)
                drawPath(line, colors.land.ink, style = stroke)
            }
        }
        drawPath(page, colors.page)
        if (months.now.known) {
            drawDay(at(), colors.land.ink)
            drawMonthDays(labels, months.days, plot.right)
        }
    }

    companion object {
        val HIGH = 220.dp
        private val BAND = 11.dp
        private const val BANDS = 8
    }
}
