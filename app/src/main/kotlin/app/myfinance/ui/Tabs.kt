package app.myfinance.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.components.roomBeside
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.LocalLastTouched
import app.myfinance.ui.motion.LocalOnScreen
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.raises
import app.myfinance.ui.motion.rememberSliding
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** The places along the bottom of the app. What moves money is in the middle, between what moved and what it tells you. */
enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", AppIcons.Home),
    ACTIVITY("Activity", AppIcons.ReceiptLong),
    PAY("Pay", AppIcons.Send),
    INSIGHTS("Insights", AppIcons.Insights),
    BUDGETS("Budgets", AppIcons.Savings),
}

/**
 * The tabs, one on top of the other. A tab that has been put together stays, scrolled where you left it, so
 * switching only fades one out and slides the next in. The ones you don't see aren't placed: they are not drawn,
 * and neither a finger nor a screen reader finds them.
 */
@Composable
fun TabPages(current: Tab, made: Collection<Tab>, modifier: Modifier = Modifier, page: @Composable (Tab) -> Unit) {
    Box(modifier) {
        Tab.entries.forEach { tab ->
            if (tab == current || tab in made) {
                key(tab) { TabPage(tab, current) { page(tab) } }
            }
        }
    }
}

@Composable
private fun TabPage(tab: Tab, current: Tab, content: @Composable () -> Unit) {
    val here = tab == current
    // The first tab is simply there when the app opens; any other comes in, even the first time.
    val shown = remember { Animatable(if (here && tab == Tab.HOME) 1f else 0f) }
    // -1 while it waits to the left of the current tab, 1 to the right.
    val side = remember { Animatable(tab.compareTo(current).coerceIn(-1, 1).toFloat()) }
    LaunchedEffect(current) {
        launch { side.animateTo(tab.compareTo(current).coerceIn(-1, 1).toFloat(), Motion.settle()) }
        shown.animateTo(if (here) 1f else 0f, if (here) tween(220, delayMillis = 50) else tween(110))
    }
    val currentlyHere by rememberUpdatedState(here)
    val placed by remember { derivedStateOf { currentlyHere || shown.value > 0f } }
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
    val onScreen = remember(appOpen) { derivedStateOf { currentlyHere && appOpen.value } }
    CompositionLocalProvider(LocalOnScreen provides onScreen) {
        Box(
            Modifier.fillMaxSize().layout { measurable, constraints ->
                val height = if (placed) constraints.maxHeight else constraints.maxHeight * slices / SLICES
                val page = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    if (placed) {
                        page.placeWithLayer(0, 0, zIndex = if (currentlyHere) 1f else 0f) {
                            alpha = shown.value
                            translationX = side.value * SHIFT.toPx()
                        }
                    }
                }
            },
        ) { content() }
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
private fun barHeight(): Dp = with(LocalDensity.current) { maxOf(BAR_HEIGHT, 43.dp + MaterialTheme.typography.labelMedium.lineHeight.toDp()) }

/**
 * The bar along the bottom with [tabs], floating over the page: what scrolls under it fades out. The chosen tab
 * stands on a raised pill, which slides over to the next one and stretches on the way.
 */
@Composable
fun TabBar(current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier, tabs: List<Tab> = Tab.entries) {
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val fade = scheme.background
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
        val names = rememberFitting(tabs.map { it.label }, MaterialTheme.typography.labelMedium, room)
        Row(
            Modifier
                .widthIn(max = BAR_WIDTH)
                .shadow(10.dp, CircleShape)
                .background(scheme.surfaceContainerHigh)
                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.7f), CircleShape)
                .height(barHeight())
                .raises(rememberSliding(tabs.indexOf(current)), tabs.size, scheme.surfaceBright, inset = 5.dp)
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
    val scheme = MaterialTheme.colorScheme
    val color by animateColorAsState(if (selected) scheme.primary else scheme.onSurfaceVariant, tween(180), label = "tab colour")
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
            tint = color,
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
private val BAR_HEIGHT = 64.dp
private val BAR_WIDTH = 460.dp
private val BAR_MARGIN = 10.dp
private const val SLICES = 10
