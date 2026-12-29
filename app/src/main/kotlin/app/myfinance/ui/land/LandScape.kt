package app.myfinance.ui.land

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.myfinance.ui.components.LogoBands
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.HillColors
import app.myfinance.ui.theme.LandColors
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first

/**
 * How the land stands on the screen, in pixels: the middle of the sun and how far out it goes, where the peaks of the closest
 * hills are, how far the others stand above them, and how steep all of them are. The white [face] of the sun, with the app's
 * logo on it, is so much of it: nothing where the sun is only a sun.
 */
@Immutable
internal data class Stand(val sun: Offset, val radius: Float, val face: Float, val hills: Float, val apart: Float, val steep: Float)

internal fun lerp(from: Stand, to: Stand, part: Float) = Stand(
    lerp(from.sun, to.sun, part),
    lerp(from.radius, to.radius, part),
    lerp(from.face, to.face, part),
    lerp(from.hills, to.hills, part),
    lerp(from.apart, to.apart, part),
    lerp(from.steep, to.steep, part),
)

/** As Android's own start screen has it: only the sun with the logo in it, in the middle, and the hills still under the screen. */
internal fun Density.standsAtStart(size: Size) =
    Stand(Offset(size.width / 2, size.height / 2), START_SUN.toPx(), LOGO_FACE, size.height, apart = 86.dp.toPx(), steep = 1f)

/** With the app's name under the sun. It is lower when something hangs in the sky, and always clear of the hills. */
internal fun Density.standsWithName(size: Size, season: Season): Stand {
    val small = nameScale(size)
    val radius = 108.dp.toPx() * small
    val hills = size.height - 88.dp.toPx() * small
    val apart = 82.dp.toPx() * small
    val lowest = hills - 2 * apart - 16.dp.toPx() * small - (SUN_AND_NAME - SUN_REACH) * radius
    val down = if (season == Season.EVERY_DAY) 0.4f else 0.45f
    return Stand(Offset(size.width / 2, minOf(size.height * down, lowest)), radius, LOGO_FACE, hills, apart, steep = small)
}

/** With the closest hill over the whole screen, and the sun gone up from behind it. */
private fun Density.overAll(size: Size, now: Stand) = now.copy(sun = Offset(now.sun.x, -now.radius * 2), hills = -80.dp.toPx(), steep = 1f)

/** What is drawn for a large phone gets smaller on a smaller one. */
internal fun Density.nameScale(size: Size): Float = minOf(size.width / 411.dp.toPx(), size.height / 800.dp.toPx(), 1.25f).coerceAtLeast(0.45f)

/** What time does to the land: it has been there for some [seconds]. Where it is [still], it is as after the first moment. */
@Stable
internal class LandLife(private val tilt: Tilt, still: Boolean = false) {
    var seconds by mutableFloatStateOf(if (still) STILL else 0f)
        private set
    private var awakeUntil by mutableFloatStateOf(AWAKE)
    val hanging = Hanging()

    /** To the side the phone is held to: -1 to 1. */
    val aslant: Float get() = sin(tilt.down)

    /**
     * Goes on until this is cancelled, but not for long without anybody there: a phone left on a table has nothing to draw.
     * [long] is how long the threads of what hangs in the sky are.
     */
    suspend fun goesOn(long: (Hung) -> Float) {
        if (withoutAnimations()) {
            seconds = STILL
            return
        }
        var last = withFrameNanos { it }
        while (true) {
            if (seconds > awakeUntil && gust(seconds) == 0f) {
                snapshotFlow { awakeUntil }.first { it > seconds }
                last = withFrameNanos { it }
            }
            withFrameNanos { now ->
                val passed = (now - last) / 1e9f
                last = now
                hanging.swing(passed, seconds, tilt.down, long)
                seconds += passed
            }
        }
    }

    fun touched() {
        awakeUntil = seconds + AWAKE
    }

    private companion object {
        const val AWAKE = 45f
        const val STILL = 1.9f
    }
}

