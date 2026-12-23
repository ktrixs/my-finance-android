package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate
import java.time.YearMonth

/** Your own transfers, people you lend to, and the fare guess. All names are made up. */
class PeopleAndGuessesTest {
    private val d = LocalDate.of(2026, 12, 1)
    private fun day(n: Int) = d.withDayOfMonth(n)

    private fun sent(n: Int, amount: Long, to: String) = txn(day(n), amount, Template.MOMO_P2P_SENT, to, fee = 100)
    private fun received(n: Int, amount: Long, from: String) =
        txn(day(n), amount, Template.MOMO_RECEIVED, from, direction = Direction.CREDIT)
    private fun imbank(n: Int, amount: Long, name: String, direction: Direction = Direction.DEBIT) = txn(
        day(n), amount, Template.IMBANK_EMAIL_ALERT, name, direction = direction, wallet = Wallet.IM_BANK,
        source = SourceChannel.EMAIL, description = if (direction == Direction.DEBIT) "MB EKASH TO $name PFZ" else "EKASH 32602282630 FROM $name",
    )

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(
        "SANDRINE UWERA, UWERA SANDRINE",
        "Sandrine Uwera, SANDRINE  UWERA",
        "UWERA S., Sandrine Uwera",
        "JEAN MUGISHA, JEAN MUGISHA PFZ",
        "Mugisha Jean, JEAN MUGISHA",
    )
    fun `the same person, however it's spelled`(a: String, b: String) {
        assertTrue(PersonNames.same(a, b))
        assertTrue(PersonNames.same(b, a))
    }

    @ParameterizedTest(name = "{0} != {1}")
    @CsvSource(
        "SANDRINE UWERA, SANDRINE MUKAMANA",
        "SANDRINE, SANDRINE UWERA",
        "S. U., SANDRINE UWERA",
        "PATRICK NSHUTI, PATRICK NSHUTIYIMANA",
        "JEAN, JEAN PAUL MUGISHA",
    )
    fun `different people`(a: String, b: String) {
        assertFalse(PersonNames.same(a, b))
    }

    @Test
    fun `I&M money to and from your own name is your own money moving, even if saved before you typed your name`() {
        val owner = CategorizerSettings(ownerNames = listOf("Mugisha Jean"))
        val txns = listOf(
            imbank(2, 50_000, "JEAN MUGISHA"),
            received(2, 50_000, "JEAN MUGISHA"),
            imbank(5, 20_000, "JEAN MUGISHA", Direction.CREDIT),
            imbank(6, 12_000, "ANGEL RUSARO"),
        )
        val withName = categorize(*txns.toTypedArray(), settings = owner)
        assertEquals(listOf(Categories.TRANSFERS, Categories.TRANSFERS, Categories.TRANSFERS, Categories.SENT_PEOPLE), withName.map { it.category })
        val month = Analytics.month(withName, YearMonth.of(2026, 12), "RWF", day(31))
        assertEquals(12_000, month.spentMinor)
        assertEquals(0, month.incomeMinor)

        val withoutName = categorize(*txns.toTypedArray())
        assertEquals(Categories.SENT_PEOPLE, withoutName[0].category)
        assertEquals(Categories.FROM_PEOPLE, withoutName[1].category)
    }

    @Test
    fun `everything to and from someone you lend to is a loan, however MoMo and I&M spell them`() {
        val rules = mapOf(PersonNames.ruleKey("Sandrine Uwera") to Categories.LOANS.key)
        val c = categorize(
            sent(2, 20_000, "SANDRINE UWERA"),
            imbank(4, 30_000, "UWERA SANDRINE"),
            received(9, 25_000, "Uwera S."),
            sent(10, 6_000, "GRACE INGABIRE"),
            rules = rules,
        )
        assertEquals(listOf(Categories.LOANS, Categories.LOANS, Categories.LOANS, Categories.SENT_PEOPLE), c.map { it.category })
        assertEquals(CategorySource.RULE, c[0].source)
        val book = Loans.build(c)
        val sandrine = book.accounts.single()
        assertEquals("Sandrine Uwera", sandrine.name)
        assertEquals(25_000, sandrine.balanceMinor)
        assertEquals(listOf(LoanStep.LENT, LoanStep.LENT, LoanStep.PAID_YOU_BACK), sandrine.entries.map { it.step })
    }

    @Test
    fun `a rule for one spelling, or your pick, beats the person rule`() {
        val rules = mapOf(PersonNames.ruleKey("Sandrine Uwera") to Categories.LOANS.key, "n:SANDRINE UWERA" to Categories.GIFTS.key)
        val c = categorize(
            sent(2, 20_000, "SANDRINE UWERA"),
            sent(3, 8_000, "UWERA SANDRINE"),
            txn(day(4), 9_000, Template.MOMO_P2P_SENT, "UWERA SANDRINE", override = Categories.HEALTH.key),
            rules = rules,
        )
        assertEquals(listOf(Categories.GIFTS, Categories.LOANS, Categories.HEALTH), c.map { it.category })
    }

    @Test
    fun `a repayment spelled differently still closes the loan`() {
        val c = categorize(
            txn(day(2), 20_000, Template.MOMO_P2P_SENT, "OLIVIER MANZI", fee = 100, override = Categories.LOANS.key),
            received(12, 20_000, "Manzi O."),
        )
        val book = Loans.build(c)
        assertEquals(Categories.LOANS, book.categorized[1].category)
        assertEquals(CategorySource.LOAN, book.categorized[1].source)
        assertEquals(0, book.accounts.single().balanceMinor)
    }

