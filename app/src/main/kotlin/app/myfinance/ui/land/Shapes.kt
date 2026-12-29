package app.myfinance.ui.land

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

// What the land is made of: straight lines, as in the logo and in imigongo. Each shape is made once for the size of the
// screen and then only moved. All of them have few corners, because a phone draws many small shapes in less time than one
// with a hundred corners: a ray is drawn twenty times over rather than all twenty at once.
//
// The hills can't do with few. Android fills a shape that has more than about eight corners and isn't convex on the
// processor, and hands it to the graphics chip as a picture. It keeps that picture for as long as the shape is only moved by
// whole dots, and no more than half of it is out of sight; otherwise it makes a new one for every frame. So hills go by whole
// dots, none is a shape any further down than its own edge goes, and all bands on one of them are the same shape.

/**
 * The edge of hills, given by its corners from left to right. The ground is under it, and what is printed on the ground
 * follows it.
 */
internal class Ridge(private val xs: FloatArray, private val ys: FloatArray) {
    /** How far down it goes, and the first whole dot from there. */
    val lowest: Float get() = ys.max()
    val foot: Float get() = ceil(lowest)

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

/** The ground under an [edge] down to the end of what is drawn on. */
internal fun DrawScope.drawGround(edge: Ridge, color: Color, blendMode: BlendMode = BlendMode.SrcOver) {
    val foot = edge.foot
    drawPath(edge.ground(foot), color, blendMode = blendMode)
    if (foot < size.height) drawRect(color, Offset(0f, foot), Size(size.width, size.height - foot), blendMode = blendMode)
}

/** The same [band] so many [times], each of them so far [apart] from the one before. */
internal fun DrawScope.drawBands(band: Path, times: Int, apart: Float, ink: Color, alpha: (Int) -> Float = { 1f }) =
    repeat(times) { translate(top = (it * apart).roundToInt().toFloat()) { drawPath(band, ink, alpha = alpha(it)) } }

/** Hills that go up and down: the ground under their [edge], and bands printed on that, which are as wide as the gaps between them: [step]. */
internal class Hills(val edge: Ridge, private val step: Float) {
    // Where the plain ground under them begins there is some of both, so that nothing shines through between the two.
    private val ground = edge.ground(edge.foot + LAP)
    private val band = edge.band(step)

    /** Draws them so far [aside] and [down], and [steep] as high. */
    fun DrawScope.draw(aside: Float, down: Float, steep: Float, paper: Color, ink: Color, bands: Int, alpha: (Int) -> Float = { 1f }) {
        fun stands(lower: Float, draws: DrawScope.() -> Unit) = withTransform({
            translate(aside.roundToInt().toFloat(), (down + lower * steep).roundToInt().toFloat())
            scale(1f, steep, Offset.Zero)
        }, draws)
        stands(0f) { drawPath(ground, paper) }
        val foot = (down + edge.foot * steep).roundToInt().toFloat()
        if (foot < size.height) drawRect(paper, Offset(0f, foot), Size(size.width, size.height - foot))
        repeat(bands) { stands(2 * step * it) { drawPath(band, ink, alpha = alpha(it)) } }
    }

    private companion object {
        const val LAP = 4f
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
internal const val SUN_FOOT = 1.075f
internal const val SUN_REACH = 1.24f
internal const val RAYS = 20
