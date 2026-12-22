package app.myfinance.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.myfinance.ui.motion.LastTouched
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The app's frame: the tabs, and the screens that open over them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
class ShellTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var screens: Screens
    private val touched = LastTouched()
    private val tapped = mutableListOf<Tab>()
    private val lines = mutableListOf<Tab>()
    private var tab by mutableStateOf(Tab.HOME)
    private var made by mutableStateOf(setOf(Tab.HOME))

    @Before
    fun show() = compose.setContent {
        MyFinanceTheme {
            screens = rememberScreens()
            Shell(
                screens,
                tab,
                onTab = { tab = it },
                made = made,
                touched = touched,
                page = { page ->
                    LazyColumn(Modifier.fillMaxSize(), rememberTabListState(page)) {
                        item {
                            Text(
                                "${page.label} card",
                                Modifier.fillMaxWidth().padding(20.dp).opensNext(24.dp).height(200.dp).clickable {
                                    tapped += page
                                    screens.open("first")
                                },
                            )
                        }
                        items(60) {
                            Text("${page.label} line $it", Modifier.height(40.dp))
                            DisposableEffect(Unit) {
                                lines += page
                                onDispose {}
                            }
                        }
                    }
                },
            ) {
                screen("first") { onBack ->
                    Column(Modifier.fillMaxSize()) {
                        Text("First screen")
                        TextButton(onBack) { Text("Close the first") }
                        TextButton({ screens.open("second") }) { Text("Open the second") }
                    }
                }
                screen("second") { onBack ->
                    Column(Modifier.fillMaxSize()) {
                        Text("Second screen", Modifier.height(200.dp))
                        TextButton(onBack) { Text("Close the second") }
                    }
                }
            }
        }
    }

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun choose(tab: Tab) = compose.onNode(hasText(tab.label) and isTab).performClick()

    private fun back() = compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun `tabs made ready ahead of time stay out of sight and out of reach`() {
        made = Tab.entries.toSet()
        compose.onNodeWithText("Home card").assertIsDisplayed()
        for (other in Tab.entries - Tab.HOME) compose.onNodeWithText("${other.label} card").assertIsNotDisplayed()

        choose(Tab.INSIGHTS)
        compose.onNodeWithText("Insights card").assertIsDisplayed()
        compose.onNodeWithText("Home card").assertIsNotDisplayed()
        compose.onNode(hasText("Insights") and isTab).assertIsSelected()
        // All four cards are in this very place; only the one you see takes the tap.
        compose.onRoot().performTouchInput { down(Offset(centerX, 200f)); up() }
        compose.waitForIdle()
        assertEquals(listOf(Tab.INSIGHTS), tapped)
    }

    @Test
    fun `a tab made ready ahead of time is put together over several frames`() {
        compose.mainClock.autoAdvance = false
        made = made + Tab.INSIGHTS
        compose.waitForIdle()
        val each = List(15) {
            val before = lines.count { it == Tab.INSIGHTS }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            lines.count { it == Tab.INSIGHTS } - before
        }
        assertTrue("lines made in each frame: $each", each.max() <= 3)
        assertEquals("a screen full of them", lines.count { it == Tab.HOME }, each.sum())
    }

    @Test
    fun `a tab opened while it is only partly made is whole at once`() {
        compose.mainClock.autoAdvance = false
        made = made + Tab.INSIGHTS
        compose.waitForIdle()
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        choose(Tab.INSIGHTS)
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.waitForIdle()
        assertEquals(lines.count { it == Tab.HOME }, lines.count { it == Tab.INSIGHTS })
    }

    @Test
    fun `a tab can be opened before it was made ready`() {
        choose(Tab.BUDGETS)
        compose.onNodeWithText("Budgets card").assertIsDisplayed()
    }

    @Test
    fun `back goes to Home before it leaves the app`() {
        choose(Tab.ACTIVITY)
        back()
        compose.onNodeWithText("Home card").assertIsDisplayed()
        assertFalse(compose.activity.isFinishing)
        back()
        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun `back closes what is open before it changes the tab`() {
        choose(Tab.ACTIVITY)
        compose.onNodeWithText("Activity card").performClick()
        compose.onNodeWithText("First screen").assertIsDisplayed()
        back()
        compose.onNodeWithText("Activity card").assertIsDisplayed()
        assertEquals(Tab.ACTIVITY, tab)
    }

    @Test
    fun `what a screen covers can't be reached until it closes`() {
        compose.onNodeWithText("Home card").performClick()
        compose.onNodeWithText("First screen").assertIsDisplayed()
        compose.onNodeWithText("Home card").assertIsNotDisplayed()
        compose.onNodeWithText("Close the first").performClick()
        compose.onNodeWithText("First screen").assertDoesNotExist()
        compose.onNodeWithText("Home card").assertIsDisplayed()
    }

    @Test
    fun `a double tap opens one screen, not two`() {
        compose.runOnUiThread {
            screens.open("first")
            screens.open("first")
        }
        compose.onNodeWithText("First screen").assertIsDisplayed()
        back()
        compose.onNodeWithText("Home card").assertIsDisplayed()
    }

    @Test
    fun `a second tap on the arrow of a closing screen leaves the one under it open`() {
        compose.runOnUiThread { screens.open("first") }
        compose.onNodeWithText("Open the second").performClick()
        compose.onNodeWithText("Second screen").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        repeat(2) {
            compose.onNodeWithText("Close the second").performClick()
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Second screen").assertDoesNotExist()
        compose.onNodeWithText("First screen").assertIsDisplayed()
    }

    @Test
    fun `the tab you are on takes its list back to the top`() {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Home line 50"))
        compose.onNodeWithText("Home card").assertDoesNotExist()
        choose(Tab.HOME)
        compose.onNodeWithText("Home card").assertIsDisplayed()
    }

    @Test
    fun `a screen opens out of the card that was tapped`() {
        val card = compose.onNodeWithText("Home card").getBoundsInRoot()
        compose.onNodeWithText("Home card").performClick()
        val origin = checkNotNull(touched.origin)
        with(compose.density) {
            assertEquals(card.left.toPx(), origin.bounds.left, 1f)
            assertEquals(card.top.toPx(), origin.bounds.top, 1f)
            assertEquals(card.right.toPx(), origin.bounds.right, 1f)
            assertEquals(card.bottom.toPx(), origin.bounds.bottom, 1f)
            assertEquals(24.dp.toPx(), origin.corner, 0f)
        }
    }
}
