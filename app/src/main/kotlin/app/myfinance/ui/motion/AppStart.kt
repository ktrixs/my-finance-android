package app.myfinance.ui.motion

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How the app takes over from the screen that Android shows while it starts. That one has the app's logo in the middle, and
 * so does the first picture the app draws, at the same place and as large. From there the logo goes to where the page has
 * it, and the rest of the page comes in around it. Nobody waits for that: the page can be used from its first picture on.
 *
 * There is one for as long as the activity lives, so that turning the phone doesn't start the app over.
 */
@Stable
class AppStart : ViewModel() {
    private val seen = CompletableDeferred<Unit>()
    private val way = Animatable(0f)
    private val bands = List(3) { Animatable(0f) }

    /** From 0, with nothing but the logo in the middle, to 1, with the page as it stays. Read it while drawing. */
    val gone: Float get() = way.value

    val over: Boolean by derivedStateOf { way.value == 1f && !way.isRunning }

    /** Android's own screen is away: from now on what the app draws is what is seen. */
    fun seen() {
        seen.complete(Unit)
    }

    /** Leaves the middle, once that is what is seen. */
    suspend fun run() {
        if (over) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android says when it hands over. It doesn't when it showed nothing of its own.
            withTimeoutOrNull(SEEN_BY_MS) { seen.await() }
        } else {
            // Before that its screen goes with the first picture of the app.
            repeat(2) { withFrameNanos {} }
        }
        coroutineScope {
            launch { way.animateTo(1f, Motion.start()) }
            bands.forEachIndexed { i, band ->
                launch {
                    delay(BAND_AFTER_MS * (i + 1))
                    band.animateTo(1f, Motion.lively())
                }
            }
        }
    }

    /** How far a [band] of the logo hangs below its place on the tile, in tiles: they follow the tile one after the other. */
    fun behind(band: Int): Float = (way.value - bands[band].value) * BAND_REACH

    private companion object {
        const val SEEN_BY_MS = 700L
        const val BAND_AFTER_MS = 30L
        const val BAND_REACH = 0.14f
    }
}

/** The start of the app, for the page that it opens with. Null where nothing starts, as in previews and pictures. */
val LocalAppStart = staticCompositionLocalOf<AppStart?> { null }

/** For the logo on the page that the app opens with: it comes here from the middle of the screen. */
@Composable
fun Modifier.logoLands(): Modifier {
    val start = LocalAppStart.current ?: return this
    var toMiddle by remember { mutableStateOf(Offset.Zero) }
    return this
        .onPlaced { toMiddle = it.findRootCoordinates().size.toSize().center - it.positionInRoot() - it.size.toSize().center }
        .graphicsLayer {
            val left = 1f - start.gone
            translationX = toMiddle.x * left
            translationY = toMiddle.y * left
            val larger = lerp(1f, START_LOGO.toPx() / size.width, left)
            scaleX = larger
            scaleY = larger
        }
}

/** For everything else on that page: it comes in once the logo is [away] on its way, further where it stands in the logo's way. */
@Composable
fun Modifier.comesAroundLogo(away: Float = 0.1f): Modifier {
    val start = LocalAppStart.current ?: return this
    return graphicsLayer {
        alpha = ((start.gone - away) / (1f - away)).coerceIn(0f, 1f)
        translationY = (1f - start.gone) * RISE.toPx()
    }
}

/** For the pattern behind it, which grows out of the logo ([middle]). */
@Composable
fun Modifier.comesOutOfLogo(middle: () -> Offset): Modifier {
    val start = LocalAppStart.current ?: return this
    return graphicsLayer {
        alpha = start.gone.coerceIn(0f, 1f)
        val at = middle()
        transformOrigin = TransformOrigin(at.x / size.width, at.y / size.height)
        scaleX = lerp(0.6f, 1f, start.gone)
        scaleY = scaleX
    }
}

/** How large the logo is on the screen that Android shows while the app starts: the same as in drawable/start_logo.xml. */
val START_LOGO = 128.dp

private val RISE = 28.dp
