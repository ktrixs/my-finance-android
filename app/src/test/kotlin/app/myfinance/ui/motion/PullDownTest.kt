package app.myfinance.ui.motion

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Drawing a list down past its top. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h640dp-mdpi")
class PullDownTest {
    @get:Rule
    val compose = createComposeRule()

    private val list = LazyListState()
    private lateinit var pull: PullDown
    private var busy by mutableStateOf(false)
    private var times = 0

    /** Whether letting go has anything done. */
    private var works = true

    private fun show() = compose.setContent {
        pull = rememberPullDown(list, busy) {
            times++
            busy = works
        }
        LazyColumn(Modifier.size(360.dp, 600.dp).pullsDown(pull).testTag(LIST), list, PaddingValues(top = 20.dp).under(pull)) {
            items(40) { i -> Box(Modifier.fillMaxWidth().height(100.dp)) { BasicText("Row $i") } }
        }
    }

    private fun finger(does: TouchInjectionScope.() -> Unit) {
        compose.onNodeWithTag(LIST).performTouchInput(does)
        compose.waitForIdle()
    }

    private fun TouchInjectionScope.goes(by: Float) = repeat(10) { moveBy(Offset(0f, by / 10), delayMillis = 30) }

    private fun firstRowAt(dp: Float) = compose.onNodeWithText("Row 0").assertTopPositionInRootIsEqualTo(dp.dp)

    @Test
    fun `it goes along with the finger, less and less, and back up when that wasn't far`() {
        show()
        firstRowAt(20f)
        finger { down(Offset(100f, 100f)); goes(60f) }
        val first = pull.down
        assertTrue("$first", first in 20f..60f)
        firstRowAt(20f + first)
        assertFalse(pull.far)
        finger { goes(60f) }
        assertTrue("less for the same way", pull.down - first in 5f..first)
        finger { goes(-70f); up() }
        assertEquals(0, times)
        assertFalse(pull.isDown)
        firstRowAt(20f)
    }

    @Test
    fun `let go far enough down it does what it is for, and stays down until that is over`() {
        show()
        finger { down(Offset(100f, 100f)); goes(260f) }
        assertTrue(pull.far)
        assertEquals("not before the finger is gone", 0, times)
        finger { up() }
        assertEquals(1, times)
        assertFalse(pull.far)
        firstRowAt(20f + PullDown.STAYS.value)
        busy = false
        compose.waitForIdle()
        firstRowAt(20f)
        assertFalse(pull.isDown)
    }

    @Test
    fun `it never comes further down than there is room for`() {
        show()
        finger { down(Offset(100f, 20f)); repeat(12) { goes(400f) } }
        assertTrue("${pull.down}", pull.down in 140f..PullDown.MOST.value)
        finger { goes(-20f) }
        assertTrue("and begins to go back with the finger", pull.down < PullDown.MOST.value)
        finger { up() }
    }

    @Test
    fun `where nothing comes of it, it goes back up by itself`() {
        works = false
        show()
        finger { down(Offset(100f, 100f)); goes(260f); up() }
        assertEquals(1, times)
        firstRowAt(20f)
    }

    @Test
    fun `on the way back up the finger closes it before it scrolls`() {
        busy = true
        show()
        compose.waitForIdle()
        firstRowAt(20f + PullDown.STAYS.value)
        finger { down(Offset(100f, 500f)); goes(-40f) }
        assertEquals(0, list.firstVisibleItemScrollOffset)
        assertTrue(pull.down < PullDown.STAYS.value)
        finger { goes(-240f); up() }
        assertFalse(pull.isDown)
        assertTrue(list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
        val stands = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
        busy = false
        compose.waitForIdle()
        assertEquals("what you read stays where it is once it is over", stands, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
    }

    @Test
    fun `a page that is scrolled doesn't open for what was begun elsewhere`() {
        show()
        finger { down(Offset(100f, 500f)); goes(-300f); up() }
        val stands = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
        for (now in listOf(true, false)) {
            busy = now
            compose.waitForIdle()
            assertFalse(pull.isDown)
            assertEquals(stands, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
        }
    }

    @Test
    fun `scrolling back to the top is no pull, and neither is a screen reader's page up`() {
        show()
        finger { down(Offset(100f, 500f)); goes(-300f); up() }
        finger { down(Offset(100f, 100f)); goes(120f); up() }
        assertEquals(0, times)
        assertFalse(pull.isDown)
        compose.onNodeWithTag(LIST).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -2_000f) }
        compose.waitForIdle()
        assertEquals(0, list.firstVisibleItemIndex)
        assertFalse(pull.isDown)
        assertEquals(0, times)
    }

    private companion object {
        const val LIST = "list"
    }
}
