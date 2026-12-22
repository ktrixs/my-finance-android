package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/** Payments to make (school fees, a loan) and the transactions that pay them. Names and amounts are made up. */
class PlannedPaymentsTest {
    private val december = YearMonth.of(2026, 12)
    private val january = YearMonth.of(2027, 1)
    private val addedAt = LocalDateTime.of(2026, 12, 21, 15, 0)
    private val fees = PlannedPayment(1, "School fees", 450_000, monthly = false, addedAt = addedAt)
    private val loan = PlannedPayment(2, "Loan", 350_000, monthly = true, addedAt = addedAt)

    @Test
    fun `a one-off is paid by the first payment of its amount after you add it`() {
        val before = txn(LocalDate.of(2026, 12, 3), 450_000, counterparty = "SAMPLE SHOP")
        val paid = txn(LocalDate.of(2027, 1, 5), 450_000, counterparty = "LAKESIDE STARS SCHOOL")
        val again = txn(LocalDate.of(2027, 1, 9), 450_000, counterparty = "LAKESIDE STARS SCHOOL")
        val book = PlannedPayments.match(listOf(fees), categorize(before, paid, again))

        assertEquals(mapOf(paid.id to fees.id), book.links)
        assertEquals(fees, book.paymentFor(paid.id))
        assertFalse(book.linkedByYou(paid.id))
        // Set aside in December, paid in January, and gone from February's plan.
        val dec = book.forMonth(december).single()
        assertEquals(450_000, dec.dueMinor)
        assertFalse(dec.paid)
        val jan = book.forMonth(january).single()
        assertTrue(jan.paid)
        assertEquals(LocalDate.of(2027, 1, 5), jan.lastPaid)
        assertEquals(listOf(paid.id), jan.txIds)
        assertTrue(book.forMonth(YearMonth.of(2027, 2)).isEmpty())
        // Nothing before the month you added it.
        assertTrue(book.forMonth(YearMonth.of(2026, 11)).isEmpty())
    }

    @Test
    fun `money moving between your own accounts is never a payment to make`() {
        val own = txn(LocalDate.of(2026, 12, 22), 450_000, template = Template.IMBANK_EMAIL_ALERT, kind = TxKind.INTERNAL_TRANSFER)
        val saved = txn(LocalDate.of(2026, 12, 23), 450_000, override = "savings")
        val paid = txn(LocalDate.of(2026, 12, 24), 450_000, counterparty = "LAKESIDE STARS SCHOOL")
        val book = PlannedPayments.match(listOf(fees), categorize(own, saved, paid))
        assertEquals(mapOf(paid.id to fees.id), book.links)
    }

    @Test
    fun `a monthly payment takes the first payment of its amount in each month, from the month you add it`() {
        // Paid on the 5th, before it was added on the 21st: still this month's payment.
        val dec = txn(LocalDate.of(2026, 12, 5), 350_000, counterparty = "SAMPLE LENDER")
        val decAgain = txn(LocalDate.of(2026, 12, 28), 350_000, counterparty = "SAMPLE SHOP")
        val jan = txn(LocalDate.of(2027, 1, 4), 350_000, counterparty = "SAMPLE LENDER")
        val nov = txn(LocalDate.of(2026, 11, 5), 350_000, counterparty = "SAMPLE LENDER")
        val book = PlannedPayments.match(listOf(loan), categorize(nov, dec, decAgain, jan))

        assertEquals(mapOf(dec.id to loan.id, jan.id to loan.id), book.links)
        assertTrue(book.forMonth(december).single().paid)
        assertEquals(350_000, book.forMonth(january).single().paidMinor)
        // February: due again, nothing paid yet.
        val feb = book.forMonth(YearMonth.of(2027, 2)).single()
        assertEquals(350_000, feb.dueMinor)
        assertEquals(0, feb.paidMinor)
        assertNull(feb.lastPaid)
    }

    @Test
    fun `your answers come first`() {
        // You said the first one isn't it, so the next payment of the amount is.
        val notIt = txn(LocalDate.of(2026, 12, 22), 450_000, planned = PlannedPayments.NONE)
        val it = txn(LocalDate.of(2026, 12, 26), 450_000)
        var book = PlannedPayments.match(listOf(fees), categorize(notIt, it))
        assertEquals(mapOf(it.id to fees.id), book.links)

        // Paid in two parts that you linked yourself: nothing is matched by amount, and what's left carries over.
        val part1 = txn(LocalDate.of(2026, 12, 22), 200_000, planned = fees.id)
        val whole = txn(LocalDate.of(2026, 12, 23), 450_000)
        val part2 = txn(LocalDate.of(2027, 1, 6), 250_000, planned = fees.id)
        book = PlannedPayments.match(listOf(fees), categorize(part1, whole, part2))
        assertEquals(mapOf(part1.id to fees.id, part2.id to fees.id), book.links)
        assertTrue(book.linkedByYou(part1.id))
        val dec = book.forMonth(december).single()
        assertEquals(200_000, dec.paidMinor)
        assertEquals(250_000, dec.leftMinor)
        val jan = book.forMonth(january).single()
        assertEquals(250_000, jan.dueMinor)
        assertTrue(jan.paid)

        // A link to a payment that no longer exists is ignored.
        book = PlannedPayments.match(listOf(loan), categorize(txn(LocalDate.of(2026, 12, 22), 450_000, planned = 99)))
        assertTrue(book.links.isEmpty())
    }

    @Test
    fun `two payments of the same amount take different transactions`() {
        val rent = PlannedPayment(3, "Rent for the shop", 350_000, monthly = false, addedAt = addedAt)
        val first = txn(LocalDate.of(2026, 12, 22), 350_000)
        val second = txn(LocalDate.of(2026, 12, 23), 350_000)
        val book = PlannedPayments.match(listOf(loan, rent), categorize(first, second))
        assertEquals(mapOf(first.id to loan.id, second.id to rent.id), book.links)
    }

    @Test
    fun `payments to make come off the salary with the saving, and the rest is shared out`() {
        val usual = mapOf(Categories.HOME_RENT to 150_000L, Categories.GROCERIES to 80_000L, Categories.EATING_OUT to 60_000L)
        val plan = SalaryPlanner.plan(1_500_000, 10, usual, monthsOfHistory = 3, paymentsMinor = 800_000)
        assertEquals(150_000, plan.saveMinor)
        assertEquals(800_000, plan.paymentsMinor)
        assertEquals(550_000, plan.spendMinor)
        assertEquals(PlanFit.FITS, plan.fit)
        assertEquals(0, plan.shortMinor)

        // 865,000 can't cover 800,000 of payments and 20% saved.
        val short = SalaryPlanner.plan(865_000, 20, usual, monthsOfHistory = 3, paymentsMinor = 800_000)
        assertEquals(PlanFit.SHORT, short.fit)
        assertEquals(0, short.spendMinor)
        assertEquals(108_000, short.shortMinor)
        assertTrue(short.lines.isEmpty())

        // Without saving it fits, tightly.
        val tight = SalaryPlanner.plan(865_000, 0, usual, monthsOfHistory = 3, paymentsMinor = 800_000)
        assertEquals(65_000, tight.spendMinor)
        assertEquals(PlanFit.TIGHT, tight.fit)
        assertEquals(0, tight.flexibleMinor)
        assertTrue(tight.plannedMinor <= tight.spendMinor)
    }
}
