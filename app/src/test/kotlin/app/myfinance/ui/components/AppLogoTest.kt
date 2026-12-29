package app.myfinance.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.myfinance.R
import app.myfinance.ui.theme.MyFinanceTheme
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The logo as the app draws it itself, beside the pictures of it that tools/draw_logo.py wrote for Android. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h720dp-xhdpi", application = Application::class)
class AppLogoTest {
    @get:Rule
    val compose = createComposeRule()

    /** The icon as a phone cuts it out of its layers: 72 of their 108 are to be seen. */
    private fun icon(across: Int): Bitmap {
        val picture = Bitmap.createBitmap(across, across, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val cutOff = across / 4
        for (layer in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
            RuntimeEnvironment.getApplication().getDrawable(layer)!!.apply {
                setBounds(-cutOff, -cutOff, across + cutOff, across + cutOff)
                draw(canvas)
            }
        }
        return picture
    }

    /** How many dots of two pictures of the logo are not the same. The corners are left out: how round they are is up to the phone. */
    private fun Bitmap.apartFrom(other: Bitmap): Int {
        val middle = width / 2f
        return (0 until width * height).count { i ->
            val (x, y) = i % width to i / width
            hypot(x - middle, y - middle) < middle && listOf(0, 8, 16).any { abs((getPixel(x, y) shr it and 0xFF) - (other.getPixel(x, y) shr it and 0xFF)) > 48 }
        }
    }

    @Test
    fun `the logo on its tile is the icon on the phone by day and at night`() {
        var dark by mutableStateOf(false)
        compose.setContent { MyFinanceTheme(dark) { AppLogo(288.dp, Modifier.testTag("logo")) } }
        for (night in listOf(false, true)) {
            dark = night
            compose.waitForIdle()
            val logo = compose.onNodeWithTag("logo").captureToImage().asAndroidBitmap()
            // Along the edges of what is drawn a few dots are always a shade off.
            val apart = logo.apartFrom(icon(logo.width))
            assertTrue("$apart dots are different, at night: $night", apart < 90)
        }
    }

    @Test
    fun `a gust of wind goes through the logo and leaves it as it was`() {
        var gust by mutableFloatStateOf(0f)
        compose.setContent {
            val bands = remember { LogoBands() }
            Spacer(Modifier.size(288.dp).testTag("flag").drawBehind { bands.run { draw(center, size.width / 2, gust) } })
        }
        fun flag(): Bitmap {
            compose.waitForIdle()
            return compose.onNodeWithTag("flag").captureToImage().asAndroidBitmap()
        }
        val still = flag()
        gust = 0.5f
        assertTrue("it waves", flag().apartFrom(still) > 5_000)
        gust = 1f
        assertEquals("dots that are not back in their place", 0, flag().apartFrom(still))
    }
}
