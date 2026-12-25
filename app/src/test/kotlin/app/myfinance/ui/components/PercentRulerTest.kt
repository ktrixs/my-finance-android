package app.myfinance.ui.components

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The ruler that picks a percentage by being dragged under its mark. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi", application = Application::class)
class PercentRulerTest {
    @get:Rule
    val compose = createComposeRule()

    private var percent by mutableIntStateOf(20)
    private val told = mutableListOf<Int>()
    private var done = 0

    @Before
    fun show() = compose.setContent {
        MyFinanceTheme {
            PercentRuler(
                percent,
                onPercent = {
                    told += it
                    percent = it
                },
                range = 0..50,
                description = "Share to save",
                step = 5,
                onDone = { done++ },
            )
        }
    }

    private val ruler get() = compose.onNodeWithContentDescription("Share to save")

    @Test
    fun `dragging it to the left goes up, and tells every line that passes`() {
        ruler.performTouchInput { swipeLeft(startX = centerX + 90, endX = centerX - 90, durationMillis = 900) }
        compose.waitForIdle()
        assertTrue("$told", told.size >= 2)
        assertEquals("one after the other", List(told.size) { 25 + it * 5 }, told)
        assertEquals("the page hears once that it rests", 1, done)
    }

    @Test
    fun `however hard it is thrown, it stops at its end`() {
        ruler.performTouchInput { swipeLeft(durationMillis = 60) }
        compose.waitForIdle()
        assertEquals(50, percent)
        ruler.performTouchInput { swipeRight(durationMillis = 60) }
        compose.waitForIdle()
        assertEquals(0, percent)
    }

    @Test
    fun `what is set elsewhere on the page isn't told back`() {
        percent = 40
        compose.waitForIdle()
        assertEquals(emptyList<Int>(), told)
        ruler.assertRangeInfoEquals(ProgressBarRangeInfo(40f, 0f..50f, 9))
        ruler.performTouchInput { swipeLeft(startX = centerX + 60, endX = centerX - 60, durationMillis = 900) }
        compose.waitForIdle()
        assertEquals("it goes on from there", 45, told.first())
    }

    @Test
    fun `a screen reader sets it in whole lines`() {
        ruler.performSemanticsAction(SemanticsActions.SetProgress) { it(33f) }
        assertEquals(listOf(35), told)
        assertEquals(1, done)
    }
}
