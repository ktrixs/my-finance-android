package app.myfinance.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.flow.first

/**
 * [target], reached from nothing the first time this is on screen and from the last value after that. It is simply
 * there when [atOnce] says so. Read it while drawing. Still in previews and screenshots.
 */
@Composable
fun grownTo(target: Float, atOnce: () -> Boolean = { false }): State<Float> {
    if (LocalInspectionMode.current) return rememberUpdatedState(target)
    val onScreen = LocalOnScreen.current
    val seen = rememberSeen()
    val value = remember { Animatable(if (seen.yet) target else 0f) }
    LaunchedEffect(target) {
        if (!atOnce()) snapshotFlow { onScreen.value }.first { it }
        seen.yet = true
        if (atOnce()) value.snapTo(target) else value.animateTo(target, Motion.draw())
    }
    return value.asState()
}

/** The heights of columns: they rise one after another the first time, and move to new heights after that. */
@Composable
fun rememberColumns(heights: List<Float>, millis: Int = 1_000, atOnce: () -> Boolean = { false }): Moving = rememberMoving(heights, line = false, millis, atOnce)

/** The points of a line, which move to where new figures put them. A line with more or fewer points stretches or shrinks. */
@Composable
fun rememberPoints(points: List<Float>, millis: Int = 700): Moving = rememberMoving(points, line = true, millis)

@Composable
private fun rememberMoving(values: List<Float>, line: Boolean, millis: Int, atOnce: () -> Boolean = { false }): Moving {
    if (LocalInspectionMode.current) return remember(values) { Moving(values.toFloatArray(), line, there = true) }
    val onScreen = LocalOnScreen.current
    val seen = rememberSeen()
    val moving = remember { Moving(values.toFloatArray(), line, there = line || seen.yet) }
    val time = remember(moving, values) { moving.moveTo(values.toFloatArray()) }
    LaunchedEffect(time) {
        if (!atOnce()) snapshotFlow { onScreen.value }.first { it }
        seen.yet = true
        if (atOnce()) time.snapTo(1f) else time.animateTo(1f, tween(millis, easing = LinearEasing))
    }
    return moving
}

/** Numbers on their way together from what was last drawn to new ones. Read them while drawing. */
@Stable
class Moving internal constructor(private var to: FloatArray, private val line: Boolean, there: Boolean) {
    private var from = FloatArray(to.size)
    private var time by mutableStateOf(Animatable(if (there) 1f else 0f))

    val size: Int get() = to.size

    operator fun get(i: Int): Float {
        val t = time.value
        if (t >= 1f) return to[i]
        val own = if (line) t else afterThoseBefore(i, to.size, t)
        return lerp(from[i], to[i], Motion.Landing.transform(own))
    }

    /** Starts the way to [next] and returns its clock, from 0 to 1. */
    internal fun moveTo(next: FloatArray): Animatable<Float, AnimationVector1D> = Snapshot.withoutReadObservation {
        if (!next.contentEquals(to)) {
            val now = FloatArray(size) { get(it) }
            from = when {
                !line -> now.copyOf(next.size)
                now.isEmpty() -> next
                else -> now.stretchedTo(next.size)
            }
            to = next
            time = Animatable(0f)
        }
        time
    }

    internal companion object {
        /** How far column [i] of [count] is when the whole is at [t]: each starts a moment after the one before it. */
        fun afterThoseBefore(i: Int, count: Int, t: Float): Float {
            val wait = if (count <= 1) 0f else i.toFloat() / (count - 1) * WAVE
            return ((t - wait) / (1f - WAVE)).coerceIn(0f, 1f)
        }

        private const val WAVE = 0.4f
    }
}

/** The same line told with [size] points: its ends stay, the others are read off in between. */
internal fun FloatArray.stretchedTo(size: Int): FloatArray {
    if (this.size == size || isEmpty()) return copyOf(size)
    return FloatArray(size) { i ->
        val at = if (size == 1) lastIndex.toFloat() else i.toFloat() / (size - 1) * lastIndex
        val left = at.toInt().coerceAtMost(lastIndex)
        lerp(this[left], this[minOf(left + 1, lastIndex)], at - left)
    }
}

/** Whether something was on screen before. Kept while it is scrolled away, so that it comes back as it was left. */
internal class Seen(var yet: Boolean)

@Composable
internal fun rememberSeen(): Seen = rememberSaveable(saver = SeenSaver) { Seen(false) }

private val SeenSaver = Saver<Seen, Boolean>({ it.yet }, { Seen(it) })
