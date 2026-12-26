package app.myfinance.ui.motion

import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.hypot

/**
 * Takes the app from light to dark and back. The new colours grow in a circle out of what was tapped, over a picture of
 * how everything looked until then. When nothing was tapped, because the phone itself changed, that picture fades away.
 * [content] is told which of the two to be; it isn't put together again, so whatever was open or typed stays.
 */
@Composable
fun ColourChange(dark: Boolean, content: @Composable (dark: Boolean) -> Unit) {
    var shown by remember { mutableStateOf(dark) }
    val touched = remember { LastTouched() }
    val layer = rememberGraphicsLayer()
    val before = remember(layer) { Before(layer) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { before.cameBack() }
    // The phone went dark while the app was away: it comes back dark, without a flash of how it was.
    if (dark != shown && before.justBack) shown = dark
    LaunchedEffect(dark) {
        if (dark == shown) return@LaunchedEffect
        val still = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f
        if (still) shown = dark else before.leave(touched.within(JUST_NOW_MS)?.bounds?.center) { shown = dark }
    }
    Box(Modifier.fillMaxSize().notesTouches(touched).drawWithContent { with(before) { draw() } }) { content(shown) }
}

/** How the app looked before its colours changed, on its way out. */
@Stable
private class Before(private val layer: GraphicsLayer) {
    private var taking by mutableStateOf(false)
    private var picture by mutableStateOf<ImageBitmap?>(null)
    private var from: Offset? = null
    private val gone = Animatable(0f)
    private val hole = Path()
    private var backAt = 0L

    /** Whether the app has only just come to the front. */
    val justBack: Boolean get() = SystemClock.uptimeMillis() - backAt < JUST_BACK_MS

    fun cameBack() {
        backAt = SystemClock.uptimeMillis()
    }

    /** Keeps a picture of the app as it is now over what [change] makes of it, and lets that go from [from] outwards. */
    suspend fun leave(from: Offset?, change: () -> Unit) {
        val now = take() ?: return change()
        gone.snapTo(0f)
        this.from = from
        picture = now
        change()
        // Every page gets its new colours in the next frame, which makes it a long one. The movement starts after it.
        repeat(2) { withFrameNanos {} }
        gone.animateTo(1f, tween(if (from == null) FADES_MS else GROWS_MS, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
        picture = null
    }

    /** The app as it looks now, or null on a phone that can't make a picture of it: its colours then change at once. */
    private suspend fun take(): ImageBitmap? {
        taking = true
        return try {
            // The next frame is drawn into the layer. It is there when the one after that begins.
            repeat(2) { withFrameNanos {} }
            layer.toImageBitmap()
        } catch (e: RuntimeException) {
            if (e is CancellationException) throw e
            Log.w("ColourChange", "No picture of the app", e)
            null
        } finally {
            taking = false
        }
    }

    fun ContentDrawScope.draw() {
        if (taking) {
            // With a change that is still on its way, so that the next one goes on from there.
            layer.record {
                this@draw.drawContent()
                rest()
            }
            drawLayer(layer)
        } else {
            drawContent()
            rest()
        }
    }

    /** What is left of the old look. */
    private fun DrawScope.rest() {
        val picture = picture ?: return
        val from = from
        if (from == null) return drawImage(picture, alpha = 1f - gone.value)
        hole.reset()
        hole.addOval(Rect(from, radius = farthestFrom(from, size) * gone.value))
        clipPath(hole, ClipOp.Difference) { drawImage(picture) }
    }
}

/** How far the corner of [size] is that is farthest [from] a place in it. */
private fun farthestFrom(from: Offset, size: Size): Float =
    hypot(maxOf(from.x, size.width - from.x), maxOf(from.y, size.height - from.y))

/** A choice made by touch has been saved and is back here well within this. */
private const val JUST_NOW_MS = 1_500L

/** Android tells the app about its new colours in the first moment after it comes back. */
private const val JUST_BACK_MS = 1_000L
private const val GROWS_MS = 520
private const val FADES_MS = 300
