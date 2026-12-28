package app.myfinance.ui.motion

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import app.myfinance.R
import app.myfinance.ui.components.StartLogoLeaves
import app.myfinance.ui.components.StartScreen
import app.myfinance.ui.lock.LockContent
import app.myfinance.ui.lock.LockUiState
import app.myfinance.ui.theme.MyFinanceTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** From the screen that Android shows while the app starts to the page that the app opens with. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h720dp-xhdpi", application = Application::class)
class AppStartTest {
    @get:Rule
    val compose = createComposeRule()

    private val start = AppStart()
    private var typed = ""

    private fun show(dark: Boolean = false, start: AppStart? = this.start, page: @Composable () -> Unit = { Lock() }) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MyFinanceTheme(dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (start != null) LaunchedEffect(start) { start.run() }
                    CompositionLocalProvider(LocalAppStart provides start, content = page)
                }
            }
        }
        frames(1)
    }

    @Composable
    private fun Lock() = LockContent(LockUiState(), onDigit = { typed += it }, onDelete = {}, onSubmit = {}, onFingerprint = {})

    private fun frames(count: Int) = repeat(count) { compose.mainClock.advanceTimeByFrame() }

    private fun picture(): Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()

    /** What Android draws for a [drawable] of the app's theme in the middle of the screen, over the page's colour. */
    private fun androidDraws(drawable: Int, size: Int?): Bitmap {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MyFinance)
        val screen = context.resources.displayMetrics
        val picture = Bitmap.createBitmap(screen.widthPixels, screen.heightPixels, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(context.getColor(R.color.window_background))
        val across = size?.let { (it * screen.density).toInt() }
        val left = across?.let { (picture.width - it) / 2 } ?: 0
        val top = across?.let { (picture.height - it) / 2 } ?: 0
        context.getDrawable(drawable)!!.apply {
            setBounds(left, top, picture.width - left, picture.height - top)
            draw(canvas)
        }
        return picture
    }

    /** How many dots of two pictures are not the same. Along the edges of what is drawn a few are always a shade off. */
    private fun Bitmap.apartFrom(other: Bitmap): Int {
        assertEquals("as large", width to height, other.width to other.height)
        val (a, b) = listOf(this, other).map { IntArray(width * height).also { dots -> it.getPixels(dots, 0, width, 0, 0, width, height) } }
        return a.indices.count { i -> listOf(0, 8, 16).any { abs((a[i] shr it and 0xFF) - (b[i] shr it and 0xFF)) > 48 } }
    }

    private fun attribute(name: Int): Int {
        val values = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MyFinance).obtainStyledAttributes(intArrayOf(name))
        return values.getResourceId(0, 0).also { values.recycle() }
    }

    private fun theAppGoesOnFromIt(drawable: Int, size: Int?) {
        var dark by mutableStateOf(false)
        compose.setContent {
            MyFinanceTheme(dark) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { StartScreen() } }
        }
        val app = listOf(false, true).map {
            dark = it
            compose.waitForIdle()
            picture()
        }
        // Only now: a phone that goes dark closes the page under test.
        for ((phone, drawn) in listOf("notnight", "night").zip(app)) {
            RuntimeEnvironment.setQualifiers("+$phone")
            val apart = androidDraws(drawable, size).apartFrom(drawn)
            assertTrue("$phone: $apart dots are different", apart < 60)
        }
    }

    @Test
    fun `Android 12 and later start the app with its logo and the app draws the same one`() {
        assertEquals(R.drawable.start_logo, attribute(android.R.attr.windowSplashScreenAnimatedIcon))
        assertEquals(R.color.window_background, attribute(android.R.attr.windowSplashScreenBackground))
        // Android takes 288dp for it.
        theAppGoesOnFromIt(R.drawable.start_logo, size = 288)
    }

    @Test
    @Config(sdk = [29])
    fun `before that the page behind the app has the logo at the same place`() {
        assertEquals(R.drawable.start_window, attribute(android.R.attr.windowBackground))
        theAppGoesOnFromIt(R.drawable.start_window, size = null)
    }

    @Test
    fun `the logo waits in the middle until Android's own is away and then goes to its place on the page`() {
        val logoOnly = androidDraws(R.drawable.start_logo, 288)
        show()
        frames(30)
        assertEquals(0f, start.gone)
        val before = logoOnly.apartFrom(picture())
        assertTrue("nothing but the logo, where Android had it: $before dots are different", before < 60)

        start.seen()
        frames(12)
        assertTrue("on its way: ${start.gone}", start.gone in 0.2f..0.98f)
        frames(120)
        assertTrue(start.over)
        assertEquals(1f, start.gone)
    }

    @Test
    fun `the page comes to rest as it is without a start`() {
        var starts by mutableStateOf(true)
        show { CompositionLocalProvider(LocalAppStart provides start.takeIf { starts }) { Lock() } }
        start.seen()
        frames(150)
        val rested = picture()
        starts = false
        frames(2)
        assertEquals(0, rested.apartFrom(picture()))
    }

    @Test
    fun `it goes without Android's word when that never comes`() {
        show()
        compose.mainClock.advanceTimeBy(650)
        assertEquals(0f, start.gone)
        compose.mainClock.advanceTimeBy(200)
        assertTrue(start.gone > 0f)
    }

    @Test
    @Config(sdk = [29])
    fun `before Android 12 it goes with the first picture of the app`() {
        show()
        frames(8)
        assertTrue(start.gone > 0f)
    }

    @Test
    fun `the page can be used while the logo is on its way`() {
        show()
        start.seen()
        frames(3)
        assertTrue("hardly gone: ${start.gone}", start.gone < 0.2f)
        compose.onNodeWithText("5").performTouchInput { click() }
        frames(1)
        assertEquals("5", typed)
        assertFalse(start.over)
    }

    @Test
    fun `it starts only once`() {
        var shown by mutableStateOf(true)
        show { if (shown) Lock() }
        start.seen()
        frames(150)
        val rested = picture()
        shown = false
        frames(2)
        shown = true
        frames(1)
        assertEquals("the page is there at once", 0, rested.apartFrom(picture()))
    }

    @Test
    fun `on a page without the logo it leaves towards you`() {
        show { StartLogoLeaves() }
        val dots = picture()
        assertTrue("there to begin with", androidDraws(R.drawable.start_logo, 288).apartFrom(dots) < 60)
        start.seen()
        frames(150)
        val page = Bitmap.createBitmap(dots.width, dots.height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(RuntimeEnvironment.getApplication().getColor(R.color.window_background))
        }
        assertEquals("nothing of it stays", 0, page.apartFrom(picture()))
    }
}
