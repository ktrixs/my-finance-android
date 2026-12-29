package app.myfinance.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.components.roomBeside
import app.myfinance.ui.land.SUN_POINTS
import app.myfinance.ui.land.drawSun
import app.myfinance.ui.land.sunPoint
import app.myfinance.ui.motion.LocalOnScreen
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.theme.AppTheme
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How much of the bottom of a tab lies under the bar and the sun over it: what is there last must be able to scroll out above them. */
val LocalBarRoom = staticCompositionLocalOf { 0.dp }

/** The room that the bar takes with the sun over it, without what the system has below. Its names grow with the text size set on the phone. */
@Composable
internal fun barRoom(): Dp = barHeight() + SUN_OVER

@Composable
private fun barHeight(): Dp = with(LocalDensity.current) { maxOf(BAR_HEIGHT, 45.dp + MaterialTheme.typography.labelSmall.lineHeight.toDp()) }

/**
 * The bar along the bottom with [tabs]: ground to stand on, white by day and dark at night. It rises to a hill under the open
 * tab, with the sun coming up behind it. When another tab is opened the sun rolls over there and takes the hill along, and
 * the icons light up as it comes past.
 */
@Composable
fun TabBar(current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier, tabs: List<Tab> = Tab.entries) {
    val haptics = LocalHapticFeedback.current
    val sun = rememberSunAlong(tabs.indexOf(current))
    val room = roomBeside(tabs.size, BAR_WIDTH, apart = 8.dp, edges = BAR_EDGE)
    val names = rememberFitting(tabs.map { it.label }, MaterialTheme.typography.labelSmall, room)
    Box(modifier.fillMaxWidth().graphicsLayer().clearsUpAbove(), contentAlignment = Alignment.TopCenter) {
        // What lies under the ground can't be tapped through it.
        Box(Modifier.matchParentSize().padding(top = SUN_OVER).pointerInput(Unit) {})
        Row(
            Modifier
                .padding(top = SUN_OVER)
                .navigationBarsPadding()
                .padding(horizontal = BAR_EDGE)
                .widthIn(max = BAR_WIDTH)
                .fillMaxWidth()
                .height(barHeight())
                .ground(sun, tabs.size)
                .selectableGroup(),
        ) {
            tabs.forEachIndexed { place, tab ->
                TabItem(
                    tab,
                    selected = tab == current,
                    lit = { sun.lights(place) },
                    style = names,
                    onClick = {
                        if (tab != current) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(tab)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** The sun on its way along the bar. Read what it says while drawing. */
@Stable
private class SunAlong(place: Int, up: Boolean) {
    private val along = Animatable(place.toFloat())
    private val rising = Animatable(if (up) 1f else 0f)

    /** Where it is, counted in tabs from the first. */
    val at: Float get() = along.value

    /** How far it and the hill in front of it have come up, from 0 to 1 and a little past that. */
    val up: Float get() = rising.value

    /** How quickly it goes, from 0 to 1. */
    val rolls: Float get() = (abs(along.velocity) / QUICK).coerceAtMost(1f)

    /** How much light the tab at [place] has of it, from 0 to 1. */
    fun lights(place: Int): Float = (1f - abs(at - place)).coerceAtLeast(0f)

    suspend fun goTo(place: Int) {
        along.animateTo(place.toFloat(), Motion.lively(stiffness = 300f))
    }

    /** Up from behind the edge, once the app is [open]. */
    suspend fun rise(open: Boolean) {
        if (!open) return rising.snapTo(0f)
        if (rising.value == 1f) return
        delay(RISES_AFTER_MS)
        rising.animateTo(1f, Motion.lively(stiffness = 140f))
    }

    private companion object {
        /** In tabs a second. */
        const val QUICK = 11f
        const val RISES_AFTER_MS = 160L
    }
}

@Composable
private fun rememberSunAlong(place: Int): SunAlong {
    val open by LocalOnScreen.current
    val sun = remember { SunAlong(place, up = open) }
    LaunchedEffect(sun, place) { sun.goTo(place) }
    LaunchedEffect(sun, open) { sun.rise(open) }
    return sun
}

/** What is scrolled up to the bar fades out over it, so that the sun has nothing behind it. */
@Composable
private fun Modifier.clearsUpAbove(): Modifier {
    val page = AppTheme.colors.page
    return drawWithCache {
        val over = Size(size.width, SUN_OVER.toPx())
        val clears = Brush.verticalGradient(0f to page.copy(alpha = 0f), 0.75f to page.copy(alpha = 0.9f), 1f to page, endY = over.height)
        onDrawBehind { drawRect(clears, size = over) }
    }
}

/** The ground under [count] tabs of the same width, from one side of the screen to the other and down to its bottom, with the [sun] behind its hill. */
@Composable
private fun Modifier.ground(sun: SunAlong, count: Int): Modifier {
    val colors = AppTheme.colors
    return drawWithCache {
        val point = sunPoint()
        val edge = Path()
        val hill = Path()
        val far = FAR.toPx()
        val radius = SUN.toPx()
        val lit = LIT.toPx()
        // The edge is in ink where the sun is, and hardly there elsewhere.
        val ink = Brush.horizontalGradient(0f to colors.line, 0.32f to colors.ink, 0.68f to colors.ink, 1f to colors.line, startX = -lit, endX = lit)
        val glow = if (colors.dark) radius * 2.7f else 0f
        val shine = if (glow > 0f) Brush.radialGradient(0f to colors.land.sun.copy(alpha = 0.3f), 1f to colors.land.sun.copy(alpha = 0f), center = Offset.Zero, radius = glow) else null
        val line = Stroke(2.dp.toPx(), join = StrokeJoin.Miter)
        onDrawBehind {
            val toRight = if (layoutDirection == LayoutDirection.Rtl) -1 else 1
            val across = size.width / 2 + toRight * (sun.at + 0.5f - count / 2f) * size.width / count
            // On the way it is a low wave, and stands up where it stops.
            val high = HILL.toPx() * sun.up * (1f - 0.5f * sun.rolls)
            val side = HILL_SIDE.toPx() * (1f + 0.35f * sun.rolls)
            val middle = Offset(0f, -SUN_UP.toPx() * sun.up + (1f - sun.up) * radius * 1.3f)
            withTransform({ translate(across, 0f) }) {
                shine?.let { drawCircle(it, glow, middle, alpha = sun.up.coerceIn(0f, 1f)) }
                drawSun(middle, radius, point, colors.land, turned = 180f / SUN_POINTS + toRight * sun.at * TURNS_A_TAB)
                hill.rewind()
                hill.moveTo(-side, 1f)
                hill.lineTo(0f, -high)
                hill.lineTo(side, 1f)
                hill.close()
                drawPath(hill, colors.bar)
                drawRect(colors.bar, Offset(-far, 0f), Size(2 * far, size.height + far))
                edge.rewind()
                edge.moveTo(-far, 0f)
                edge.lineTo(-side, 0f)
                edge.lineTo(0f, -high)
                edge.lineTo(side, 0f)
                edge.lineTo(far, 0f)
                drawPath(edge, ink, style = line)
            }
        }
    }
}

@Composable
private fun TabItem(tab: Tab, selected: Boolean, lit: () -> Float, style: TextStyle, onClick: () -> Unit, modifier: Modifier) {
    val colors = AppTheme.colors
    val press = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    val stirred = remember { Animatable(0f) }
    Column(
        modifier
            .fillMaxHeight()
            .indication(press, Sinks)
            .selectable(selected, press, indication = null, role = Role.Tab) {
                scope.launch {
                    stirred.snapTo(1f)
                    stirred.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 420f))
                }
                onClick()
            }
            .graphicsLayer { translationY = -LIFT.toPx() * lit() },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(11.dp))
        TabIcon(tab, lit) { stirred.value }
        Spacer(Modifier.height(3.dp))
        BasicText(tab.label, style = style, maxLines = 1, color = { lerp(colors.muted, colors.ink, lit()) })
    }
}

/** The icon of a [tab], drawn in lines. It fills up from below as the sun comes to it ([lit]), and has a move of its own when it is tapped. */
@Composable
private fun TabIcon(tab: Tab, lit: () -> Float, off: () -> Float) {
    val colors = AppTheme.colors
    val lines = rememberVectorPainter(tab.lines)
    val full = rememberVectorPainter(tab.icon)
    Spacer(
        Modifier.size(ICON).graphicsLayer { stirs(tab, off()) }.drawBehind {
            val level = lit()
            if (level < 1f) with(lines) { draw(size, alpha = 1f - level * level, colorFilter = ColorFilter.tint(colors.muted)) }
            if (level > 0f) clipRect(top = size.height * (1f - level)) { with(full) { draw(size, colorFilter = ColorFilter.tint(colors.ink)) } }
        },
    )
}

/** What the icon of a [tab] does when it is tapped. [off] is how far it still is from its place: 1 at first, then 0 and a little past it. */
private fun GraphicsLayerScope.stirs(tab: Tab, off: Float) = when (tab) {
    Tab.HOME -> {
        // The house stands up,
        transformOrigin = TransformOrigin(0.5f, 0.9f)
        scaleY = 1f - 0.4f * off
        scaleX = 1f + 0.16f * off
    }
    Tab.ACTIVITY -> {
        // the receipt comes out of the till,
        transformOrigin = TransformOrigin(0.5f, 0.1f)
        scaleY = 1f - 0.6f * off
    }
    Tab.PAY -> {
        // the plane comes flying,
        translationX = -0.4f * size.width * off
        translationY = 0.4f * size.height * off
    }
    Tab.INSIGHTS -> {
        // the bars grow,
        transformOrigin = TransformOrigin(0.5f, 0.84f)
        scaleY = 1f - 0.6f * off
    }
    Tab.BUDGETS -> {
        // and the pig nods.
        transformOrigin = TransformOrigin(0.3f, 0.86f)
        rotationZ = 18f * off
    }
}

private val BAR_HEIGHT = 60.dp
private val BAR_WIDTH = 460.dp
private val BAR_EDGE = 6.dp
private val ICON = 24.dp

/** How much higher the open tab stands. */
private val LIFT = 2.dp

/** The hill under the open tab: how high it is, and how far it goes to each side. */
private val HILL = 15.dp
private val HILL_SIDE = 52.dp

/** The sun behind it, how far its middle is over the ground, and how far its points come up over that. */
private val SUN = 24.dp
private val SUN_UP = 6.dp
private val SUN_OVER = 36.dp

/** How far to each side the edge of the ground is lit. */
private val LIT = 150.dp

/** Further than any screen goes. */
private val FAR = 2_000.dp

/** How far the sun turns from one tab to the next, in degrees: as far as it would on the ground, and so that it looks the same there. */
private const val TURNS_A_TAB = 180f
