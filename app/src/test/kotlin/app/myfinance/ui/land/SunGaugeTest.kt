package app.myfinance.ui.land

import org.junit.Assert.assertEquals
import org.junit.Test

class SunGaugeTest {
    @Test
    fun `each point of the sun is a twenty-fourth of the day's money`() {
        assertEquals(24, pointsLit(1f))
        assertEquals(12, pointsLit(0.5f))
        assertEquals("17,800 of 39,400", 11, pointsLit(17_800f / 39_400))
        assertEquals(0, pointsLit(0f))
    }

    @Test
    fun `the last point goes out only when nothing is left`() {
        assertEquals(1, pointsLit(0.001f))
        assertEquals("something was spent, but hardly any", 24, pointsLit(0.99f))
    }
}
