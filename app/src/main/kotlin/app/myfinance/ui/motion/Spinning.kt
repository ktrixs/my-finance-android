package app.myfinance.ui.motion

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext

/** Something round that turns while there is something going on, and then comes to rest looking as it did before: it looks alike [every] so many degrees. */
@Stable
class Spinning internal constructor(private val every: Float) {
    /** How far it has turned, in degrees. */
    var turned by mutableFloatStateOf(0f)
        private set

    /** Turns until it is cancelled. */
    internal suspend fun spin() {
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return
        var last = 0L
        var speed = 0f
        while (true) withInfiniteAnimationFrameNanos { now ->
            val seconds = if (last == 0L) 0f else (now - last) / 1e9f
            last = now
            speed = (speed + SPEED * seconds / GETS_GOING).coerceAtMost(SPEED)
            turned = (turned + speed * seconds) % 360f
        }
    }

    /** Slows down to where it looks as it does when it stands still. */
    internal suspend fun rest() {
        if (turned % every == 0f) return
        val to = ceil((turned + SPEED * SLOWS) / every) * every
        animate(turned, to, animationSpec = tween((2000 * (to - turned) / SPEED).roundToInt(), easing = Slowing)) { now, _ -> turned = now }
        turned = 0f
    }

    private companion object {
        /** In degrees a second. */
        const val SPEED = 150f

        /** Both in seconds. */
        const val GETS_GOING = 0.35f
        const val SLOWS = 0.45f

        /** Begins twice as fast as it goes on average, and ends standing. */
        val Slowing = Easing { 1f - (1f - it) * (1f - it) }
    }
}

@Composable
fun rememberSpinning(goesOn: Boolean, every: Float): Spinning {
    val spinning = remember(every) { Spinning(every) }
    LaunchedEffect(spinning, goesOn) { if (goesOn) spinning.spin() else spinning.rest() }
    return spinning
}
