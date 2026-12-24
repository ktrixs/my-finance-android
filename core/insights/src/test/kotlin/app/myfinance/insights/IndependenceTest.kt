package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ln

/** Years until savings could pay for a life, by the 4% rule. Amounts are made up. */
class IndependenceTest {
    private val income = 1_000_000L

    /** From nothing, saving [share] percent of [income]. */
    private fun fromNothing(share: Int, growth: Int): Double? {
        val saving = income * share / 100
        return Independence.years(0, saving, Independence.goal(income - saving), growth)
    }

    @Test
    fun `the goal is 25 times a year of spending, so 4 percent of it pays the year`() {
        val goal = Independence.goal(400_000)
        assertEquals(25 * 12 * 400_000L, goal)
        assertEquals(400_000L * 12, goal * Independence.DRAW_PERCENT / 100)
    }

    @Test
    fun `from nothing it is the known formula`() {
        for (growth in 1..10) {
            for (share in 1..80) {
                val r = growth / 100.0
                val s = share / 100.0
                val formula = ln(1 + r * (1 - s) / (0.04 * s)) / ln(1 + r)
                assertEquals(formula, fromNothing(share, growth)!!, 1e-6, "saving $share% at $growth%")
            }
        }
    }

    @Test
    fun `the years for common shares`() {
        val shares = listOf(10, 20, 30, 40, 50)
        assertEquals(listOf(51.4, 36.7, 28.0, 21.6, 16.6), shares.map { round1(fromNothing(it, 5)!!) })
        assertEquals(listOf(69.3, 46.9, 34.2, 25.5, 18.9), shares.map { round1(fromNothing(it, 3)!!) })
        // Without growth it is what you spend in 25 years over what you save in one.
        assertEquals(listOf(225.0, 100.0, 58.3, 37.5, 25.0), shares.map { round1(fromNothing(it, 0)!!) })
    }

    @Test
    fun `adding a year at a time gets there in the same year`() {
        val have = 3_500_000L
        val saving = 230_000L
        val goal = Independence.goal(620_000)
        for (growth in listOf(0, 2, 5, 8)) {
            var savings = have.toDouble()
            var year = 0
            while (savings < goal) {
                savings = savings * (1 + growth / 100.0) + saving * 12
                year++
            }
            val years = Independence.years(have, saving, goal, growth)!!
            assertTrue(years > year - 1 && years <= year, "at $growth%: $years, by hand in year $year")
        }
    }

    @Test
    fun `what you already have shortens it`() {
        val goal = Independence.goal(600_000)
        val fromZero = Independence.years(0, 200_000, goal, 5)!!
        val fromSome = Independence.years(20_000_000, 200_000, goal, 5)!!
        assertTrue(fromSome < fromZero - 5, "$fromSome, from zero $fromZero")
        assertEquals(0.0, Independence.years(goal, 200_000, goal, 5))
        assertEquals(0.0, Independence.years(goal + 1, 0, goal, 0))
    }

    @Test
    fun `with nothing saved it never gets there, unless what you have grows into it`() {
        val goal = Independence.goal(600_000)
        assertNull(Independence.years(0, 0, goal, 5))
        assertNull(Independence.years(1_000_000, 0, goal, 0))
        // 90,000,000 doubles to the 180,000,000 goal in about 14 years at 5%.
        assertEquals(14.2, round1(Independence.years(90_000_000, 0, goal, 5)!!))
    }

    @Test
    fun `the path starts at what you have and ends at the goal`() {
        val goal = Independence.goal(600_000)
        val years = Independence.years(2_000_000, 200_000, goal, 5)!!
        val path = Independence.path(2_000_000, 200_000, goal, 5)
        assertEquals(SavingsPoint(0.0, 2_000_000, 2_000_000), path.first())
        // After a year: 5% on what was there, and twelve months of saving.
        assertEquals(SavingsPoint(1.0, 4_500_000, 4_400_000), path[1])
        assertEquals(years, path.last().years, 1e-9)
        assertEquals(goal, path.last().savingsMinor)
        assertEquals(years.toInt() + 2, path.size)
        assertTrue(path.zipWithNext().all { (a, b) -> a.years < b.years && a.savingsMinor < b.savingsMinor && a.putInMinor < b.putInMinor })
        assertTrue(path.drop(1).all { it.savingsMinor > it.putInMinor })
        // What you put in and the growth together are the savings: without growth they are the same line.
        assertTrue(Independence.path(2_000_000, 200_000, goal, 0).dropLast(1).all { it.savingsMinor == it.putInMinor })
    }

