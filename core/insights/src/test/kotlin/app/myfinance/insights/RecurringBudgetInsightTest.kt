package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Template
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class RecurringTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun `a monthly subscription is found and its next date predicted`() {
        val txns = categorize(
            txn(LocalDate.of(2026, 9, 5), 10_000, Template.MOMO_BILL_PAYMENT, "Canalplus"),
            txn(LocalDate.of(2026, 10, 5), 10_000, Template.MOMO_BILL_PAYMENT, "Canalplus"),
            txn(LocalDate.of(2026, 11, 4), 10_000, Template.MOMO_BILL_PAYMENT, "Canalplus"),
            txn(LocalDate.of(2026, 12, 5), 10_000, Template.MOMO_BILL_PAYMENT, "Canalplus"),
        )
        val found = RecurringDetector.detect(txns, today, "RWF").single()
        assertEquals(Cadence.MONTHLY, found.cadence)
        assertEquals(Categories.TV_SUBSCRIPTIONS, found.category)
        assertEquals(10_000L, found.typicalMinor)
        assertEquals(LocalDate.of(2027, 1, 4), found.nextDate)
        assertEquals(4, found.timesSeen)
    }

    @Test
    fun `a monthly payment costs its own amount a month, however many days lie between`() {
        val txns = categorize(
            txn(LocalDate.of(2026, 9, 9), 12_500, Template.MOMO_BILL_PAYMENT, "Canalplus"),
            txn(LocalDate.of(2026, 10, 14), 12_500, Template.MOMO_BILL_PAYMENT, "Canalplus"),
            txn(LocalDate.of(2026, 11, 17), 12_500, Template.MOMO_BILL_PAYMENT, "Canalplus"),
        )
        val found = RecurringDetector.detect(txns, today, "RWF").single()
        assertEquals(12_500L, found.typicalMinor)
        assertEquals(12_500L, found.monthlyMinor)
    }

    @Test
    fun `money for a friend every week is no bill, but rent paid to a person is`() {
        val friend = (0..4).map { txn(LocalDate.of(2026, 11, 20).plusDays(7L * it), 15_000, Template.MOMO_P2P_SENT, "ALINE UWASE") }
        val landlord = (0..3).map { txn(LocalDate.of(2026, 9, 5).plusMonths(it.toLong()), 150_000, Template.MOMO_P2P_SENT, "ERIC NDOLI") }
        val rules = mapOf(MatchKeys.of(landlord[0])!! to Categories.HOME_RENT.key)
        val found = RecurringDetector.detect(categorize(*(friend + landlord).toTypedArray(), rules = rules), today, "RWF")
        assertEquals(listOf(Categories.HOME_RENT), found.map { it.category })
    }

    @Test
    fun `weekly payments are found too`() {
        val txns = categorize(
            *(0..4).map { txn(LocalDate.of(2026, 11, 20).plusDays(7L * it), 3_000, counterparty = "GOLD GYM") }.toTypedArray(),
        )
        val found = RecurringDetector.detect(txns, today, "RWF").single()
        assertEquals(Cadence.WEEKLY, found.cadence)
        // 52 weeks of it, over 12 months.
        assertEquals(13_000L, found.monthlyMinor)
    }

    @Test
    fun `the weekly shop is everyday spending, not a regular payment`() {
        val txns = categorize(
            *(0..5).map { txn(LocalDate.of(2026, 11, 7).plusDays(7L * it), 15_000, counterparty = "HILLTOP SUPERMARKET") }.toTypedArray(),
        )
        assertTrue(RecurringDetector.detect(txns, today, "RWF").isEmpty())
    }

    @Test
    fun `irregular payments, cash-outs and stopped habits are not recurring`() {
        val txns = categorize(
            txn(LocalDate.of(2026, 9, 1), 5_000, counterparty = "CAFE NEZA"),
            txn(LocalDate.of(2026, 9, 3), 25_000, counterparty = "CAFE NEZA"),
            txn(LocalDate.of(2026, 11, 28), 2_000, counterparty = "CAFE NEZA"),
            txn(LocalDate.of(2026, 10, 1), 30_000, Template.MOMO_CASH_OUT, "JOHN DOE"),
            txn(LocalDate.of(2026, 11, 1), 30_000, Template.MOMO_CASH_OUT, "JOHN DOE"),
            txn(LocalDate.of(2026, 12, 1), 30_000, Template.MOMO_CASH_OUT, "JOHN DOE"),
            txn(LocalDate.of(2026, 6, 10), 8_000, counterparty = "OLD SUBSCRIPTION"),
            txn(LocalDate.of(2026, 7, 10), 8_000, counterparty = "OLD SUBSCRIPTION"),
            txn(LocalDate.of(2026, 8, 10), 8_000, counterparty = "OLD SUBSCRIPTION"),
        )
        assertTrue(RecurringDetector.detect(txns, today, "RWF").isEmpty())
    }
}

