package app.myfinance.ui.insights

import app.myfinance.data.Ledger
import app.myfinance.insights.Analytics
import app.myfinance.screenshots.SampleData
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the Insights page says made the difference has to come to the difference, in every month. */
class InsightsStateTest {
    private val data = SampleData
    private val december = YearMonth.of(2026, 12)

    private fun state(month: YearMonth = december, ledger: Ledger = data.ledger, currency: String = "RWF", today: LocalDate = data.today) =
        InsightsStateBuilder.build(ledger, emptyList(), month, currency, today)

    @Test
    fun `the reasons add up to the difference, whatever the month`() {
        var compared = 0
        for (ledger in listOf(data.ledger, data.bettingLedger, data.cardLedger(feesWere = 1), SampleData.Newcomer.ledger)) {
            for (currency in Analytics.currencies(ledger.categorized)) {
                for (month in state(ledger = ledger, currency = currency).months.map { it.month }) {
                    val state = state(month, ledger, currency)
                    val summary = state.summary!!
                    val difference = state.difference ?: continue
                    compared++
                    assertEquals("$month in $currency", summary.spentMinor - summary.previousSpentSameDayMinor, difference.minor)
                    assertEquals("$month in $currency", difference.minor, difference.shown.sumOf { it.minor } + difference.restMinor)
                    // Each line has both months' amounts, and those add up to what the page says the months came to.
                    assertEquals("$month in $currency, this month", summary.spentMinor, difference.shown.sumOf { it.nowMinor } + difference.restNowMinor)
                    assertEquals("$month in $currency, the one before", summary.previousSpentSameDayMinor, difference.shown.sumOf { it.beforeMinor } + difference.restBeforeMinor)
                    assertEquals("$month in $currency", summary.spentMinor to summary.previousSpentSameDayMinor, difference.nowMinor to difference.beforeMinor)
                    // The line under the figure can't say less where this says more.
                    assertTrue("$month in $currency", state.comparison!!.percent.compareTo(0) * difference.minor >= 0)
                    assertTrue("a line for one category has its name", difference.rest.size != 1)
                    // What cost the same is no reason: it has a line of its own only as the one category that is left.
                    assertTrue("$month in $currency", difference.shown.none { it.minor == 0L } || difference.rest.isEmpty())
                    assertTrue("nothing is there that cost nothing in both", (difference.shown + difference.rest).none { it.nowMinor == 0L && it.beforeMinor == 0L })
                }
            }
        }
        assertTrue("$compared months", compared > 12)
    }

    @Test
    fun `it says which days are held against which`() {
        fun words(state: InsightsUiState) = state.difference!!.let { listOf(it.nowShort, it.now, it.before, it.beforeShort) }
        assertEquals(listOf("Dec", "December so far", "November by the 21st", "Nov by the 21st"), words(state()))
        // A month that is over is held against all of the one before,
        assertEquals(listOf("Nov", "November", "October", "Oct"), words(state(YearMonth.of(2026, 11))))
        // and so is its last day against a shorter month.
        assertEquals("November", words(state(today = LocalDate.of(2026, 12, 30)))[2])
        assertEquals("November by the 29th", words(state(today = LocalDate.of(2026, 12, 29)))[2])
        assertEquals(listOf("Nov by the 29th", "Nov"), listOf(29, 30).map { words(state(today = LocalDate.of(2026, 12, it)))[3] })
    }

    @Test
    fun `the largest reasons come first, and what is too small is left for the last line`() {
        val difference = state().difference!!
        assertEquals(difference.shown.map { kotlin.math.abs(it.minor) }.sortedDescending(), difference.shown.map { kotlin.math.abs(it.minor) })
        assertTrue(difference.shown.size <= 6)
        val smallest = difference.shown.minOf { kotlin.math.abs(it.minor) }
        assertTrue(difference.rest.all { kotlin.math.abs(it.minor) <= smallest })
    }

    @Test
    fun `without a month before there is nothing to say`() {
        val first = state().months.last().month
        assertNull(state(first).difference)
    }

    @Test
    fun `every month since the first can be gone to, the newest first`() {
        val months = state().months
        assertEquals(december, months.first().month)
        assertEquals(YearMonth.of(2026, 7), months.last().month)
        assertEquals("none is left out", months.indices.map { december.minusMonths(it.toLong()) }, months.map { it.month })
        for (flow in months) assertEquals("${flow.month}", state(flow.month).summary!!.spentMinor, flow.spentMinor)
        // Whichever month is on the page.
        assertEquals(months, state(YearMonth.of(2026, 9)).months)
    }
}
