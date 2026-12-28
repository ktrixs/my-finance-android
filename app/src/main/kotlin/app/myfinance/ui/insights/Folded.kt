package app.myfinance.ui.insights

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme
import kotlinx.coroutines.launch

/** What the page keeps folded until it is asked for. Each also names the item of the list that it unfolds in. */
enum class Folded { REASONS, CATEGORIES, SIX_MONTHS, DAYS, REGULAR, FEES, BINANCE, INCOME, LOANS }

/**
 * [content] unfolds here once [part] is open. After a tap the page moves along with it, until all of it is seen or the
 * name of what it belongs to is at the top.
 */
@Composable
internal fun Unfolds(page: MonthPage, part: Folded, content: @Composable ColumnScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    AnimatedVisibility(
        page.isOpen(part),
        enter = expandVertically(growing(), expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(growing(), shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        Column(
            Modifier.fillMaxWidth().onSizeChanged { size ->
                if (page.asked == part) {
                    page.asked = null
                    scope.launch { page.list.makeRoom(part, size.height) }
                }
            },
            content = content,
        )
    }
}

/** A tap on it unfolds [part], and folds it again. */
internal fun Modifier.unfolds(page: MonthPage, part: Folded): Modifier {
    val open = page.isOpen(part)
    return clickable(onClickLabel = if (open) "Close" else "Open", role = Role.Button) { page.toggle(part) }
        .semantics { stateDescription = if (open) "Open" else "Closed" }
}

/** What grows and the page that makes room for it move as one. */
private fun <T> unfolding(least: T): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 320f, visibilityThreshold = least)

private fun growing() = unfolding(IntSize(1, 1))

/** Moves up the item that [part] is in for the [more] that it is about to be higher, as far as its top can stay on screen. */
private suspend fun LazyListState.makeRoom(part: Folded, more: Int) {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.key == part } ?: return
    val under = item.offset + item.size + more - (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding)
    animateScrollBy(minOf(under, item.offset).coerceAtLeast(0).toFloat(), unfolding(0.5f))
}

/** Something to look at once a month: a line with the figure that says it in short, and all of it under a tap. */
@Composable
internal fun FoldedLine(page: MonthPage, part: Folded, name: String, value: String, picture: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val open = page.isOpen(part)
    val turned = animateFloatAsState(if (open) 90f else 0f, label = "turned")
    Column(Modifier.fillMaxWidth().arrives()) {
        Row(
            Modifier.fillMaxWidth()
                .unfolds(page, part)
                .padding(start = PageEdge, end = ScreenPadding, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            picture()
            Spacer(Modifier.width(14.dp))
            WordsAndEnd(end = {
                // With large text it takes a second line itself, before the name beside it runs out of room.
                Text(value, Modifier.widthIn(max = 120.dp), AppTheme.colors.muted, textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
            }) { RowName(name) }
            Icon(
                AppIcons.CaretRight,
                contentDescription = null,
                tint = AppTheme.colors.muted,
                modifier = Modifier.padding(start = 6.dp).size(20.dp).graphicsLayer { rotationZ = turned.value },
            )
        }
        Unfolds(page, part) { Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp), content = content) }
    }
}
