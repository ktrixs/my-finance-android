package app.myfinance.ui.land

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.unit.dp
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.PullDown
import app.myfinance.ui.motion.Spinning
import app.myfinance.ui.motion.rememberSpinning

/**
 * What a finger that draws a land down does to its sun. It stays in the sky while the hills go down from in front of it, so
 * that it comes up whole, and turns along with the finger. Once letting go would do something its points reach further out,
 * and it turns by itself for as long as that takes. Then the hills come up again, and it is back on its day.
 */
@Stable
internal class SunRise(val pull: PullDown, private val spinning: Spinning, private val lit: State<Float>) {
    /** Where the sun [at] a place of a land is now, on that land: on its way [to] where all of it is seen, if it is lower than that. */
    fun raised(at: SunAt, to: Offset): SunAt {
        val open = pull.open.coerceIn(0f, 1f)
        if (open == 0f && lit.value == 0f && spinning.turned == 0f) return at
        val place = lerp(at.middle, Offset(minOf(at.middle.x, to.x), minOf(at.middle.y, to.y)), open * open * (3f - 2f * open))
        val drawn = with(pull) { down.toDp().value }
        return SunAt(place - Offset(0f, pull.down), at.radius, turned = drawn * A_DP + spinning.turned, shine = 1f + LIT * lit.value, leaning = drawn * LEANS)
    }

    private companion object {
        /** By how many degrees the sun turns with each dp that the land goes down, and the rays across the sky. */
        const val A_DP = 1.5f
        const val LEANS = 0.12f
        const val LIT = 0.9f
    }
}

/** From the right side of the screen to the sun once it has come up, and how far under the words above it. */
internal val RISEN_ASIDE = 48.dp
internal val RISEN_UNDER = 42.dp

/** [goesOn] while what the land was drawn down for is going on. */
@Composable
internal fun rememberSunRise(pull: PullDown, goesOn: Boolean): SunRise {
    val spinning = rememberSpinning(goesOn, every = 360f / SUN_POINTS)
    val lit = animateFloatAsState(if (goesOn || pull.far) 1f else 0f, Motion.lively(), label = "lit")
    return remember(pull, spinning, lit) { SunRise(pull, spinning, lit) }
}
