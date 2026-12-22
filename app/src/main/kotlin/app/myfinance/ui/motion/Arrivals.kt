package app.myfinance.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** Lets a screen's cards come in one after another the first time it has something to show, and never again. */
@Stable
class Arrivals {
    private var coming = 0

    /** Cards may come in. */
    var started by mutableStateOf(false)
        internal set

    /** Whatever shows from now on is simply there, such as a card scrolled into view. */
    var over by mutableStateOf(false)
        internal set

    /** The next card's place in the row of them. */
    internal fun place(): Int = coming++
}

val LocalArrivals = staticCompositionLocalOf<Arrivals?> { null }

/** The arrivals of a screen that is [ready] once it has something to show. Off in previews and screenshots. */
@Composable
fun rememberArrivals(ready: Boolean): Arrivals? {
    if (LocalInspectionMode.current) return null
    val onScreen = LocalOnScreen.current
    val arrivals = remember { Arrivals() }
    if (ready) {
        LaunchedEffect(arrivals) {
            snapshotFlow { onScreen.value }.first { it }
            arrivals.started = true
            delay(LAST_AT_MS)
            arrivals.over = true
        }
    }
    return arrivals
}

/** Lets the cards inside come in one after another once there is something to show. */
@Composable
fun Arriving(ready: Boolean = true, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalArrivals provides rememberArrivals(ready), content = content)

/** Comes in from a little below, just after the card before it. */
@Composable
fun Modifier.arrives(): Modifier {
    val arrivals = LocalArrivals.current ?: return this
    val here = remember { Animatable(if (arrivals.over) 1f else 0f) }
    val place = remember { if (arrivals.over) 0 else arrivals.place() }
    LaunchedEffect(here) {
        if (here.value == 1f) return@LaunchedEffect
        snapshotFlow { arrivals.started }.first { it }
        delay(minOf(place * EACH_MS, LAST_AT_MS))
        here.animateTo(1f, Motion.settle())
    }
    return this then Modifier.graphicsLayer {
        val t = here.value
        alpha = t.coerceIn(0f, 1f)
        translationY = (1f - t) * RISE.toPx()
    }
}

private const val EACH_MS = 40L
private const val LAST_AT_MS = 280L
private val RISE = 28.dp
