package app.myfinance.ui.land

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import app.myfinance.ui.motion.LocalCovered
import app.myfinance.ui.motion.PullDown
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppColors
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.OnSky
import kotlin.math.hypot

/**
 * The sun over a tab: where its middle is, and how far out it goes. It can have [turned] a little and [shine] more than it
 * does, with the rays across the sky [leaning] that way.
 */
@Immutable
internal data class SunAt(val middle: Offset, val radius: Float, val turned: Float = 0f, val shine: Float = 1f, val leaning: Float = 0f)

/** What a tab has under its words. It is made for a size, and drawn again for whatever moves in it. */
internal interface Scenery {
    /** How it is once nothing moves any more. */
    fun standing(): Standing

    /** Where the sun is now. The rays across the sky go out from there. */
    fun DrawScope.sun(): SunAt = standing().sun

    /** What it stands in front of. */
    fun DrawScope.behind() {}

    /** What stands in front of it, down to the page. */
    fun DrawScope.hills()
}

/**
 * For a page whose figures are no line over the days: the hills that the app opens on, with the sun high on the right.
 * [low] ones leave the room to a page that has much to tap. The sun stands beside its first words then.
 */
internal class OpenLand(density: Density, private val size: Size, top: Float, private val colors: AppColors, low: Boolean = false) :
    Scenery, Density by density {
    private val land = LandHills(this, size, colors.land.hills, colors.page, colors.print)
    private val stand = if (low) {
        Stand(
            sun = Offset(size.width - SUN_ASIDE.toPx(), 34.dp.toPx()),
            radius = 30.dp.toPx(),
            face = 0f,
            hills = size.height - 34.dp.toPx(),
            apart = 24.dp.toPx(),
            steep = 0.5f,
        )
    } else {
        Stand(
            sun = Offset(size.width - SUN_ASIDE.toPx(), top + 4.dp.toPx()),
            radius = 34.dp.toPx(),
            face = 0f,
            hills = size.height - 52.dp.toPx(),
            apart = 32.dp.toPx(),
            steep = 0.72f,
        )
    }

    override fun standing() = Standing(SunAt(stand.sun, stand.radius), land.closest(stand))

    override fun DrawScope.hills() = land.run { draw(stand, time = null) }

    companion object {
        val HIGH = 122.dp
        val LOW = 78.dp

        /** From the right side to the middle of the sun, and to where the words beside it have to end. */
        private val SUN_ASIDE = 64.dp
        val BESIDE = 112.dp
    }
}

/**
 * What a tab begins with: its [words] on the sky, and under them the hills, [high] up from the page. The hills are the
 * figures that the tab is about, drawn by its [scenery], which is told from where down there is room for it. The sky goes
 * on [above] this, behind the bar over the page, and is scrolled away together with it.
 */
