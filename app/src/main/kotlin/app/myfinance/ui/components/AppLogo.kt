package app.myfinance.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import app.myfinance.ui.theme.AppTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// The app's logo: a note folded into an M, with the sun coming up behind it. Its measures are those of the icon's tile of 72
// by 72 and stand in tools/draw_logo.py as well, which writes the pictures that Android shows of it.

/** What the logo is made of by day or at night: the sky of its tile with the rays in it, and the note's sides in the light and in the shade. */
@Immutable
internal class LogoColors(val sky: Color, val ray: Color, val light: Color, val shade: Color)

private val Day = LogoColors(Color(0xFF4FA6F8), Color(0xFF63B1FB), Color.White, Color(0xFF15305C))
private val Night = LogoColors(Color(0xFF0D1F3E), Color(0xFF132A50), Color.White, Color(0xFF74A5E0))

internal fun logoColors(dark: Boolean): LogoColors = if (dark) Night else Day

/** The logo on its tile, as the app's icon has it: with the app by day or at night. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    val colors = logoColors(AppTheme.colors.dark)
    val sun = AppTheme.colors.land.sun
    Spacer(
        modifier.size(size).clip(TileShape).drawWithCache {
            val unit = this.size.width / TILE
            val middle = Offset(TILE / 2 * unit, SUN_DOWN * unit)
            val note = FoldedNote(colors)
            val half = PI.toFloat() / TILE_RAYS
            val ray = Path().apply {
                lineTo(this@drawWithCache.size.width * 2, 0f)
                lineTo(this@drawWithCache.size.width * 2 * cos(half), this@drawWithCache.size.width * 2 * sin(half))
                close()
            }
            onDrawBehind {
                drawRect(colors.sky)
                repeat(TILE_RAYS) { i ->
                    withTransform({
                        translate(middle.x, middle.y)
                        rotate((i + TILE_RAYS_TURNED) * 360f / TILE_RAYS, Offset.Zero)
                    }) { drawPath(ray, colors.ray) }
                }
                drawCircle(sun, LOGO_SUN * unit, middle)
                note.run { draw(middle, LOGO_SUN * unit) }
            }
        },
    )
}

/** The note of the logo, which stands folded in front of the sun. */
internal class FoldedNote(private val colors: LogoColors) {
    private val sides = List(4) { Path() }
    private var folded = Float.NaN

    /** From the middle of the note to the folds beside it, for the way it is folded now. */
    private var apart = 0f

    /**
     * Draws it before a sun at [sun] that goes [radius] out. It is as in the logo when it is folded by 1. With less of a
     * [fold] it is wider and flatter, down to a plain note at 0, and with more its sides are pushed closer together.
     */
    fun DrawScope.draw(sun: Offset, radius: Float, fold: Float = 1f, alpha: Float = 1f) {
        if (alpha <= 0f) return
        if (fold != folded) folds(fold.coerceIn(0f, TIGHTEST))
        folded = fold
        val unit = radius / LOGO_SUN
        withTransform({
            translate(sun.x, sun.y)
            scale(unit, unit, Offset.Zero)
        }) {
            val peak = FOLD - DEEP * fold.coerceIn(0f, TIGHTEST) - SUN_DOWN
            seam(-apart, peak + 2 * SEAM, minOf(peak + PAPER, FOOT - SUN_DOWN), alpha)
            seam(0f, FOLD - SUN_DOWN, FOOT - SUN_DOWN, alpha)
            seam(apart, peak + 2 * SEAM, minOf(peak + PAPER, FOOT - SUN_DOWN), alpha)
            sides.forEachIndexed { i, side -> drawPath(side, if (i % 2 == 0) colors.light else colors.shade, alpha) }
        }
    }

    /** Under a fold: the edges of two sides are soft, and the sun or the sky would shine through between them. */
    private fun DrawScope.seam(x: Float, top: Float, foot: Float, alpha: Float) =
        drawRect(colors.light, Offset(x - SEAM, top), Size(2 * SEAM, foot - top), alpha)

    private fun folds(fold: Float) {
        val deep = DEEP * fold
        // A side is as long as it always is: what it goes back it is less wide.
        apart = sqrt(SIDE * SIDE - BACK * BACK * deep * deep)
        val peak = FOLD - deep
        val under = peak + PAPER
        // Where the lower edge of a side comes to the foot of the note, counted from its peak.
        val cut = if (under >= FOOT) 0f else (FOOT - under) / deep
        sides.forEachIndexed { i, side ->
            val end = (i - 2 + i % 2) * apart
            val at = end + if (i % 2 == 0) apart else -apart
            side.rewind()
            side.moveTo(end, FOLD - SUN_DOWN)
            side.lineTo(at, peak - SUN_DOWN)
            side.lineTo(at, minOf(under, FOOT) - SUN_DOWN)
            if (cut > 0f) side.lineTo(at + (end - at) * cut, FOOT - SUN_DOWN)
            side.lineTo(end, FOOT - SUN_DOWN)
            side.close()
        }
    }

    companion object {
        /** How far down the note goes from the middle of a sun of 1, and how far to each side. */
        const val DOWN = 2.302f
        const val ASIDE = 1.984f

        /** Folded any more than this its sides would lie on each other. */
        private const val TIGHTEST = 1.45f
    }
}

private const val TILE = 72f

/** The sun on the tile: how far down its middle is, and how far out it goes. */
internal const val SUN_DOWN = 27.5f
internal const val LOGO_SUN = 12.6f

/** The note on the tile: where its folds and ends are, how much higher its peaks are, how high the paper is, and its foot. */
private const val FOLD = 40f
private const val DEEP = 19f
private const val PAPER = 21f
private const val FOOT = 56.5f

/** How long a side is, and how much of what it goes back is to be seen: with these it is 12.5 wide in the logo. */
private const val SIDE = 16.29f
private const val BACK = 0.55f
private const val SEAM = 0.4f

private const val TILE_RAYS = 12
private const val TILE_RAYS_TURNED = 0.15f
