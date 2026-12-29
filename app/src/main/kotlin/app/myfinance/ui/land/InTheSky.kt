package app.myfinance.ui.land

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.myfinance.ui.components.FLAG
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.theme.AppColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Fireworks for the first days of a year: sparks cut like diamonds fly out in three rings, and go out. */
internal class Fireworks(density: Density, private val size: Size, private val top: Float, colors: AppColors) : Density by density {
    private val spark = lineOf(-1f, 0f, 0f, -0.32f, 1f, 0f, 0f, 0.32f)
    private val hues = if (colors.dark) {
        listOf(colors.land.sun to GREEN_LIGHT, GREEN_LIGHT to Color.White, Color.White to colors.land.sun, BLUE_LIGHT to colors.land.sun)
    } else {
        val (blue, _, green) = FLAG
        listOf(blue to colors.land.sun, colors.land.sun to green, green to colors.land.sun, blue to green)
    }

    fun DrawScope.draw(seconds: Float, there: Float) = BURSTS.forEachIndexed { i, burst ->
        val time = seconds - burst.after
        if (time < 0f) return@forEachIndexed
        val round = floor(time / EVERY)
        val t = (time / EVERY - round) / LASTS
        if (t >= 1f) return@forEachIndexed
        // Each goes off somewhere else the next time.
        val middle = Offset(
            burst.across * size.width + 26.dp.toPx() * sin(round * 12.9f + i),
            top + (burst.down * lerp(1f, 0.72f, there) + 20 * sin(round * 7.3f + i)).dp.toPx(),
        )
        val (outer, inner) = hues[(i + round.toInt()) % hues.size]
        val open = Motion.Landing.transform((t / 0.6f).coerceAtMost(1f))
        val reach = burst.size.dp.toPx() * open
        val left = ((1f - t) / 0.45f).coerceIn(0f, 1f)
        ring(middle, reach * 0.92f, reach * 0.14f, 0f, outer, left)
        ring(middle, reach * 0.56f, reach * 0.12f, 0.5f, inner, left)
        ring(middle, reach * 0.28f, reach * 0.07f, 0f, outer, left)
    }

    private fun DrawScope.ring(middle: Offset, reach: Float, long: Float, turned: Float, hue: Color, alpha: Float) = repeat(SPARKS) { i ->
        val turn = (i + turned) * 2 * PI.toFloat() / SPARKS
        withTransform({
            translate(middle.x + reach * cos(turn), middle.y + reach * sin(turn))
            rotate(turn * 180 / PI.toFloat(), Offset.Zero)
            scale(long, long, Offset.Zero)
        }) { drawPath(spark, hue, alpha = alpha) }
    }

    private class Burst(val across: Float, val down: Float, val size: Float, val after: Float)

    private companion object {
        val BURSTS = listOf(Burst(0.205f, 176f, 76f, 0.05f), Burst(0.8f, 122f, 94f, 0.4f), Burst(0.875f, 306f, 48f, 0.85f), Burst(0.48f, 74f, 42f, 1.15f))
        const val EVERY = 2.3f

        /** The part of that in which something is to be seen. */
        const val LASTS = 0.86f
        const val SPARKS = 14
    }
}

/** The sky of every other day: clouds, stars at night, and a paper plane that is off with something for someone. */
internal class FairSky(density: Density, private val size: Size, private val top: Float, private val colors: AppColors) : Density by density {
    private val cloud = Path().apply {
        addPath(lineOf(0f, 26f, 14f, 10f, 24f, 19f, 42f, 0f, 58f, 15f, 68f, 6f, 86f, 26f, scale = 1.dp.toPx()))
        addPath(lineOf(8f, 31f, 78f, 31f, 72f, 37f, 14f, 37f, scale = 1.dp.toPx()))
    }
    private val star = lineOf(0f, -1f, 0.26f, -0.26f, 1f, 0f, 0.26f, 0.26f, 0f, 1f, -0.26f, 0.26f, -1f, 0f, -0.26f, -0.26f)

