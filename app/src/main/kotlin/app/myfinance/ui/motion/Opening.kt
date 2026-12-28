package app.myfinance.ui.motion

import android.os.SystemClock
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.myfinance.ui.theme.AppTheme
import kotlinx.coroutines.delay

// A screen opens out of what was tapped: the card, row or button grows into it, and it shrinks back there when it
// closes. The screen underneath steps back a little and darkens. All of it is one layer moving, clipped and faded,
// so it costs the same whatever is on the screen.

/** Something on screen that a screen can open out of, in the window's pixels, with its [picture] once it was drawn. */
data class Origin(val bounds: Rect, val corner: Float, val picture: Picture? = null)

/**
 * What something on screen looks like, to draw it a second time: on the sheet of the screen that opens out of it. So
 * the card itself seems to grow, and is there again when the screen folds back into it.
 */
@Stable
class Picture internal constructor(private val graphics: GraphicsContext) {
    private val layer = graphics.createGraphicsLayer()

    /** False before it was drawn, and once what it shows has left the screen for good. */
    val there: Boolean get() = !layer.isReleased && layer.size.width > 0

    /** Draws the content where it is, and keeps what it looks like. */
    internal fun ContentDrawScope.take() {
        layer.record { this@take.drawContent() }
        drawLayer(layer)
    }

    /** Draws it once more, as wide as what is drawn on, at the top. */
    internal fun DrawScope.show(alpha: Float) {
        if (alpha <= 0f || !there) return
        val scale = size.width / layer.size.width
        val canvas = drawContext.canvas
        if (alpha < 1f) canvas.saveLayer(Rect(Offset.Zero, Size(size.width, layer.size.height * scale)), Paint().also { it.alpha = alpha })
        scale(scale, pivot = Offset.Zero) { drawLayer(layer) }
        if (alpha < 1f) canvas.restore()
    }

    internal fun drop() {
        if (!layer.isReleased) graphics.releaseGraphicsLayer(layer)
    }
}

/** What was last touched, and when. */
@Stable
class LastTouched {
    private var at: Long? = null

    var origin: Origin? = null
        private set

    fun set(bounds: Rect, corner: Float, picture: Picture? = null) {
        at = SystemClock.uptimeMillis()
        if (bounds.width > 0 && bounds.height > 0) origin = Origin(bounds, corner, picture)
    }

    /** What was touched in the last [millis], if anything was. */
    fun within(millis: Long): Origin? = origin?.takeIf { at?.let { SystemClock.uptimeMillis() - it <= millis } == true }

    /** Waits until nothing has been touched for [millis]. */
    suspend fun quietFor(millis: Long) {
        while (true) {
            val left = (at ?: return) + millis - SystemClock.uptimeMillis()
            if (left <= 0) return
            delay(left)
        }
    }
}

val LocalLastTouched = staticCompositionLocalOf { LastTouched() }

/** Notes every touch, so a screen opens from under the finger when nothing better is known (see [opensNext]). */
fun Modifier.notesTouches(touched: LastTouched): Modifier = pointerInput(touched) {
    val reach = 24.dp.toPx()
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press) touched.set(Rect(event.changes.first().position, reach), reach)
        }
    }
}

/** The next screen opens out of this when it is tapped; [corner] is how round it is. */
fun Modifier.opensNext(corner: Dp = 0.dp): Modifier = this then OpensNextElement(corner)

private data class OpensNextElement(val corner: Dp) : ModifierNodeElement<OpensNextNode>() {
    override fun create() = OpensNextNode(corner)

    override fun update(node: OpensNextNode) {
        node.corner = corner
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "opensNext"
        properties["corner"] = corner
    }
}

