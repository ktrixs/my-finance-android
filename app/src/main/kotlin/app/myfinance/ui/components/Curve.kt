package app.myfinance.ui.components

import androidx.compose.ui.graphics.Path
import kotlin.math.abs
import kotlin.math.sign

/**
 * A smooth line through points, left to right, that never swings past them: between two points it only goes from
 * the one to the other, so a chart never shows more or less than there was.
 */
internal class Curve(private val xs: FloatArray, private val ys: FloatArray) {
    val size: Int get() = xs.size
    val start: Float get() = xs.first()
    val end: Float get() = xs.last()

    /** How steep the line is in each point: flat on a peak or in a dip, and never steeper than its neighbours allow. */
    private val slopes = FloatArray(size).also { slopes ->
        if (size < 2) return@also
        val steps = FloatArray(size - 1) { i -> (ys[i + 1] - ys[i]) / width(i) }
        for (i in 1 until size - 1) {
            val before = steps[i - 1]
            val after = steps[i]
            val mean = (before * width(i) + after * width(i - 1)) / (width(i - 1) + width(i))
            slopes[i] = if (before * after <= 0f) 0f else sign(before) * minOf(2 * abs(before), 2 * abs(after), abs(mean))
        }
        slopes[0] = if (size == 2) steps[0] else (3 * steps[0] - slopes[1]) / 2
        slopes[size - 1] = if (size == 2) steps[0] else (3 * steps[size - 2] - slopes[size - 2]) / 2
    }

    private fun width(i: Int): Float = (xs[i + 1] - xs[i]).coerceAtLeast(1e-3f)

    /** The height of the line at [x]. */
    fun at(x: Float): Float {
        if (size == 1 || x <= start) return ys.first()
        if (x >= end) return ys.last()
        val found = xs.binarySearch(x)
        val i = if (found >= 0) found.coerceAtMost(size - 2) else -found - 2
        val h = width(i)
        val t = ((x - xs[i]) / h).coerceIn(0f, 1f)
        val left = 1 - t
        return ys[i] * (1 + 2 * t) * left * left + slopes[i] * h * t * left * left +
            ys[i + 1] * t * t * (3 - 2 * t) - slopes[i + 1] * h * t * t * left
    }

    fun path(): Path = Path().apply {
        if (size == 0) return@apply
        moveTo(xs[0], ys[0])
        for (i in 0 until size - 1) {
            val third = width(i) / 3
            cubicTo(xs[i] + third, ys[i] + slopes[i] * third, xs[i + 1] - third, ys[i + 1] - slopes[i + 1] * third, xs[i + 1], ys[i + 1])
        }
    }

    /** What is under the line, down to [bottom]. */
    fun area(bottom: Float): Path = path().apply {
        if (size == 0) return@apply
        lineTo(end, bottom)
        lineTo(start, bottom)
        close()
    }
}