class BudgetTest {
    private fun summary(spentByDay: Map<Int, Long>, today: LocalDate, month: YearMonth = YearMonth.of(2026, 12)) =
        Analytics.month(
            categorize(*spentByDay.map { (day, amount) -> txn(month.atDay(day), amount, counterparty = "CAFE NEZA") }.toTypedArray()),
            month,
            "RWF",
            today,
        )

    @Test
    fun `on track, watch and over`() {
        val today = LocalDate.of(2026, 12, 20)
        val budget = Budget(Categories.EATING_OUT.key, 100_000)
        assertEquals(BudgetState.ON_TRACK, BudgetMath.status(budget, summary(mapOf(2 to 30_000L), today)).state)
        assertEquals(BudgetState.WATCH, BudgetMath.status(budget, summary(mapOf(2 to 85_000L), today)).state)
        val over = BudgetMath.status(budget, summary(mapOf(2 to 90_000L, 18 to 20_000L), today))
        assertEquals(BudgetState.OVER, over.state)
        assertEquals(-10_000L, over.leftMinor)
    }

    @Test
    fun `the pace warns before the limit is reached, but not in the first week`() {
        val budget = Budget(null, 100_000)
        val paced = BudgetMath.status(budget, summary(mapOf(2 to 50_000L), LocalDate.of(2026, 12, 10)))
        assertEquals(155_000L, paced.projectedMinor)
        assertEquals(BudgetState.WATCH, paced.state)
        assertEquals(21, paced.daysLeft)
        val early = BudgetMath.status(budget, summary(mapOf(2 to 50_000L), LocalDate.of(2026, 12, 3)))
        assertEquals(BudgetState.ON_TRACK, early.state)
    }

    @Test
    fun `suggestions round up a little above the average`() {
        assertEquals(45_000L, BudgetMath.suggest(40_000))
        assertEquals(45_000L, BudgetMath.suggest(41_000))
        assertEquals(9_000L, BudgetMath.suggest(8_200))
        assertEquals(330_000L, BudgetMath.suggest(312_000))
        assertNull(BudgetMath.suggest(0))
    }
}

class InsightWriterTest {
    private val writer = InsightWriter { "%,d RWF".format(it) }

    @Test
    fun `the comparison line reads naturally`() {
        val today = LocalDate.of(2026, 12, 15)
        val all = categorize(
            txn(LocalDate.of(2026, 11, 5), 100_000, counterparty = "CAFE NEZA"),
            txn(LocalDate.of(2026, 12, 5), 80_000, counterparty = "CAFE NEZA"),
        )
        val c = writer.comparison(Analytics.month(all, YearMonth.of(2026, 12), "RWF", today))
        assertNotNull(c)
        assertEquals(-20, c!!.percent)
        assertEquals("20% less than at this point last month", c.text)
    }