    @Test
    fun `small payments to people are guessed to be transport fares`() {
        val c = categorize(
            sent(1, 1_500, "JEAN BOSCO NIYONZIMA"),
            sent(2, 500, "ERIC HABIMANA"),
            sent(3, 3_000, "OLIVIER MANZI"),
            sent(4, 400, "DIANE UMUTONI"),
            sent(5, 3_500, "SAMUEL GATETE"),
            txn(day(6), 1_500, Template.MOMO_MERCHANT_PAYMENT, "ZEBRA TRADING LTD"),
        )
        assertEquals(
            listOf(Categories.TRANSPORT, Categories.TRANSPORT, Categories.TRANSPORT, Categories.SENT_PEOPLE, Categories.SENT_PEOPLE, Categories.OTHER),
            c.map { it.category },
        )
        assertEquals(CategorySource.GUESS, c[0].source)
        assertEquals(CategorySource.AUTO, c[3].source)
        assertEquals(CategorySource.UNSORTED, c[5].source)
    }

    @Test
    fun `friends are not moto riders`() {
        val c = categorize(
            received(1, 10_000, "ALINE UWASE"),
            sent(2, 2_000, "Aline Uwase"),
            sent(3, 25_000, "PATRICK NSHUTI"),
            sent(4, 2_500, "PATRICK NSHUTI"),
            sent(5, 2_000, "JEAN BOSCO NIYONZIMA"),
        )
        assertEquals(Categories.SENT_PEOPLE, c[1].category)
        assertEquals(Categories.SENT_PEOPLE, c[3].category)
        assertEquals(Categories.TRANSPORT, c[4].category)
    }

    @Test
    fun `the fare range can change or the guess can be off`() {
        val narrow = categorize(sent(1, 2_500, "JEAN BOSCO NIYONZIMA"), settings = CategorizerSettings(fareRangeMinor = 500L..2_000L))
        assertEquals(Categories.SENT_PEOPLE, narrow.single().category)
        val off = categorize(sent(1, 1_500, "JEAN BOSCO NIYONZIMA"), settings = CategorizerSettings(fareRangeMinor = null))
        assertEquals(Categories.SENT_PEOPLE, off.single().category)
    }

    @Test
    fun `someone you lend to or your own name is never a fare, and your rule beats the guess`() {
        val c = categorize(
            sent(1, 2_000, "SANDRINE UWERA"),
            sent(2, 2_000, "JEAN MUGISHA"),
            sent(3, 2_000, "ERIC HABIMANA"),
            rules = mapOf(PersonNames.ruleKey("Sandrine Uwera") to Categories.LOANS.key, "n:ERIC HABIMANA" to Categories.GIFTS.key),
            settings = CategorizerSettings(ownerNames = listOf("Jean Mugisha")),
        )
        assertEquals(Categories.LOANS, c[0].category)
        assertEquals(Categories.TRANSFERS, c[1].category)
        assertEquals(Categories.GIFTS, c[2].category)
    }

    @Test
    fun `a guessed fare counts as transport spending`() {
        val c = categorize(sent(1, 1_500, "JEAN BOSCO NIYONZIMA"), sent(2, 2_000, "OLIVIER MANZI"))
        val month = Analytics.month(c, YearMonth.of(2026, 12), "RWF", day(31))
        val transport = month.categories.single { it.category == Categories.TRANSPORT }
        assertEquals(3_500, transport.amountMinor)
        assertEquals(3_700, month.spentMinor)
        assertTrue(c.all { it.txn.kind == TxKind.EXPENSE })
    }

    @Test
    fun `money sent to a person at Airtel is not airtime`() {
        fun atAirtel(n: Int, amount: Long, to: String) =
            txn(day(n), amount, Template.MOMO_BANK_TRANSFER, to, fee = 20).copy(counterpartyBank = "AIRTEL")
        val c = categorize(
            atAirtel(1, 20_000, "SANDRINE UWERA"),
            atAirtel(2, 1_500, "JEAN BOSCO NIYONZIMA"),
            atAirtel(3, 1_500, "SANDRINE UWERA"),
            atAirtel(4, 1_500, "JEAN MUGISHA"),
            txn(day(5), 1_000, Template.MOMO_BILL_PAYMENT, "AIRTEL Airtime"),
            settings = CategorizerSettings(ownerNames = listOf("Mugisha Jean")),
        )
        assertEquals(
            listOf(Categories.SENT_PEOPLE, Categories.TRANSPORT, Categories.SENT_PEOPLE, Categories.SENT_PEOPLE, Categories.AIRTIME_DATA),
            c.map { it.category },
        )
        assertEquals(CategorySource.GUESS, c[1].source, "a small payment to a stranger is a moto fare, whatever their network")
    }

    @Test
    fun `the quick lookup finds exactly the people a name-by-name comparison finds`() {
        val names = listOf(
            "SANDRINE UWERA", "UWERA S.", "Uwera Sandrine", "OLIVIER MANZI", "Manzi O.", "JEAN MUGISHA",
            "JEAN BOSCO NIYONZIMA", "NIYONZIMA J. BOSCO", "PATRICK NSHUTIYIMANA", "P NSHUTIYIMANA", "SANDRINE",
            "UWERA", "JEAN", "A", "B C", "Éric Habimana", "ERIC HABIMANA", "CLAUDE 0788123456 MUHIRE",
        )
        for (i in names.indices) {
            val others = names.filterIndexed { j, _ -> j != i }
            val index = PersonIndex(others)
            for (query in names + listOf("NOBODY HERE", "", "MUHIRE CLAUDE", "S UWERA")) {
                assertEquals(others.any { PersonNames.same(it, query) }, index.contains(query), "\"$query\" among names without \"${names[i]}\"")
            }
        }
    }
}
