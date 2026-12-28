package app.myfinance.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.components.roomBeside
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.LandAhead
import app.myfinance.ui.land.LandBetween
import app.myfinance.ui.land.LandHere
import app.myfinance.ui.land.LandOnTheWay
import app.myfinance.ui.land.LocalLandAhead
import app.myfinance.ui.land.LocalLandHere
import app.myfinance.ui.land.Turning
import app.myfinance.ui.motion.LocalLastTouched
import app.myfinance.ui.motion.LocalOnScreen
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.raises
import app.myfinance.ui.motion.rememberSliding
import app.myfinance.ui.theme.AppTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest

/** The places along the bottom of the app. What moves money is in the middle, between what moved and what it tells you. */
enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", AppIcons.House),
    ACTIVITY("Activity", AppIcons.List),
    PAY("Pay", AppIcons.PaperPlane),
    INSIGHTS("Insights", AppIcons.ChartBar),
    BUDGETS("Budgets", AppIcons.PiggyBank),
}

/**
 * From one tab to the next. When both have their beginning on screen, the land of the one turns into that of the other:
 * the sun goes over to where the next tab has it, and the closest hill becomes the figures of the other, with the page
 * coming through it. Otherwise the next tab comes in over the one you leave, a little from its own side.
 */
@Stable
private class TabMoves(first: Tab, private val ahead: LandAhead?) {
    var from by mutableStateOf<Tab?>(null)
        private set
    var to by mutableStateOf(first)
        private set
    var turning by mutableStateOf<LandBetween?>(null)
        private set
    private var clock by mutableStateOf(Animatable(1f))

    /** How much of the tab that is left could be seen when it was. */
    private var before = 1f
    private val lands = Tab.entries.associateWith { tab ->
        LandHere(turnedInto = { tab == to && (turning != null || ahead?.covers?.invoke() == true) }, turns = { tab == from && turning != null })
    }

    /** How far it is from the one to the other. Read it while drawing. */
    val way: Float get() = clock.value

    fun land(tab: Tab): LandHere = lands.getValue(tab)

    suspend fun goTo(tab: Tab) {
        if (tab != to) {
            // It has its place by the next picture, although nobody sees it yet.
            withFrameNanos {}
            val leaves = turning?.at(way) ?: land(to).standing()
            val comes = land(tab).standing()
            val turns = leaves != null && comes != null
            before = if (turns) shows(to) else 1f
            from = to
            to = tab
            turning = if (leaves != null && comes != null) LandBetween(leaves, comes) else null
            clock = Animatable(0f)
        }
        // Whoever taps another tab, and this one again before there is a picture of that, is still on the way to this one.
        if (from == null) return
        clock.animateTo(1f, Motion.turn())
        turning = null
        from = null
    }

    /** How much there is to see of a tab, from 0 to 1. */
    fun shows(tab: Tab): Float = when (tab) {
        to -> if (turning == null) way else 1f - Turning.left(way)
        from -> before
        else -> 0f
    }

    fun alpha(tab: Tab): Float = when {
        turning == null -> shows(tab)
        tab == to -> 1f
        tab == from -> before * (1f - way / LEAVES_BY).coerceAtLeast(0f)
        else -> 0f
    }

    /** What lies over what: the land that turns is between the two. */
    fun over(tab: Tab): Float = if (turning == null) (if (tab == to) 1f else 0f) else (if (tab == from) 2f else 0f)

    /** How far it is from its place, as part of the way it comes. */
    fun aside(tab: Tab): Float = if (tab == to && turning == null) (1f - way) * tab.compareTo(from ?: to).coerceIn(-1, 1) else 0f

    private companion object {
        const val LEAVES_BY = 0.4f
    }
}

/**
 * The tabs, one on top of the other. A tab that has been put together stays, scrolled where you left it, so switching
 * only shows another one ([TabMoves]). The ones you don't see aren't placed: they are not drawn, and neither a finger
 * nor a screen reader finds them.
 */
@Composable
fun TabPages(current: Tab, made: Collection<Tab>, modifier: Modifier = Modifier, page: @Composable (Tab) -> Unit) {
    val ahead = LocalLandAhead.current
    val moves = remember(ahead) { TabMoves(current, ahead) }
    LaunchedEffect(moves, current) { moves.goTo(current) }
    if (ahead != null) SideEffect { ahead.land = moves.land(current) }
    Box(modifier) {
        Tab.entries.forEach { tab ->
            if (tab == current || tab in made) {
                key(tab) { TabPage(tab, here = tab == current, moves) { page(tab) } }
            }
        }
        LandOnTheWay({ moves.turning }, { moves.way }, Modifier.zIndex(1f))
    }
}