    @Test
    fun `insights cover unsorted spending, a category going up, fees and the top payee`() {
        val today = LocalDate.of(2026, 12, 20)
        val all = categorize(
            txn(LocalDate.of(2026, 11, 5), 20_000, counterparty = "CAFE NEZA"),
            txn(LocalDate.of(2026, 12, 2), 30_000, counterparty = "CAFE NEZA"),
            txn(LocalDate.of(2026, 12, 9), 25_000, counterparty = "CAFE NEZA"),
            txn(LocalDate.of(2026, 12, 10), 40_000, counterparty = "ZEBRA TRADING LTD"),
            txn(LocalDate.of(2026, 12, 11), 30_000, Template.MOMO_CASH_OUT, "JOHN DOE", fee = 600),
        )
        val summary = Analytics.month(all, YearMonth.of(2026, 12), "RWF", today)
        val insights = writer.write(summary)
        val kinds = insights.map { it.kind }
        assertEquals(listOf(InsightKind.UNSORTED, InsightKind.CATEGORY_UP, InsightKind.FEES, InsightKind.TOP_PLACE), kinds)
        assertEquals("Eating out is up 175%", insights[1].title)
        assertEquals("Fees cost you 600 RWF", insights[2].title)
        assertEquals("Your top payee: Cafe Neza", insights[3].title)
    }

    @Test
    fun `a budget running over comes first`() {
        val today = LocalDate.of(2026, 12, 20)
        val all = categorize(txn(LocalDate.of(2026, 12, 2), 60_000, counterparty = "CAFE NEZA"))
        val summary = Analytics.month(all, YearMonth.of(2026, 12), "RWF", today)
        val status = BudgetMath.status(Budget(Categories.EATING_OUT.key, 50_000), summary)
        val first = writer.write(summary, listOf(status)).first()
        assertEquals(InsightKind.BUDGET, first.kind)
        assertEquals("Over your Eating out budget", first.title)
    }
}

class BalanceHistoryTest {
    private fun daily(points: List<BalancePoint>, owed: List<OwedPoint> = emptyList()) =
        BalanceHistory.daily(points, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), owed)

    @Test
    fun `each wallet keeps its last balance until a new one arrives`() {
        val points = listOf(
            BalancePoint(1, LocalDateTime.of(2026, 12, 1, 9, 0), 10_000),
            BalancePoint(2, LocalDateTime.of(2026, 12, 1, 10, 0), 90_000),
            BalancePoint(2, LocalDateTime.of(2026, 12, 3, 9, 0), 100_000),
            BalancePoint(1, LocalDateTime.of(2026, 12, 3, 18, 0), 4_000),
        )
        assertEquals(listOf(100_000L, 100_000L, 104_000L, 104_000L), daily(points))
        assertEquals(listOf(null, null, null, null), daily(emptyList()))
    }

    @Test
    fun `an account the app gets to know later was there before its first message too`() {
        val points = listOf(
            BalancePoint(1, LocalDateTime.of(2026, 12, 1, 9, 0), 10_000),
            // The first alert the app read: 60,000 came in, so 40,000 was there before.
            BalancePoint(2, LocalDateTime.of(2026, 12, 3, 9, 0), 100_000, changeMinor = 60_000),
        )
        assertEquals(listOf(50_000L, 50_000L, 110_000L, 110_000L), daily(points))
    }

    @Test
    fun `what the overdraft owed that day comes off`() {
        val points = listOf(
            BalancePoint(1, LocalDateTime.of(2026, 12, 1, 9, 0), 2_000),
            BalancePoint(1, LocalDateTime.of(2026, 12, 2, 9, 0), 0),
            BalancePoint(1, LocalDateTime.of(2026, 12, 4, 9, 0), 5_000),
        )
        val owed = listOf(OwedPoint(LocalDateTime.of(2026, 12, 2, 9, 0, 1), 3_613), OwedPoint(LocalDateTime.of(2026, 12, 4, 9, 0), 0))
        assertEquals(listOf(2_000L, -3_613L, -3_613L, 5_000L), daily(points, owed))
    }
}
