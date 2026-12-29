package app.myfinance.ui.land

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.myfinance.ui.theme.AppColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.withSign

// What hangs in the sky for the holidays: strings of pennants by day and of lights at night, and on threads a bauble, a
// coin and an agaseke, the lidded basket in which Rwanda gives what is dear. All of them are printed with zigzags.

/** Something heavy on a thread. It swings by its own weight, also when the phone is held aslant or a finger pushes it. */
internal class Pendulum(var turn: Float = 0f, private var speed: Float = 0f) {
    /** Lets [seconds] go by on a thread of [length] dp, while its weight pulls towards [down]: 0 is the bottom of the screen. */
    fun swing(seconds: Float, length: Float, down: Float) {
        val time = seconds.coerceIn(0f, LONGEST)
        // In small steps, or a frame that took long would throw it over the top.
        val steps = ceil(time / STEP).toInt().coerceAtLeast(1)
        repeat(steps) {
            val dt = time / steps
            speed += (-PULL / length.coerceAtLeast(SHORTEST) * sin(turn - down) - DRAG * speed) * dt
            turn += speed * dt
            // The top of the screen, which it hangs from, stops it.
            if (abs(turn) > AT_THE_TOP) {
                turn = AT_THE_TOP.withSign(turn)
                speed *= -0.3f
            }
        }
    }

    fun push(by: Float) {
        speed = (speed + by).coerceIn(-FASTEST, FASTEST)
    }

    companion object {
        const val SHORTEST = 40f

        /** In dp a second, each second: a thread as long as a hand takes two seconds there and back. */
        private const val PULL = 2_200f
        private const val DRAG = 0.55f
        private const val STEP = 0.008f
        private const val LONGEST = 0.064f
        private const val FASTEST = 6f
        private const val AT_THE_TOP = 1.5f
    }
}

/**
 * What hangs on a thread, [across] the screen: how long its thread is under the app's name, and on the page after it. It
 * goes down [high] times its size from there. Where a page has no room for the coin under the basket, it stays out of sight.
 */
internal enum class Hung(val across: Float, private val length: Float, private val lengthLater: Float, val size: Float, private val high: Float, val turn: Float) {
    BAUBLE(across = 0.155f, length = 204f, lengthLater = 142f, size = 34f, high = 2.06f, turn = 0.3f),
    BASKET(across = 0.775f, length = 132f, lengthLater = 58f, size = 31f, high = 2.5f, turn = -0.3f),
    COIN(across = 0.905f, length = 290f, lengthLater = 178f, size = 29f, high = 2f, turn = 0.2f),
    ;

    /** How long its thread is once a page is [there], whose words begin so many dp [down]: it hangs above them. */
    fun thread(there: Float, down: Float): Float {
        val room = down - high * size
        val later = if (this == COIN && room < UNDER_THE_BASKET) -high * size - Hanging.ABOVE else minOf(lengthLater, room)
        return lerp(length, later, there.coerceIn(0f, 1f))
    }

    private companion object {
        const val UNDER_THE_BASKET = 130f
    }
}

/** The three on their threads, for as long as the land is there. How long those are is asked for each time, in dp. */
internal class Hanging {
    private val pendulums = Hung.entries.map { Pendulum(it.turn) }

    fun swing(seconds: Float, now: Float, down: Float, long: (Hung) -> Float) = pendulums.forEachIndexed { i, one ->
        // There is always a little wind.
        one.swing(seconds, long(Hung.entries[i]), down + 0.035f * sin(now * 0.9f + i * 2f))
    }

    /** A finger that moved [by] dp a second at [at] takes along what it touches. Whether there was something. */
    fun Density.push(at: Offset, by: Float, width: Float, long: (Hung) -> Float): Boolean {
        val touched = Hung.entries.indices.filter { i ->
            val one = Hung.entries[i]
            val length = long(one)
            val middle = Offset(one.across * width - sin(pendulums[i].turn) * length.dp.toPx(), cos(pendulums[i].turn) * (length + one.size).dp.toPx())
            (at - middle).getDistance() < (one.size + 22).dp.toPx()
        }
        touched.forEach { pendulums[it].push(-by / long(Hung.entries[it]).coerceAtLeast(Pendulum.SHORTEST)) }
        return touched.isNotEmpty()
    }

    fun turn(one: Hung): Float = pendulums[one.ordinal].turn

