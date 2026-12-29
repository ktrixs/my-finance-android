package app.myfinance.ui.untold

import app.myfinance.insights.Untold
import app.myfinance.screenshots.SampleData
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The words for money that moved on I&M without an alert. */
class UntoldTextTest {
    private val untold = SampleData.untoldLedger().untold(SampleData.today)

    /** Without what keeps a date on one line. */
    private fun plain(text: String) = text.replace('\u00A0', ' ')

    private fun at(month: Int, day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, month, day, hour, minute)

    @Test
    fun `each is found, with its days and what shows it`() {
        assertEquals(listOf(-86_040L, -12_040L, 240_000L), untold.map { it.minor })
        assertEquals(listOf("Left on 9 Dec", "Left between 15 and 20 Nov", "Came between 1 and 15 Oct"), untold.map { plain(UntoldText.title(it)) })
        assertEquals("Left between 28 Oct and 3 Nov", plain(UntoldText.title(Untold(at(10, 28, 9), at(11, 3, 9), 50_000, 40_000, -10_000))))
        assertEquals("I&M had 1,502,740 RWF after the alert of 09:10, and 1,416,700 RWF before the one of 18:10.", UntoldText.proof(untold[0]))
        assertEquals("I&M had 1,129,800 RWF after the alert of 15 Nov, 08:05, and 1,117,760 RWF before the one of 20 Nov, 09:12. No alert came for 5 days, so it can be more than one payment.", plain(UntoldText.proof(untold[1])))
    }

    @Test
    fun `what the app knows of in between is said, or the two balances wouldn't make it`() = assertEquals(
        "I&M had 50,000 RWF after the alert of 08:00, and 153,700 RWF before the one of 18:00. The app knows of 200,000 RWF that came in between.",
        UntoldText.proof(Untold(at(11, 3, 8), at(11, 3, 18), 50_000, 153_700, -96_300)),
    )

    @Test
    fun `I&M's page names the largest`() {
        assertEquals("3 times. The largest: 240,000 RWF came between 1 and 15 Oct. No page counts them.", plain(UntoldText.largest(untold)))
        assertEquals("86,040 RWF left on 9 Dec. No page counts it.", plain(UntoldText.largest(untold.take(1))))
    }

    @Test
    fun `Insights says it for a month that it matters in`() {
        val december = UntoldText.insight(untold, YearMonth.of(2026, 12), spentMinor = 500_000)!!
        assertEquals("86,040 RWF left I&M without an alert", december.title)
        assertEquals("The bank's balances show it, but nothing says what it was for, so no figure here counts it. It left on 9 Dec.", plain(december.text))
        val october = UntoldText.insight(untold, YearMonth.of(2026, 10), spentMinor = 500_000)!!
        assertEquals("240,000 RWF came to I&M without an alert", october.title)
        val both = UntoldText.insight(untold.map { it.copy(before = at(12, 9, 18)) }, YearMonth.of(2026, 12), spentMinor = 500_000)!!
        assertEquals("98,080 RWF left I&M and 240,000 RWF came without an alert", both.title)
        assertEquals("The largest, 240,000 RWF, came between 1 Oct and 9 Dec.", plain(both.text.substringAfter("counts it. ")))
        assertNull("nothing in September", UntoldText.insight(untold, YearMonth.of(2026, 9), spentMinor = 500_000))
        assertNull("next to nothing beside what was spent", UntoldText.insight(untold, YearMonth.of(2026, 11), spentMinor = 700_000))
    }
}
