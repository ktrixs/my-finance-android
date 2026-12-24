package app.myfinance.insights

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PercentsTest {
    @Test
    fun `shares that would round to 101 add up to 100`() {
        // Each rounded on its own: 21, 64, 15 and 1.
        assertEquals(listOf(21, 64, 14, 1), wholePercents(listOf(602_300, 1_859_760, 421_823, 24_600)))
    }

    @Test
    fun `shares that would round to 99 add up to 100`() {
        assertEquals(listOf(34, 33, 33), wholePercents(listOf(1, 1, 1)))
    }

    @Test
    fun `every list of shares adds up, and none is a whole point off`() {
        val amounts = listOf(500L, 1_300L, 2_750L, 9_999L, 14_250L, 86_400L, 450_000L)
        for (size in 1..amounts.size) {
            for (start in 0..amounts.size - size) {
                val parts = amounts.subList(start, start + size)
                val percents = wholePercents(parts)
                assertEquals(100, percents.sum(), "$parts")
                parts.zip(percents).forEach { (part, percent) -> assertTrue(kotlin.math.abs(part * 100.0 / parts.sum() - percent) < 1, "$parts: $percents") }
            }
        }
    }

    @Test
    fun `a part of nothing, or less than nothing, has no share`() {
        assertEquals(listOf(100, 0, 0), wholePercents(listOf(5_000, 0, -1_000)))
        assertEquals(listOf(0, 0), wholePercents(listOf(0, -1_000)))
        assertEquals(emptyList<Int>(), wholePercents(emptyList()))
    }
}