    /** Draws them [let down] by so much each: 0 is still above the screen. */
    fun DrawScope.draw(faces: Map<Hung, Face>, thread: Color, long: (Hung) -> Float, letDown: (Int) -> Float) = Hung.entries.forEach { one ->
        val down = letDown(one.ordinal)
        if (down <= 0f) return@forEach
        // What hangs is higher than its thread is long: all of it starts above the screen.
        val length = (long(one) + ABOVE + 3 * one.size).dp.toPx() * down - (ABOVE + 3 * one.size).dp.toPx()
        withTransform({
            translate(one.across * size.width, 0f)
            rotate(turn(one) * 180 / PI.toFloat(), Offset.Zero)
        }) {
            if (length > 0f) drawLine(thread, Offset(0f, -ABOVE.dp.toPx()), Offset(0f, length), 1.7.dp.toPx())
            withTransform({ translate(0f, length) }) { with(faces.getValue(one)) { draw() } }
        }
    }

    companion object {
        const val ABOVE = 10
    }
}

/** What something looks like: shapes in colours, one over the other. Its thread is tied to it at nought. */
internal class Face(private val parts: List<Pair<Path, Color>>) {
    fun DrawScope.draw() = parts.forEach { (shape, color) -> drawPath(shape, color) }
}

/** What hangs on the threads, in the colours of the day or the night. */
internal fun Density.faces(colors: AppColors): Map<Hung, Face> {
    val land = colors.land
    val print = if (colors.dark) land.sky else land.ink
    return Hung.entries.associateWith { one ->
        val r = one.size.dp.toPx()
        when (one) {
            Hung.BAUBLE -> {
                val ball = Path().apply { addOval(Rect(Offset(0f, 1.06f * r), r)) }
                val bands = zigzags(r, -1.6f..1.6f, wave = 0.8f, rise = 0.34f, high = 0.17f, 0.6f, 1.06f, 1.52f)
                Face(listOf(lineOf(-0.19f, -0.12f, 0.19f, -0.12f, 0.19f, 0.12f, -0.19f, 0.12f, scale = r) to print, ball to PINK, inside(ball, bands) to print))
            }
            Hung.COIN -> {
                val whole = Path().apply { addOval(Rect(Offset(0f, r), r)) }
                val rim = Path().apply {
                    op(
                        Path().apply { addOval(Rect(Offset(0f, r), 0.87f * r)) },
                        Path().apply { addOval(Rect(Offset(0f, r), 0.77f * r)) },
                        PathOperation.Difference,
                    )
                }
                // It is the logo's sun, with the note on it.
                fun side(end: Float, peak: Float) = lineOf(end, 0.98f, peak, 0.57f, peak, 1.03f, lerp(peak, end, 0.76f), 1.34f, end, 1.34f, scale = r)
                val note = Path().apply { listOf(side(-0.54f, -0.27f), side(0f, -0.27f), side(0f, 0.27f), side(0.54f, 0.27f)).forEach { addPath(it) } }
                Face(listOf(whole to land.sun, rim to COIN_RIM, note to Color.White, side(0f, -0.27f) to print, side(0.54f, 0.27f) to print))
            }
            Hung.BASKET -> {
                val lid = Path().apply {
                    moveTo(0f, -0.06f * r)
                    lineTo(0.13f * r, 0.16f * r)
                    cubicTo(0.24f * r, 0.62f * r, 0.66f * r, 0.86f * r, r, 1.2f * r)
                    lineTo(-r, 1.2f * r)
                    cubicTo(-0.66f * r, 0.86f * r, -0.24f * r, 0.62f * r, -0.13f * r, 0.16f * r)
                    close()
                }
                val pot = Path().apply {
                    moveTo(-0.98f * r, 1.36f * r)
                    lineTo(0.98f * r, 1.36f * r)
                    cubicTo(1.08f * r, 1.95f * r, 0.84f * r, 2.36f * r, 0.6f * r, 2.5f * r)
                    lineTo(-0.6f * r, 2.5f * r)
                    cubicTo(-0.84f * r, 2.36f * r, -1.08f * r, 1.95f * r, -0.98f * r, 1.36f * r)
                    close()
                }
                val rim = lineOf(-1.06f, 1.2f, 1.06f, 1.2f, 1.06f, 1.37f, -1.06f, 1.37f, scale = r)
                val onLid = zigzags(r, -0.8f..0.8f, wave = 0.4f, rise = 0.22f, high = 0.13f, 0.5f, 0.94f)
                val onPot = zigzags(r, -1.2f..1.2f, wave = 0.6f, rise = 0.26f, high = 0.14f, 1.8f, 2.12f)
                Face(listOf(lid to Color.White, inside(lid, onLid) to print, pot to Color.White, inside(pot, onPot) to print, rim to print))
            }
        }
    }
}

