package app.myfinance.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.ui.theme.AppTheme
import kotlin.math.PI
import kotlin.math.sin

// The app's logo: an M of three zigzag bands in the colours of the flag of Rwanda, always on white. Its measures are those of
// the icon's tile of 72 by 72 and stand in tools/draw_logo.py as well, which writes the pictures that Android shows of it.

/** The logo on its white tile, as the app's icon has it. On a page that is white too a line goes around it. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    val line = if (AppTheme.colors.dark) Color.Transparent else AppTheme.colors.line
    Spacer(
        modifier.size(size).clip(TileShape).background(Color.White).border(1.dp, line, TileShape).drawWithCache {
            val bands = LogoBands()
            onDrawBehind { bands.run { draw(center, this@drawWithCache.size.width / 2) } }
        },
    )
}

/** The three bands of the logo. They are a flag as well: a gust of wind can go through them. */
internal class LogoBands {
    private val shapes = List(FLAG.size) { Path() }
    private var drawn = Float.NaN to Float.NaN

    /**
     * Draws them on a tile, or a round one, that goes [half] to each side of its [middle]. [gust] is how far a gust has come
     * through them, from left to right: at 0 and at 1 they are at rest. With a [hop] they jump up, the first one furthest.
     */
    fun DrawScope.draw(middle: Offset, half: Float, gust: Float = 0f, hop: Float = 0f) {
        if (half <= 0f) return
        if (drawn != gust to hop) shapes.forEachIndexed { i, shape -> shape.isBand(i, gust, hop) }
        drawn = gust to hop
        val unit = half / HALF
        withTransform({
            translate(middle.x, middle.y)
            scale(unit, unit, Offset.Zero)
        }) { shapes.forEachIndexed { i, shape -> drawPath(shape, FLAG[i]) } }
    }

    private fun Path.isBand(i: Int, gust: Float, hop: Float) {
        rewind()
        fun edge(corner: Int, under: Float) {
            val peak = TOP - HALF + i * STEP + if (corner % 2 == 0) RISE else 0f
            val y = peak + under - (blown(gust, corner / 4f, i) + (FLAG.size - i) * HOP * hop)
            val x = (corner - 2) * ASIDE
            if (corner == 0 && under == 0f) moveTo(x, y) else lineTo(x, y)
        }
        for (corner in 0..4) edge(corner, under = 0f)
        for (corner in 4 downTo 0) edge(corner, under = THICK)
        close()
    }

    /** How far up a corner is blown that is so far [across] the flag: the further from its pole the more, and the later. */
    private fun blown(gust: Float, across: Float, i: Int): Float {
        val here = (gust * (1f + LATER) - LATER * (0.8f * across + 0.1f * i)).coerceIn(0f, 1f)
        return BLOWN * (0.45f + 0.55f * across) * sin(here * 2 * PI.toFloat()) * sin(here * PI.toFloat())
    }

    private companion object {
        /** How much longer a gust takes to the last corner. */
        const val LATER = 0.7f
        const val BLOWN = 4.2f
        const val HOP = 2.1f
    }
}

/** The colours of the flag as its law has them, from the top down: Pantone 299 C, RAL 1023 and RAL 6029. */
internal val FLAG = listOf(Color(0xFF00A1DE), Color(0xFFFAD201), Color(0xFF20603D))

/** Half of the tile. The bands: how wide a slope of theirs is, how high, how thick they are, how far apart, and where the first begins. */
private const val HALF = 36f
private const val ASIDE = 11.7f
private const val RISE = 13.2f
private const val THICK = 9.3f
private const val STEP = 11.7f
private const val TOP = 12.45f
