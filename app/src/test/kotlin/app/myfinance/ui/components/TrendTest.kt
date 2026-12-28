package app.myfinance.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class TrendTest {
    @Test
    fun `the lowest and the highest day take up all of the height`() {
        assertEquals(listOf(0f, 0.5f, 1f), listOf(100_000L, 150_000L, 200_000L).partsOfRange())
    }

    @Test
    fun `where the days hardly differ the line stays low`() {
        // 2,000 of 150,000 is no fall from the top to the bottom.
        assertEquals(listOf(0.13f, 0f), listOf(150_300L, 148_300L).partsOfRange().map { Math.round(it * 100) / 100f })
        assertEquals(listOf(0f, 0f), listOf(50_000L, 50_000L).partsOfRange())
    }

    @Test
    fun `an overdraft and nothing at all have a height as well`() {
        assertEquals(listOf(0f, 1f), listOf(-25_000L, -5_000L).partsOfRange())
        assertEquals(listOf(0f), listOf(0L).partsOfRange())
        assertEquals(emptyList<Float>(), emptyList<Long>().partsOfRange())
    }
}
