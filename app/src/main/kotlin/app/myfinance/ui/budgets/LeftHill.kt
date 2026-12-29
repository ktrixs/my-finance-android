package app.myfinance.ui.budgets

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.myfinance.ui.components.Labels
import app.myfinance.ui.components.Plot
import app.myfinance.ui.components.dotted
import app.myfinance.ui.components.lineStroke
import app.myfinance.ui.land.DAY_SUN
import app.myfinance.ui.land.Ridge
import app.myfinance.ui.land.Scenery
import app.myfinance.ui.land.Standing
import app.myfinance.ui.land.SunAt
import app.myfinance.ui.land.SunLine
import app.myfinance.ui.land.TODAY_ASIDE
import app.myfinance.ui.land.UNDER_WORDS
import app.myfinance.ui.land.drawDay
import app.myfinance.ui.land.drawMonthDays
import app.myfinance.ui.land.lineOf
import app.myfinance.ui.land.monthDaysRoom
import app.myfinance.ui.theme.AppColors

/**
 * What is left of a month's budget, going downhill from all of it before the first day to what there is today, and from
 * there straight on to nothing on the last. The dots are the way it would go with as much spent on every day.
 */
internal class LeftHill(density: Density, private val size: Size, top: Float, private val left: SunLine, private val days: Int, private val colors: AppColors, private val labels: Labels) :
    Scenery, Density by density {
    private val plot = Plot(right = size.width - TODAY_ASIDE.toPx(), top = top + UNDER_WORDS.toPx(), bottom = size.height - monthDaysRoom(labels))
    private val stroke = lineStroke()
    private val dots = dotted()
    private val even = lineOf(0f, plot.top, plot.right, plot.bottom, closed = false)
    private val edge: Ridge = if (left.known) left.trend.line.ridge(plot, end = plot.right * left.end) else Ridge(floatArrayOf(0f, plot.right), floatArrayOf(plot.top, plot.bottom))
    private val line = edge.line()

    /** With the way that is still to go. */
    private val whole = edge.goingOn(plot.right to plot.bottom, size.width + stroke.width to plot.bottom)
    private val ground = whole.ground(size.height)
    private val band = whole.band(BAND.toPx())

    private fun at(come: Float = left.come): Offset = (if (left.known) plot.right * left.sun * come else 0f).let { Offset(it, edge.at(it)) }

    override fun standing() = Standing(SunAt(at(come = 1f), DAY_SUN.toPx()), whole)

    override fun DrawScope.sun() = SunAt(at(), DAY_SUN.toPx())

    override fun DrawScope.hills() {
        drawPath(ground, colors.page)
        repeat(BANDS) { translate(top = 2 * BAND.toPx() * it) { drawPath(band, colors.print, alpha = 1f - it / BANDS.toFloat()) } }
        // What falls below nothing is the page again, for the days to stand on.
        drawRect(colors.page, Offset(0f, plot.bottom), Size(size.width, size.height - plot.bottom))
        drawPath(even, colors.ink, alpha = 0.45f, style = dots)
        if (left.known) {
            clipRect(right = if (left.come == 1f) size.width else plot.right * left.end * left.come) { drawPath(line, colors.ink, style = stroke) }
            drawDay(at(), colors.ink)
            drawMonthDays(labels, days, plot.right)
        }
    }

    companion object {
        val HIGH = 206.dp
        private val BAND = 11.dp
        private const val BANDS = 5
    }
}
