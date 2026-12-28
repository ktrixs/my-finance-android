package app.myfinance.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How things move, in one place, so every screen moves the same way. Mostly springs rather than fixed times:
 * something interrupted half way turns round from where it is instead of jumping. Everything here is read while
 * drawing, not while composing, so a moving screen isn't built again for each frame. Android's "Remove
 * animations" setting turns all of it off.
 */
object Motion {
    /** From 0 to 1 for something large, such as a screen opening: quick, and settles without a wobble. */
    fun settle(): FiniteAnimationSpec<Float> = spring(dampingRatio = 0.9f, stiffness = 380f, visibilityThreshold = 0.001f)

    /** From the app's name to its first page: longer than anything else, since the whole screen moves. */
    fun start(): FiniteAnimationSpec<Float> = spring(dampingRatio = 0.86f, stiffness = 210f, visibilityThreshold = 0.001f)

    /** From the lock to the page behind it. */
    fun unlock(): FiniteAnimationSpec<Float> = tween(520, easing = CubicBezierEasing(0.5f, 0f, 0.15f, 1f))

    /** From one tab to the next. */
    fun turn(): FiniteAnimationSpec<Float> = tween(380, easing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f))

    /** From 0 to 1 for something small that may show some life: the pill under a tab, a card under a finger. */
    fun lively(stiffness: Float = 520f): FiniteAnimationSpec<Float> = spring(dampingRatio = 0.68f, stiffness = stiffness, visibilityThreshold = 0.001f)

    /** A screen going back where it came from. A fixed time, so that it can also follow a finger swiping back. */
    fun close(): FiniteAnimationSpec<Float> = tween(320, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f))

    /** Numbers and charts, which start fast and land gently. */
    fun draw(): FiniteAnimationSpec<Float> = tween(900, easing = Landing)

    val Landing: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
}

/**
 * Whether the tab around this is the one on screen. Tabs are put together before they are first opened; what
 * draws itself in the first time (charts, numbers, cards) waits for this.
 */
val LocalOnScreen = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(true) }
