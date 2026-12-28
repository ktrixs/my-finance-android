package app.myfinance.ui.home

import app.myfinance.insights.SafeToSpend
import app.myfinance.insights.SetAside
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SafeTextTest {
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
        assertEquals("until payday on 20 Jan (30 days)", SafeText.until(safe))
        val monthEnd = safe.copy(payday = LocalDate.of(2027, 1, 1), paydayFromSalary = false, daysLeft = 1)
        assertEquals("until the end of December (1 day)", SafeText.until(monthEnd))
    }

    @Test
    fun `a payment that comes again says about when`() {
        assertEquals("Tuition about 3 Jan", SafeText.named(SetAside("Tuition", 450_000, about = LocalDate.of(2027, 1, 3))))
        assertEquals("Loan", SafeText.named(SetAside("Loan", 350_000)))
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
