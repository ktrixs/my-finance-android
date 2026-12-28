package app.myfinance.ui.land

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.lerp
import app.myfinance.ui.theme.AppTheme
import kotlin.math.floor
import kotlin.math.hypot

/** Where a land has its sun, and the edge of its closest hill, which is the page itself. */
@Immutable
internal class Standing(val sun: SunAt, val edge: Ridge) {
    fun movedBy(way: Offset) = Standing(SunAt(sun.middle + way, sun.radius), edge.moved(way.x, way.y))

    /** On the way [to] another one, by now [part] of it. */
    fun towards(to: Standing, part: Float) =
        Standing(SunAt(lerp(sun.middle, to.sun.middle, part), lerp(sun.radius, to.sun.radius, part)), edge.towards(to.edge, part))
}

/**
 * The land of one tab, for the one that turns into it as the tab comes on screen: the lock's, or that of the tab before.
 * While it is [turnedInto], the tab's figures are to be there at once instead of growing out of the ground. While it
 * [turns] itself, the sky and the sun are not the tab's to draw any more: it leaves them open, on a layer of its own.
 */
@Stable
class LandHere(internal val turnedInto: () -> Boolean, internal val turns: () -> Boolean) {
    /** Says where the land is on the screen. Set by the tab for as long as it has one. */
    internal var look: (() -> Standing?)? = null

    /** Null while another page lies over the tab, or while the tab is scrolled away from its beginning. */
    internal fun standing(): Standing? = Snapshot.withoutReadObservation { look?.invoke() }
}

/** The land of the tab around this. */
val LocalLandHere = staticCompositionLocalOf<LandHere?> { null }

/**
 * What lies under the lock, or under what the app opens with. Whatever [covers] it turns into the [land] of the tab there as
 * the app opens: its sun goes to where the tab has it, and the hill with the keys on it becomes the one with your figures.
 */
@Stable
class LandAhead(val covers: () -> Boolean) {
    internal var land: LandHere? = null
    private var looked = false
    private var ahead: Standing? = null

    /** The land to turn into, once what is over it [leaves]. It is looked for once: from then on it stays where it is. */
    internal fun at(leaves: Float): Standing? {
        if (leaves == 0f) {
            looked = false
            ahead = null
        } else if (!looked) {
            looked = true
            ahead = land?.standing()
        }
        return ahead
    }

    /** How much there is left to see of what [leaves]. */
    internal fun left(leaves: Float): Float = if (at(leaves) != null) Turning.left(leaves) else ((1f - leaves) / 0.42f).coerceAtMost(1f)
}

/** For the tabs, and for what covers them. */
val LocalLandAhead = staticCompositionLocalOf<LandAhead?> { null }

/** One land turning into another: how far it is once it has gone some part of the way, both from 0 to 1. */
internal object Turning {
    private const val THERE_AT = 0.9f

    /** How far the sun and the hills are. They arrive before the end, and without an abrupt stop. */
    fun turned(way: Float): Float = (1f - (way / THERE_AT).coerceAtMost(1f)).let { 1f - it * it }

    /** How much there is left to see of the one that turns. It only goes once it is as good as the same as the other. */
    fun left(way: Float): Float = ((1f - way) / 0.28f).coerceAtMost(1f)

    /** What is left of the paper of the closest hill. The page that lies under this land shows through it from early on. */
    fun paper(way: Float): Float = 1f - ((turned(way) - 0.15f) / 0.6f).coerceIn(0f, 1f)
}

/**
 * The closest hill while one land turns [into] another. The page that comes shows through it, for which the land has to be a
 * layer of its own; but not the sky of that page, over which the hill still has to go down.
 */
internal fun DrawScope.drawTurningHill(edge: Ridge, into: Ridge, page: Color, way: Float) {
    val paper = Turning.paper(way)
    drawGround(edge, page.copy(alpha = paper), BlendMode.Src)
    if (paper < 1f) drawPath(edge.downTo(into), page)
}

/** The land of one tab turning into that of the next. */
@Immutable
internal class LandBetween(private val from: Standing, val to: Standing) {
    /** How far down there is anything but the plain ground, all the way. */
    val foot: Float = maxOf(from.edge.foot, to.edge.foot)

    fun at(way: Float): Standing = from.towards(to, Turning.turned(way))
}

/**
 * Draws the [land] over the tab that comes, which shows through its closest hill, and in the end is all there is to see.
 * There is none unless one turns into another. This is there all the same: so nothing has to be put together first, and no
 * picture can have the one without the other.
 */
@Composable
internal fun LandOnTheWay(land: () -> LandBetween?, way: () -> Float, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    Box(
        modifier.fillMaxSize().drawBehind {
            // Under the hills, which is most of the screen, there is only their paper. That needs no layer.
            val foot = land()?.foot ?: return@drawBehind
            if (foot < size.height) drawRect(colors.page, Offset(0f, foot), Size(size.width, size.height - foot), alpha = Turning.paper(way()))
        },
    ) {
        Spacer(
            Modifier
                .layout { measurable, constraints ->
                    val high = land()?.foot?.toInt()?.coerceIn(0, constraints.maxHeight) ?: 0
                    val here = measurable.measure(Constraints.fixed(constraints.maxWidth, high))
                    layout(here.width, here.height) { here.place(0, 0) }
                }
                .graphicsLayer {
                    alpha = if (land() == null) 0f else Turning.left(way())
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithCache {
                    val ray = ray(2 * hypot(size.width, size.height))
                    val point = sunPoint()
                    onDrawBehind {
                        val turns = land() ?: return@onDrawBehind
                        val now = turns.at(way())
                        drawRect(colors.land.sky)
                        drawRays(now.sun.middle, ray, colors.land.ray, turned = LEVEL)
                        drawSun(now.sun.middle, now.sun.radius, point, colors.land)
                        drawTurningHill(now.edge, turns.to.edge, colors.page, way())
                    }
                },
        )
    }
}

/** From one angle to another that looks the same as [to] because a shape repeats itself [every] so many degrees. */
internal fun turnTo(from: Float, to: Float, every: Float, part: Float): Float = lerp(from, to + every * floor((from - to) / every + 0.5f), part)
