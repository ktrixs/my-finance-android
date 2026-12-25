package app.myfinance.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.theme.AppTheme

/** A key of the pad other than a digit, with a [label] or an [icon] on it. */
class PadKey(
    val description: String,
    val label: String? = null,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    /** Stands out from the rest: the key that finishes. */
    val strong: Boolean = false,
    /** What keeping it down does, if that is more than a tap. */
    val onHold: (() -> Unit)? = null,
    val onPress: () -> Unit,
)

/**
 * The app's own number keys, for amounts and for the PIN. They are large, always in the same place and there from
 * the start, where the phone's keyboard slides in over half of the page. [left] and [right] stand beside the nought.
 */
@Composable
fun KeyPad(onDigit: (Char) -> Unit, left: PadKey, right: PadKey, modifier: Modifier = Modifier, enabled: Boolean = true, keyHeight: Dp = 56.dp) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(KeyGap)) {
        for (row in DIGITS) {
            Row(horizontalArrangement = Arrangement.spacedBy(KeyGap)) {
                for (digit in row) DigitKey(digit, enabled, keyHeight, onDigit)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(KeyGap)) {
            OtherKey(left, enabled, keyHeight)
            DigitKey('0', enabled, keyHeight, onDigit)
            OtherKey(right, enabled, keyHeight)
        }
    }
}

/** The height of the whole pad with keys of [keyHeight]. */
fun keyPadHeight(keyHeight: Dp): Dp = keyHeight * 4 + KeyGap * 3

@Composable
private fun RowScope.DigitKey(digit: Char, enabled: Boolean, height: Dp, onDigit: (Char) -> Unit) =
    Key(height, enabled, onPress = { onDigit(digit) }) { KeyText(digit.toString(), height) }

@Composable
private fun RowScope.OtherKey(key: PadKey, enabled: Boolean, height: Dp) =
    Key(height, enabled && key.enabled, key.onPress, Modifier.semantics { contentDescription = key.description }, key.strong, key.onHold) {
        when {
            key.icon != null -> Icon(key.icon, contentDescription = null, modifier = Modifier.size(24.dp))
            key.label != null -> KeyText(key.label, height)
        }
    }

@Composable
private fun RowScope.Key(
    height: Dp,
    enabled: Boolean,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    onHold: (() -> Unit)? = null,
    face: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val press = remember { MutableInteractionSource() }
    val down by press.collectIsPressedAsState()
    // Lights up at once and goes out slowly, so even the quickest tap is seen.
    val light = animateFloatAsState(if (down) 1f else 0f, if (down) snap() else tween(260), label = "light")
    val rest = if (strong) scheme.primary else if (AppTheme.colors.dark) scheme.surfaceContainer else AppTheme.colors.card
    val lit = if (strong) scheme.inversePrimary else scheme.surfaceContainerHighest
    Box(
        Modifier
            .weight(1f)
            .height(height)
            .indication(press, Sinks)
            .clip(KeyShape)
            .drawBehind { drawRect(lerp(rest, lit, light.value)) }
            .combinedClickable(
                interactionSource = press,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onLongClick = onHold,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onPress()
                },
            )
            .then(modifier)
            .alpha(if (enabled) 1f else 0.38f),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (strong) scheme.onPrimary else scheme.onSurface, content = face)
    }
}

/** What is on a key grows with the size of text set on the phone, as far as the key has room for it. */
@Composable
private fun KeyText(text: String, height: Dp) {
    val size = with(LocalDensity.current) { minOf(KEY_TEXT.toPx(), height.toPx() * 0.5f).toSp() }
    Text(text, style = MaterialTheme.typography.headlineMedium.copy(fontSize = size, lineHeight = size * 1.2f), maxLines = 1)
}

private val DIGITS = listOf("123", "456", "789")
private val KeyGap = 8.dp
private val KeyShape = RoundedCornerShape(18.dp)
private val KEY_TEXT = 23.sp
