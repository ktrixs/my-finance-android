package app.myfinance.ui.motion

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** The app going from light to dark and back while it is on screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w300dp-h600dp-mdpi", application = Application::class)
class ColourChangeTest {
    /** How fast Android's settings have things move. */
    private val pace = object : MotionDurationScale {
        override var scaleFactor = 1f
    }

    @get:Rule
    val compose = createComposeRule(pace)

    /** Whether the app is in front. */
    private val owner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    private var dark by mutableStateOf(false)
    private val tapped = Offset(50f, 100f)
    private val far = Offset(290f, 590f)

    /** An app that is all white or all black, and has been on screen for a while. */
    private fun show() {
        comeTo(Lifecycle.State.RESUMED)
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                ColourChange(dark) { Box(Modifier.fillMaxSize().background(if (it) Color.Black else Color.White)) }
            }
        }
        compose.waitForIdle()
        later(5_000)
        compose.mainClock.autoAdvance = false
    }

    private fun comeTo(state: Lifecycle.State) = compose.runOnUiThread { owner.lifecycle.currentState = state }

    private fun later(millis: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(millis))

    private fun picture(): Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()

    private fun Bitmap.at(place: Offset) = getPixel(place.x.toInt(), place.y.toInt())

    @Test
    fun `the new colours grow out of what was tapped`() {
        show()
        compose.onRoot().performTouchInput { click(tapped) }
        dark = true
        val pictures = List(80) {
            compose.mainClock.advanceTimeByFrame()
            picture()
        }
        assertEquals("light until it starts", AndroidColor.WHITE, pictures.first().at(tapped))
        val growing = pictures.filter { it.at(tapped) == AndroidColor.BLACK && it.at(far) == AndroidColor.WHITE }
        assertTrue("dark there first and here last, for a while: ${growing.size} frames", growing.size > 10)
        assertTrue("it only ever grows", pictures.dropWhile { it.at(tapped) != AndroidColor.BLACK }.all { it.at(tapped) == AndroidColor.BLACK })
        assertEquals("dark all over in the end", AndroidColor.BLACK, pictures.last().at(far))
    }

    @Test
    fun `when the phone changes by itself the old look fades`() {
        show()
        dark = true
        val pictures = List(60) {
            compose.mainClock.advanceTimeByFrame()
            picture()
        }
        assertEquals("light until it starts", AndroidColor.WHITE, pictures.first().at(tapped))
        for (picture in pictures) assertEquals("the same all over", picture.at(tapped), picture.at(far))
        assertTrue("some frames in between", pictures.count { it.at(tapped) != AndroidColor.WHITE && it.at(tapped) != AndroidColor.BLACK } > 5)
        assertEquals("dark in the end", AndroidColor.BLACK, pictures.last().at(tapped))
    }

    @Test
    fun `an app that comes back after the phone went dark is dark at once`() {
        show()
        comeTo(Lifecycle.State.CREATED)
        comeTo(Lifecycle.State.RESUMED)
        dark = true
        // Known before the first frame begins.
        Snapshot.sendApplyNotifications()
        repeat(30) {
            compose.mainClock.advanceTimeByFrame()
            assertEquals("frame $it", AndroidColor.BLACK, picture().at(tapped))
        }
    }

    @Test
    fun `nothing moves where Android's animations are off`() {
        pace.scaleFactor = 0f
        show()
        compose.onRoot().performTouchInput { click(tapped) }
        dark = true
        val pictures = List(30) {
            compose.mainClock.advanceTimeByFrame()
            picture()
        }
        for (picture in pictures) assertEquals("the same all over", picture.at(tapped), picture.at(far))
        assertTrue("only light or dark", pictures.all { it.at(tapped) == AndroidColor.WHITE || it.at(tapped) == AndroidColor.BLACK })
        assertEquals("dark in the end", AndroidColor.BLACK, pictures.last().at(tapped))
    }
}
