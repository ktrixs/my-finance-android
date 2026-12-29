package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BettingTest {
    private val nov = YearMonth.of(2026, 11)
    private val dec = YearMonth.of(2026, 12)
    private val today = LocalDate.of(2026, 12, 20)
    private fun d(day: Int) = LocalDate.of(2026, 12, day)
    private fun n(day: Int) = LocalDate.of(2026, 11, day)

    private fun bet(date: LocalDate, amount: Long, company: String = "KIVU BET Ltd", fee: Long = 0, time: LocalTime = LocalTime.NOON) =
        txn(date, amount, Template.MOMO_REQUEST_TO_PAY, company, fee = fee, time = time)

    private fun payout(date: LocalDate, amount: Long, company: String = "KIVU BET Ltd", time: LocalTime = LocalTime.NOON) =
        txn(
            date, amount, Template.MOMO_RECEIVED_WITH_SENDER_INFO, company, Direction.CREDIT, description = "Withdrawal", time = time,
        )

    private fun groceries(date: LocalDate, amount: Long) = txn(date, amount, counterparty = "KIGALI FRESH MARKET LTD")

    private fun settled(vararg txns: Txn) = Betting.settle(TestTxns.categorize(*txns))

    private fun List<CategoryTotal>.of(category: Category) = firstOrNull { it.category == category }?.amountMinor

    @Test
    fun `what comes back comes off what was put in, and is no income`() {
        val month = Analytics.month(settled(bet(d(2), 20_000), bet(d(5), 5_000), payout(d(9), 8_000), groceries(d(9), 3_000)), dec, "RWF", today)
        assertEquals(17_000L, month.categories.of(Categories.BETTING))
        assertEquals(20_000L, month.spentMinor)
        assertEquals(0L, month.incomeMinor)
        assertTrue(month.incomeCategories.isEmpty())
    }

    @Test
    fun `in a month you are ahead, what is on top is income and the rest of the spending stays as it is`() {
        val month = Analytics.month(settled(bet(d(2), 20_000), payout(d(9), 65_000), groceries(d(10), 3_000)), dec, "RWF", today)
        assertEquals(null, month.categories.of(Categories.BETTING))
        assertEquals(3_000L, month.spentMinor)
        assertEquals(45_000L, month.incomeMinor)
        assertEquals(45_000L, month.incomeCategories.of(Categories.BETTING))
        // 65,000 came and 23,000 went, as the balance shows.
        assertEquals(42_000L, month.netMinor)
    }

    @Test
    fun `winnings that go back into betting are winnings no more`() {
        val all = settled(
            bet(d(2), 10_000), payout(d(3), 30_000), bet(d(4), 5_000), bet(d(6), 25_000), payout(d(8), 4_000), payout(d(9), 9_000),
        )
        assertEquals(listOf(0L, 20_000L, -5_000L, -15_000L, 0L, 3_000L), all.map { it.wonMinor })
        assertEquals(listOf(10_000L, -10_000L, 0L, 10_000L, -4_000L, -6_000L), all.map(Analytics::spent))
        val month = Analytics.month(all, dec, "RWF", today)
        // 40,000 went in and 43,000 came back.
        assertEquals(0L, month.spentMinor)
        assertEquals(3_000L, month.incomeMinor)
        // Twice something was won; the payout of 4,000 only brought back what had gone in.
        assertEquals(2, month.incomeCategories.single().count)
    }

    @Test
    fun `a day that has passed stays as it was, whatever comes after it`() {
        val first = listOf(bet(d(2), 10_000), payout(d(3), 30_000), groceries(d(4), 2_000))
        val later = first + listOf(bet(d(12), 50_000), payout(d(14), 5_000))
        val before = Betting.settle(TestTxns.categorize(*first.toTypedArray())).map { Analytics.spent(it) to Analytics.earned(it) }
        val after = Betting.settle(TestTxns.categorize(*later.toTypedArray())).map { Analytics.spent(it) to Analytics.earned(it) }
        assertEquals(before, after.take(before.size))
        // Added up day by day, the month's spending never goes below what the rest came to.
        val daily = Analytics.month(settled(*later.toTypedArray()), dec, "RWF", today).dailySpent.runningReduce(Long::plus)
        assertEquals(listOf(0L, 10_000L, 0L, 2_000L), daily.take(4))
        assertEquals(27_000L, daily.last())
    }

    @Test
    fun `every month is settled on its own`() {
        val all = settled(bet(n(10), 40_000), payout(n(12), 90_000), bet(d(3), 30_000), payout(d(5), 10_000))
        assertEquals(listOf(0L to 50_000L, 20_000L to 0L), Analytics.cashFlow(all, dec, 2, "RWF").map { it.spentMinor to it.incomeMinor })
        assertEquals(listOf(nov to 0L, dec to 20_000L), Analytics.monthsBefore(all, Categories.BETTING.key, dec.plusMonths(1), 2, "RWF"))
        assertEquals(50_000L, Analytics.month(all, dec, "RWF", today).previousIncomeMinor)
        // A month ahead counts as nothing spent, not as less spent on everything else.
        assertEquals(0L, Analytics.average(Analytics.monthsBefore(all, Categories.BETTING.key, dec, 3, "RWF")))
    }

    @Test
    fun `the order within a day is the order of the clock, not of the list`() {
        val payout = payout(d(2), 30_000, time = LocalTime.of(9, 0))
        val bet = bet(d(2), 20_000, time = LocalTime.of(8, 0))
        assertEquals(listOf(10_000L, 0L), settled(payout, bet).map { it.wonMinor })
    }

    @Test
    fun `fees stay fees, and USDT is settled apart from RWF`() {
        val card = txn(d(4), 50, Template.BINANCE_CARD_PAYMENT, "KIVUBET.COM", wallet = Wallet.BINANCE, currency = "USDT", override = Categories.BETTING.key)
        val all = settled(bet(d(2), 20_000, fee = 100), payout(d(3), 25_000), card)
        val rwf = Analytics.month(all, dec, "RWF", today)
        assertEquals(100L, rwf.spentMinor)
        assertEquals(5_000L, rwf.incomeMinor)
        assertEquals(50L, Analytics.month(all, dec, "USDT", today).spentMinor)
    }

    @Test
    fun `without betting nothing is touched, and what an earlier pick left is cleared`() {
        val rest = TestTxns.categorize(groceries(d(2), 3_000), txn(d(3), 9_000, Template.MOMO_RECEIVED, "Eric Nshuti", Direction.CREDIT))
        assertSame(rest, Betting.settle(rest))
        val moved = settled(bet(d(2), 1_000), payout(d(3), 5_000)).map { if (it.wonMinor > 0) it.copy(category = Categories.OTHER_INCOME) else it }
        assertEquals(listOf(0L, 0L), Betting.settle(moved).map { it.wonMinor })
    }

    @Test
    fun `companies are listed by what each cost, with what came back`() {
        val all = settled(
            bet(d(2), 20_000), bet(d(3), 10_000), payout(d(4), 12_000),
            bet(d(5), 5_000, "LAKE CASINO Ltd"), payout(d(6), 9_000, "LAKE CASINO Ltd"),
        )
        val places = Analytics.places(all)
        assertEquals(listOf("KIVU BET Ltd", "LAKE CASINO Ltd"), places.map { it.name })
        assertEquals(listOf(18_000L to 12_000L, -4_000L to 9_000L), places.map { it.amountMinor to it.backMinor })
        assertEquals(listOf(2, 1), places.map { it.count })
        // Nothing was spent at the second one, so it is no place money went to.
        assertEquals(listOf("KIVU BET Ltd"), Analytics.month(all, dec, "RWF", today).places.map { it.name })
        assertEquals(BettingTotal(putInMinor = 35_000, cameBackMinor = 21_000, payments = 3, payouts = 2), Betting.total(all))
        assertEquals(14_000L, Betting.total(all).costMinor)
    }

    @Test
    fun `a day's payments add up to what went out that day, and the month says what came back of it`() {
        val all = settled(bet(d(2), 20_000), payout(d(4), 15_000), groceries(d(4), 3_000), bet(d(5), 1_000, fee = 100), payout(d(6), 30_000))
        val month = Analytics.month(all, dec, "RWF", today)
        assertEquals(listOf(0L, 20_000L, 0L, 3_000L, 1_100L, 0L), month.dailyOut.take(6))
        assertEquals(24_100L, month.dailyOut.sum())
        // 21,000 went into betting and all of it came back, so the month cost the groceries and the fee.
        assertEquals(3_100L, month.spentMinor)
        assertEquals(21_000L, month.betBackMinor)
        assertEquals(24_000L, month.incomeMinor)
        assertEquals(45_000L, all.sumOf(Analytics::cameIn))
        // Without betting the two are the same.
        val without = Analytics.month(settled(groceries(d(4), 3_000)), dec, "RWF", today)
        assertEquals(without.dailySpent, without.dailyOut)
        assertEquals(0L, without.betBackMinor)
    }

    @Test
    fun `a budget for betting counts what it cost`() {
        val month = Analytics.month(settled(bet(d(2), 30_000), payout(d(9), 12_000)), dec, "RWF", today)
        val status = BudgetMath.status(Budget(Categories.BETTING.key, 20_000), month)
        assertEquals(18_000L, status.spentMinor)
        assertEquals(2_000L, status.leftMinor)
    }

    @Test
    fun `money that lands on Binance is saved, won or not`() {
        val back = txn(d(5), 40_000, Template.BINANCE_PAY_TRANSFER, "KIVU BET", Direction.CREDIT, TxKind.INCOME, wallet = Wallet.BINANCE)
        assertEquals(40_000L, Analytics.savedIn(settled(bet(d(2), 15_000), back), dec, "RWF"))
    }

    @Test
    fun `the same bet every week is no bill to plan around`() {
        val bets = (0..4).map { bet(LocalDate.of(2026, 11, 20).plusDays(7L * it), 5_000) }
        assertTrue(RecurringDetector.detect(settled(*bets.toTypedArray()), today, "RWF").isEmpty())
    }

    @Test
    fun `who was paid most counts a bet less what came back of it`() {
        val month = Analytics.month(settled(bet(d(2), 20_000), bet(d(3), 10_000), bet(d(4), 10_000), payout(d(4), 12_000)), dec, "RWF", today)
        val place = month.places.single()
        assertEquals(listOf("KIVU BET Ltd", 28_000L, 3), listOf(place.name, place.amountMinor, place.count))
    }
}