/** Zigzag bands with their middles at these [heights], all as parts of [scale]. */
private fun zigzags(scale: Float, from: ClosedFloatingPointRange<Float>, wave: Float, rise: Float, high: Float, vararg heights: Float) = Path().apply {
    val turns = ((from.endInclusive - from.start) / (wave / 2)).roundToInt()
    heights.forEach { middle ->
        val top = (0..turns).map { from.start + it * wave / 2 to middle + (if (it % 2 == 0) rise else -rise) / 2 }
        top.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * scale, (y - high / 2) * scale) else lineTo(x * scale, (y - high / 2) * scale) }
        top.asReversed().forEach { (x, y) -> lineTo(x * scale, (y + high / 2) * scale) }
        close()
    }
}

private fun inside(shape: Path, print: Path) = Path().apply { op(shape, print, PathOperation.Intersect) }

/** Two strings across the top of the screen: pennants in the wind by day, lights that come and go at night. */
internal class Garlands(density: Density, private val width: Float, private val top: Float, private val colors: AppColors) : Density by density {
    private val strings = listOf(
        Line(Offset(-12.dp.toPx(), 58.dp.toPx()), Offset(0.61f * width, 20.dp.toPx()), sag = 54.dp.toPx()),
        Line(Offset(0.41f * width, 12.dp.toPx()), Offset(width + 20.dp.toPx(), 70.dp.toPx()), sag = 60.dp.toPx()),
    )
    private val paths = strings.map { line -> Path().apply { repeat(41) { i -> line.at(i / 40f).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } } }
    private val pennant = lineOf(-0.5f, 0f, 0.5f, 0f, 0f, 1.12f, scale = PENNANT.dp.toPx())
    private val hues = if (colors.dark) listOf(colors.land.sun, PINK, Color.White, BLUE) else listOf(colors.land.ink, PINK, colors.land.sun, Color.White)

    /** [letDown] is how far each of the two has come down from above the screen. They hang higher for a sun that is closer to the top than they are. */
    fun DrawScope.draw(seconds: Float, topOfSun: Float, letDown: (Int) -> Float) = strings.forEachIndexed { s, line ->
        val down = letDown(s)
        if (down <= 0f) return@forEachIndexed
        val higher = (top + MIDDLE.dp.toPx() - topOfSun).coerceAtLeast(0f)
        translate(top = top - higher - (1f - down) * 170.dp.toPx()) {
            drawPath(paths[s], colors.land.thread, style = Stroke(1.6.dp.toPx()))
            val count = (line.length / PENNANT_EVERY.dp.toPx()).roundToInt()
            repeat(count) { i ->
                val t = (i + 0.5f) / count
                val at = line.at(t)
                val hue = hues[(i + s) % hues.size]
                if (colors.dark) light(at, hue, seconds, i + 5 * s) else flag(at, line, t, hue, seconds, i + 5 * s)
            }
        }
    }

    private fun DrawScope.flag(at: Offset, line: Line, t: Float, hue: Color, seconds: Float, i: Int) = withTransform({
        translate(at.x, at.y)
        rotate(line.turn(t) + 7f * sin(seconds * 2.4f - i * 0.7f), Offset.Zero)
    }) { drawPath(pennant, hue) }

    private fun DrawScope.light(at: Offset, hue: Color, seconds: Float, i: Int) {
        val on = 0.62f + 0.38f * sin(seconds * 3.1f + i * 2.1f)
        val bulb = at + Offset(0f, 5.dp.toPx())
        drawCircle(hue, 14.dp.toPx(), bulb, alpha = 0.10f + 0.14f * on)
        drawCircle(hue, 9.dp.toPx(), bulb, alpha = 0.16f + 0.18f * on)
        drawCircle(hue, 4.4.dp.toPx(), bulb, alpha = 0.55f + 0.45f * on)
    }

    /** A string between two points that hangs through by [sag] in the middle. */
    private class Line(val from: Offset, val to: Offset, val sag: Float) {
        val length = (to - from).getDistance()

        fun at(t: Float) = Offset(lerp(from.x, to.x, t), lerp(from.y, to.y, t) + 4 * sag * t * (1 - t))

        fun turn(t: Float): Float {
            val ahead = at(t + 0.01f) - at(t)
            return atan2(ahead.y, ahead.x) * 180 / PI.toFloat()
        }
    }

    private companion object {
        const val PENNANT = 23
        const val PENNANT_EVERY = 25

        /** How far down they go in the middle of the screen, where the sun is. */
        const val MIDDLE = 92
    }
}

/** The pink and the blue of the notes by day, for what hangs there by day and at night. */
internal val PINK = Color(0xFFFFB8DA)
internal val BLUE = Color(0xFFAFD6FF)
private val COIN_RIM = Color(0xFFE9B300)
