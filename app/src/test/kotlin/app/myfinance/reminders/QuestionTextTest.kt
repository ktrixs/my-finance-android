package app.myfinance.reminders

import app.myfinance.insights.Categories
import app.myfinance.insights.DaysMoney
import app.myfinance.insights.LeftToday
import app.myfinance.insights.SafeToSpend
import app.myfinance.insights.SetAside
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.components.JustFiled
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** The words of the notification that asks what a payment was for, on the made-up half year. */
class QuestionTextTest {
    private val data = SampleData
    private val row = data.ledger.rows.first { it.unsorted }
    private val today = data.today
    private val safe = SafeToSpend(
        availableMinor = 1_200_000, payday = LocalDate.of(2027, 1, 18), paydayFromSalary = true, daysLeft = 28,
        payments = emptyList(), bills = emptyList(), savingMinor = 0,
    )

    private fun left(perDay: Long, spent: Long, safe: SafeToSpend = this.safe) = LeftToday(
        byMoney = DaysMoney(perDay * 28, 28), byBudget = null, spentMinor = spent, billsMinor = 0, safe = safe, budget = null,
        billsInBudgetMinor = 0, fromTomorrowMinor = null,
    )

    @Test
    fun `it says what was paid, and what today has left`() {
        assertEquals("10,000 RWF to Kamaliza Trading", QuestionText.paid(row, "Kamaliza Trading", hideAmounts = false))
        assertEquals("You paid 10,000 RWF", QuestionText.paid(row, null, hideAmounts = false))
        assertEquals("What was it for? 17,800 RWF left today.", QuestionText.asked(left(39_400, spent = 21_600), today, hideAmounts = false))
        assertEquals("What was it for? 1,200 RWF over today.", QuestionText.asked(left(39_400, spent = 40_600), today, hideAmounts = false))
        assertEquals("What was it for?", QuestionText.asked(null, today, hideAmounts = false))
    }

    @Test
    fun `short before payday it says that instead`() {
        val short = safe.copy(bills = listOf(SetAside("Rent", 1_241_000)))
        assertEquals("What was it for? 41,000 RWF short before payday on 18 Jan.", QuestionText.asked(left(0, spent = 5_000, short), today, hideAmounts = false))
    }

    @Test
    fun `hidden amounts are left out`() {
        assertEquals("You paid Kamaliza Trading", QuestionText.paid(row, "Kamaliza Trading", hideAmounts = true))
        assertEquals("You made a payment", QuestionText.paid(row, null, hideAmounts = true))
        assertEquals("What was it for?", QuestionText.asked(left(39_400, spent = 21_600), today, hideAmounts = true))
    }

    @Test
    fun `the answer says what went along`() {
        fun too(others: Int, everyTime: Boolean = true, payee: String? = "Inzozi Ltd") =
            QuestionText.too(JustFiled(1, Categories.GROCERIES, everyTime, others = others), payee)
        assertEquals("Filed under Groceries", QuestionText.filed(Categories.GROCERIES))
        assertEquals("The 22 other payments to Inzozi Ltd too.", too(22))
        assertEquals("The other payment to Inzozi Ltd too.", too(1))
        assertEquals("What you pay Inzozi Ltd from now on goes there too.", too(0))
        assertEquals("Only this payment.", too(0, everyTime = false, payee = null))
    }
}
