package app.myfinance.ui.motion

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A page that a finger can draw down past its top, to have something done: let go [far] enough down, it stays a little
 * down until that is over, and comes back up. On the way back up a finger closes it before anything is scrolled.
 */
@Stable
class PullDown internal constructor(
    density: Density,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val onLetGo: () -> Unit,
) : NestedScrollConnection, Density by density {
    private val most = MOST.toPx()
    private var _down by mutableFloatStateOf(0f)

    /** How far down the page is, in whole pixels, so that what stands still beside it doesn't tremble. */
    val down: Float by derivedStateOf { _down.roundToInt().toFloat() }

    /** The same as a part of how far down it stays while it is busy. */
    val open: Float get() = _down / STAYS.toPx()

    /** Whether it is down at all. */
    val isDown: Boolean by derivedStateOf { _down > 0f }

    /** Whether a finger is drawing it. */
    var drawn by mutableStateOf(false)
        private set

    /** Whether letting go now does something. */
    var far by mutableStateOf(false)
        private set

    /** Whether what it was drawn down for is going on, or is being told of. The page stays down for it. */
    internal var busy by mutableStateOf(false)
        private set

    internal var touched = false
    private var moving: Job? = null

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (available.y < 0f && _down > 0f) draw(available.y) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        // Only for a finger: a wheel or a screen reader would never let go.
        if (available.y > 0f && touched && source == NestedScrollSource.UserInput) draw(available.y) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (_down == 0f) return Velocity.Zero
        letGo()
        return Velocity(0f, available.y.coerceAtLeast(0f))
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (_down > 0f && moving?.isActive != true) letGo()
        return Velocity.Zero
    }

    /** Goes on by what a finger moves, less and less the further down it is. Returns how much of it was of use. */
    private fun draw(by: Float): Offset {
        moving?.cancel()
        drawn = true
        val finger = -most * ln(1f - _down / most)
        val to = (finger + by).coerceIn(0f, most * FINGER_MOST)
        _down = most * (1f - exp(-to / most))
        val now = !busy && _down >= FAR.toPx()
        if (now != far) {
            far = now
            haptics.performHapticFeedback(if (now) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentFrequentTick)
        }
        return Offset(0f, if (by < 0f) to - finger else by)
    }

    private fun letGo() {
        val does = far
        drawn = false
        far = false
        if (does) onLetGo()
        goTo(if (does || busy) STAYS else 0.dp) {
            // Nobody took it up.
            if (!busy) goTo(0.dp)
        }
    }

    /** What it was drawn down for has begun, by whichever way, or is over. A page that is scrolled doesn't open for it: what is read there stays where it is. */
    internal fun setBusy(now: Boolean, atTop: Boolean) {
        busy = now
        far = false
        if (now && atTop) goTo(STAYS) else if (!now) goTo(0.dp)
    }

    private fun goTo(place: Dp, then: () -> Unit = {}) {
        moving?.cancel()
        moving = scope.launch {
            animate(_down, place.toPx(), animationSpec = BACK) { now, _ -> _down = now.coerceIn(0f, most * 0.99f) }
            then()
        }
    }

    companion object {
        /** The furthest that it comes down, however far a finger goes. */
        val MOST = 150.dp

        /** From here on letting go does something. */
        val FAR = 88.dp

        /** Where it stays meanwhile. */
        val STAYS = 58.dp

        /** By then it is as good as there. */
        private const val FINGER_MOST = 4f
        private val BACK: AnimationSpec<Float> = spring(dampingRatio = 0.86f, stiffness = 260f, visibilityThreshold = 0.5f)
    }
}

/** For the page that scrolls with [list]. [onLetGo] is what drawing it down is for. As long as that is [busy], it stays down. */
@Composable
fun rememberPullDown(list: LazyListState, busy: Boolean, onLetGo: () -> Unit): PullDown {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val does by rememberUpdatedState(onLetGo)
    val pull = remember(density, scope, haptics) { PullDown(density, scope, haptics) { does() } }
    LaunchedEffect(pull, busy) { if (busy != pull.busy) pull.setBusy(busy, atTop = !list.canScrollBackward) }
    return pull
}

/** Lets a finger draw what is scrolled inside of this down past its top. */
fun Modifier.pullsDown(pull: PullDown): Modifier = pointerInput(pull) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        pull.touched = true
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Final)
            } while (event.changes.any { it.pressed })
        } finally {
            pull.touched = false
        }
    }
}.nestedScroll(pull)

/** The room around what a list scrolls, with as much more above it as the page is drawn down. It is read as the list is laid out. */
@Composable
fun PaddingValues.under(pull: PullDown): PaddingValues {
    val around = this
    return remember(around, pull) {
        object : PaddingValues by around {
            override fun calculateTopPadding(): Dp = around.calculateTopPadding() + with(pull) { down.toDp() }
        }
    }
}
