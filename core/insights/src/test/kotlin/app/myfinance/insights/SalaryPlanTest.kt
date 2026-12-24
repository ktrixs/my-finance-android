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
    fun `when little is left, essentials still keep what they usually take and flexible spending shares the rest`() {
        val plan = SalaryPlanner.plan(300_000, 20, usual, 3)
        assertEquals(240_000, plan.spendMinor)
        assertEquals(PlanFit.TRIMMED, plan.fit)
        val byKey = plan.lines.associate { it.category to it.planMinor }
        assertEquals(150_000, byKey[Categories.HOME_RENT])
        assertEquals(80_000, byKey[Categories.GROCERIES])
        // 10,000 is left after essentials, shared as eating out and shopping usually share it.
        assertEquals(6_000, byKey[Categories.EATING_OUT])
        assertEquals(4_000, byKey[Categories.SHOPPING])
        assertEquals(240_000, plan.plannedMinor + plan.leftOverMinor)
    }

    @Test
    fun `a share too small to go by is no budget, and stays in the left-over`() {
        val many = usual + mapOf(Categories.ENTERTAINMENT to 9_000L, Categories.GIFTS to 5_000L)
        val plan = SalaryPlanner.plan(300_000, 20, many, 3)
        val byKey = plan.lines.associate { it.category to it.planMinor }
        // 10,000 is left after essentials. Eating out and shopping get 5,000 and 3,500 of it; the others would get 500 or less.
        assertEquals(5_000, byKey[Categories.EATING_OUT])
        assertEquals(3_500, byKey[Categories.SHOPPING])
        assertEquals(0, byKey[Categories.ENTERTAINMENT])
        assertEquals(0, byKey[Categories.GIFTS])
        assertEquals(1_500, plan.leftOverMinor)
        assertEquals(240_000, plan.plannedMinor + plan.leftOverMinor)
        assertNull(plan.budgets().toMap()[Categories.GIFTS.key])
    }

    @Test
    fun `when essentials alone take more than there is, they come down and flexible spending gets nothing`() {
        val plan = SalaryPlanner.plan(250_000, 20, usual, 3)
        assertEquals(200_000, plan.spendMinor)
        assertEquals(PlanFit.TIGHT, plan.fit)
        val byKey = plan.lines.associate { it.category to it.planMinor }
        // 200,000 shared as rent and groceries usually share 230,000, rounded down.
        assertEquals(130_000, byKey[Categories.HOME_RENT])
        assertEquals(69_000, byKey[Categories.GROCERIES])
        assertEquals(0, byKey[Categories.EATING_OUT])
        assertEquals(0, byKey[Categories.SHOPPING])
        assertTrue(plan.plannedMinor <= plan.spendMinor)
        assertEquals(PlanGroup.ESSENTIAL, plan.lines.first().group)
    }

    /**
     * A month like one a person showed: 1,200,000 salary, 800,000 of payments to make, 20% saved, and
     * spending that usually runs to about 1.6 million, most of it flexible. The categories used to add up
     * to 737,000 out of 160,000, with essentials at 0.
     */
    @Test
    fun `the categories never add up to more than there is to spend`() {
        val heavy = mapOf(
            Categories.TRANSPORT to 50_300L, Categories.GROCERIES to 19_100L, Categories.TAXES_GOV to 9_830L,
            Categories.FEES to 8_990L, Categories.AIRTIME_DATA to 3_970L, Categories.UTILITIES to 55_000L,
            Categories.OTHER to 571_000L, Categories.CARD_PAYMENTS to 318_000L, Categories.ONLINE_PAYMENTS to 315_000L,
            Categories.SENT_PEOPLE to 135_000L, Categories.CASH to 54_500L, Categories.ENTERTAINMENT to 51_900L,
            Categories.EATING_OUT to 42_800L, Categories.GIFTS to 4_070L,
        )
        val plan = SalaryPlanner.plan(1_200_000, 20, heavy, 3, paymentsMinor = 800_000)
        assertEquals(240_000, plan.saveMinor)
        assertEquals(160_000, plan.spendMinor)
        assertEquals(PlanFit.TRIMMED, plan.fit)
        // Essentials (147,190 a month) keep what they usually take, rounded down.
        assertEquals(147_190, plan.essentialUsualMinor)
        plan.lines.filter { it.group == PlanGroup.ESSENTIAL }.forEach { assertEquals(SalaryPlanner.roundDown(it.usualMinor), it.planMinor) }
        // Flexible spending gets the rest: about 12,800 of its usual 1,492,270.
        assertTrue(plan.flexibleMinor in 1..12_810)
        assertEquals(160_000, plan.plannedMinor + plan.leftOverMinor)
        assertEquals(1_200_000, plan.paymentsMinor + plan.saveMinor + plan.plannedMinor + plan.leftOverMinor)

        // As budgets: 160,000 for the month, the categories inside it, and none left for what gets nothing.
        val budgets = plan.budgets().toMap()
        assertEquals(160_000L, budgets[null])
        assertEquals(50_000L, budgets[Categories.TRANSPORT.key])
        assertTrue(budgets.containsKey(Categories.EATING_OUT.key))
        assertNull(budgets[Categories.EATING_OUT.key])
        assertTrue(budgets.filterKeys { it != null }.values.sumOf { it ?: 0L } <= 160_000L)

        // Every salary, share saved and payment: the lines fit, and no line gets more than it usually takes.
        for (salary in 0L..2_000_000L step 25_000) {
            for (percent in listOf(0, 10, 20, 50)) {
                for (payments in listOf(0L, 350_000L, 800_000L)) {
                    val p = SalaryPlanner.plan(salary, percent, heavy, 3, paymentsMinor = payments)
                    assertTrue(p.plannedMinor <= p.spendMinor, "$salary $percent $payments: ${p.plannedMinor} > ${p.spendMinor}")
                    p.lines.forEach { assertTrue(it.planMinor in 0..SalaryPlanner.roundUp(it.usualMinor), "$salary $percent $payments: $it") }
                    if (p.fit == PlanFit.TRIMMED) {
                        p.lines.filter { it.group == PlanGroup.ESSENTIAL }.forEach { assertEquals(SalaryPlanner.roundDown(it.usualMinor), it.planMinor) }
                    }
                    if (p.fit == PlanFit.TIGHT) assertEquals(0, p.flexibleMinor)
                }
            }
        }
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

    @Test
    fun `what Binance tells about earlier months says nothing about how long the app sees your spending`() {
        val c = categorize(
            // Read from Binance in one go: July to September, before the first message from MoMo.
            txn(LocalDate.of(2026, 7, 2), 40_000, Template.BINANCE_CARD_PAYMENT, "BOOKLY", wallet = Wallet.BINANCE, override = "shopping"),
            txn(LocalDate.of(2026, 9, 2), 40_000, Template.BINANCE_CARD_PAYMENT, "BOOKLY", wallet = Wallet.BINANCE, override = "shopping"),
            txn(LocalDate.of(2026, 11, 2), 60_000, override = "groceries"),
            txn(LocalDate.of(2026, 11, 6), 20_000, Template.BINANCE_CARD_PAYMENT, "BOOKLY", wallet = Wallet.BINANCE, override = "shopping"),
        )
        val (usual, months) = SalaryPlanner.usualSpending(c, LocalDate.of(2026, 12, 21))
        assertEquals(1, months)
        assertEquals(60_000, usual[Categories.GROCERIES])
        assertEquals(20_000, usual[Categories.SHOPPING])
    }
}