    @Test
    fun `a path that never gets there stops after a hundred years`() {
        val goal = Independence.goal(950_000)
        val path = Independence.path(0, 50_000, goal, 0)
        assertEquals(101, path.size)
        assertEquals(100.0, path.last().years)
        assertEquals(60_000_000, path.last().savingsMinor)
        assertTrue(path.last().savingsMinor < goal)
        assertEquals(1, Independence.path(goal, 50_000, goal, 5).size)
    }

    // What you really keep

    private val today = LocalDate.of(2026, 12, 21)

    private fun salary(month: Int, amount: Long) =
        txn(LocalDate.of(2026, month, 20), amount, null, direction = Direction.CREDIT, wallet = Wallet.IM_BANK, source = SourceChannel.EMAIL, override = "salary")

    private fun spend(month: Int, amount: Long, category: String = "groceries", fee: Long = 0) =
        txn(LocalDate.of(2026, month, 5), amount, override = category, fee = fee)

    @Test
    fun `a usual month is the average of the last three full months`() {
        val flow = Independence.usualFlow(
            categorize(
                salary(8, 5_000_000), spend(8, 100_000),
                salary(9, 900_000), spend(9, 500_000),
                salary(10, 900_000), spend(10, 600_000, fee = 300),
                salary(11, 960_000), spend(11, 700_000),
                // This month isn't over, so it doesn't count yet.
                salary(12, 900_000), spend(12, 50_000),
            ),
            today,
        )!!
        assertEquals(listOf(YearMonth.of(2026, 9), YearMonth.of(2026, 10), YearMonth.of(2026, 11)), flow.months)
        assertEquals(920_000, flow.incomeMinor)
        assertEquals(600_100, flow.spentMinor)
        assertEquals(0, flow.savedMinor)
        assertEquals(0, flow.binanceSpentMinor)
    }

    @Test
    fun `money you move isn't spent, and what you then pay from Binance is`() {
        val usdt = { month: Int, amount: Long, direction: Direction, category: String ->
            txn(
                LocalDate.of(2026, month, 12), amount, null, wallet = Wallet.BINANCE, currency = "USDT", direction = direction,
                kind = TxKind.EXPENSE, source = SourceChannel.MANUAL, override = category,
            )
        }
        val all = categorize(
            salary(11, 900_000),
            spend(11, 400_000),
            // To MoMo, and to Binance through a P2P seller, with some of it sold back.
            spend(11, 250_000, "transfers"),
            spend(11, 150_000, "savings"),
            txn(LocalDate.of(2026, 11, 25), 30_000, direction = Direction.CREDIT, override = "savings"),
            // 60 USDT arrives; 10 of it is paid for a subscription.
            usdt(11, 60_000_000, Direction.CREDIT, "transfers"),
            usdt(11, 10_000_000, Direction.DEBIT, "tv_subscriptions"),
        )
        val rates = UsdtRates(listOf(UsdtRate(BigDecimal("1460"), RateSource.TYPED, null)))
        val flow = Independence.usualFlow(all.map(rates::inRwf), today)!!
        assertEquals(1, flow.months.size)
        assertEquals(900_000, flow.incomeMinor)
        assertEquals(414_600, flow.spentMinor)
        assertEquals(14_600, flow.binanceSpentMinor)
        // 150,000 went in and 30,000 came back out; the subscription was paid out of what is saved.
        assertEquals(105_400, flow.savedMinor)
        // Without a rate, USDT can't be counted.
        assertEquals(400_000, Independence.usualFlow(all, today)!!.spentMinor)
    }