@Composable
private fun TabPage(tab: Tab, here: Boolean, moves: TabMoves, content: @Composable () -> Unit) {
    val currentlyHere by rememberUpdatedState(here)
    val placed by remember { derivedStateOf { currentlyHere || tab == moves.to || tab == moves.from } }
    val leaves by remember { derivedStateOf { tab == moves.from } }
    // A tab made ahead of time grows to its full height a slice at a time, which adds a card or two of its list
    // each time. Made in one go it would hold up a single frame long enough to feel.
    var slices by remember { mutableIntStateOf(if (here) SLICES else 1) }
    val touched = LocalLastTouched.current
    LaunchedEffect(here) {
        if (here) slices = SLICES
        while (slices < SLICES) {
            touched.quietFor(QUIET_MS)
            withFrameNanos { slices++ }
        }
    }
    val appOpen = LocalOnScreen.current
    val onScreen = remember(appOpen) { derivedStateOf { tab == moves.to && appOpen.value } }
    CompositionLocalProvider(LocalOnScreen provides onScreen, LocalLandHere provides moves.land(tab)) {
        Box(
            (if (leaves) Modifier.pointerInput(Unit) { takeEverything() } else Modifier).fillMaxSize().layout { measurable, constraints ->
                val height = if (placed) constraints.maxHeight else constraints.maxHeight * slices / SLICES
                val page = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    if (placed) {
                        page.placeWithLayer(0, 0, zIndex = moves.over(tab)) {
                            alpha = moves.alpha(tab)
                            translationX = moves.aside(tab) * SHIFT.toPx()
                            if (moves.land(tab).turns()) compositingStrategy = CompositingStrategy.Offscreen
                        }
                    }
                }
            },
        ) { content() }
    }
}

/** A finger on a tab that is on its way out doesn't press anything there any more. */
private suspend fun PointerInputScope.takeEverything() {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

/** The current tab, each time it is tapped again. */
val LocalTabAgain = staticCompositionLocalOf<SharedFlow<Tab>> { MutableSharedFlow() }

/** A tab's list, which goes back to its top when the tab is tapped again. */
@Composable
fun rememberTabListState(tab: Tab): LazyListState {
    val list = rememberLazyListState()
    val again = LocalTabAgain.current
    LaunchedEffect(list, again) { again.collectLatest { if (it == tab) list.animateScrollToItem(0) } }
    return list
}

/** How much of the bottom of a tab lies under the floating bar: what is there last must be able to scroll out above it. */
val LocalBarRoom = staticCompositionLocalOf { 0.dp }

/** The room the bar takes, without what the system has below it. Its names grow with the text size set on the phone. */
@Composable
internal fun barRoom(): Dp = barHeight() + BAR_MARGIN

@Composable
private fun barHeight(): Dp = with(LocalDensity.current) { maxOf(BAR_HEIGHT, 44.dp + MaterialTheme.typography.labelSmall.lineHeight.toDp()) }

/**
 * The bar along the bottom with [tabs], floating over the page and dark in both modes: what scrolls under it fades
 * out. The chosen tab stands on a raised pill, which slides over to the next one and stretches on the way.
 */
@Composable
fun TabBar(current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier, tabs: List<Tab> = Tab.entries) {
    val haptics = LocalHapticFeedback.current
    val colors = AppTheme.colors
    val fade = colors.page
    Box(
        modifier
            .fillMaxWidth()
            .drawBehind { drawRect(Brush.verticalGradient(0f to fade.copy(alpha = 0f), 0.45f to fade.copy(alpha = 0.86f), 1f to fade)) }
            .padding(top = 28.dp)
            .navigationBarsPadding()
            .padding(start = ScreenPadding, end = ScreenPadding, bottom = BAR_MARGIN),
        contentAlignment = Alignment.Center,
    ) {
        val room = roomBeside(tabs.size, BAR_WIDTH, apart = 10.dp)
        val names = rememberFitting(tabs.map { it.label }, MaterialTheme.typography.labelSmall, room)
        Row(
            Modifier
                .widthIn(max = BAR_WIDTH)
                .shadow(8.dp, CircleShape)
                .background(colors.bar)
                .height(barHeight())
                .raises(rememberSliding(tabs.indexOf(current)), tabs.size, colors.barChosen, inset = 6.dp)
                .selectableGroup(),
        ) {
            tabs.forEach { tab ->
                TabItem(
                    tab,
                    selected = tab == current,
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

@Composable
private fun TabItem(tab: Tab, selected: Boolean, style: TextStyle, onClick: () -> Unit, modifier: Modifier) {
    val colors = AppTheme.colors
    val color by animateColorAsState(if (selected) colors.barInk else colors.barMuted, tween(180), label = "tab colour")
    val icon by animateColorAsState(if (selected) colors.land.sun else colors.barMuted, tween(180), label = "icon colour")
    // The icon hops when it is chosen: it starts a little smaller and springs to size.
    val hop = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) hop.animateTo(1f, Motion.lively(stiffness = 380f)) else hop.snapTo(0.8f)
    }
    val press = remember { MutableInteractionSource() }
    Column(
        modifier
            .fillMaxHeight()
            .indication(press, Sinks)
            .selectable(selected, press, indication = null, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Icon(
            tab.icon,
            contentDescription = null,
            tint = icon,
            modifier = Modifier.size(24.dp).graphicsLayer {
                val size = if (selected) hop.value else 1f
                scaleX = size
                scaleY = size
            },
        )
        Text(tab.label, style = style, color = color, maxLines = 1)
    }
}

/** Work that can wait does so until the screen hasn't been touched for this long. */
internal const val QUIET_MS = 700L
private val SHIFT = 36.dp
private val BAR_HEIGHT = 66.dp
private val BAR_WIDTH = 460.dp
private val BAR_MARGIN = 10.dp
private const val SLICES = 10
