package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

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
    fun `a payment that came back is no habit`() {
        val sent = (0..2).map { txn(LocalDate.of(2026, 10, 1).plusMonths(it.toLong()), 25_000, counterparty = "HILLTOP HOMES", override = Categories.HOME_RENT.key) }
        val back = sent.map { it.copy(id = it.id + 1_000, at = it.at.plusHours(1), direction = Direction.CREDIT, kind = TxKind.REFUND) }
        assertEquals(1, RecurringDetector.detect(categorize(*sent.toTypedArray()), today, "RWF").size)
        assertTrue(RecurringDetector.detect(categorize(*(sent + back).toTypedArray()), today, "RWF").isEmpty())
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
    fun `a budget says nothing about the months before you set it`() {
        val since = Budget(null, 100_000, since = YearMonth.of(2026, 12))
        assertFalse(since.countsIn(YearMonth.of(2026, 11)))
        assertTrue(since.countsIn(YearMonth.of(2026, 12)))
        assertTrue(since.countsIn(YearMonth.of(2027, 1)))
        assertTrue(Budget(null, 100_000).countsIn(YearMonth.of(2026, 1)))
    }

    @Test
    fun `only a budget that is used up says 100 percent`() {
        val today = LocalDate.of(2026, 12, 20)
        fun percent(spent: Long) = BudgetMath.status(Budget(null, 100_000), summary(mapOf(2 to spent), today)).percentUsed
        assertEquals(99, percent(99_900))
        assertEquals(100, percent(100_000))
        assertEquals(112, percent(112_000))
    }

    @Test
    fun `suggestions round up a little above what is usual`() {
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
    fun `what stands out asks for something, and leaves out what the page has a part for`() {
        val today = LocalDate.of(2026, 12, 20)
        val all = categorize(
            txn(LocalDate.of(2026, 11, 5), 20_000, counterparty = "CAFE NEZA"),
            txn(LocalDate.of(2026, 12, 2), 30_000, counterparty = "CAFE NEZA"),
            txn(LocalDate.of(2026, 12, 9), 25_000, counterparty = "CAFE NEZA"),
            txn(LocalDate.of(2026, 12, 10), 40_000, counterparty = "ZEBRA TRADING LTD"),
            txn(LocalDate.of(2026, 12, 11), 30_000, Template.MOMO_CASH_OUT, "JOHN DOE", fee = 600),
        )
        val summary = Analytics.month(all, YearMonth.of(2026, 12), "RWF", today)
        // Eating out went up, cash cost a fee and Cafe Neza got the most, all of which the page shows by itself.
        val insight = writer.write(summary).single()
        assertEquals(InsightKind.UNSORTED, insight.kind)
        assertEquals("Help sort 40,000 RWF", insight.title)
    }

    @Test
    fun `what names nobody has no payee to remember`() {
        val today = LocalDate.of(2026, 12, 20)
        fun help(vararg txns: Txn) = writer.write(Analytics.month(categorize(*txns), YearMonth.of(2026, 12), "RWF", today)).single().text
        val nameless = txn(LocalDate.of(2026, 12, 2), 86_000, template = null, source = SourceChannel.MANUAL)
        val another = txn(LocalDate.of(2026, 12, 3), 4_000, template = null, source = SourceChannel.MANUAL)
        val shop = txn(LocalDate.of(2026, 12, 10), 40_000, counterparty = "ZEBRA TRADING LTD")
        assertEquals("This was one payment without a name, so only you can say what it was for.", help(nameless))
        assertEquals("This was 2 payments without a name, so only you can say what they were for.", help(nameless, another))
        assertEquals("This went to one payee the app doesn't know yet. Give each a category once and the app remembers.", help(shop))
        assertEquals(
            "This went to one payee the app doesn't know yet, and one payment without a name. Give each a category once and the app remembers.",
            help(shop, nameless),
        )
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
        assertEquals("You've spent 60,000 RWF of 50,000 RWF, 10,000 RWF more than planned.", first.text)
    }

    @Test
    fun `a month that is over has nothing left to watch, only what went over`() {
        val november = YearMonth.of(2026, 11)
        val all = categorize(txn(LocalDate.of(2026, 11, 5), 45_000, counterparty = "CAFE NEZA"))
        val summary = Analytics.month(all, november, "RWF", LocalDate.of(2026, 12, 20))
        fun told(limit: Long) = writer.write(summary, listOf(BudgetMath.status(Budget(Categories.EATING_OUT.key, limit), summary))).map { it.text }
        assertEquals(emptyList<String>(), told(50_000))
        assertEquals(listOf("You spent 45,000 RWF of 40,000 RWF, 5,000 RWF more than planned."), told(40_000))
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

    /** An I&M payment of [amount] that left [balance], saved as number [id]. */
    private fun paid(id: Long, amount: Long, balance: Long, minute: Int = 15) =
        BalancePoint(2, LocalDateTime.of(2026, 12, 2, 9, minute), balance, changeMinor = -amount, id = id)

    private fun newest(vararg points: BalancePoint) = BalanceHistory.newest(points.toList(), BalancePoint::balanceMinor, BalancePoint::changeMinor).id

    @Test
    fun `of balances of the same minute the last is the one no other started from`() {
        // 100,000 less 10,000 less 5,000 less 2,000. I&M took 20 for the last two, which no message says.
        val payments = listOf(paid(1, 10_000, 90_000), paid(2, 5_000, 84_980), paid(3, 2_000, 82_960))
        for (saved in listOf(listOf(0, 1, 2), listOf(2, 1, 0), listOf(1, 2, 0))) {
            assertEquals(3L, newest(*saved.map { payments[it] }.toTypedArray()))
        }
        // Money that came in counts the other way.
        val salary = BalancePoint(2, LocalDateTime.of(2026, 12, 2, 9, 15), 582_960, changeMinor = 500_000, id = 4)
        assertEquals(4L, newest(salary, payments[2]))
    }

    @Test
    fun `where the figures don't settle it, the last one saved counts`() {
        // An alert between them is missing.
        assertEquals(2L, newest(paid(1, 10_000, 90_000), paid(2, 5_000, 60_000)))
        // Out and back in again: each can have been first.
        val back = BalancePoint(2, LocalDateTime.of(2026, 12, 2, 9, 15), 100_000, changeMinor = 10_000, id = 5)
        assertEquals(5L, newest(paid(1, 10_000, 90_000), back))
        assertEquals(1L, newest(paid(1, 10_000, 90_000)))
    }

    @Test
    fun `a day ends with the last balance of its last minute, however they were saved`() {
        val alerts = listOf(paid(9, 10_000, 90_000), paid(8, 5_000, 85_000), paid(7, 1_000, 100_000, minute = 3))
        assertEquals(listOf(101_000L, 85_000L, 85_000L, 85_000L), daily(alerts))
        assertEquals(daily(alerts), daily(alerts.reversed()))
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
