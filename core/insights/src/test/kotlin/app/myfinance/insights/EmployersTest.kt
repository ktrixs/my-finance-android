package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** Money from the company that pays your salary, by whichever way it comes. Names and amounts are made up. */
class EmployersTest {
    private val day = LocalDate.of(2026, 12, 15)

    private fun bank(amount: Long, from: String, description: String, on: LocalDate = day, override: String? = null) = txn(
        on, amount, Template.IMBANK_EMAIL_ALERT, from, Direction.CREDIT, description = description, wallet = Wallet.IM_BANK,
        source = SourceChannel.EMAIL, override = override,
    )

    private fun payroll(amount: Long = 900_000, on: LocalDate = day) = bank(amount, "ACME LTD", "260831 Payroll August 2026/ACME LTD", on)

    private fun eKash(amount: Long, from: String) = bank(amount, from, "EKASH FTCM26335AB1CD2EF FROM $from", day.minusDays(10))

    private fun toMoMo(amount: Long, from: String) = txn(day.minusDays(3), amount, Template.MOMO_RECEIVED, from, Direction.CREDIT)

    private fun categories(vararg txns: Txn) = categorize(*txns).map { it.category }

    @Test
    fun `a salary paid by eKash is a salary too`() {
        assertEquals(listOf(Categories.SALARY, Categories.SALARY), categories(payroll(), eKash(900_000, "ACME LTD")))
    }

    @Test
    fun `smaller money from the employer is from work, not from a person`() {
        assertEquals(
            listOf(Categories.OTHER_INCOME, Categories.OTHER_INCOME, Categories.SALARY),
            categories(toMoMo(41_000, "ACME Ltd"), toMoMo(26_000, "Acme Limited"), payroll()),
        )
    }

    @Test
    fun `other companies and people stay who they are`() {
        assertEquals(
            listOf(Categories.FROM_PEOPLE, Categories.FROM_PEOPLE, Categories.SALARY),
            categories(toMoMo(900_000, "ALINE UWASE"), eKash(900_000, "ACME FOODS LTD"), payroll()),
        )
    }

    @Test
    fun `without a payroll alert nothing tells who the employer is`() {
        assertEquals(listOf(Categories.FROM_PEOPLE), categories(eKash(900_000, "ACME LTD")))
        // An alert you filed somewhere else yourself says nothing about a salary either.
        val filed = bank(900_000, "ACME LTD", "Payroll/ACME LTD", override = Categories.REFUNDS.key)
        assertEquals(listOf(Categories.REFUNDS, Categories.FROM_PEOPLE), categories(filed, eKash(900_000, "ACME LTD")))
    }

    @Test
    fun `your own rule for the employer still wins`() {
        val sent = toMoMo(41_000, "ACME LTD")
        val c = categorize(sent, payroll(), rules = mapOf(MatchKeys.of(sent)!! to Categories.REFUNDS.key))
        assertEquals(Categories.REFUNDS, c[0].category)
    }

    @Test
    fun `the plan's salary is one salary, even in a month with several`() {
        val all = categorize(
            payroll(on = LocalDate.of(2026, 10, 27)),
            payroll(on = LocalDate.of(2026, 12, 3)),
            payroll(on = LocalDate.of(2026, 12, 4)),
            payroll(on = day),
        )
        assertEquals(900_000L, SalaryPlanner.findSalary(all, LocalDate.of(2026, 12, 24))?.monthlyMinor)
    }
}
