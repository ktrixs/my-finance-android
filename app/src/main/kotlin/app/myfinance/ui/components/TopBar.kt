package app.myfinance.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.drawHem
import app.myfinance.ui.land.hem
import app.myfinance.ui.land.skyUnderBar
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.OnSky

/**
 * What tells the bar over a [list] how far that is scrolled under it. The bar only hears of scrolling by hand, so a list
 * that moves by itself, as when its tab is tapped again or when something on it unfolds, says so here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberBarOver(list: LazyListState): TopAppBarScrollBehavior {
    val bar = TopAppBarDefaults.pinnedScrollBehavior()
    LaunchedEffect(list, bar.state) {
        snapshotFlow { if (list.firstVisibleItemIndex > 0) FAR else list.firstVisibleItemScrollOffset }.collect { bar.state.contentOffset = -it.toFloat() }
    }
    return bar
}

/** The bar of a tab with its name in large letters, which get smaller once the page is scrolled. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabTopBar(title: String, scrollBehavior: TopAppBarScrollBehavior?, list: LazyListState, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) =
    TabTopBar(scrollBehavior, list, modifier, actions) {
        Text(
            title,
            style = MaterialTheme.typography.headlineLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.getsSmaller(scrollBehavior),
        )
    }

/** The bar of a page over the tabs, in the page's own colour: a round button back, and its name in the middle. [over] is what it scrolls with. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: () -> Unit,
    over: ScrollableState? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    CenterAlignedTopAppBar(
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SlidesOn(title, Alignment.Center) {
                    Shrinking(it, MaterialTheme.typography.titleLarge)
                }
                Subtitle(subtitle, Alignment.Center)
            }
        },
        modifier = modifier.lineUnder(over.scrolled()),
        navigationIcon = { CircleIconButton(AppIcons.ArrowLeft, "Back", onBack, Modifier.padding(start = BAR_EDGE)) },
        actions = {
            actions()
            Spacer(Modifier.width(BAR_EDGE))
        },
        expandedHeight = barHeight(MaterialTheme.typography.titleLarge.lineHeight.value, subtitle != null),
        colors = barColors(),
    )
}

/** For a tab's name: smaller once the page is scrolled. */
@OptIn(ExperimentalMaterial3Api::class)
fun Modifier.getsSmaller(scrollBehavior: TopAppBarScrollBehavior?): Modifier = graphicsLayer {
    val size = lerp(1f, SCROLLED_TITLE, scrollBehavior.scrolled())
    scaleX = size
    scaleY = size
    transformOrigin = TransformOrigin(0f, 0.5f)
}

/**
 * The bar of a tab with anything for its [words]. It stands on the sky that the tab's [list] begins with. Once that is
 * scrolled away a strip of it stays, with a hem of zigzags over what comes up under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabTopBar(
    scrollBehavior: TopAppBarScrollBehavior?,
    list: LazyListState,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    words: @Composable () -> Unit,
) = OnSky {
    val sky = AppTheme.colors.page
    TopAppBar(
        title = { Box(Modifier.padding(start = PageEdge - TITLE_INSET)) { words() } },
        modifier = modifier.drawWithCache {
            val hem = hem(size.width)
            onDrawWithContent {
                drawContent()
                drawHem(sky, hem, 1f - skyUnderBar(list, soft = 24.dp.toPx()))
            }
        },
        actions = {
            actions()
            Spacer(Modifier.width(BAR_EDGE))
        },
        expandedHeight = barHeight(MaterialTheme.typography.headlineLarge.lineHeight.value, twoLines = false),
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = sky.copy(alpha = 0f), scrolledContainerColor = sky),
    )
}

/** How far the page is scrolled under the bar: 0 at its top, 1 once the bar's height of it is gone. */
@OptIn(ExperimentalMaterial3Api::class)
fun TopAppBarScrollBehavior?.scrolled(): Float = this?.state?.overlappedFraction?.coerceIn(0f, 1f) ?: 0f

/** 1 while something of a page is under its bar and 0 at its top, with a soft change in between. */
@Composable
private fun ScrollableState?.scrolled(): () -> Float {
    val there = animateFloatAsState(if (this?.canScrollBackward == true) 1f else 0f, label = "under the bar")
    return { there.value }
}

/** A hairline that comes with what is [scrolled] under the bar, and goes with it. */
@Composable
private fun Modifier.lineUnder(scrolled: () -> Float): Modifier {
    val color = AppTheme.colors.line
    return drawWithContent {
        drawContent()
        val there = scrolled()
        val y = size.height - 0.5.dp.toPx()
        if (there > 0f) drawLine(color, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), alpha = there)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun barColors() = TopAppBarDefaults.topAppBarColors(containerColor = AppTheme.colors.page, scrolledContainerColor = AppTheme.colors.page)

/** Room for the title, whose line is [line] sp high, and what is under it, at the text size set on the phone. */
@Composable
private fun barHeight(line: Float, twoLines: Boolean): Dp {
    val under = if (twoLines) MaterialTheme.typography.bodyMedium.lineHeight.value else 0f
    val words = LocalDensity.current.fontScale * (line + under)
    return maxOf(TopAppBarDefaults.TopAppBarExpandedHeight, words.dp + 14.dp)
}

/** The line under a title. */
@Composable
private fun Subtitle(text: String?, align: Alignment = Alignment.CenterStart) {
    if (text == null) return
    val style = if (align == Alignment.Center) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    SlidesOn(text, align) {
        Shrinking(it, style, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Words in the bar that slide up into place when they change. */
@Composable
fun SlidesOn(text: String, align: Alignment, words: @Composable (String) -> Unit) {
    AnimatedContent(
        text,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith (fadeOut(tween(110)) + slideOutVertically { -it / 2 }) using null
        },
        contentAlignment = align,
        label = "words",
    ) { words(it) }
}

/** What the bar's round buttons need beside them to line up with the edges of the boxes below. */
private val BAR_EDGE = 12.dp

/** How far Material sets a bar's title from its side. */
private val TITLE_INSET = 16.dp

/** Further than any bar is high, for a list whose first item is out of sight. */
private const val FAR = 100_000

/** How large a tab's name still is once the page is scrolled. */
private const val SCROLLED_TITLE = 0.68f
