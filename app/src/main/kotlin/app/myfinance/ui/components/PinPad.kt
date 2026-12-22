package app.myfinance.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myfinance.ui.motion.Motion
import kotlin.math.PI
import kotlin.math.sin

/**
 * One dot per digit typed, so the PIN itself never shows. A dot pops in as its digit is typed, and all of them
 * shake their head at a wrong PIN: [wrong] is how many there were so far.
 */
@Composable
fun PinDots(length: Int, modifier: Modifier = Modifier, wrong: Int = 0) {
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(maxOf(length, 4)) { index -> PinDot(typed = index < length) }
    }
}

@Composable
private fun PinDot(typed: Boolean) {
    val full = animateFloatAsState(if (typed) 1f else 0f, if (typed) Motion.lively(stiffness = 900f) else tween(120), label = "dot")
    val color = MaterialTheme.colorScheme.primary
    val ring = MaterialTheme.colorScheme.outline
    Spacer(
        Modifier.size(14.dp).drawBehind {
            val line = 1.5.dp.toPx()
            val t = full.value
            if (t < 1f) drawCircle(ring, (size.minDimension - line) / 2, style = Stroke(line))
            if (t > 0f) drawCircle(color, size.minDimension / 2 * t)
        },
    )
}

@Composable
fun PinPad(
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onSubmit: () -> Unit,
    submitEnabled: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val rows = listOf("123", "456", "789")
    val type: (Char) -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
        onDigit(it)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { digit -> DigitKey(digit, enabled, type) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDelete, enabled = enabled, modifier = Modifier.size(72.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Delete last digit")
            }
            DigitKey('0', enabled, type)
            FilledTonalIconButton(onClick = onSubmit, enabled = enabled && submitEnabled, modifier = Modifier.size(72.dp)) {
                Icon(Icons.Filled.Check, contentDescription = "Unlock")
            }
        }
    }
}

@Composable
private fun DigitKey(digit: Char, enabled: Boolean, onDigit: (Char) -> Unit) {
    TextButton(onClick = { onDigit(digit) }, enabled = enabled, modifier = Modifier.size(72.dp), shape = CircleShape) {
        Text(digit.toString(), fontSize = 26.sp, modifier = Modifier.width(24.dp))
    }
}
