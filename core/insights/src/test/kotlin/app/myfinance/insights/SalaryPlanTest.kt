package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** Turning a salary into a month's plan. Amounts and names are made up. */
class SalaryPlanTest {
    private val usual = mapOf(
        Categories.HOME_RENT to 150_000L,
        Categories.GROCERIES to 80_000L,
        Categories.EATING_OUT to 60_000L,
        Categories.SHOPPING to 40_000L,
    )

    @Test
    fun `when usual spending fits, each category gets what it usually takes and the rest is left over`() {
        val plan = SalaryPlanner.plan(600_000, 20, usual + (Categories.OTHER to 1_500L), monthsOfHistory = 3)
        assertEquals(120_000, plan.saveMinor)
        assertEquals(480_000, plan.spendMinor)
        assertEquals(PlanFit.FITS, plan.fit)
        assertEquals(331_500, plan.usualMinor)
        // Small categories get no line of their own.
        assertEquals(listOf(Categories.HOME_RENT, Categories.GROCERIES, Categories.EATING_OUT, Categories.SHOPPING), plan.lines.map { it.category })
        assertEquals(listOf(150_000L, 80_000L, 60_000L, 40_000L), plan.lines.map { it.planMinor })
        assertEquals(150_000, plan.leftOverMinor)
        assertEquals(16_000, plan.perDayMinor)
        assertEquals(0, plan.overMinor)
    }

    @Test
    fun `odd amounts are rounded up to round numbers when there is room`() {
        val plan = SalaryPlanner.plan(500_000, 10, mapOf(Categories.TRANSPORT to 23_400L, Categories.AIRTIME_DATA to 7_120L), 3)
        assertEquals(listOf(24_000L, 7_500L), plan.lines.map { it.planMinor })
    }

    @Test
    fun `when it doesn't fit, flexible spending is trimmed first and essentials stay`() {
        val plan = SalaryPlanner.plan(400_000, 20, usual, 3)
        assertEquals(320_000, plan.spendMinor)
        assertEquals(PlanFit.TRIMMED, plan.fit)
        assertEquals(10_000, plan.overMinor)
        val byKey = plan.lines.associate { it.category to it.planMinor }
        assertEquals(150_000, byKey[Categories.HOME_RENT])
        assertEquals(80_000, byKey[Categories.GROCERIES])
        assertEquals(54_000, byKey[Categories.EATING_OUT])
        assertEquals(36_000, byKey[Categories.SHOPPING])
        assertTrue(plan.plannedMinor <= plan.spendMinor)
    }

    @Test
    fun `when even half the flexible spending isn't enough, essentials come down too and the plan says it's tight`() {
        val plan = SalaryPlanner.plan(300_000, 20, usual, 3)
        assertEquals(240_000, plan.spendMinor)
        assertEquals(PlanFit.TIGHT, plan.fit)
        val byKey = plan.lines.associate { it.category to it.planMinor }
        assertEquals(30_000, byKey[Categories.EATING_OUT])
        assertEquals(20_000, byKey[Categories.SHOPPING])
        assertTrue(byKey.getValue(Categories.HOME_RENT) < 150_000)
        assertTrue(plan.plannedMinor <= plan.spendMinor)
        assertEquals(PlanGroup.ESSENTIAL, plan.lines.first().group)
    }

    @Test
    fun `saving less makes room, and the share saved stays between 0 and 50 percent`() {
        assertEquals(PlanFit.FITS, SalaryPlanner.plan(400_000, 15, usual, 3).fit)
        assertEquals(0, SalaryPlanner.plan(400_000, -5, usual, 3).saveMinor)
        assertEquals(200_000, SalaryPlanner.plan(400_000, 90, usual, 3).saveMinor)
        // Savings are a round number.
        assertEquals(127_000, SalaryPlanner.plan(850_000, 15, usual, 3).saveMinor)
        // The share you chose, to the nearest 1,000 below: 20% of 865,000.
        assertEquals(173_000, SalaryPlanner.plan(865_000, 20, usual, 3).saveMinor)
    }

    @Test
    fun `with no history only the total is planned`() {
        val plan = SalaryPlanner.plan(500_000, 20, emptyMap(), 0)
        assertEquals(PlanFit.NO_HISTORY, plan.fit)
        assertEquals(400_000, plan.spendMinor)
        assertTrue(plan.lines.isEmpty())
    }

    // --- From what the app has read ---------------------------------------------------------------

    private fun salary(date: LocalDate, amount: Long) = txn(
        date, amount, Template.IMBANK_EMAIL_ALERT, counterparty = "ACME LTD", direction = Direction.CREDIT,
        description = "17 261218 ${date.month} ${date.year} Pay/ACME LTD", wallet = Wallet.IM_BANK, source = SourceChannel.EMAIL,
    )

    @Test
    fun `the salary is the middle of the last three months, so one bonus doesn't set it`() {
        val c = categorize(
            salary(LocalDate.of(2026, 7, 24), 700_000),
            salary(LocalDate.of(2026, 10, 24), 850_000),
            salary(LocalDate.of(2026, 11, 25), 850_000),
            salary(LocalDate.of(2026, 12, 18), 1_300_000),
        )
        assertTrue(c.all { it.category == Categories.SALARY })
        val found = SalaryPlanner.findSalary(c, LocalDate.of(2026, 12, 21))!!
        assertEquals(850_000, found.monthlyMinor)
        assertEquals(1_300_000, found.lastMinor)
        assertEquals(LocalDate.of(2026, 12, 18), found.lastDate)
        assertEquals("ACME LTD", found.payer)
    }

    @Test
    fun `with two months the smaller is used, and none in four months means none found`() {
        val today = LocalDate.of(2026, 12, 21)
        val two = categorize(salary(LocalDate.of(2026, 11, 25), 900_000), salary(LocalDate.of(2026, 12, 18), 800_000))
        assertEquals(800_000, SalaryPlanner.findSalary(two, today)!!.monthlyMinor)
        assertNull(SalaryPlanner.findSalary(categorize(salary(LocalDate.of(2026, 7, 24), 900_000)), today))
    }

    @Test
    fun `usual spending averages the last full months and leaves out this month and a partial first month`() {
        val c = categorize(
            // Mid-September start: a partial month, left out.
            txn(LocalDate.of(2026, 9, 20), 99_000, override = "groceries"),
            txn(LocalDate.of(2026, 10, 3), 60_000, override = "groceries"),
            txn(LocalDate.of(2026, 10, 9), 150_000, override = "home_rent"),
            txn(LocalDate.of(2026, 11, 5), 80_000, override = "groceries"),
            txn(LocalDate.of(2026, 11, 9), 150_000, override = "home_rent"),
            txn(LocalDate.of(2026, 11, 12), 10_000, override = "eating_out"),
            // This month: not counted.
            txn(LocalDate.of(2026, 12, 2), 500_000, override = "shopping"),
        )
        val (usual, months) = SalaryPlanner.usualSpending(c, LocalDate.of(2026, 12, 21))
        assertEquals(2, months)
        assertEquals(70_000, usual[Categories.GROCERIES])
        assertEquals(150_000, usual[Categories.HOME_RENT])
        assertEquals(5_000, usual[Categories.EATING_OUT])
        assertNull(usual[Categories.SHOPPING])
    }
}
