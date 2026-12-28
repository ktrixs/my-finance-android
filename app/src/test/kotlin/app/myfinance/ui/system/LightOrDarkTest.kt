package app.myfinance.ui.system

import android.app.Application
import android.app.UiModeManager
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import app.myfinance.data.settings.Appearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What Android itself shows in the app's colours, on Android 8, 10 and 16. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 29, 36], application = Application::class)
class LightOrDarkTest {
    private val phone: UiModeManager get() = RuntimeEnvironment.getApplication().getSystemService(UiModeManager::class.java)

    @Test
    @Config(qualifiers = "night")
    fun `the clock and the buttons can be read on a light app, also when the phone is dark`() = goesByTheApp()

    @Test
    @Config(qualifiers = "notnight")
    fun `the clock and the buttons can be read on a dark app, also when the phone is light`() = goesByTheApp()

    private fun goesByTheApp() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        for ((dark, behind) in listOf(true to Color.Black, false to Color.White, true to Color.Black)) for (opens in listOf(true, false)) {
            activity.paintAround(dark, behind, opens)
            assertEquals("dark icons at the top", !dark, bars.isAppearanceLightStatusBars)
            assertEquals("dark icons at the bottom", !dark, bars.isAppearanceLightNavigationBars)
            assertEquals(behind, Color((activity.window.decorView.background as ColorDrawable).color))
        }
    }

    @Test
    @Config(sdk = [26])
    fun `the land that the app opens on goes on behind the buttons, before Android 10`() {
        val window = window(opens = true)
        @Suppress("DEPRECATION")
        assertEquals(AndroidColor.TRANSPARENT, window.navigationBarColor)
        @Suppress("DEPRECATION")
        assertNotEquals(AndroidColor.TRANSPARENT, window(opens = false).navigationBarColor)
    }

    @Test
    @Config(sdk = [29, 36])
    fun `the land that the app opens on goes on behind the buttons`() {
        assertFalse(window(opens = true).isNavigationBarContrastEnforced)
        assertTrue(window(opens = false).isNavigationBarContrastEnforced)
    }

    private fun window(opens: Boolean): Window =
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get().apply { paintAround(dark = false, Color.White, opens) }.window

    @Test
    @Config(sdk = [36])
    fun `Android opens the app in the colours that were chosen`() {
        val app = RuntimeEnvironment.getApplication()
        for ((chosen, mode) in listOf(
            Appearance.DARK to UiModeManager.MODE_NIGHT_YES,
            Appearance.LIGHT to UiModeManager.MODE_NIGHT_NO,
            Appearance.PHONE to UiModeManager.MODE_NIGHT_AUTO,
        )) {
            chosen.tellAndroid(app)
            assertEquals("$chosen", mode, shadowOf(phone).applicationNightMode)
        }
    }

    @Test
    @Config(sdk = [26, 29])
    fun `an Android that can't remember it isn't asked to`() = Appearance.entries.forEach { it.tellAndroid(RuntimeEnvironment.getApplication()) }
}
