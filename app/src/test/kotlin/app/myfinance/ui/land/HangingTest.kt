package app.myfinance.ui.land

import android.view.Surface
import kotlin.math.abs
import kotlin.math.atan2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What hangs in the sky for the holidays, and what it goes by. */
class HangingTest {
    /** How far to either side it swings in each of [seconds] seconds, a picture every 16 ms. */
    private fun Pendulum.swings(seconds: Int, down: Float = 0f): List<Float> = List(seconds) {
        (1..62).maxOf {
            swing(0.016f, length = 200f, down)
            abs(turn - down)
        }
    }

    @Test
    fun `a push fades until it hangs still`() {
        val one = Pendulum()
        one.push(3f)
        val swings = one.swings(12)
        assertTrue("$swings", swings.first() in 0.3f..1.4f)
        assertTrue("$swings", swings.last() < 0.05f)
    }

    @Test
    fun `it comes to hang where down is when the phone is held aslant`() {
        val one = Pendulum()
        one.swings(14, down = 0.8f)
        assertEquals(0.8f, one.turn, 0.05f)
    }

    @Test
    fun `neither a hard push nor a slow phone throws it over the top`() {
        val one = Pendulum()
        repeat(20) {
            one.push(50f)
            one.swing(3f, length = 200f, down = 0f)
            assertTrue("${one.turn}", abs(one.turn) <= 1.5f)
        }
    }

    @Test
    fun `it is pulled up where the words of a page begin high, and has its whole thread where there is room`() {
        Hung.entries.forEach { one ->
            val room = one.thread(there = 1f, down = Float.MAX_VALUE)
            assertEquals("$one", room, one.thread(there = 1f, down = 300f))
            for (down in listOf(170f, 130f, 100f)) {
                val long = one.thread(there = 1f, down)
                assertTrue("$one hangs down to ${long + 2 * one.size}, and words begin at $down", long + 2 * one.size <= down)
            }
            assertEquals("under the app's name nothing is in its way", one.thread(there = 0f, down = 0f), one.thread(there = 0f, down = 300f))
        }
    }

    private fun held(x: Float, y: Float, turned: Int) = Tilt().apply { repeat(60) { feels(x, y, turned) } }.down

    @Test
    fun `down is the bottom of the screen on a phone held upright, whichever way the screen is turned`() {
        assertEquals(0f, held(0f, 9.8f, Surface.ROTATION_0), 0.01f)
        assertEquals(0f, held(9.8f, 0f, Surface.ROTATION_90), 0.01f)
        assertEquals(0f, held(0f, -9.8f, Surface.ROTATION_180), 0.01f)
        assertEquals(0f, held(-9.8f, 0f, Surface.ROTATION_270), 0.01f)
    }

    @Test
    fun `it goes with a phone that is held aslant, and not with one lying on a table`() {
        assertEquals(atan2(4f, 8f), held(4f, 8f, Surface.ROTATION_0), 0.01f)
        assertEquals(0f, held(0.1f, 0.05f, Surface.ROTATION_0), 0.05f)
        assertTrue("never upside down", abs(held(0.5f, -9.7f, Surface.ROTATION_0)) < 1.35f)
    }
}
