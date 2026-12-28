package app.myfinance.ui.land

import android.app.Application
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import app.myfinance.ui.activity.DayPeaks
import app.myfinance.ui.activity.DaySum
import app.myfinance.ui.activity.rememberDayPeaks
import app.myfinance.ui.components.rememberTrend
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The hills, and how one land turns into another. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h720dp-mdpi", application = Application::class)
class LandTest {
    @get:Rule
    val compose = createComposeRule()

    private val flat = Ridge(floatArrayOf(0f, 100f), floatArrayOf(50f, 50f))
    private val peak = Ridge(floatArrayOf(0f, 40f, 100f), floatArrayOf(80f, 20f, 80f))

    @Test
    fun `the edge of a hill is read between its corners, and goes on past its ends`() {
        assertEquals(20f, peak.at(40f))
        assertEquals(50f, peak.at(20f))
        assertEquals(50f, peak.at(70f))
        assertEquals(80f, peak.at(-10f))
        assertEquals(80f, peak.at(400f))
        val longer = peak.goingOn(120f to 60f)
        assertEquals(70f, longer.at(110f))
        assertEquals("the same up to there", 50f, longer.at(70f))
    }

    @Test
    fun `half way from one hill to another every place of it is half way`() {
        val half = flat.towards(peak, 0.5f)
        listOf(0f, 13f, 40f, 77f, 100f).forEach { x -> assertEquals("at $x", (flat.at(x) + peak.at(x)) / 2, half.at(x), 0.01f) }
        listOf(0f, 40f, 90f).forEach { x ->
            assertEquals(flat.at(x), flat.towards(peak, 0f).at(x), 0.01f)
            assertEquals(peak.at(x), flat.towards(peak, 1f).at(x), 0.01f)
        }
    }

    @Test
    fun `between a hill and one that is lower is only what the higher one still covers`() {
        assertTrue("nothing where the other is the higher one", flat.downTo(Ridge(floatArrayOf(0f, 100f), floatArrayOf(10f, 30f))).getBounds().height == 0f)
        val between = flat.downTo(peak).getBounds()
        assertEquals("from the level hill down to the foot of the peak", 50f to 80f, between.top to between.bottom)
    }

    @Test
    fun `zigzags go past both sides, however far they are shifted`() {
        for (shift in listOf(-300f, 0f, 40f, 900f)) {
            val hills = zigzags(width = 360f, wave = 100f, rise = 30f, shift, top = 10f)
            assertEquals("a peak where it is shifted to", 10f, hills.at(shift.mod(100f)), 0.01f)
            assertEquals("the ground half way to the next", 40f, hills.at(shift.mod(100f) + 50f), 0.01f)
            assertEquals(hills.at(shift.mod(100f) + 25f), 25f, 0.01f)
        }
    }

    @Test
    fun `what turns is where it goes before it begins to fade`() {
        assertEquals(0f, Turning.turned(0f))
        assertEquals(1f, Turning.left(0f))
        assertEquals("the page is not to be seen yet", 1f, Turning.paper(0f))
        val fades = (0..100).map { it / 100f }.first { Turning.left(it) < 1f }
        assertTrue("${Turning.turned(fades)}", Turning.turned(fades) > 0.95f)
        assertEquals("the page is all there is under it by then", 0f, Turning.paper(fades))
        assertEquals(1f, Turning.turned(1f))
        assertEquals(0f, Turning.left(1f))
        val way = (0..100).map { Turning.turned(it / 100f) }
        assertEquals("never back", way.sorted(), way)
    }

    @Test
    fun `rays turn the short way to where the next land has them`() {
        assertEquals(40f, turnTo(40f, 4f, every = 18f, part = 0f))
        assertEquals("they look the same every 18 degrees", 40f, turnTo(40f, 4f, every = 18f, part = 1f))
        assertEquals(-14f, turnTo(-10f, 4f, every = 18f, part = 1f))
        assertEquals(-12f, turnTo(-10f, 4f, every = 18f, part = 0.5f))
    }

    @Test
    fun `the lock turns into the land it finds as it opens, and looks for it once`() {
        val ahead = LandAhead(covers = { true })
        assertNull("none is there yet", ahead.at(0.1f))
        assertEquals("it goes sooner then", 0f, ahead.left(1f))
        val first = Standing(SunAt(Offset(10f, 10f), 5f), flat)
        var now = first
        ahead.land = LandHere(turnedInto = { true }, turns = { false }).apply { look = { now } }
        assertNull("not in the middle of it", ahead.at(0.2f))

        assertNull(ahead.at(0f))
        assertSame(first, ahead.at(0.1f))
        now = Standing(SunAt(Offset(20f, 20f), 5f), peak)
        assertSame(first, ahead.at(0.5f))
        assertEquals("the next time", null, ahead.at(0f))
        assertSame(now, ahead.at(0.1f))
    }

    @Test
    fun `days that are read late find the sun over today`() {
        compose.mainClock.autoAdvance = false
        var values by mutableStateOf(emptyList<Long>())
        lateinit var line: SunLine
        lateinit var peaks: DayPeaks
        compose.setContent {
            line = rememberSunLine(rememberTrend(values))
            peaks = rememberDayPeaks(values.mapIndexed { i, minor -> DaySum(LocalDate.of(2026, 12, 1 + i), minor) })
        }
        compose.mainClock.advanceTimeByFrame()
        assertFalse(line.known)

        values = List(14) { it * 100L }
        repeat(40) { i ->
            compose.mainClock.advanceTimeByFrame()
            if (line.known) {
                assertEquals("on Home, after $i pictures", 1f, line.sun, 0.001f)
                assertEquals("in Activity, after $i pictures", 13f, peaks.sun, 0.001f)
            }
        }
        assertTrue(line.known)
    }

    @Test
    fun `a tab tells where its land is for as long as that is on screen`() {
        val here = LandHere(turnedInto = { false }, turns = { false })
        val list = LazyListState()
        compose.setContent {
            MyFinanceTheme(false) {
                val colors = AppTheme.colors
                CompositionLocalProvider(LocalLandHere provides here) {
                    LazyColumn(state = list) {
                        item { LandPart(above = 0.dp, high = OpenLand.HIGH, scenery = { density, size, top -> OpenLand(density, size, top, colors) }) { Text("words") } }
                        items(100) { Text("line $it") }
                    }
                }
            }
        }
        compose.waitForIdle()
        val at = here.standing()!!
        assertTrue("${at.sun.middle}", at.sun.middle.x in 250f..340f && at.sun.middle.y in 0f..160f)
        assertEquals("before it is scrolled", 1f, compose.runOnIdle { skyUnderBar(list, soft = 20f) })

        compose.runOnIdle { runBlocking { list.scrollToItem(0, 40) } }
        compose.waitForIdle()
        assertEquals("it goes along with the page", at.sun.middle.y - 40, here.standing()!!.sun.middle.y, 0.5f)
        assertEquals(at.edge.at(100f) - 40, here.standing()!!.edge.at(100f), 0.5f)

        compose.runOnIdle { runBlocking { list.scrollToItem(60) } }
        compose.waitForIdle()
        assertNull(here.standing())
        assertEquals(0f, compose.runOnIdle { skyUnderBar(list, soft = 20f) })

        compose.runOnIdle { runBlocking { list.scrollToItem(0) } }
        compose.waitForIdle()
        assertNotNull(here.standing())
    }
}