private class OpensNextNode(var corner: Dp) :
    Modifier.Node(), PointerInputModifierNode, DrawModifierNode, CompositionLocalConsumerModifierNode {
    /** Kept from the first touch on, so that what nobody touches costs nothing. */
    private var picture: Picture? = null

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        // The first pass goes from the outside in, so a row in a card has the last word over the card.
        if (pass != PointerEventPass.Initial || pointerEvent.type != PointerEventType.Press) return
        if (picture == null) {
            picture = Picture(requireGraphicsContext())
            invalidateDraw()
        }
        currentValueOf(LocalLastTouched).set(requireLayoutCoordinates().boundsInRoot(), with(requireDensity()) { corner.toPx() }, picture)
    }

    override fun ContentDrawScope.draw() {
        val picture = picture
        if (picture == null) drawContent() else with(picture) { take() }
    }

    override fun onCancelPointerInput() = Unit

    override fun onReset() = forget()

    override fun onDetach() = forget()

    private fun forget() {
        picture?.drop()
        picture = null
    }
}

/** The screens opened over the tabs: what each came out of, and which one is on top while two are showing. */
@Stable
class Openings(private val touched: LastTouched) {
    private val origins = mutableMapOf<String, Origin?>()

    /** The screen that is opening or closing. The one under it only steps back. */
    var top by mutableStateOf<String?>(null)
        private set
    var closing by mutableStateOf(false)
        private set

    fun opening(screen: String) {
        top = screen
        closing = false
    }

    fun closing(screen: String) {
        top = screen
        closing = true
    }

    /** What [screen] opened out of: whatever was touched last, the first time this is asked. */
    fun originOf(screen: String): Origin? {
        if (screen !in origins) origins[screen] = touched.origin
        return origins[screen]
    }
}

/** How open a screen in a NavHost is, from 0 to 1. Follows the finger during a back swipe. */
@Composable
fun AnimatedContentScope.howOpen(openings: Openings) =
    transition.animateFloat({ if (openings.closing) Motion.close() else Motion.settle() }, label = "open") { state ->
        if (state == EnterExitState.Visible) 1f else 0f
    }

/**
 * A screen in a NavHost: opens out of what was tapped, and steps back when another opens over it. What is on it comes
 * and goes on a sheet that starts out as the very thing that was tapped, or as a blank card when nobody knows what
 * that looked like, so its words never show through those underneath.
 */
@Composable
fun AnimatedContentScope.OpeningScreen(id: String, openings: Openings, content: @Composable () -> Unit) {
    val origin = remember(id) { openings.originOf(id) }
    val opening = howOpen(openings)
    val open by opening
    val opened = remember(opening) { derivedStateOf { opening.value == 1f } }
    val colors = AppTheme.colors
    val page = MaterialTheme.colorScheme.background
    Box(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                drawContent()
                if (openings.top != id) dim(1f - open)
            }
            .graphicsLayer { if (openings.top == id) openFrom(origin, open) else stepBack(1f - open) }
            .drawWithContent {
                val moving = openings.top == id && open < 1f
                if (moving) drawRect(lerp(colors.box, page, open))
                drawContent()
                if (moving) origin?.picture?.run { show(alpha = Opening.pictureAt(open)) }
                if (moving && colors.dark) edge(origin, open)
            },
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                if (openings.top != id) return@graphicsLayer
                alpha = Opening.wordsAt(open)
                asPicture(open != 1f)
            },
        ) { CompositionLocalProvider(LocalOpened provides opened, content = content) }
    }
}

/** Whether the screen around this has opened all the way. What would get in the way of that, such as the keyboard, waits for it. */
val LocalOpened = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(true) }

/** Steps back under an opening screen: [covered] says how far that one is, from 0 to 1. */
fun Modifier.stepsBack(covered: () -> Float): Modifier = this
    .drawWithContent {
        drawContent()
        dim(covered())
    }
    .graphicsLayer { stepBack(covered()) }

private fun DrawScope.dim(covered: Float) {
    if (covered > 0f) drawRect(Color.Black, alpha = (covered * DIM).coerceIn(0f, 1f))
}

private fun GraphicsLayerScope.stepBack(covered: Float) {
    val scale = 1f - STEP_BACK * covered.coerceIn(0f, 1f)
    scaleX = scale
    scaleY = scale
    asPicture(covered > 0f)
}

