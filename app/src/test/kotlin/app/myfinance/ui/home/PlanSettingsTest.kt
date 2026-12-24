package app.myfinance.ui.home

import app.myfinance.insights.FoundSalary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** How long the payday you set counts. */
class PlanSettingsTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val payday = LocalDate.of(2027, 1, 29)
    private val plan = PlanSettings(900_000, 20, nextPayday = payday, paydaySetOn = today)

    private fun salary(on: LocalDate) = FoundSalary(900_000, 900_000, on, "ACME LTD")

    @Test
    fun `it counts until it has passed or a new salary comes in`() {
        assertEquals(payday, plan.payday(salary(LocalDate.of(2026, 12, 18)), today))
        // Set on the very day a salary came in: it is about the next one.
        assertEquals(payday, plan.payday(salary(today), today))
        assertEquals(payday, plan.payday(null, today))
        assertNull(plan.payday(null, payday))
        // Paid earlier than you thought: the one after that is not known.
        assertNull(plan.payday(salary(LocalDate.of(2027, 1, 22)), LocalDate.of(2027, 1, 23)))
        assertNull(PlanSettings(900_000, 20).payday(null, today))
    }
}
