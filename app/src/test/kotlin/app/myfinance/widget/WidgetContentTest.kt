package app.myfinance.widget

import app.myfinance.insights.Analytics
import app.myfinance.insights.LeftToday
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.SafeToSpend
import app.myfinance.insights.SetAside
import app.myfinance.ui.home.HomeUiState
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetContentTest {
    private val now = LocalDateTime.of(2026, 12, 21, 21, 49)
    private val safe = SafeToSpend(
        availableMinor = 2_462_060,
        payday = LocalDate.of(2027, 1, 20),
        paydayFromSalary = true,
        daysLeft = 30,
        payments = listOf(SetAside("Loan", 350_000)),
        bills = listOf(SetAside("Rent", 312_000)),
        savingMinor = 173_000,
    )
    private val summary = Analytics.month(emptyList(), YearMonth.of(2026, 12), "RWF", now.toLocalDate())
        .copy(spentMinor = 1_091_870, previousSpentSameDayMinor = 500_000)

    /** What is left of today with [safe] on the accounts, once [spent] is gone. */
    private fun left(safe: SafeToSpend, spent: Long = 0) =
        LeftToday.of(emptyList(), PlannedPayments.match(emptyList(), emptyList()), emptyList(), safe, budget = null, now.toLocalDate())!!.copy(spentMinor = spent)

    private val home = HomeUiState(loading = false, totalMinor = 2_883_883, left = left(safe, spent = 40_650), summary = summary)

    @Test
    fun `the widget shows what is left today, the total, and the month's spending`() {
        val content = WidgetContent.from(home, hideAmounts = false, now)
        assertEquals("21:49", content.time)
        assertEquals("13,550", content.today)
        assertEquals("RWF left today", content.todaySays)
        assertEquals("a quarter of 54,200", 6, content.sunLit)
        assertEquals("2,883,883 RWF", content.total)
        assertEquals("Spent in December", content.spentLabel)
        assertEquals("1,091,870 RWF", content.spentValue)
        assertEquals("118% more than Nov", content.spentNote)
    }

    @Test
    fun `a day that cost too much says by how much, and its sun is out`() {
        val over = WidgetContent.from(home.copy(left = left(safe, spent = 60_000)), hideAmounts = false, now)
        assertEquals("5,800", over.today)
        assertEquals("RWF over today", over.todaySays)
        assertEquals(0, over.sunLit)
    }

    @Test
    fun `hidden amounts are dots, and being short says before when`() {
        val hidden = WidgetContent.from(home, hideAmounts = true, now)
        assertEquals("••••••", hidden.today)
        assertEquals("RWF left today", hidden.todaySays)
        assertEquals("••••••", hidden.total)
        assertEquals("••••••", hidden.spentValue)
        assertEquals("So far", hidden.spentNote)

        val short = WidgetContent.from(home.copy(left = left(safe.copy(availableMinor = 700_000))), hideAmounts = false, now)
        assertEquals("135,000", short.today)
        assertEquals("RWF short before payday", short.todaySays)
        assertEquals(0, short.sunLit)
        val monthEnd = safe.copy(availableMinor = 700_000, payday = LocalDate.of(2027, 1, 1), paydayFromSalary = false, daysLeft = 11)
        assertEquals("RWF short this month", WidgetContent.from(home.copy(left = left(monthEnd)), hideAmounts = false, now).todaySays)
    }

    @Test
    fun `before any balance the widget says what it needs`() {
        val empty = WidgetContent.from(HomeUiState(loading = false), hideAmounts = false, now)
        assertEquals("—", empty.today)
        assertEquals("Needs a MoMo or I&M balance", empty.todaySays)
        assertEquals(0, empty.sunLit)
        assertEquals("—", empty.total)
        assertEquals("No balance yet", empty.totalNote)
        assertEquals("—", empty.spentValue)
    }
}