    // Folded from one of the notes.
    private val plane = listOf(
        lineOf(-26f, -15f, 30f, 0f, -14f, 5f, scale = 1.dp.toPx()) to Color.White,
        lineOf(-14f, 5f, 30f, 0f, -8f, 17f, scale = 1.dp.toPx()) to colors.land.sun,
        lineOf(-14f, 5f, -8f, 17f, -4f, 8.4f, scale = 1.dp.toPx()) to Color(0xFFE3A700),
    )
    private val way = PathMeasure().apply {
        val w = size.width
        fun y(down: Float) = top + down.dp.toPx()
        val path = Path().apply {
            moveTo(-0.12f * w, y(290f))
            cubicTo(0.10f * w, y(262f), 0.14f * w, y(182f), 0.24f * w, y(196f))
            cubicTo(0.33f * w, y(209f), 0.25f * w, y(250f), 0.20f * w, y(214f))
            cubicTo(0.16f * w, y(172f), 0.40f * w, y(66f), 0.66f * w, y(56f))
            cubicTo(0.86f * w, y(48f), 1.0f * w, y(30f), 1.2f * w, y(-10f))
        }
        setPath(path, forceClosed = false)
    }
    private val trail = Path()

    fun DrawScope.draw(seconds: Float, there: Float, comes: (Int) -> Float) {
        if (colors.dark) stars(seconds)
        CLOUDS.forEachIndexed { i, one ->
            val room = size.width + 2 * CLOUD_WIDE.dp.toPx()
            val across = (one.across * size.width + seconds * one.speed.dp.toPx() + CLOUD_WIDE.dp.toPx()) % room - CLOUD_WIDE.dp.toPx()
            val here = comes(i)
            val down = top + (one.down * lerp(1f, 0.62f, there) - (1f - here) * 24f).dp.toPx()
            withTransform({
                translate(across, down)
                scale(one.size, one.size, Offset.Zero)
            }) { drawPath(cloud, colors.land.cloud, alpha = (0.92f * here).coerceIn(0f, 1f)) }
        }
        flight(seconds)
    }

    private fun DrawScope.stars(seconds: Float) = STARS.forEachIndexed { i, (across, down, size) ->
        val large = size.dp.toPx() * (0.85f + 0.3f * sin(seconds * 1.8f + i * 1.9f))
        val at = Offset(across * this@FairSky.size.width, top + down.dp.toPx())
        withTransform({
            translate(at.x, at.y)
            scale(large, large, Offset.Zero)
        }) { drawPath(star, STAR, alpha = 0.65f + 0.35f * sin(seconds * 1.8f + i * 1.9f)) }
    }

    /** The plane, with a dotted line where it was. */
    private fun DrawScope.flight(seconds: Float) {
        val time = (seconds - 0.1f) % PLANE_EVERY
        if (time < 0f || time > FLIES) return
        val t = time / FLIES
        val at = way.length * t
        val dots = 9.dp.toPx()
        trail.reset()
        // From one dot to another, so that they stay where they are while the plane goes on.
        val from = floor((at - TRAIL.dp.toPx()).coerceAtLeast(0f) / dots) * dots
        way.getSegment(from, (at - 22.dp.toPx()).coerceAtLeast(from), trail, startWithMoveTo = true)
        drawPath(trail, colors.land.cloud, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, dots - 0.1f))))
        val place = way.getPosition(at)
        val ahead = way.getTangent(at)
        withTransform({
            translate(place.x, place.y)
            rotate(atan2(ahead.y, ahead.x) * 180 / PI.toFloat(), Offset.Zero)
        }) { plane.forEach { (part, color) -> drawPath(part, color) } }
    }

    private class Cloud(val across: Float, val down: Float, val size: Float, val speed: Float)

    private companion object {
        const val CLOUD_WIDE = 100
        val CLOUDS = listOf(Cloud(0.04f, 166f, 0.95f, 5f), Cloud(0.68f, 96f, 1.15f, 8f), Cloud(0.8f, 262f, 0.7f, 6f))
        val STARS = listOf(
            Triple(0.10f, 88f, 7f), Triple(0.23f, 36f, 5f), Triple(0.37f, 118f, 4.5f), Triple(0.63f, 40f, 6f), Triple(0.80f, 138f, 7f),
            Triple(0.93f, 64f, 4.5f), Triple(0.73f, 218f, 4.5f), Triple(0.14f, 268f, 5f), Triple(0.05f, 184f, 4.5f), Triple(0.90f, 300f, 6f),
        )
        val STAR = Color(0xFFDCE9FF)
        const val TRAIL = 210
        const val FLIES = 4.2f
        const val PLANE_EVERY = 9f
    }
}
