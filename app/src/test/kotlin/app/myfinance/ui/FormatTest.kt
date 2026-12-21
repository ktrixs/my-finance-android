package app.myfinance.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.OffsetDateTime

class FormatTest {
    private val today = LocalDate.of(2026, 12, 21)

    @Test
    fun `day headers read naturally`() {
        assertEquals("Today", Format.dayHeader(today, today))
        assertEquals("Yesterday", Format.dayHeader(today.minusDays(1), today))
        assertEquals("Saturday 19 December", Format.dayHeader(LocalDate.of(2026, 12, 19), today))
        assertEquals("Wednesday 31 December 2025", Format.dayHeader(LocalDate.of(2025, 12, 31), today))
    }

    @Test
    fun `times show as the provider stated them`() {
        val at = OffsetDateTime.parse("2026-12-15T09:05:24+02:00")
        assertEquals("09:05", Format.time(at.toInstant().toEpochMilli(), 7_200))
        assertEquals("Tue 15 Dec 2026, 09:05", Format.dateTime(at.toInstant().toEpochMilli(), 7_200))
    }
}
