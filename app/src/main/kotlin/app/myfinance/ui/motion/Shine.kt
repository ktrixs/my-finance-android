package app.myfinance.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.flow.first

/** Light runs over this one time, like over a bank card that is turned, the first time [once] is true and it is on screen. */
@Composable
fun Modifier.shines(once: Boolean): Modifier {
    if (LocalInspectionMode.current) return this
    val onScreen = LocalOnScreen.current
    val seen = rememberSeen()
    val light = remember { Animatable(if (seen.yet) 1f else 0f) }
    if (once) {
        LaunchedEffect(light) {
            snapshotFlow { onScreen.value }.first { it }
            seen.yet = true
            light.animateTo(1f, tween(1_100, delayMillis = 120, easing = FastOutSlowInEasing))
        }
    }
    return this then Modifier.drawWithContent {
        drawContent()
        val t = light.value
        if (t <= 0f || t >= 1f) return@drawWithContent
        val band = size.width * 0.45f
        val x = lerp(-band, size.width + size.height * 0.5f, t)
        drawRect(
            Brush.linearGradient(
                0f to Color.Transparent,
                0.5f to Color.White.copy(alpha = 0.17f),
                1f to Color.Transparent,
                start = Offset(x, 0f),
                end = Offset(x + band * 0.9f, band * 0.45f),
            ),
        )
    }
}

/** Tinted for a moment and then plain again: something that has just come in, for you to find it by. */
@Composable
fun Modifier.lightsUp(news: Boolean): Modifier {
    if (!news || LocalInspectionMode.current) return this
    val onScreen = LocalOnScreen.current
    val color = MaterialTheme.colorScheme.primary
    val light = remember { Animatable(1f) }
    LaunchedEffect(light) {
        snapshotFlow { onScreen.value }.first { it }
        light.animateTo(0f, tween(1_600, delayMillis = 1_000))
    }
    return this then Modifier.drawBehind { if (light.value > 0f) drawRect(color, alpha = 0.16f * light.value) }
}
