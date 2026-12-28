package app.myfinance.ui.lock

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.get
import app.myfinance.ui.land.Season
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page with the PIN on phones of every size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w900dp-h1300dp-mdpi", application = Application::class)
class LockScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private data class Phone(val width: Int, val height: Int, val button: Boolean, val text: Float = 1f)

    private val phones = listOf(360 to 592, 360 to 640, 360 to 688, 360 to 712, 393 to 780, 411 to 842, 600 to 960, 800 to 1232)
        .flatMap { (width, height) -> listOf(true, false).map { Phone(width, height, button = it) } } + Phone(360, 780, button = true, text = 1.3f)

    @Test
    fun `there is only sky behind what the page says, whatever hangs in it and however low the phone is`() {
        var phone by mutableStateOf(phones.first())
        var behindIt = emptySet<Int>()
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalDensity provides Density(1f, phone.text)) {
                MyFinanceTheme(dark = false) {
                    behindIt = with(AppTheme.colors.land) { setOf(sky.toArgb(), ray.toArgb()) }
                    key(phone) {
                        Box(Modifier.size(DpSize(phone.width.dp, phone.height.dp))) {
                            LockContent(LockUiState(length = if (phone.button) null else 4), onFingerprint = {}, season = Season.HOLIDAYS)
                        }
                    }
                }
            }
        }
        val behind = phones.associateWith { one ->
            phone = one
            compose.waitForIdle()
            val words = compose.onNodeWithText("Enter your PIN").fetchSemanticsNode().boundsInRoot
            val dots = compose.onNodeWithContentDescription("0 digits entered").fetchSemanticsNode().boundsInRoot
            val picture = compose.onRoot().captureToImage().asAndroidBitmap()
            // Beside the words and the dots, from the top of the letters on: the rays may show there, but no hill, no
            // thread and nothing that hangs on one.
            val rows = (words.top + 4).toInt()..(dots.bottom + 4).toInt()
            val beside = (0 until (words.left - 4).toInt()) + ((words.right + 4).toInt() until one.width)
            rows.flatMap { y -> beside.filter { x -> !picture[x, y].isBetween(behindIt) }.map { x -> x to y } }
        }
        assertEquals("points that aren't sky", emptyMap<Phone, List<Pair<Int, Int>>>(), behind.filterValues { it.isNotEmpty() })
    }

    /** Whether it is one of [colors], or what lies between them on the edge of a ray. */
    private fun Int.isBetween(colors: Set<Int>): Boolean = listOf(16, 8, 0).all { shift ->
        val parts = colors.map { it shr shift and 0xFF }
        (this shr shift and 0xFF) in parts.min() - 2..parts.max() + 2
    }
}
