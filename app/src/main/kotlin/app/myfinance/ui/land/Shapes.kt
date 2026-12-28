package app.myfinance.ui.land

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

// What the land is made of: straight lines, as in the logo and in imigongo. Each shape is made once for the size of the
// screen and then only moved. All of them have few corners, because a phone draws many small shapes in less time than one
// with a hundred corners: a ray is drawn twenty times over rather than all twenty at once.

/**
 * The edge of hills, given by its corners from left to right. The ground is under it, and what is printed on the ground
 * follows it.
 */
internal class Ridge(private val xs: FloatArray, private val ys: FloatArray) {
    /** How far down it goes. */
    val lowest: Float get() = ys.max()

    /** How far down the edge is at [x]. Past its ends it goes on as level as it was there. */
    fun at(x: Float): Float {
        if (x <= xs.first()) return ys.first()
        if (x >= xs.last()) return ys.last()
        val found = xs.binarySearch(x)
        if (found >= 0) return ys[found]
        val right = -found - 1
        return lerp(ys[right - 1], ys[right], (x - xs[right - 1]) / (xs[right] - xs[right - 1]))
    }

    fun line(): Path = Path().apply {
        for (i in xs.indices) if (i == 0) moveTo(xs[i], ys[i]) else lineTo(xs[i], ys[i])
    }

    /** All that is under it, down to [bottom]. */
    fun ground(bottom: Float): Path = line().apply {
        lineTo(xs.last(), bottom)
        lineTo(xs.first(), bottom)
        close()
    }

    /** The first of the bands printed under it, which are as wide as the gaps between them: both are [step] high. */
    fun band(step: Float): Path = Path().apply {
        for (i in xs.indices) if (i == 0) moveTo(xs[i], ys[i] + step) else lineTo(xs[i], ys[i] + step)
        for (i in xs.indices.reversed()) lineTo(xs[i], ys[i] + 2 * step)
        close()
    }

    /** The same edge somewhere else, and with hills that are [steep] as high. */
    fun moved(x: Float, y: Float, steep: Float = 1f) = Ridge(FloatArray(xs.size) { xs[it] + x }, FloatArray(ys.size) { ys[it] * steep + y })

    /** The same edge with these corners after its last one, each given as x and y. */
    fun goingOn(vararg corners: Pair<Float, Float>) = Ridge(xs + corners.map { it.first }, ys + corners.map { it.second })

    /** Every place where this edge or the [other] has a corner. */
    private fun corners(other: Ridge) = (xs + other.xs).apply { sort() }

    /** The edge on its way from this one to the [other]. */
    fun towards(other: Ridge, part: Float): Ridge {
        val all = corners(other)
        return Ridge(all, FloatArray(all.size) { lerp(at(all[it]), other.at(all[it]), part) })
    }

    /** What lies between this edge and the [other], where that one is lower. */
    fun downTo(other: Ridge): Path {
        val all = corners(other)
        return Path().apply {
            all.forEachIndexed { i, x -> if (i == 0) moveTo(x, at(x)) else lineTo(x, at(x)) }
            for (i in all.indices.reversed()) lineTo(all[i], maxOf(at(all[i]), other.at(all[i])))
            close()
        }
    }
}

/**
 * Hills in zigzags from one side of something [width] across to the other, and past both. There is a peak at [shift] and
 * one every [wave], all of them [top] from the top, and the ground between them is [rise] lower.
 */
internal fun zigzags(width: Float, wave: Float, rise: Float, shift: Float, top: Float = 0f): Ridge {
    val first = floor((-wave - shift) / (wave / 2)).toInt()
    val last = ceil((width + wave - shift) / (wave / 2)).toInt()
    return Ridge(
        FloatArray(last - first + 1) { shift + (first + it) * wave / 2 },
        FloatArray(last - first + 1) { if ((first + it) % 2 == 0) top else top + rise },
    )
}

/** One of the [RAYS] of the sun, from its middle out to [reach]. They are as wide as the sky between them. */
internal fun ray(reach: Float): Path {
    val turn = PI.toFloat() / RAYS
    return lineOf(0f, 0f, reach, 0f, reach * cos(turn), reach * sin(turn))
}

/** One of the [SUN_POINTS] around a sun of 1 across its middle. */
internal fun sunPoint(): Path {
    val x = SUN_FOOT * cos(0.085f)
    val y = SUN_FOOT * sin(0.085f)
    return lineOf(x, -y, SUN_REACH, 0f, x, y)
}

/** A line through these points, given as x and y in turn, times [scale]. */
internal fun lineOf(vararg points: Float, scale: Float = 1f, closed: Boolean = true): Path = Path().apply {
    for (i in points.indices step 2) if (i == 0) moveTo(points[0] * scale, points[1] * scale) else lineTo(points[i] * scale, points[i + 1] * scale)
    if (closed) close()
}

/** As many as on the sun of Rwanda's flag. */
internal const val SUN_POINTS = 24

/** From where, and how far out, the points of a sun of 1 go. */
private const val SUN_FOOT = 1.075f
internal const val SUN_REACH = 1.24f
internal const val RAYS = 20