@Composable
internal fun LandPart(
    above: Dp,
    high: Dp,
    scenery: (density: Density, size: Size, top: Float) -> Scenery,
    modifier: Modifier = Modifier,
    /** For the hills alone: what they say to a screen reader, and what a finger on them does. */
    hills: Modifier = Modifier,
    /** Has the hills go down with the page while the words stay where they are. What is [between] them shows up then. */
    pull: PullDown? = null,
    between: @Composable () -> Unit = {},
    words: @Composable ColumnScope.() -> Unit,
) {
    val land = AppTheme.colors.land
    val tab = LocalLandHere.current
    val turns = { tab?.turns?.invoke() == true }
    val place = rememberLandPlace(high, scenery)
    val sky = if (pull == null) above else above + PullDown.MOST
    Box(
        modifier.fillMaxWidth().onPlaced { place.at = it }.drawBehind {
            // Nor is there anything of the page behind the sky.
            val up = sky.toPx()
            if (turns()) drawRect(Color.Black, Offset(0f, -up), Size(size.width, size.height + up), blendMode = BlendMode.Clear)
        },
    ) {
        Spacer(
            Modifier
                .matchParentSize()
                .layout { measurable, constraints ->
                    val up = sky.roundToPx()
                    val all = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + up))
                    layout(constraints.maxWidth, constraints.maxHeight) { all.place(0, -up) }
                }
                // Once drawn it is a picture that Android only moves as the page is scrolled, or as one tab comes over another.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val up = sky.roundToPx().toFloat()
                    val here = Size(size.width, size.height - up).let { scenery(this, it, it.height - high.toPx()) }
                    val ray = ray(hypot(size.width, size.height))
                    val point = sunPoint()
                    onDrawBehind {
                        val open = turns()
                        if (!open) drawRect(land.sky)
                        inset(0f, up, 0f, 0f) {
                            val sun = with(here) { sun() }
                            if (!open) drawRays(sun.middle, ray, land.ray, turned = LEVEL + sun.leaning)
                            with(here) { behind() }
                            if (!open) drawSun(sun.middle, sun.radius, point, land, sun.shine, sun.turned)
                            with(here) { hills() }
                        }
                    }
                },
        )
        Column(Modifier.fillMaxWidth()) {
            OnSky { Column(Modifier.fillMaxWidth().staysUp(pull).arrives(), content = words) }
            Box(Modifier.fillMaxWidth().height(high)) {
                Spacer(hills.matchParentSize())
                OnSky { Box(Modifier.staysUp(pull)) { between() } }
            }
        }
    }
}

/** Where it is while the land around it is drawn down. */
private fun Modifier.staysUp(pull: PullDown?): Modifier = if (pull == null) this else graphicsLayer { translationY = -pull.down }

/** Where a [LandPart] is on the screen. */
private class LandPlace {
    var at: LayoutCoordinates? = null
}

/** Has the tab around this know where its land is, for another one to turn into it. */
@Composable
private fun rememberLandPlace(high: Dp, scenery: (Density, Size, Float) -> Scenery): LandPlace {
    val place = remember { LandPlace() }
    val tab = LocalLandHere.current ?: return place
    val density = LocalDensity.current
    val covered = LocalCovered.current
    val now by rememberUpdatedState(scenery)
    DisposableEffect(tab, density, high) {
        val look = {
            place.at?.takeIf { it.isAttached && !covered.value }?.let { here ->
                val size = here.size.toSize()
                now(density, size, size.height - with(density) { high.toPx() }).standing().movedBy(here.positionInRoot())
            }
        }
        tab.look = look
        onDispose { if (tab.look === look) tab.look = null }
    }
    return place
}

/** How much of the sky is still to be seen under the bar over a [list] that begins with a [LandPart]: 1 before it is scrolled, 0 once the page has come up to the bar. */
internal fun skyUnderBar(list: LazyListState, soft: Float): Float {
    if (list.firstVisibleItemIndex > 0) return 0f
    val land = list.layoutInfo.visibleItemsInfo.firstOrNull() ?: return 1f
    return ((land.offset + land.size) / soft).coerceIn(0f, 1f)
}

/** The hem of the sky over what is scrolled under it: a row of small zigzags, [deep] as far as they have come down. */
internal fun DrawScope.drawHem(color: Color, hem: Path, deep: Float) {
    if (deep <= 0f) return
    translate(top = size.height - 0.5f) { drawPath(hem, color, alpha = deep) }
}

/** The zigzags of [drawHem] from one side to the other of something [width] across. */
internal fun Density.hem(width: Float): Path = Path().apply {
    val wave = 14.dp.toPx()
    val rise = 5.dp.toPx()
    // An even number of them, so that both sides end alike.
    val count = (width / wave).toInt().coerceAtLeast(1)
    val each = width / count
    moveTo(0f, 0f)
    repeat(count) { i ->
        lineTo((i + 0.5f) * each, rise)
        lineTo((i + 1) * each, 0f)
    }
    close()
}
