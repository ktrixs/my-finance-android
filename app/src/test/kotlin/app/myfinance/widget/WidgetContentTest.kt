package app.myfinance.widget

import app.myfinance.insights.Analytics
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
    private val home = HomeUiState(loading = false, totalMinor = 2_883_883, safe = safe, summary = summary)

    @Test
    fun `the widget shows the total, what is safe a day until payday, and the month's spending`() {
        val content = WidgetContent.from(home, hideAmounts = false, now)
        assertEquals("21:49", content.time)
        assertEquals("2,883,883 RWF", content.total)
        assertEquals("Safe to spend", content.safeLabel)
        assertEquals("54,200 RWF", content.safeValue)
        assertEquals("a day to 20 Jan", content.safeNote)
        assertEquals("54,200 RWF a day", content.smallNote)
        assertEquals("Safe to spend a day", content.safeLabelAlone)
        assertEquals("Spent in December", content.spentLabel)
        assertEquals("1,091,870 RWF", content.spentValue)
        assertEquals("118% more than Nov", content.spentNote)
    }

    @Test
    fun `without a salary the days run to the end of the month`() {
        val monthEnd = safe.copy(payday = LocalDate.of(2027, 1, 1), paydayFromSalary = false, daysLeft = 11)
        assertEquals("a day to 31 Dec", WidgetContent.from(home.copy(safe = monthEnd), hideAmounts = false, now).safeNote)
    }

    @Test
    fun `hidden amounts are dots, and being short says by when`() {
        val hidden = WidgetContent.from(home, hideAmounts = true, now)
        assertEquals("••••••", hidden.total)
        assertEquals("••••••", hidden.safeValue)
        assertEquals("••••••", hidden.spentValue)
        assertEquals("So far", hidden.spentNote)

        val short = WidgetContent.from(home.copy(safe = safe.copy(availableMinor = 700_000)), hideAmounts = false, now)
        assertEquals("Short before payday", short.safeLabel)
        assertEquals("135,000 RWF", short.safeValue)
        assertEquals("by 20 Jan", short.safeNote)
        assertEquals("Short before payday", short.safeLabelAlone)
        assertEquals("Short by 135,000 RWF", short.smallNote)
    }

    @Test
    fun `before any balance the widget says what it needs`() {
        val empty = WidgetContent.from(HomeUiState(loading = false), hideAmounts = false, now)
        assertEquals("—", empty.total)
        assertEquals("—", empty.safeValue)
        assertEquals("Needs a MoMo or I&M balance", empty.safeNote)
        assertEquals("Needs a MoMo or I&M balance", empty.smallNote)
        assertEquals("—", empty.spentValue)
    }
}
