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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.myfinance.ui.motion.LastTouched
import app.myfinance.ui.motion.Picture
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.MyFinanceTheme
import kotlinx.coroutines.flow.MutableStateFlow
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
    private var explained = 0
    private val lines = mutableListOf<Tab>()
    private val news = MutableStateFlow(100)
    private var tab by mutableStateOf(Tab.HOME)
    private var made by mutableStateOf(setOf(Tab.HOME))
    private var tabs by mutableStateOf<List<Tab>>(Tab.entries)
    private var textSize by mutableFloatStateOf(1f)

    @Before
    fun show() = compose.setContent {
        MyFinanceTheme {
            screens = rememberScreens(explainExample = { explained++ })
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) { Frame() }
        }
    }

    @Composable
    private fun Frame() {
        Shell(
            screens,
            tab,
            onTab = { tab = it },
            made = made,
            touched = touched,
            tabs = tabs,
            page = { page ->
                val has by news.collectWhenSeen { it == 0 }
                LazyColumn(Modifier.fillMaxSize(), rememberTabListState(page)) {
                    item { Text("${page.label} has $has") }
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

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun choose(tab: Tab) = compose.onNode(hasText(tab.label) and isTab).performClick()

    private fun back() = compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

    /** Taps Home's card the way a finger does, with a frame drawn while it is down, and gives the picture that takes of it. */
    private fun openFromCard(): Picture {
        val card = compose.onNodeWithText("Home card")
        card.performTouchInput { down(center) }
        compose.onRoot().captureToImage()
        card.performTouchInput { up() }
        compose.onNodeWithText("First screen").assertIsDisplayed()
        return checkNotNull(touched.origin?.picture)
    }

    @Test
    fun `tabs made ready ahead of time stay out of sight and out of reach`() {
        made = Tab.entries.toSet()
        compose.onNodeWithText("Home card").assertIsDisplayed()
        for (other in Tab.entries - Tab.HOME) compose.onNodeWithText("${other.label} card").assertIsNotDisplayed()

        choose(Tab.INSIGHTS)
        compose.onNodeWithText("Insights card").assertIsDisplayed()
        compose.onNodeWithText("Home card").assertIsNotDisplayed()
        compose.onNode(hasText("Insights") and isTab).assertIsSelected()
        // Every tab's card is in this very place; only the one you see takes the tap.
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
    fun `every tab's name fits in the bar, in large text too`() {
        for (size in listOf(1f, 1.3f, 2f)) {
            textSize = size
            compose.waitForIdle()
            val names = Tab.entries.map { tab ->
                val laidOut = mutableListOf<TextLayoutResult>()
                compose.onNodeWithText(tab.label, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(laidOut) }
                laidOut.single()
            }
            for ((tab, name) in Tab.entries.zip(names)) {
                assertTrue("${tab.label} at $size", name.multiParagraph.intrinsics.maxIntrinsicWidth <= name.size.width + 1)
            }
            assertEquals("all of one size", 1, names.map { it.layoutInput.style.fontSize }.toSet().size)
        }
    }

    @Test
    fun `a tab that isn't there leaves its room to the others`() {
        fun wide() = compose.onNode(hasText("Budgets") and isTab).getBoundsInRoot().let { it.right - it.left }
        val withPay = wide()
        tabs = Tab.entries - Tab.PAY
        compose.onNodeWithText("Pay").assertDoesNotExist()
        assertEquals(5f / 4, wide() / withPay, 0.01f)
        choose(Tab.BUDGETS)
        compose.onNodeWithText("Budgets card").assertIsDisplayed()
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
    fun `a payment of an example opens no page, but what an example is`() {
        compose.runOnIdle { screens.openPayment(-1_000_000_000) }
        compose.onNodeWithText("Home card").assertIsDisplayed()
        assertEquals(1, explained)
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

    @Test
    fun `the card itself is on the sheet of the screen it opens`() {
        val picture = openFromCard()
        assertTrue(picture.there)
        back()
        compose.waitForIdle()
        assertTrue("also on the way back", picture.there)
    }

    @Test
    fun `the picture of a card goes when the card does`() {
        val picture = openFromCard()
        back()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Home line 50"))
        compose.waitForIdle()
        assertFalse(picture.there)
    }

    @Test
    fun `what comes in under an open screen shows once the screen has closed`() {
        compose.onNodeWithText("Home has 100").assertIsDisplayed()
        compose.onNodeWithText("Home card").performClick()
        compose.waitForIdle()
        news.value = 80
        compose.waitForIdle()
        compose.onNodeWithText("Home has 100").assertExists()
        news.value = 70
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        back()
        repeat(5) { compose.mainClock.advanceTimeByFrame() }
        compose.onNodeWithText("Home has 100").assertExists("still closing")
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("Home has 70").assertIsDisplayed()

        news.value = 60
        compose.waitForIdle()
        compose.onNodeWithText("Home has 60").assertIsDisplayed()
    }

    @Test
    fun `an empty tab doesn't wait for the screen over it`() {
        news.value = 0
        compose.onNodeWithText("Home has 0").assertIsDisplayed()
        compose.onNodeWithText("Home card").performClick()
        compose.waitForIdle()
        news.value = 90
        compose.waitForIdle()
        compose.onNodeWithText("Home has 90").assertExists()
        news.value = 50
        compose.waitForIdle()
        compose.onNodeWithText("Home has 90").assertExists("only the first comes in at once")
    }
}
