package app.myfinance.ui.motion

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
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
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.myfinance.R
import app.myfinance.ui.land.OpeningLand
import app.myfinance.ui.land.Season
import app.myfinance.ui.land.StartScreen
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

    private fun show(start: AppStart? = this.start, page: @Composable () -> Unit = { Lock() }) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MyFinanceTheme(false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (start != null) LaunchedEffect(start) { start.run() }
                    CompositionLocalProvider(LocalAppStart provides start, content = page)
                }
            }
        }
        passes(16)
    }

    @Composable
    private fun Lock() = LockContent(LockUiState(length = 4), onDigit = { typed += it }, onDelete = {}, onSubmit = {}, onFingerprint = {}, season = Season.HOLIDAYS)

    private fun passes(millis: Int) = repeat(millis / 16) { compose.mainClock.advanceTimeByFrame() }

    private fun picture(): Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()

    /** What Android draws for a [drawable] of the app's theme in the middle of the screen, over the colour of the sky. */
    private fun androidDraws(drawable: Int, size: Int?): Bitmap {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MyFinance)
        val screen = context.resources.displayMetrics
        val picture = Bitmap.createBitmap(screen.widthPixels, screen.heightPixels, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(context.getColor(R.color.start_sky))
        val across = size?.let { (it * screen.density).toInt() }
        val left = across?.let { (picture.width - it) / 2 } ?: 0
        val top = across?.let { (picture.height - it) / 2 } ?: 0
        context.getDrawable(drawable)!!.apply {
            setBounds(left, top, picture.width - left, picture.height - top)
            draw(canvas)
        }
        return picture
    }

    /** How many dots of two pictures are apart [by] more than so many shades. Along the edges of what is drawn a few always are, a little. */
    private fun Bitmap.apartFrom(other: Bitmap, by: Int = 48): Int {
        assertEquals("as large", width to height, other.width to other.height)
        val (a, b) = listOf(this, other).map { IntArray(width * height).also { dots -> it.getPixels(dots, 0, width, 0, 0, width, height) } }
        return a.indices.count { i -> listOf(0, 8, 16).any { abs((a[i] shr it and 0xFF) - (b[i] shr it and 0xFF)) > by } }
    }

    private fun attribute(name: Int): Int {
        val values = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MyFinance).obtainStyledAttributes(intArrayOf(name))
        return values.getResourceId(0, 0).also { values.recycle() }
    }

    private fun theAppGoesOnFromIt(drawable: Int, size: Int?) {
        var dark by mutableStateOf(false)
        compose.setContent { MyFinanceTheme(dark) { Box(Modifier.fillMaxSize()) { StartScreen() } } }
        val app = listOf(false, true).map {
            dark = it
            compose.waitForIdle()
            picture()
        }
        // Only now: a phone that goes dark closes the page under test.
        for ((phone, drawn) in listOf("notnight", "night").zip(app)) {
            RuntimeEnvironment.setQualifiers("+$phone")
            val apart = androidDraws(drawable, size).apartFrom(drawn)
            assertTrue("$phone: $apart dots are different", apart < 90)
        }
    }

    @Test
    fun `Android 12 and later start the app with its logo in the sun and the app draws the same`() {
        assertEquals(R.drawable.start_logo, attribute(android.R.attr.windowSplashScreenAnimatedIcon))
        assertEquals(R.color.start_sky, attribute(android.R.attr.windowSplashScreenBackground))
        // Android takes 288dp for it.
        theAppGoesOnFromIt(R.drawable.start_logo, size = 288)
    }

    @Test
    @Config(sdk = [29])
    fun `before that the page behind the app has the same`() {
        assertEquals(R.drawable.start_window, attribute(android.R.attr.windowBackground))
        theAppGoesOnFromIt(R.drawable.start_window, size = null)
    }

    @Test
    fun `everything waits until Android's own screen is away and then the land comes with the app's name`() {
        val sunOnly = androidDraws(R.drawable.start_logo, 288)
        show()
        passes(480)
        assertEquals(0f, start.came)
        val before = sunOnly.apartFrom(picture())
        assertTrue("nothing but the sun, where Android had it: $before dots are different", before < 90)

        start.seen()
        passes(700)
        assertFalse("the name is looked at", start.over)
        compose.onNodeWithContentDescription("My Finance", substring = true).assertIsDisplayed()
        compose.onNodeWithText("5").assertIsNotDisplayed()

        passes(1_600)
        assertTrue(start.over)
        assertTrue(start.settled)
        compose.onNodeWithContentDescription("My Finance", substring = true).assertDoesNotExist()
        compose.onNodeWithText("5").assertIsDisplayed()
    }

    @Test
    fun `the keys come to rest where they are without a start`() {
        var starts by mutableStateOf(true)
        show { CompositionLocalProvider(LocalAppStart provides start.takeIf { starts }) { Lock() } }
        start.seen()
        passes(2_800)
        val rested = compose.onNodeWithText("5").getBoundsInRoot()
        starts = false
        passes(48)
        val without = compose.onNodeWithText("5").getBoundsInRoot()
        assertTrue("$rested, without a start $without", abs((rested.top - without.top).value) < 1f)
    }

    @Test
    fun `it goes without Android's word when that hasn't come after the time Android has for it`() {
        show()
        compose.mainClock.advanceTimeBy(1_950)
        assertEquals(0f, start.came)
        compose.mainClock.advanceTimeBy(200)
        assertTrue(start.came > 0f)
    }

    @Test
    fun `whoever opens the app for something doesn't wait that long for it`() {
        start.hurry()
        show()
        compose.mainClock.advanceTimeBy(650)
        assertEquals(0f, start.came)
        compose.mainClock.advanceTimeBy(200)
        assertTrue(start.came > 0f)
        assertTrue(start.over)
    }

    @Test
    @Config(sdk = [29])
    fun `before Android 12 it goes with the first picture of the app`() {
        show()
        passes(128)
        assertTrue(start.came > 0f)
    }

    @Test
    fun `a finger on the screen brings the keys at once`() {
        show()
        start.seen()
        passes(320)
        assertFalse(start.over)
        compose.onRoot().performTouchInput { click() }
        passes(32)
        assertTrue(start.over)
        passes(250)
        assertTrue("on their way in", compose.onNodeWithText("5").getBoundsInRoot().top < 720.dp)
        passes(300)
        compose.onNodeWithText("5").performTouchInput { click() }
        passes(16)
        assertEquals("5", typed)
    }

    @Test
    fun `whoever opens the app for something isn't kept`() {
        start.hurry()
        show()
        start.seen()
        passes(64)
        assertTrue(start.over)
    }

    @Test
    fun `it starts only once`() {
        var shown by mutableStateOf(true)
        show { if (shown) Lock() }
        start.seen()
        passes(2_800)
        val rested = compose.onNodeWithText("5").getBoundsInRoot()
        for (now in listOf(false, true)) {
            shown = now
            compose.waitForIdle()
            passes(32)
        }
        assertEquals("the keys are there at once", rested, compose.onNodeWithText("5").getBoundsInRoot())
        compose.onNodeWithContentDescription("My Finance", substring = true).assertDoesNotExist()
    }

    @Test
    fun `with nothing to unlock the land has the app's name until the app comes`() {
        var leaves by mutableStateOf(0f)
        show { OpeningLand({ leaves }, Season.EVERY_DAY) }
        start.seen()
        passes(1_600)
        assertTrue(start.over)
        val land = picture()
        leaves = 1f
        passes(16)
        val gone = picture()
        assertEquals("only the page is left", 1, IntArray(gone.width * gone.height).also { gone.getPixels(it, 0, gone.width, 0, 0, gone.width, gone.height) }.distinct().size)
        assertTrue("the pale sky and the hills were there", land.apartFrom(gone, by = 24) > land.width * land.height / 2)
    }
}

/** For whoever asked Android to remove animations. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h720dp-xhdpi", application = Application::class)
class StartWithoutAnimationsTest {
    @get:Rule
    val compose = createComposeRule(object : MotionDurationScale {
        override val scaleFactor = 0f
    })

    @Test
    fun `the keys are there at once`() {
        val start = AppStart()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MyFinanceTheme(false) {
                LaunchedEffect(start) { start.run() }
                CompositionLocalProvider(LocalAppStart provides start) { LockContent(LockUiState(length = 4)) }
            }
        }
        start.seen()
        repeat(6) { compose.mainClock.advanceTimeByFrame() }
        assertTrue(start.settled)
        compose.onNodeWithText("5").assertIsDisplayed()
    }
}
