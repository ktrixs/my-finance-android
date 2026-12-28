package app.myfinance.ui.motion

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/**
 * The mark on the chosen one of a few places side by side, on its way to the next. Each end has a spring of its
 * own, and the one in front is quicker, so it stretches while it moves.
 */
@Stable
class Sliding internal constructor(private val start: State<Float>, private val end: State<Float>) {
    /** Where the mark begins, counted in places from the first: 1 is the second one. */
    val from: Float get() = minOf(start.value, end.value)

    /** Where it ends, in the same way. */
    val to: Float get() = maxOf(start.value, end.value) + 1f
}

@Composable
fun rememberSliding(chosen: Int): Sliding {
    val move = updateTransition(chosen, label = "chosen")
    val start = move.animateFloat({ Motion.lively(if (targetState < initialState) LEADS else FOLLOWS) }, label = "start") { it.toFloat() }
    val end = move.animateFloat({ Motion.lively(if (targetState > initialState) LEADS else FOLLOWS) }, label = "end") { it.toFloat() }
    return remember(start, end) { Sliding(start, end) }
}

/** Draws the mark under [count] places of the same width: a pill, [inset] from their edges. */
fun Modifier.raises(sliding: Sliding, count: Int, color: Color, inset: Dp): Modifier = drawBehind {
    val place = size.width / count
    val edge = inset.toPx()
    val pill = Size(place * (sliding.to - sliding.from) - 2 * edge, size.height - 2 * edge)
    if (pill.width <= 0f || pill.height <= 0f) return@drawBehind
    val before = place * sliding.from + edge
    val at = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - before - pill.width else before, edge)
    drawRoundRect(color, at, pill, CornerRadius(pill.height / 2))
}

private const val LEADS = 760f
private const val FOLLOWS = 260f

/** From one page of several to the next one, which comes in from the right, or back to one before, from the left. */
fun <T : Comparable<T>> AnimatedContentTransitionScope<T>.nextPage(): ContentTransform {
    val way = if (targetState > initialState) 1 else -1
    val comes = fadeIn(tween(200, delayMillis = 60)) + slideInHorizontally(tween(320, easing = Motion.Landing)) { way * it / 6 }
    return comes togetherWith fadeOut(tween(90)) using null
}
