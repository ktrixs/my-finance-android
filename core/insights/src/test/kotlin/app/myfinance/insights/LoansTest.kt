package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class LoansTest {
    private val d = LocalDate.of(2026, 12, 1)

    private fun sent(day: Int, amount: Long, to: String, loan: Boolean = false, loanWith: String? = null) =
        txn(d.withDayOfMonth(day), amount, Template.MOMO_P2P_SENT, to, fee = 100, override = if (loan) "loans" else null, loanWith = loanWith)

    private fun received(day: Int, amount: Long, from: String, loan: Boolean = false) =
        txn(d.withDayOfMonth(day), amount, Template.MOMO_RECEIVED, from, Direction.CREDIT, override = if (loan) "loans" else null)

    @Test
    fun `money lent is not spending and the friend paying it back is matched, not income`() {
        val txns = categorize(
            sent(2, 20_000, "PATRICK NSHUTI", loan = true),
            sent(3, 5_000, "ALINE UWASE"),
            received(9, 12_000, "PATRICK NSHUTI"),
            received(15, 8_000, "PATRICK NSHUTI"),
        )
        val book = Loans.build(txns)
        val patrick = book.accounts.single()
        assertEquals("Patrick Nshuti", patrick.name)
        assertEquals(0L, patrick.balanceMinor)
        assertEquals(listOf(LoanStep.LENT, LoanStep.PAID_YOU_BACK, LoanStep.PAID_YOU_BACK), patrick.entries.map { it.step })
        assertEquals(listOf(20_000L, 8_000L, 0L), patrick.entries.map { it.balanceAfterMinor })
        assertEquals(CategorySource.LOAN, book.categorized[2].source)
        assertEquals(Categories.LOANS, book.categorized[3].category)

        val month = Analytics.month(book.categorized, YearMonth.of(2026, 12), "RWF", LocalDate.of(2026, 12, 20))
        // Only Aline's 5,000 and the two fees are spending; nothing is income.
        assertEquals(5_000L + 200L, month.spentMinor)
        assertEquals(0L, month.incomeMinor)
    }

    @Test
    fun `money from someone who owes you is left alone when it is more than the loan`() {
        val book = Loans.build(
            categorize(
                sent(2, 10_000, "PATRICK NSHUTI", loan = true),
                received(9, 50_000, "PATRICK NSHUTI"),
            ),
        )
        assertEquals(10_000L, book.owedToYou("RWF"))
        assertEquals(Categories.FROM_PEOPLE, book.categorized[1].category)
    }

    @Test
    fun `paying back a little extra for the fee closes the loan`() {
        val book = Loans.build(
            categorize(
                sent(2, 10_000, "GRACE INGABIRE", loan = true),
                received(5, 10_100, "GRACE INGABIRE"),
            ),
        )
        assertEquals(0L, book.accounts.single().balanceMinor)
    }

    @Test
    fun `money you borrowed is what you owe, and sending it back is matched`() {
        val book = Loans.build(
            categorize(
                received(4, 30_000, "ERIC MUGABO", loan = true),
                sent(10, 30_000, "ERIC MUGABO"),
            ),
        )
        val eric = book.accounts.single()
        assertEquals(listOf(LoanStep.BORROWED, LoanStep.YOU_PAID_BACK), eric.entries.map { it.step })
        assertEquals(0L, eric.balanceMinor)
        assertEquals(30_000L, book.entryFor(book.categorized[1].txn.id)!!.amountMinor)
    }

    @Test
    fun `a loan handed over in cash counts for the person you name, and their payment matches it`() {
        val cash = txn(d.withDayOfMonth(3), 40_000, Template.MOMO_CASH_OUT, "JEAN KALISA", fee = 700, override = "loans", loanWith = "Patrick Nshuti")
        val book = Loans.build(categorize(cash, received(12, 40_000, "PATRICK NSHUTI")))
        val account = book.accounts.single()
        assertEquals("n:PATRICK NSHUTI", account.key)
        assertEquals(0L, account.balanceMinor)
    }

    @Test
    fun `a payment you filed yourself is never re-filed as a repayment`() {
        val book = Loans.build(
            categorize(
                sent(2, 20_000, "PATRICK NSHUTI", loan = true),
                received(9, 5_000, "PATRICK NSHUTI").copy(categoryOverride = "gifts"),
            ),
        )
        assertEquals(20_000L, book.owedToYou("RWF"))
    }

    @Test
    fun `a settlement clears what is left, and open loans give their start date`() {
        val txns = categorize(
            sent(2, 20_000, "PATRICK NSHUTI", loan = true),
            received(9, 5_000, "PATRICK NSHUTI"),
            sent(14, 15_000, "ALINE UWASE", loan = true),
        )
        val settled = LoanSettlement(1, "n:PATRICK NSHUTI", "Patrick Nshuti", "RWF", 15_000, d.withDayOfMonth(20).atTime(LocalTime.NOON))
        val book = Loans.build(txns, listOf(settled))
        assertEquals(15_000L, book.owedToYou("RWF"))
        val patrick = book.accounts.first { it.key == "n:PATRICK NSHUTI" }
        assertEquals(LoanStep.SETTLED, patrick.entries.last().step)
        assertNull(patrick.since)
        assertEquals(listOf("Aline Uwase"), book.open.map { it.name })
        assertEquals(LocalDate.of(2026, 12, 14), book.open.single().since)
    }

    @Test
    fun `a rule for a person can make every payment with them a loan`() {
        val book = Loans.build(
            categorize(
                sent(2, 20_000, "PATRICK NSHUTI"),
                received(9, 15_000, "PATRICK NSHUTI"),
                rules = mapOf("n:PATRICK NSHUTI" to "loans"),
            ),
        )
        assertEquals(5_000L, book.owedToYou("RWF"))
        assertEquals(CategorySource.RULE, book.categorized[1].source)
    }

    @Test
    fun `without loans nothing changes`() {
        val txns = categorize(sent(2, 20_000, "PATRICK NSHUTI"), received(9, 15_000, "PATRICK NSHUTI"))
        val book = Loans.build(txns)
        assertEquals(txns, book.categorized)
        assertEquals(emptyList<LoanAccount>(), book.accounts)
        assertEquals(TxKind.INCOME, book.categorized[1].txn.kind)
    }
}