/** Whether Android was asked to remove animations. */
internal suspend fun withoutAnimations(): Boolean = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f

/**
 * What time does to the land once it has [begun]. Until then Android hands its own start screen over to the app, for which
 * the app is to have its hands free: a phone that takes more than two seconds for that gets it wrong.
 */
@Composable
private fun rememberLandLife(begun: () -> Boolean, long: (Hung) -> Float): LandLife {
    val still = LocalInspectionMode.current
    val tilt = rememberTilt(follows = !still)
    val life = remember(tilt) { LandLife(tilt, still) }
    val threads by rememberUpdatedState(long)
    val began by rememberUpdatedState(begun)
    if (!still) LaunchedEffect(life) {
        snapshotFlow { began() }.first { it }
        life.goesOn { threads(it) }
    }
    return life
}

/**
 * The land over the whole screen: the sky with the sun, what hangs or flies in it, and the hills. It begins where Android's
 * start screen leaves off, [came] milliseconds ago, and stands as [stands] says. Where it doesn't begin with the app
 * ([returns]) only the sun has yet to rise. What hangs in the sky does so for the app's name, and higher once a page is
 * [there], whose words begin so far [down]; the sky is [bare] when there is no room for any of it. As the page [leaves], all
 * of it turns into the land [ahead]; without one the closest hill comes up over everything.
 */
@Composable
internal fun LandScape(
    season: Season,
    came: () -> Float,
    stands: Density.(Size) -> Stand,
    modifier: Modifier = Modifier,
    there: () -> Float = { 0f },
    down: () -> Float = { Float.MAX_VALUE },
    bare: () -> Float = { 0f },
    leaves: () -> Float = { 0f },
    ahead: LandAhead? = LocalLandAhead.current,
    returns: Boolean = false,
    top: Float = 0f,
    hop: () -> Float = { 0f },
) {
    val colors = AppTheme.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val long: (Hung) -> Float = { it.thread(there(), down() / density) }
    val life = rememberLandLife(begun = { came() > 0f }, long)
    Spacer(
        modifier
            .fillMaxSize()
            .pointerInput(life, season) {
                if (season != Season.HOLIDAYS) return@pointerInput
                // Whatever hangs there can be pushed.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    life.touched()
                    val width = size.width.toFloat()
                    if (with(life.hanging) { push(down.position, if (down.position.x > width / 2) -NUDGE else NUDGE, width, long) }) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { finger ->
                            val moved = finger.positionChange().x / density / ((finger.uptimeMillis - finger.previousUptimeMillis).coerceAtLeast(1) / 1000f)
                            with(life.hanging) { push(finger.position, moved * 0.12f, width, long) }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .drawWithCache {
                val land = colors.land
                val start = standsAtStart(size)
                val ray = ray(hypot(size.width, size.height))
                val point = sunPoint()
                val hills = LandHills(this, size, land.flag, colors.page, colors.print)
                val garlands = if (season == Season.HOLIDAYS) Garlands(this, size.width, top, colors) else null
                val faces = if (season == Season.HOLIDAYS) faces(colors) else null
                val fireworks = if (season == Season.NEW_YEAR) Fireworks(this, size, top, colors) else null
                val fair = if (season == Season.EVERY_DAY) FairSky(this, size, top, colors) else null
                val bands = LogoBands()
                onDrawBehind {
                    val time = came()
                    val seconds = life.seconds
                    val way = there()
                    val left = leaves()
                    val next = ahead?.at(left)
                    val turned = if (next == null) left else Turning.turned(left)
                    val stood = stands(size)
                    val goal = when {
                        left == 0f -> stood
                        next == null -> lerp(stood, overAll(size, stood), left)
                        else -> lerp(stood, stood.copy(sun = next.sun.middle, radius = next.sun.radius, face = 0f), turned)
                    }
                    val begins = if (returns) goal.copy(sun = Offset(goal.sun.x, goal.hills - 2 * goal.apart + goal.radius * 1.4f)) else start
                    val up = sprung(time, damping = 0.8f, stiffness = 150f)
                    val now = lerp(begins, goal, up)
                    fun comes(i: Int) = sprung(time - 60f - 80f * i, damping = 0.64f, stiffness = 90f)

                    drawRect(land.sky)
                    val out = if (returns) 1f else (time / 520f).coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) }
                    drawRays(now.sun, ray, land.ray, out, turnTo(seconds * TURNS, LEVEL, every = 360f / RAYS, if (next == null) 0f else turned))
                    val gone = maxOf(bare(), turned)
                    if (gone < 1f) withTransform({ translate(0f, -gone * size.height * 0.6f) }) {
                        fair?.run { draw(seconds, way, ::comes) }
                        fireworks?.run { draw(seconds, way) }
                        garlands?.run { draw(seconds, topOfSun = now.sun.y - now.radius * SUN_REACH, ::comes) }
                        faces?.let { with(life.hanging) { draw(it, land.thread, long) { i -> comes(i + 1) } } }
                    }

                    val shine = if (returns) 1f else sprung(time - 140f, damping = 0.6f, stiffness = 180f)
                    val radius = now.radius * (1f + 0.045f * hop())
                    drawSun(now.sun, radius, point, land, shine, turnTo(-seconds * TURNS, 0f, every = 360f / SUN_POINTS, if (next == null) 0f else turned))
                    // The logo waves as it comes, and now and then after that. On the way to another land the sun closes over it.
                    val first = (time - 80f) / GUST_MS
                    drawLogo(now.sun, radius * now.face, bands, if (first in 0f..1f) first else gust(seconds), hop())
                    hills.run { draw(now, if (returns) null else time, life.aslant, next?.edge, left) }
                }
            },
    )
}

