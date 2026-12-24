package app.myfinance.ui.home

import app.myfinance.insights.SafeToSpend
import app.myfinance.insights.SetAside
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class SafeTextTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val safe = SafeToSpend(
        availableMinor = 2_462_060,
        payday = LocalDate.of(2027, 1, 20),
        paydayFromSalary = true,
        daysLeft = 30,
        payments = listOf(SetAside("Loan", 350_000), SetAside("Phone repair", 30_000)),
        bills = listOf(SetAside("Rent", 312_000)),
        savingMinor = 173_000,
    )

    @Test
    fun `the days run to payday, or to the end of the month without a salary`() {
        assertEquals("until payday on 20 Jan (30 days)", SafeText.until(safe, today))
        val monthEnd = safe.copy(payday = LocalDate.of(2027, 1, 1), paydayFromSalary = false, daysLeft = 1)
        assertEquals("until the end of December (1 day)", SafeText.until(monthEnd, LocalDate.of(2026, 12, 31)))
    }

    @Test
    fun `what is set aside first is listed, with dots when amounts are hidden`() {
        assertEquals(
            "Set aside first: 380,000 RWF of payments to make (Loan, Phone repair), 312,000 RWF of bills due and 173,000 RWF still to save.",
            SafeText.setAside(safe, hideAmounts = false),
        )
        assertEquals("Set aside first: ••• still to save.", SafeText.setAside(safe.copy(payments = emptyList(), bills = emptyList()), hideAmounts = true))
        assertNull(SafeText.setAside(safe.copy(payments = emptyList(), bills = emptyList(), savingMinor = 0), hideAmounts = false))
    }

    @Test
    fun `a payment that comes again says about when`() {
        val again = safe.copy(payments = listOf(SetAside("Tuition", 450_000, about = LocalDate.of(2027, 1, 3)), SetAside("Loan", 350_000)), bills = emptyList(), savingMinor = 0)
        assertEquals("Set aside first: 800,000 RWF of payments to make (Tuition about 3 Jan, Loan).", SafeText.setAside(again, hideAmounts = false))
    }

    @Test
    fun `what Binance pays is told apart from what is set aside`() {
        assertNull(SafeText.fromBinance(safe, hideAmounts = false))
        val tuition = SetAside("Tuition", 450_000, about = LocalDate.of(2027, 1, 3))
        val one = safe.copy(fromBinance = listOf(tuition))
        assertEquals(
            "Not set aside: 450,000 RWF for Tuition about 3 Jan. You last paid it from Binance, and that much is there.",
            SafeText.fromBinance(one, hideAmounts = false),
        )
        assertEquals("Not set aside: ••• for Tuition about 3 Jan. You last paid it from Binance, and that much is there.", SafeText.fromBinance(one, hideAmounts = true))
        val two = safe.copy(fromBinance = listOf(tuition, SetAside("Loan", 100_000)))
        assertEquals(
            "Not set aside: 450,000 RWF for Tuition about 3 Jan and 100,000 RWF for Loan. You last paid them from Binance, and that much is there.",
            SafeText.fromBinance(two, hideAmounts = false),
        )
    }
}
