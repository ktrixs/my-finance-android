package app.myfinance.insights

import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RhythmTest {
    /** A Monday. */
    private val today = LocalDate.of(2026, 12, 28)

    private fun rhythm(vararg daysAgo: Int) = Rhythm.of(daysAgo.map { today.minusDays(it.toLong()) }, today)

    @Test
    fun `the same day every week, or every other week`() {
        assertEquals("every Saturday", rhythm(2, 9, 16, 23, 30))
        assertEquals("every other Monday", rhythm(0, 14, 28, 42, 56))
        // One week it was a day later: still every week.
        assertEquals("every Saturday", rhythm(2, 8, 16, 23, 30))
        assertEquals("every week", rhythm(2, 8, 15, 23, 30, 36))
    }

    @Test
    fun `once a month, around the same day of it`() {
        val rent = listOf(LocalDate.of(2026, 9, 2), LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 2), LocalDate.of(2026, 12, 3))
        assertEquals("every month, around the 2nd", Rhythm.of(rent, today))
        // Before and after the end of a month are near each other too.
        val salary = listOf(LocalDate.of(2026, 9, 30), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 28))
        assertEquals("every month, around the 30th", Rhythm.of(salary, today))
    }

    @Test
    fun `without a rhythm of its own, about how often`() {
        assertEquals("almost every day", rhythm(0, 1, 2, 3, 5, 6, 7))
        assertEquals("almost every working day", rhythm(0, 3, 4, 6, 7, 10, 11, 12, 13))
        assertEquals("mostly on Saturdays", rhythm(2, 9, 30, 37, 47, 65))
        assertEquals("about twice a week", rhythm(1, 4, 9, 12, 15, 17, 22))
        assertEquals("about 3 times a month", rhythm(1, 5, 21, 32, 40, 46))
    }

    @Test
    fun `too few visits say nothing, and neither does what you stopped doing`() {
        assertNull(rhythm(2, 9))
        // Three payments on one day are one visit.
        assertNull(rhythm(2, 2, 2))
        assertNull(rhythm(40, 47, 54, 61))
        assertNull(rhythm(10, 70, 140))
        // Last year's visits are not how it is now.
        assertNull(rhythm(3, 200, 207, 214, 221))
    }

    @Test
    fun `a day of the month is written with its ending`() {
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "23rd", "30th", "31st"), listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 30, 31).map(Rhythm::ordinal))
    }
}
