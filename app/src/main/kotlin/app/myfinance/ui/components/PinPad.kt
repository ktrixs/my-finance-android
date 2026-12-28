package app.myfinance.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.theme.AppTheme
import kotlin.math.PI
import kotlin.math.sin

/**
 * A dot for each of the [length] digits typed, so the PIN itself never shows, on a row of [places] for them. A dot pops in
 * as its digit is typed, all of them shake their head at a wrong PIN ([wrong] is how many there were so far), and one after
 * the other they hop while the PIN is being [checked].
 */
@Composable
fun PinDots(length: Int, modifier: Modifier = Modifier, wrong: Int = 0, places: Int = 4, checked: Boolean = false, ink: Color = AppTheme.colors.ink) {
    val haptics = LocalHapticFeedback.current
    var told by rememberSaveable { mutableIntStateOf(wrong) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(wrong) {
        val news = wrong > told
        told = wrong
        if (!news) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.Reject)
        shake.snapTo(1f)
        shake.animateTo(0f, tween(450, easing = LinearEasing))
    }
    Row(
        modifier
            .semantics { contentDescription = "$length digits entered" }
            // Three times left and right, less far each time.
            .graphicsLayer { translationX = sin(shake.value * 6 * PI.toFloat()) * shake.value * 14.dp.toPx() },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        repeat(maxOf(length, places)) { index -> PinDot(typed = index < length, ink, Modifier.hops(checked, index)) }
    }
}

/** Up and down, each a moment after the one before it, for as long as something is [busy]. */
@Composable
private fun Modifier.hops(busy: Boolean, place: Int): Modifier {
    if (!busy || LocalInspectionMode.current) return this
    val time = rememberInfiniteTransition(label = "busy").animateFloat(0f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing)), label = "hop")
    return graphicsLayer { translationY = -8.dp.toPx() * sin((time.value * 2 - place * 0.18f) * PI.toFloat()).coerceAtLeast(0f) }
}

@Composable
private fun PinDot(typed: Boolean, ink: Color, modifier: Modifier) {
    val full = animateFloatAsState(if (typed) 1f else 0f, if (typed) Motion.lively(stiffness = 900f) else tween(120), label = "dot")
    Spacer(
        modifier.size(16.dp).drawBehind {
            val line = 2.dp.toPx()
            val t = full.value
            if (t < 1f) drawCircle(ink, (size.minDimension - line) / 2, style = Stroke(line), alpha = 0.55f)
            if (t > 0f) drawCircle(ink, size.minDimension / 2 * t)
        },
    )
}

/** The keys to type the PIN with, with the way in without it on the left if there is one ([onFingerprint]). */
@Composable
fun PinPad(
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    keyHeight: Dp = 64.dp,
    onFingerprint: (() -> Unit)? = null,
) = KeyPad(
    onDigit = onDigit,
    left = onFingerprint?.let { PadKey("Use fingerprint", icon = AppIcons.Fingerprint, onPress = it) },
    right = PadKey("Delete last digit", icon = AppIcons.Backspace, onPress = onDelete),
    modifier = modifier,
    enabled = enabled,
    keyHeight = keyHeight,
)
