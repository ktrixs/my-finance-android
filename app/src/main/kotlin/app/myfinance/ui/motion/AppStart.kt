package app.myfinance.ui.motion

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How the app opens. The screen that Android shows while it starts has the app's logo as a sun in the sky, and so does the
 * first picture the app draws, at the same place and as large. From there the land comes up around it with the app's name,
 * is looked at for a moment, and goes over into the page that the app opens with. That moment is what the app needs for
 * reading its figures anyway, and a finger on the screen ends it.
 *
 * There is one for as long as the activity lives, so that turning the phone doesn't start the app over.
 */
@Stable
class AppStart : ViewModel() {
    private val seen = CompletableDeferred<Unit>()
    private val hurried = CompletableDeferred<Unit>()
    private val clock = Animatable(0f)

    /** How many milliseconds ago the land began to come up, as far as [STANDS_MS], when all of it stands. Read it while drawing. */
    val came: Float get() = clock.value

    /** Whether the page that the app opens with may come. */
    var over by mutableStateOf(false)
        private set

    /** Whether everything has come to rest, so that what takes a phone some time to put together doesn't make it stutter. */
    var settled by mutableStateOf(false)
        private set

    /** Android's own screen is away: from now on what the app draws is what is seen. */
    fun seen() {
        seen.complete(Unit)
    }

    /** Doesn't keep whoever is in a hurry: someone touches the screen, or opened the app for something. */
    fun hurry() {
        hurried.complete(Unit)
    }

    /** Begins once the app's first picture is what is seen. */
    suspend fun run() {
        if (settled) return
        if (!over) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Android says when it hands over. It gives itself and the app two seconds for that, and until then nobody
                // would see the land come up. It says nothing if it showed nothing of its own.
                withTimeoutOrNull(if (hurried.isCompleted) HURRIED_BY_MS else SEEN_BY_MS) { seen.await() }
            } else {
                // Before that its screen goes with the first picture of the app.
                repeat(2) { withFrameNanos {} }
            }
        }
        coroutineScope {
            launch { clock.animateTo(STANDS_MS, tween((STANDS_MS - came).toInt(), easing = LinearEasing)) }
            // Whoever wants no animations has nothing to look at.
            val still = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f
            if (!still && !over) withTimeoutOrNull(LOOKED_AT_MS) { hurried.await() }
            over = true
        }
        settled = true
    }

    companion object {
        const val STANDS_MS = 1_800f
        private const val SEEN_BY_MS = 2_000L
        private const val HURRIED_BY_MS = 700L

        /** The name has come up by then, and stood for half a second. */
        private const val LOOKED_AT_MS = 1_250L
    }
}

/** The start of the app, for the page that it opens with. Null where nothing starts, as in previews and pictures. */
val LocalAppStart = staticCompositionLocalOf<AppStart?> { null }
