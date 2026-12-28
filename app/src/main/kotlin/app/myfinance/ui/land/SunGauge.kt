package app.myfinance.ui.land

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import app.myfinance.ui.motion.grownTo
import app.myfinance.ui.theme.AppTheme
import kotlin.math.roundToInt

/**
 * The sun as what is left of something. All of its points are lit while there is all of it, and from the top on they go
 * out one after another. While the [part] isn't known none is lit; the first time it is, they light up one by one.
 */
@Composable
fun SunGauge(part: Float?, size: Dp, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val left by grownTo(part ?: 0f)
    Spacer(
        modifier.size(size).drawWithCache {
            val reach = this.size.minDimension / 2
            val point = with(SunShape) { lineOf(FOOT, -HALF_WIDE, 1f, 0f, FOOT, HALF_WIDE, scale = reach) }
            onDrawBehind {
                drawCircle(colors.land.sun, reach * SunShape.DISC)
                val out = SUN_POINTS - pointsLit(left)
                repeat(SUN_POINTS) { i ->
                    withTransform({
                        translate(center.x, center.y)
                        rotate(SunShape.turned(i), Offset.Zero)
                    }) { drawPath(point, colors.ink, alpha = if (i < out) SunShape.GONE_OUT else 1f) }
                }
            }
        },
    )
}

/** How many of the sun's points are lit with this [part] left. The last one goes out only when nothing is. */
fun pointsLit(part: Float): Int = if (part <= 0f) 0 else (part * SUN_POINTS).roundToInt().coerceIn(1, SUN_POINTS)

/** The gauge's sun, whose points go out as far as 1. The widget draws the same one, its disc in `widget_sun.xml`. */
internal object SunShape {
    const val DISC = 0.58f

    /** Where the points stand around the disc, and half of how wide they are there. */
    const val FOOT = 0.67f
    const val HALF_WIDE = 0.068f

    /** How much there is still to see of a point that has gone out. */
    const val GONE_OUT = 0.18f

    /** Where point [i] is, in degrees from the right on. The first ones are at the top, going round to the right. */
    fun turned(i: Int): Float = -90f + 360f / SUN_POINTS * (i + 0.5f)
}