/** The rays across the sky, as far as they have come [out], and turned so many degrees. */
internal fun DrawScope.drawRays(middle: Offset, ray: Path, color: Color, out: Float = 1f, turned: Float = 0f) {
    if (out <= 0f) return
    repeat(RAYS) { i ->
        withTransform({
            translate(middle.x, middle.y)
            rotate(turned + i * 360f / RAYS, Offset.Zero)
            scale(out, out, Offset.Zero)
        }) { drawPath(ray, color) }
    }
}

/** The sun, whose points come out from behind it as it begins to [shine], and get longer the more it does after that. */
internal fun DrawScope.drawSun(middle: Offset, radius: Float, point: Path, land: LandColors, shine: Float = 1f, turned: Float = 0f) {
    val far = radius * lerp(0.78f, 1f, minOf(shine, 1f))
    val long = maxOf(shine, 1f)
    if (shine > 0f) repeat(SUN_POINTS) { i ->
        withTransform({
            translate(middle.x, middle.y)
            rotate(turned + i * 360f / SUN_POINTS, Offset.Zero)
            scale(far, far, Offset.Zero)
            scale(long, 1f, Offset(SUN_FOOT, 0f))
        }) { drawPath(point, land.sun) }
    }
    drawCircle(land.sun, radius, middle)
}

/** The app's logo on the white [face] of the sun, which goes so far out. */
internal fun DrawScope.drawLogo(sun: Offset, face: Float, bands: LogoBands, gust: Float = 0f, hop: Float = 0f) {
    if (face < 1f) return
    drawCircle(Color.White, face, sun)
    bands.run { draw(sun, face, gust, hop) }
}

/** How far a gust of wind has come through the logo: there is one now and then, so that it is never just a picture. */
private fun gust(seconds: Float): Float {
    val part = ((seconds - GUSTS_FIRST) % GUSTS_EVERY) * 1000f / GUST_MS
    return if (seconds > GUSTS_FIRST && part < 1f) part else 0f
}

