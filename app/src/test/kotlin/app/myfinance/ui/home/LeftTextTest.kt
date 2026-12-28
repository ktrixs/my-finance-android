package app.myfinance.ui.home

import app.myfinance.insights.Analytics
import app.myfinance.insights.Budget
import app.myfinance.insights.BudgetMath
import app.myfinance.insights.DaysMoney
import app.myfinance.insights.LeftToday
import app.myfinance.insights.SafeToSpend
import app.myfinance.insights.SetAside
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

/** The words around today's figure. The figure itself is in core's LeftTodayTest. */
class LeftTextTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val safe = SafeToSpend(
        availableMinor = 1_200_000, payday = LocalDate.of(2027, 1, 18), paydayFromSalary = true, daysLeft = 28,
        payments = emptyList(), bills = emptyList(), savingMinor = 0,
    )
    private val budget = BudgetMath.status(Budget(null, 900_000, "RWF"), Analytics.month(emptyList(), YearMonth.from(today), "RWF", today))

    private fun left(perDay: Long, spent: Long = 0, bills: Long = 0, byBudget: Long? = null, safe: SafeToSpend? = this.safe) = LeftToday(
        byMoney = safe?.let { DaysMoney(perDay * 28, 28) },
        byBudget = byBudget?.let { DaysMoney(it * 11, 11) },
        spentMinor = spent, billsMinor = bills, safe = safe, budget = budget.takeIf { byBudget != null }, billsInBudgetMinor = 0, fromTomorrowMinor = null,
    )

    private fun words(left: LeftToday, hide: Boolean = false) = "${LeftText.figure(left)} ${LeftText.says(left)}: ${LeftText.under(left, today, hide)}"

    @Test
    fun `what is left of the day's share`() {
        assertEquals("17800 left today: 21,600 of 39,400 RWF spent", words(left(39_400, spent = 21_600)))
        assertEquals("39400 left today: Nothing spent yet", words(left(39_400)))
        assertEquals("0 left today: 39,400 of 39,400 RWF spent", words(left(39_400, spent = 39_400)))
        assertEquals("600 over today: 40,000 of 39,400 RWF spent", words(left(39_400, spent = 40_000)))
    }

    @Test
    fun `bills are told apart, as they take nothing from it`() {
        assertEquals("34900 left today: 4,500 of 39,400 RWF spent, besides 250,000 RWF for bills", words(left(39_400, spent = 254_500, bills = 250_000)))
        assertEquals("39400 left today: Only 250,000 RWF for bills so far", words(left(39_400, spent = 250_000, bills = 250_000)))
    }

    @Test
    fun `short comes before anything else`() {
        val short = safe.copy(bills = listOf(SetAside("Rent", 1_335_000)))
        assertEquals("135000 short: before payday on 18 Jan", words(left(0, spent = 5_000, safe = short)))
        assertEquals("135000 short: before the end of December", words(left(0, safe = short.copy(payday = LocalDate.of(2027, 1, 1), paydayFromSalary = false))))
    }

    @Test
    fun `nothing to share out says why`() {
        assertEquals("5000 over today: December's budget is used up", words(left(39_400, spent = 5_000, byBudget = 0)))
        assertEquals("0 left today: Nothing is left until payday on 18 Jan", words(left(0)))
    }

    @Test
    fun `hidden amounts are dots`() {
        assertEquals("17800 left today: ••• of ••• spent", words(left(39_400, spent = 21_600), hide = true))
        assertEquals("39400 left today: Only ••• for bills so far", words(left(39_400, spent = 250_000, bills = 250_000), hide = true))
    }
}
