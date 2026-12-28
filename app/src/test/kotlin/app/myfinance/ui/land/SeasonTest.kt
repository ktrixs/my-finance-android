package app.myfinance.ui.land

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SeasonTest {
    private fun on(month: Int, day: Int) = Season.on(LocalDate.of(2026, month, day))

    @Test
    fun `the land is dressed for the holidays from 10 December and for New Year from its last day`() {
        assertEquals(Season.EVERY_DAY, on(12, 9))
        assertEquals(Season.HOLIDAYS, on(12, 10))
        assertEquals(Season.HOLIDAYS, on(12, 30))
        assertEquals(Season.NEW_YEAR, on(12, 31))
        assertEquals(Season.NEW_YEAR, on(1, 1))
        assertEquals(Season.NEW_YEAR, on(1, 3))
        assertEquals(Season.EVERY_DAY, on(1, 4))
        assertEquals(Season.EVERY_DAY, on(7, 1))
        assertEquals(Season.EVERY_DAY, on(11, 30))
    }
}