/** The three rows of hills. The closest is the page itself, for what stands on it. */
internal class LandHills(density: Density, private val size: Size, colors: HillColors, page: Color, print: Color) : Density by density {
    private class Row(val hills: Hills, val bands: Int, val paper: Color, val ink: Color)

    private val wide = maxOf(size.width / 411.dp.toPx(), 1f)
    private val step = 13.dp.toPx()
    private val rows = listOf(
        row(wave = 230f, rise = 86f, shift = 40f, bands = 9, colors.far, colors.farPrint),
        row(wave = 190f, rise = 72f, shift = -30f, bands = 9, colors.near, colors.nearPrint),
        row(wave = 210f, rise = 70f, shift = 100f, bands = 6, page, print),
    )

    private fun row(wave: Float, rise: Float, shift: Float, bands: Int, paper: Color, ink: Color) =
        Row(Hills(zigzags(size.width, wave.dp.toPx() * wide.coerceAtMost(1.6f), rise.dp.toPx(), shift.dp.toPx()), step), bands, paper, ink)

    fun closest(now: Stand): Ridge = rows.last().hills.edge.moved(0f, now.hills, now.steep)

    /**
     * [time] is how many milliseconds ago they began to come up; null when they are there. The closest hill may be turning
     * [into] the edge of another land, having gone some part of the [way], and the ones behind it go down with it.
     */
    fun DrawScope.draw(now: Stand, time: Float?, aslant: Float = 0f, into: Ridge? = null, way: Float = 0f) = rows.forEachIndexed { i, row ->
        // On the closest they fade into the page, where what stands on it begins.
        fun fades(band: Int) = ((row.bands - band) / 3f).coerceAtMost(1f)
        if (i == rows.lastIndex && into != null) {
            val part = Turning.turned(way)
            val edge = closest(now).towards(into, part)
            drawTurningHill(edge, into, row.paper, way)
            drawBands(edge.band(step * now.steep), row.bands, 2 * step * now.steep, row.ink) { fades(it) * (1f - part) }
            return@forEachIndexed
        }
        val stood = now.hills - (2 - i) * now.apart
        val peaks = if (into == null) stood else maxOf(stood, lerp(stood, into.lowest, Turning.turned(way)))
        val up = if (time == null) 1f else sprung(time - 40f - 70f * i, damping = 0.72f, stiffness = 170f)
        row.hills.run {
            draw(
                aside = aslant * (1 - i * 0.5f) * 9.dp.toPx(),
                down = peaks + (1f - up) * (size.height - peaks + 60.dp.toPx()),
                now.steep,
                row.paper,
                row.ink,
                row.bands,
                // And with it once it covers everything.
                alpha = { if (i == rows.lastIndex) fades(it) * (1f - way) else 1f },
            )
        }
    }
}

/** Where a spring is on its way from 0 to 1, [time] milliseconds after it was let go. */
internal fun sprung(time: Float, damping: Float, stiffness: Float): Float {
    if (time <= 0f) return 0f
    val seconds = time / 1000f
    val quick = sqrt(stiffness)
    val swings = quick * sqrt(1f - damping * damping)
    return 1f - exp(-damping * quick * seconds) * (cos(swings * seconds) + damping * quick / swings * sin(swings * seconds))
}

/** How far out the sun goes on Android's start screen, and how much of it its white face with the logo is: as in tools/draw_logo.py. */
private val START_SUN = 92.dp
internal const val LOGO_FACE = 78f / 92f

/** What is around the dot that stands for a day on the sun, by day and at night. */
internal val ON_THE_SUN = Color(0xFF121514)

/** How far the rays turn in a second, in degrees. */
private const val TURNS = 4f

/** How rays that stand still are turned: with none of their edges level or upright, which across a whole screen looks like a seam. */
internal const val LEVEL = 90f / RAYS
private const val GUSTS_FIRST = 2.4f
private const val GUSTS_EVERY = 5f
private const val GUST_MS = 1150f

/** What a tap does to something that hangs, in dp a second. */
private const val NUDGE = 260f
