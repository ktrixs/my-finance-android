package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What is left to spend today. Names and amounts are made up. */
class LeftTodayTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val salary = FoundSalary(800_000, 800_000, LocalDate.of(2026, 11, 25), "ACME LTD")

    /** As the app works it out: [onAccounts] is what MoMo and I&M hold now, after all of [txns]. */
    private fun left(
        vararg txns: Txn,
        onAccounts: Long? = 200_000,
        monthly: Long? = null,
        payments: List<PlannedPayment> = emptyList(),
        salary: FoundSalary? = this.salary,
        on: LocalDate = today,
    ): LeftToday? {
        val all = TestTxns.categorize(*txns)
        val planned = PlannedPayments.match(payments, all)
        val regular = RecurringDetector.detect(all, on, "RWF")
        val safe = onAccounts?.let { SafeToSpendCalculator.compute(it, all, planned, regular, salary, 0, on) }
        val budget = monthly?.let { limit ->
            val month = Analytics.month(all.filter { it.txn.id !in planned.links }, YearMonth.from(on), "RWF", on)
            BudgetMath.status(Budget(null, limit), month)
        }
        return LeftToday.of(all, planned, regular, safe, budget, on)
    }

    private fun lunch(amount: Long, on: LocalDate = today, wallet: Wallet = Wallet.MOMO) =
        txn(on, amount, counterparty = "BLUE LAKE CAFE", wallet = wallet, time = LocalTime.of(13, 0))

    private fun rent(on: LocalDate, amount: Long = 60_000) = txn(on, amount, counterparty = "HILLTOP HOMES", override = Categories.HOME_RENT.key)

    @Test
    fun `a day has its share of the money until payday, and what it cost comes off it`() {
        // 200,000 for four days.
        val morning = left()!!
        assertEquals(50_000, morning.shareMinor)
        assertEquals(50_000, morning.leftMinor)
        assertEquals(1f, morning.part)
        assertFalse(morning.goesByBudget)

        // Eating out for 12,000 takes that off today, and nothing off the days after it.
        val afternoon = left(lunch(12_000), onAccounts = 188_000)!!
        assertEquals(50_000, afternoon.shareMinor)
        assertEquals(12_000, afternoon.spentMinor)
        assertEquals(38_000, afternoon.leftMinor)
        assertEquals(0.76f, afternoon.part)
        // 188,000 for three days if it stays at that.
        assertEquals(62_600, afternoon.fromTomorrowMinor)
    }

    @Test
    fun `the monthly budget counts when it leaves less`() {
        // 150,000 less 40,000 spent before today, for eleven days with today in them.
        val spent = arrayOf(lunch(40_000, on = LocalDate.of(2026, 12, 7)), lunch(3_000))
        val left = left(*spent, monthly = 150_000)!!
        assertTrue(left.goesByBudget)
        assertEquals(DaysMoney(110_000, 11), left.byBudget)
        assertEquals(10_000, left.shareMinor)
        assertEquals(7_000, left.leftMinor)
        assertEquals(10_700, left.fromTomorrowMinor)
        // With a budget there is plenty of room in, the money until payday counts.
        val roomy = left(*spent, monthly = 900_000)!!
        assertFalse(roomy.goesByBudget)
        assertEquals(DaysMoney(203_000, 4), roomy.byMoney)
        // Either of them is enough to go by, and with neither there is nothing to say.
        assertEquals(7_000, left(*spent, onAccounts = null, monthly = 150_000)!!.leftMinor)
        assertNull(left(*spent, onAccounts = null))
    }

    @Test
    fun `rent takes nothing from the day it is paid on, whether on time or late`() {
        val before = arrayOf(rent(LocalDate.of(2026, 9, 22)), rent(LocalDate.of(2026, 10, 22)), rent(LocalDate.of(2026, 11, 21)))
        // It is due today, so it is set aside before the four days share the rest.
        val morning = left(*before, onAccounts = 260_000)!!
        assertEquals(60_000, morning.safe!!.billsMinor)
        assertEquals(50_000, morning.leftMinor)

        val paid = left(*before, rent(today), lunch(5_000), onAccounts = 195_000)!!
        assertEquals(50_000, paid.shareMinor)
        assertEquals(65_000, paid.spentMinor)
        assertEquals(60_000, paid.billsMinor)
        assertEquals(5_000, paid.takenMinor)
        assertEquals(45_000, paid.leftMinor)
        assertEquals(0.9f, paid.part)

        // More than usual: that much wasn't set aside.
        assertEquals(35_000, left(*before, rent(today, 70_000), lunch(5_000), onAccounts = 185_000)!!.leftMinor)

        // Three days late nothing was set aside for it any more, so the days that are left share it.
        val late = arrayOf(rent(LocalDate.of(2026, 9, 18)), rent(LocalDate.of(2026, 10, 18)), rent(LocalDate.of(2026, 11, 18)))
        assertEquals(50_000, left(*late)!!.leftMinor)
        val paidLate = left(*late, rent(today), onAccounts = 140_000)!!
        assertEquals(35_000, paidLate.shareMinor)
        assertEquals(35_000, paidLate.leftMinor)
    }

    @Test
    fun `a second payment soon after a regular one is the day's to pay`() {
        val before = arrayOf(
            rent(LocalDate.of(2026, 9, 18)), rent(LocalDate.of(2026, 10, 18)), rent(LocalDate.of(2026, 11, 18)), rent(LocalDate.of(2026, 12, 18)),
        )
        val more = left(*before, rent(today, 30_000), onAccounts = 170_000)!!
        assertEquals(0, more.billsMinor)
        assertEquals(20_000, more.leftMinor)
    }

    @Test
    fun `the budget keeps what regular payments still take before the month ends`() {
        // The rent of 28 December comes out of the budget, though the money until payday needn't cover it any more.
        val before = arrayOf(rent(LocalDate.of(2026, 9, 28)), rent(LocalDate.of(2026, 10, 28)), rent(LocalDate.of(2026, 11, 28)))
        val left = left(*before, monthly = 170_000)!!
        assertEquals(60_000, left.billsInBudgetMinor)
        assertEquals(0, left.safe!!.billsMinor)
        assertEquals(DaysMoney(110_000, 11), left.byBudget)
        assertEquals(10_000, left.leftMinor)
        // Paid early, today: the day still has the same.
        val paid = left(*before, rent(today), onAccounts = 140_000, monthly = 170_000)!!
        assertEquals(0, paid.billsInBudgetMinor)
        assertEquals(10_000, paid.leftMinor)
    }

    @Test
    fun `payments to make are set aside, and in no budget`() {
        val school = PlannedPayment(1, "School fees", 100_000, monthly = true, addedAt = LocalDate.of(2026, 12, 1).atStartOfDay())
        val morning = left(onAccounts = 300_000, monthly = 220_000, payments = listOf(school))!!
        assertEquals(DaysMoney(200_000, 4), morning.byMoney)
        assertEquals(20_000, morning.leftMinor)
        val fees = txn(today, 100_000, counterparty = "LAKESIDE SCHOOL", fee = 250)
        val paid = left(fees, lunch(4_000), onAccounts = 195_750, monthly = 220_000, payments = listOf(school))!!
        assertEquals(104_250, paid.spentMinor)
        assertEquals(100_250, paid.billsMinor)
        assertEquals(16_000, paid.leftMinor)
    }

    @Test
    fun `more than the day's share is over it, and the days after have less`() {
        val over = left(lunch(80_000), onAccounts = 120_000)!!
        assertEquals(50_000, over.shareMinor)
        assertEquals(-30_000, over.leftMinor)
        assertEquals(0f, over.part)
        assertEquals(40_000, over.fromTomorrowMinor)
        assertEquals(0, over.shortMinor)
    }

    @Test
    fun `with less than what must come out before payday nothing is left`() {
        val school = PlannedPayment(1, "School fees", 100_000, monthly = false, addedAt = LocalDate.of(2026, 12, 1).atStartOfDay())
        val short = left(lunch(5_000), onAccounts = 60_000, payments = listOf(school))!!
        assertEquals(40_000, short.shortMinor)
        assertEquals(0, short.shareMinor)
        assertEquals(-5_000, short.leftMinor)
        assertEquals(0f, short.part)
        assertEquals(0, short.fromTomorrowMinor)
    }

    @Test
    fun `a budget that is used up leaves nothing for today`() {
        val left = left(lunch(160_000, on = LocalDate.of(2026, 12, 7)), monthly = 150_000)!!
        assertTrue(left.goesByBudget)
        assertEquals(0, left.shareMinor)
        assertEquals(0, left.leftMinor)
        assertEquals(0, left.shortMinor)
        assertEquals(0, left.fromTomorrowMinor)
    }

    @Test
    fun `money that comes in is shared by all of the days, and what comes back from a shop by today`() {
        val gift = txn(today, 40_000, Template.MOMO_RECEIVED, "GRACE INGABIRE", Direction.CREDIT)
        assertEquals(60_000, left(gift, onAccounts = 240_000)!!.leftMinor)
        val refund = txn(
            today, 3_000, counterparty = "BLUE LAKE CAFE", direction = Direction.CREDIT, override = Categories.EATING_OUT.key, time = LocalTime.of(14, 0),
        )
        val some = left(lunch(12_000), refund, onAccounts = 191_000)!!
        assertEquals(9_000, some.spentMinor)
        assertEquals(41_000, some.leftMinor)
        // Of something from before today: today cost nothing, not less than that.
        val only = left(refund, onAccounts = 203_000)!!
        assertEquals(0, only.spentMinor)
        assertEquals(50_700, only.leftMinor)
    }

    @Test
    fun `what is paid from Binance is spent today, but not taken from the money until payday`() {
        val card = lunch(8_000, wallet = Wallet.BINANCE)
        val left = left(card, monthly = 900_000)!!
        assertEquals(DaysMoney(200_000, 4), left.byMoney)
        assertEquals(8_000, left.spentMinor)
        assertEquals(42_000, left.leftMinor)
    }

    @Test
    fun `money lent or moved to your own account isn't spent, only its fee is`() {
        val own = txn(today, 20_000, Template.MOMO_BANK_TRANSFER, "OWN ACCOUNT", override = Categories.TRANSFERS.key, fee = 100)
        val left = left(own, onAccounts = 199_900)!!
        assertEquals(100, left.spentMinor)
        assertEquals(49_900, left.leftMinor)
    }

    @Test
    fun `the last days before payday and of the month`() {
        val dayBefore = left(on = LocalDate.of(2026, 12, 24))!!
        assertEquals(200_000, dayBefore.leftMinor)
        assertNull(dayBefore.fromTomorrowMinor)
        // On the 31st the whole budget that is left is for today, unless the money has to last longer.
        val lastDay = LocalDate.of(2026, 12, 31)
        assertEquals(DaysMoney(150_000, 1), left(onAccounts = null, monthly = 150_000, on = lastDay)!!.byBudget)
        assertNull(left(onAccounts = null, monthly = 150_000, on = lastDay)!!.fromTomorrowMinor)
        val both = left(monthly = 150_000, on = lastDay)!!
        assertEquals(DaysMoney(200_000, 25), both.byMoney)
        assertEquals(8_000, both.leftMinor)
        assertEquals(8_300, both.fromTomorrowMinor)
    }
}
