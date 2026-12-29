package app.myfinance.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.Modifier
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

    @Test
    fun `by day the logo on its tile is the icon on the phone`() {
        compose.setContent { MyFinanceTheme(dark = false) { AppLogo(288.dp, Modifier.testTag("logo")) } }
        val logo = compose.onNodeWithTag("logo").captureToImage().asAndroidBitmap()
        val icon = icon(logo.width)
        val middle = logo.width / 2f
        // The corners are left out: how round they are is up to the phone.
        val apart = (0 until logo.width * logo.height).count { i ->
            val (x, y) = i % logo.width to i / logo.width
            hypot(x - middle, y - middle) < middle && listOf(0, 8, 16).any { abs((logo.getPixel(x, y) shr it and 0xFF) - (icon.getPixel(x, y) shr it and 0xFF)) > 48 }
        }
        // Along the edges of what is drawn a few dots are always a shade off.
        assertTrue("$apart dots are different", apart < 90)
    }
}
