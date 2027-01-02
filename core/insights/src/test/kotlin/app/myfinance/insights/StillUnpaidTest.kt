package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** When a payment to make is said to be unpaid. Names and amounts are made up. */
class StillUnpaidTest {
    private val added = LocalDate.of(2026, 10, 1).atStartOfDay()
    private val tuition = PlannedPayment(1, "Tuition", 450_000, monthly = true, addedAt = added)
    private val loan = PlannedPayment(2, "Bank loan", 350_000, monthly = true, addedAt = added)
    private val repair = PlannedPayment(3, "Phone repair", 30_000, monthly = false, addedAt = added)

    /** Paid on 25 November, so the next salary is expected on 25 December. */
    private val salary = FoundSalary(1_200_000, 1_200_000, LocalDate.of(2026, 11, 25), "ACME LTD")

    private fun day(day: Int) = LocalDate.of(2026, 12, day)

    private fun paid(on: LocalDate, amount: Long, what: PlannedPayment) = txn(on, amount, counterparty = "SUNRISE LTD", planned = what.id)

    private fun safe(today: LocalDate, vararg txns: Txn, salary: FoundSalary? = this.salary, payments: List<PlannedPayment> = listOf(tuition, loan, repair)) =
        SafeToSpendCalculator.compute(
            500_000, TestTxns.categorize(*txns), PlannedPayments.match(payments, TestTxns.categorize(*txns)), emptyList(), salary, 0, today,
        )

    private val tuitionOfDecember = paid(day(1), 450_000, tuition)

    @Test
    fun `a monthly payment nothing has paid is said from five days before payday`() {
        assertNull(StillUnpaid.of(safe(day(19), tuitionOfDecember), day(19)))
        val said = StillUnpaid.of(safe(day(20), tuitionOfDecember), day(20))!!
        // Not the repair: it has no month it belongs to.
        assertEquals(listOf(Unpaid(loan, 350_000)), said.payments)
        assertEquals(day(25), said.payday)
        assertEquals(5, said.daysLeft)
        assertTrue(said.near)
        assertTrue(said.paydayFromSalary)
    }

    @Test
    fun `one paid since payday is not said, and one paid in part is said with what is left`() {
        val all = arrayOf(tuitionOfDecember, paid(LocalDate.of(2026, 11, 26), 350_000, loan))
        assertNull(StillUnpaid.of(safe(day(24), *all), day(24)))

        val part = StillUnpaid.of(safe(day(24), tuitionOfDecember, paid(day(10), 200_000, loan)), day(24))!!
        assertEquals(listOf(Unpaid(loan, 150_000, lastPaid = day(10))), part.payments)
    }

    @Test
    fun `one you usually pay earlier in the month is late after three days`() {
        val november = paid(LocalDate.of(2026, 11, 5), 350_000, loan)
        fun on(day: Int) = StillUnpaid.of(safe(day(day), tuitionOfDecember, november), day(day))
        assertNull(on(5))
        assertNull(on(7))
        val late = on(8)!!
        assertEquals(listOf(Unpaid(loan, 350_000, lastPaid = LocalDate.of(2026, 11, 5), usuallyBy = day(5))), late.payments)
        assertFalse(late.near)
        // Nothing tells when the tuition is usually paid, so only payday does.
        val both = safe(day(8), november)
        assertEquals(listOf("Tuition", "Bank loan"), both.unpaid.map { it.payment.name })
        assertEquals(listOf("Bank loan"), StillUnpaid.of(both, day(8))!!.payments.map { it.payment.name })
    }

    @Test
    fun `one due again only after payday is not said`() {
        // Paid on 24 November, a day before the salary: the next one is due on 24 December.
        val dayBefore = paid(LocalDate.of(2026, 11, 24), 350_000, loan)
        assertNotNull(StillUnpaid.of(safe(day(21), tuitionOfDecember, dayBefore), day(21)))
        // The salary comes early, so the next one is due after the next payday.
        val early = salary.copy(lastDate = day(10))
        val loanOfDecember = paid(day(9), 350_000, loan)
        val beforePayday = LocalDate.of(2027, 1, 7)
        assertEquals(listOf("Bank loan"), StillUnpaid.of(safe(beforePayday, paid(day(12), 450_000, tuition), loanOfDecember, salary = early), beforePayday)!!.payments.map { it.payment.name })
        val paidLate = paid(day(9).plusDays(1), 350_000, loan)
        assertNull(StillUnpaid.of(safe(beforePayday, paid(day(12), 450_000, tuition), paidLate, salary = early), beforePayday))
    }

    @Test
    fun `a payment the app has a question about waits for your answer`() {
        val safe = safe(day(22))
        assertEquals(listOf(1L, 2L), StillUnpaid.of(safe, day(22))!!.payments.map { it.payment.id })
        assertEquals(listOf(2L), StillUnpaid.of(safe, day(22), asked = setOf(1))!!.payments.map { it.payment.id })
        assertNull(StillUnpaid.of(safe, day(22), asked = setOf(1, 2)))
    }

    @Test
    fun `not wanting to hear of one lasts until payday`() {
        val said = StillUnpaid.of(safe(day(22)), day(22))!!
        val quiet = setOf(said.key(said.payments.first()))
        assertEquals(listOf("Bank loan"), StillUnpaid.of(safe(day(24)), day(24), quiet = quiet)!!.payments.map { it.payment.name })
        // The next salary came on the 25th, and nothing was paid since.
        val january = LocalDate.of(2027, 1, 21)
        val next = safe(january, salary = salary.copy(lastDate = day(25)))
        assertEquals(listOf("Tuition", "Bank loan"), StillUnpaid.of(next, january, quiet = quiet)!!.payments.map { it.payment.name })
    }

    @Test
    fun `without a salary the month's end stands for payday`() {
        assertNull(StillUnpaid.of(safe(day(26), salary = null), day(26)))
        val said = StillUnpaid.of(safe(day(27), salary = null), day(27))!!
        assertEquals(LocalDate.of(2027, 1, 1), said.payday)
        assertFalse(said.paydayFromSalary)
    }

    @Test
    fun `nothing to say without payments to make or without a figure`() {
        assertNull(StillUnpaid.of(safe(day(24), payments = emptyList()), day(24)))
        assertNull(StillUnpaid.of(null, day(24)))
    }
}