    @Test
    fun `spending nothing could sort is told apart`() {
        val flow = Independence.usualFlow(
            categorize(salary(11, 900_000), spend(11, 400_000), txn(LocalDate.of(2026, 11, 8), 90_000, counterparty = "ZZQ TRADING")),
            today,
        )!!
        assertEquals(490_000, flow.spentMinor)
        assertEquals(90_000, flow.unsortedMinor)
    }

    @Test
    fun `without a full month there is nothing to go on`() {
        assertNull(Independence.usualFlow(emptyList(), today))
        assertNull(Independence.usualFlow(categorize(spend(12, 50_000)), today))
    }

    private fun flow(income: Long, spent: Long) = UsualFlow(listOf(YearMonth.of(2026, 11)), income, spent, 0, 0, 0)

    @Test
    fun `the share you keep is what is left of what comes in`() {
        val basis = IndependenceBasis(flow(860_000, 636_000), salaryMinor = 800_000, planPercent = 15, haveMinor = 2_000_000)
        assertEquals(860_000, basis.incomeMinor)
        assertFalse(basis.incomeFromPlan)
        assertEquals(224_000, basis.keptMinor)
        assertEquals(26, basis.keptPercent)
        assertEquals(26, basis.startPercent)
        // At that share the amounts are your real ones, not 26% of the income.
        val now = basis.estimate(26, 5)!!
        assertEquals(224_000, now.savingMinor)
        assertEquals(636_000, now.livingMinor)
        assertEquals(Independence.goal(636_000), now.goalMinor)
        // Any other share divides the same income.
        val more = basis.estimate(40, 5)!!
        assertEquals(344_000, more.savingMinor)
        assertEquals(516_000, more.livingMinor)
        assertTrue(more.years!! < now.years!!)
    }

    @Test
    fun `a larger share always gets there sooner, the one you keep now included`() {
        val basis = IndependenceBasis(flow(860_000, 636_000), null, 20, haveMinor = 1_500_000)
        val years = (1..80).map { basis.estimate(it, 5)!!.years!! }
        assertTrue(years.zipWithNext().all { (less, more) -> more < less })
    }

    @Test
    fun `a salary the alerts missed still counts`() {
        val basis = IndependenceBasis(flow(400_000, 900_000), salaryMinor = 1_200_000, planPercent = 20, haveMinor = 0)
        assertEquals(1_200_000, basis.incomeMinor)
        assertTrue(basis.incomeFromPlan)
        assertEquals(300_000, basis.keptMinor)
        assertEquals(25, basis.keptPercent)
    }

    @Test
    fun `when nothing is left it starts from the plan's share, or from 20 percent`() {
        val over = IndependenceBasis(flow(1_200_000, 1_350_000), salaryMinor = 1_200_000, planPercent = 15, haveMinor = -20_000)
        assertEquals(-150_000, over.keptMinor)
        assertNull(over.keptPercent)
        assertEquals(15, over.startPercent)
        // An overdraft is no head start, but it isn't a debt to grow either.
        assertEquals(0, over.estimate(15, 5)!!.haveMinor)
        assertEquals(20, over.copy(salaryMinor = null).startPercent)
        assertEquals(20, over.copy(planPercent = 0).startPercent)
        // A share too small to round to 1% is nothing kept.
        assertNull(IndependenceBasis(flow(1_000_000, 996_000), null, 20, 0).keptPercent)
    }

    @Test
    fun `it needs an income, from the alerts or from the plan`() {
        assertNull(IndependenceBasis(null, null, 20, 500_000).estimate(20, 5))
        assertNull(IndependenceBasis(flow(0, 300_000), null, 20, 500_000).estimate(20, 5))
        val fromPlan = IndependenceBasis(null, 900_000, 20, 500_000)
        assertNull(fromPlan.keptPercent)
        assertEquals(720_000, fromPlan.estimate(20, 5)!!.livingMinor)
        assertNotNull(fromPlan.estimate(20, 5)!!.years)
    }

    @Test
    fun `the slider reaches whatever you keep`() {
        assertEquals(80, IndependenceBasis(flow(900_000, 700_000), null, 20, 0).maxPercent)
        assertEquals(90, IndependenceBasis(flow(1_000_000, 100_000), null, 20, 0).maxPercent)
    }

    private fun round1(value: Double) = Math.round(value * 10) / 10.0
}
