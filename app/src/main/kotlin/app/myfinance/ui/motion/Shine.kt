package app.myfinance.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalInspectionMode
import app.myfinance.ui.theme.AppTheme
import kotlinx.coroutines.flow.first

/** Tinted for a moment and then plain again: something that has just come in, for you to find it by. */
@Composable
fun Modifier.lightsUp(news: Boolean): Modifier {
    if (!news || LocalInspectionMode.current) return this
    val onScreen = LocalOnScreen.current
    val color = AppTheme.colors.paid.paper
    val light = remember { Animatable(1f) }
    LaunchedEffect(light) {
        snapshotFlow { onScreen.value }.first { it }
        light.animateTo(0f, tween(1_600, delayMillis = 1_000))
    }
    return this then Modifier.drawBehind { if (light.value > 0f) drawRect(color, alpha = light.value) }
}