/** While a page [moves] it is a picture of itself that gets larger or smaller. Otherwise all its words are drawn anew in every size on the way. */
private fun GraphicsLayerScope.asPicture(moves: Boolean) {
    if (moves) compositingStrategy = CompositingStrategy.Offscreen
}

/** A thin light rim around an opening screen. In the dark, dimming what is behind it isn't enough to set it apart. */
private fun DrawScope.edge(origin: Origin?, open: Float) {
    val at = placeOf(origin, size, open)
    val line = 1.dp.toPx() / at.scale
    drawRoundRect(
        Color.White,
        topLeft = Offset(line / 2, line / 2),
        size = Size(size.width - line, at.height - line),
        cornerRadius = CornerRadius(at.corner - line / 2),
        style = Stroke(line),
        alpha = 0.16f * ((1f - open) / 0.12f).coerceIn(0f, 1f),
    )
}

private fun Density.placeOf(origin: Origin?, window: Size, open: Float): Opening =
    Opening.at(origin ?: nowhere(window, this), window, open, SCREEN_CORNER.toPx(), pictured = origin?.picture?.there == true)

private fun GraphicsLayerScope.openFrom(origin: Origin?, open: Float) {
    if (open == 1f || size.minDimension <= 0f) return
    val at = placeOf(origin, size, open)
    transformOrigin = TransformOrigin(0f, 0f)
    translationX = at.left
    translationY = at.top
    scaleX = at.scale
    scaleY = at.scale
    alpha = at.alpha
    shape = TopRounded(at.height, at.corner)
    clip = true
}

/** For a screen that wasn't opened by a tap: it grows a little from the middle. */
private fun nowhere(size: Size, density: Density): Origin {
    val inset = Offset(size.width * 0.06f, size.height * 0.06f)
    return Origin(Rect(inset.x, inset.y, size.width - inset.x, size.height - inset.y), with(density) { SCREEN_CORNER.toPx() })
}

/** Where a screen is on its way from [Origin] to the whole window. [height] and [corner] are in the screen's own pixels, before [scale]. */
internal data class Opening(val left: Float, val top: Float, val scale: Float, val height: Float, val corner: Float, val alpha: Float) {
    companion object {
        /**
         * The screen is as wide as the thing it opens out of and shows as much of its top as fits there; it grows
         * from that to full size as [open] goes from 0 to 1. A sheet with the thing's picture on it is there from the
         * start. A blank one fades in over the thing at the very start, and out again there when it closes.
         */
        fun at(from: Origin, window: Size, open: Float, screenCorner: Float, pictured: Boolean): Opening {
            val scale = lerp(from.bounds.width / window.width, 1f, open)
            // As round as what it opens out of, then as a floating card, then square once it fills the window.
            val corner = lerp(from.corner, screenCorner, (open / 0.5f).coerceIn(0f, 1f)) * ((1f - open) / 0.12f).coerceIn(0f, 1f)
            return Opening(
                left = lerp(from.bounds.left, 0f, open),
                top = lerp(from.bounds.top, 0f, open),
                scale = scale,
                height = lerp(from.bounds.height, window.height, open) / scale,
                corner = corner / scale,
                alpha = if (pictured) 1f else (open / SHEET_THERE).coerceIn(0f, 1f),
            )
        }

        /** How strong the picture of what was tapped is: all there at the start, gone soon after the words come in. */
        fun pictureAt(open: Float): Float = 1f - ((open - PICTURE_STAYS) / 0.3f).coerceIn(0f, 1f)

        /** How strong what is on the sheet is: nothing until the sheet hides what is underneath. */
        fun wordsAt(open: Float): Float = ((open - SHEET_THERE) / 0.3f).coerceIn(0f, 1f)

        private const val SHEET_THERE = 0.16f
        private const val PICTURE_STAYS = 0.06f
    }
}

/** The top [height] pixels of a layer, with rounded corners. */
private class TopRounded(private val height: Float, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(Rect(0f, 0f, size.width, height), CornerRadius(corner)))
}

private const val DIM = 0.34f
private const val STEP_BACK = 0.05f
private val SCREEN_CORNER = 28.dp
