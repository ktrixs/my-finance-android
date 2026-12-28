package app.myfinance.ui

import android.app.Application
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.myfinance.ui.land.LandPart
import app.myfinance.ui.land.Ridge
import app.myfinance.ui.land.Scenery
import app.myfinance.ui.land.Standing
import app.myfinance.ui.land.SunAt
import app.myfinance.ui.motion.LastTouched
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tabs that all begin with a land, each with its sun somewhere else: how the one turns into the next. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class TabsTurnTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val tapped = mutableListOf<Tab>()
    private var tab by mutableStateOf(Tab.HOME)
    private var sunColor = 0

    /** A level page under the sky, with nothing on it but the sun: each tab has it further to the right, and lower. The last tab's page begins lower too. */
    private class OneSun(private val at: Tab, private val size: Size) : Scenery {
        private val hem = Ridge(floatArrayOf(0f, size.width), floatArrayOf(size.height, size.height))

        override fun standing() = Standing(SunAt(Offset(60f + 60f * at.ordinal, 40f + 20f * at.ordinal), 20f), hem)

        override fun DrawScope.hills() = Unit
    }

    @Before
    fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MyFinanceTheme(false) {
                sunColor = AppTheme.colors.land.sun.toArgb()
                Shell(
                    rememberScreens(),
                    tab,
                    onTab = { tab = it },
                    made = Tab.entries,
                    touched = LastTouched(),
                    page = { page ->
                        LazyColumn(Modifier.fillMaxSize().testTag(page.name), rememberTabListState(page)) {
                            item { LandPart(above = 0.dp, high = if (page == Tab.BUDGETS) LOW.dp else 200.dp, scenery = { _: Density, size, _ -> OneSun(page, size) }) { Text("${page.label} words") } }
                            item { Text("${page.label} card", Modifier.fillMaxWidth().height(200.dp).clickable { tapped += page }) }
                            items(40) { Text("${page.label} line $it", Modifier.height(40.dp)) }
                        }
                    },
                ) {}
            }
        }
        passes(2_000)
    }

    private fun passes(millis: Int) = repeat(millis / 16) { compose.mainClock.advanceTimeByFrame() }

    private fun choose(tab: Tab) =
        compose.onNode(hasText(tab.label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

    /** How many dots in the sky are as yellow as the sun, and where their middle is. */
    private fun sun(): Pair<Int, Offset> {
        val picture = compose.onRoot().captureToImage().asAndroidBitmap()
        val dots = buildList { for (y in 0 until 200) for (x in 0 until picture.width) if (picture.getPixel(x, y) == sunColor) add(x to y) }
        return dots.size to Offset(dots.map { it.first }.average().toFloat(), dots.map { it.second }.average().toFloat())
    }

    @Test
    fun `there is one sun all the way, and it goes over to where the next tab has it`() {
        val (size, from) = sun()
        assertEquals(60f, from.x, 1.5f)
        choose(Tab.INSIGHTS)
        val way = List(28) {
            passes(16)
            sun()
        }
        way.forEachIndexed { i, (now, _) -> assertTrue("$i: $now of $size dots", now in size * 8 / 10..size * 12 / 10) }
        val across = way.map { it.second.x }
        across.zipWithNext { a, b -> assertTrue("$across", b > a - 1.5f) }
        assertTrue("$across", across.count { it in 80f..220f } >= 3)
        assertEquals(240f, across.last(), 1.5f)
        assertEquals(100f, way.last().second.y, 1.5f)
        compose.onNodeWithText("Insights words").assertIsDisplayed()
        compose.onNodeWithText("Home words").assertIsNotDisplayed()
    }

    @Test
    fun `under a hill that still has to go down there is none of the sky that comes`() {
        choose(Tab.BUDGETS)
        val edges = List(28) { frame ->
            passes(16)
            val picture = compose.onRoot().captureToImage().asAndroidBitmap()
            // Where no sun comes by. The sky is far more blue than red, and what shimmers through the page still a little.
            val blue = List(LOW) { y -> picture.getPixel(350, y).let { Color.blue(it) - Color.red(it) } }
            val edge = blue.indexOfFirst { it < 110 }.let { if (it < 0) LOW else it }
            val under = blue.drop(edge + 2)
            assertTrue("$frame: the hill's edge is at $edge, and under it $under", under.all { it < 6 })
            edge
        }
        assertEquals("never back up: $edges", edges.sorted(), edges)
        assertTrue("$edges", edges.count { it in 210..LOW - 10 } >= 3)
        assertEquals(LOW, edges.last())
    }

    @Test
    fun `a finger finds the tab that comes and not the one that goes`() {
        choose(Tab.PAY)
        passes(64)
        compose.onRoot().performTouchInput { down(Offset(centerX, 300f)); up() }
        passes(500)
        assertTrue("$tapped", Tab.HOME !in tapped)
        compose.onRoot().performTouchInput { down(Offset(centerX, 300f)); up() }
        passes(32)
        assertEquals(Tab.PAY, tapped.last())
    }

    @Test
    fun `whoever hurries past a tab ends on the one tapped last`() {
        choose(Tab.ACTIVITY)
        passes(96)
        val (_, at) = sun()
        choose(Tab.BUDGETS)
        passes(48)
        val (_, soon) = sun()
        assertTrue("it goes on from where it is: $at, $soon", soon.x >= at.x - 1.5f && soon.x - at.x < 120f)
        choose(Tab.HOME)
        passes(16)
        choose(Tab.PAY)
        passes(1_000)
        assertEquals(180f, sun().second.x, 1.5f)
        compose.onNodeWithText("Pay card").assertIsDisplayed()
        for (other in Tab.entries - Tab.PAY) compose.onNodeWithText("${other.label} card").assertIsNotDisplayed()
    }

    @Test
    fun `a tab that is tapped again on the way to it is still reached`() {
        choose(Tab.PAY)
        passes(96)
        // The one in between is left again before there is a picture of it.
        tab = Tab.BUDGETS
        passes(16)
        tab = Tab.PAY
        passes(1_000)
        assertEquals(180f, sun().second.x, 1.5f)
        compose.onNodeWithText("Pay card").assertIsDisplayed()
        for (other in Tab.entries - Tab.PAY) compose.onNodeWithText("${other.label} card").assertIsNotDisplayed()
    }

    @Test
    fun `a tab that was left further down comes in over the one before it`() {
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag(Tab.HOME.name).performScrollToNode(hasText("Home line 30"))
        compose.mainClock.autoAdvance = false
        choose(Tab.PAY)
        passes(80)
        compose.onNodeWithText("Home line 30").assertIsDisplayed()
        passes(600)
        compose.onNodeWithText("Pay words").assertIsDisplayed()
        compose.onNodeWithText("Home line 30").assertIsNotDisplayed()
        choose(Tab.HOME)
        passes(600)
        compose.onNodeWithText("Home line 30").assertIsDisplayed()
        compose.onNodeWithText("Pay words").assertIsNotDisplayed()
    }

    private companion object {
        /** How far down the sky of the last tab goes, in dp, which are dots here. */
        const val LOW = 320
    }
}
