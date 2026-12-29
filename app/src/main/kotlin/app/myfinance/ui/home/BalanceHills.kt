package app.myfinance.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.myfinance.ui.components.Labels
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.Plot
import app.myfinance.ui.components.lineStroke
import app.myfinance.ui.land.DAY_SUN
import app.myfinance.ui.land.RISEN_ASIDE
import app.myfinance.ui.land.RISEN_UNDER
import app.myfinance.ui.land.Ridge
import app.myfinance.ui.land.Scenery
import app.myfinance.ui.land.Standing
import app.myfinance.ui.land.SunAt
import app.myfinance.ui.land.SunLine
import app.myfinance.ui.land.SunRise
import app.myfinance.ui.land.TODAY_ASIDE
import app.myfinance.ui.land.UNDER_WORDS
import app.myfinance.ui.land.drawDay
import app.myfinance.ui.land.zigzags
import app.myfinance.ui.theme.AppColors

/**
 * Your balance over the last days as the hill that Home stands on, in the colour of the page, from [top] down. The [first] of
 * the days and today are written under it. Until it is known there are plain hills like those that the app opens on, which
 * then turn into it.
 */
internal class BalanceHills(
    density: Density,
    private val size: Size,
    top: Float,
    private val days: SunLine,
    private val first: String,
    private val colors: AppColors,
    private val labels: Labels,
    private val rise: SunRise,
) : Scenery, Density by density {
    private val plot = Plot(right = size.width - TODAY_ASIDE.toPx(), top = top + UNDER_WORDS.toPx(), bottom = size.height - 46.dp.toPx())
    private val plain = zigzags(size.width, wave = 210.dp.toPx(), rise = 42.dp.toPx(), shift = 100.dp.toPx(), top = plot.top + 4.dp.toPx())
    private val far = zigzags(size.width, wave = 170.dp.toPx(), rise = 60.dp.toPx(), shift = 32.dp.toPx(), top = plot.top + 6.dp.toPx())
    private val farGround = far.ground(size.height)
    private val farBand = far.band(BAND.toPx())
    private val stroke = lineStroke()

    /** Once it is all there, which is most of the time. */
    private val whole = Drawn(if (days.known) days.trend.line.ridge(plot, end = size.width + stroke.width) else plain)

    private inner class Drawn(val edge: Ridge) {
        val line = edge.line()
        val ground = edge.ground(size.height)
        val band = edge.band(BAND.toPx())
    }

    private fun now() = if (days.come == 1f || !days.known) whole else Drawn(plain.towards(whole.edge, days.come))

    private fun sunOn(edge: Ridge): Offset = (plot.right * if (days.known) days.sun else 1f).let { Offset(it, edge.at(it)) }

    private val risen = Offset(size.width - RISEN_ASIDE.toPx(), top + RISEN_UNDER.toPx())

    private fun sunOver(edge: Ridge) = rise.raised(SunAt(sunOn(edge), DAY_SUN.toPx()), to = risen)

    override fun standing() = Standing(sunOver(whole.edge), whole.edge)

    override fun DrawScope.sun() = sunOver(now().edge)

    /** Being further away, it doesn't go down as far as the rest when the land is drawn down. */
    override fun DrawScope.behind() = translate(top = -FAR_LAGS * rise.pull.down) {
        drawPath(farGround, colors.land.hills.far)
        repeat(FAR_BANDS) { translate(top = 2 * BAND.toPx() * it) { drawPath(farBand, colors.land.hills.farPrint) } }
    }

    override fun DrawScope.hills() {
        val now = now()
        drawPath(now.ground, colors.page)
        // Fainter with each, so that none of them is left at the bottom, where the page begins.
        repeat(BANDS) { translate(top = 2 * BAND.toPx() * it) { drawPath(now.band, colors.print, alpha = 1f - it / BANDS.toFloat()) } }
        if (!days.known) return
        drawPath(now.line, colors.ink, alpha = days.come, style = stroke)
        drawDay(sunOn(now.edge), colors.ink)
        with(labels) {
            val under = size.height - 21.dp.toPx() * grown
            write(first, PageEdge.toPx(), under)
            write("Today", plot.right, under, strongest, Labels.Align.CENTER)
        }
    }

    companion object {
        val HIGH = 124.dp
        private val BAND = 10.dp
        private const val BANDS = 3
        private const val FAR_BANDS = 3
        private const val FAR_LAGS = 0.25f
    }
}
