package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/**
 * Your own money moving between I&M and MoMo is neither spending nor income, however either side words
 * it. You are Jean Mugisha here; every name is made up.
 */
class OwnTransfersTest {
    private val day = LocalDate.of(2026, 12, 22)
    private val you = CategorizerSettings(ownerNames = listOf("Jean Mugisha", "MUGISHA JEAN"))

    private fun at(hour: Int, minute: Int): LocalTime = LocalTime.of(hour, minute)

    /** An eKash transfer out of I&M. [to] is the name and the words after it; I&M's code comes last. */
    private fun fromBank(amount: Long, to: String?, time: LocalTime = at(13, 23)) = txn(
        day, amount, Template.IMBANK_EMAIL_ALERT, to, wallet = Wallet.IM_BANK, source = SourceChannel.EMAIL, time = time,
        description = to?.let { "MB EKASH TO $it PFZ" },
    )

    /** An I&M alert in any other words. */
    private fun bankLine(words: String, amount: Long = 50_000, direction: Direction = Direction.DEBIT) = txn(
        day, amount, Template.IMBANK_EMAIL_ALERT, words, direction = direction, wallet = Wallet.IM_BANK,
        source = SourceChannel.EMAIL, description = words,
    )

    /** Money that MoMo says came from an I&M account in [name]'s name. */
    private fun toMoMo(amount: Long, name: String = "JEAN MUGISHA", time: LocalTime = at(13, 24)) = txn(
        day, amount, Template.MOMO_RECEIVED_WITH_SENDER_INFO, name, direction = Direction.CREDIT, time = time,
    ).copy(counterpartyBank = "IMBANK")

    private fun categories(vararg txns: Txn, rules: Map<String, String> = emptyMap(), settings: CategorizerSettings = you) =
        categorize(*txns, rules = rules, settings = settings).map { it.category }

    // Your name, with more words after it

    @Test
    fun `moving 50,000 to your MoMo adds nothing to what a day cost`() {
        val rules = mapOf("n:SAMUEL GATETE" to Categories.ENTERTAINMENT.key)
        val all = categorize(
            txn(day, 1_500, Template.MOMO_MERCHANT_PAYMENT, "ZEBRA MOTORS LTD", time = at(21, 5)),
            fromBank(32_000, "SAMUEL GATETE", at(17, 29)),
            txn(day, 15_000, Template.MOMO_RECEIVED, "ALINE UWASE", direction = Direction.CREDIT, time = at(17, 28)),
            txn(day, 8_000, Template.MOMO_MERCHANT_PAYMENT, "KIVU NIGHT CLUB", time = at(14, 42)),
            txn(day, 1_500, Template.MOMO_P2P_SENT, "ERIC HABIMANA", time = at(13, 24)),
            toMoMo(50_000),
            fromBank(50_000, "JEAN MUGISHA MOMO TOP UP"),
            rules = rules,
            settings = you,
        )
        assertEquals(Categories.TRANSFERS, all[5].category)
        assertEquals(Categories.TRANSFERS, all[6].category)
        assertEquals(CategorySource.AUTO, all[6].source)
        val month = Analytics.month(all, YearMonth.from(day), "RWF", day)
        assertEquals(43_000, month.spentMinor)
        assertEquals(43_000, month.dailySpent[day.dayOfMonth - 1])
        assertEquals(15_000, month.incomeMinor)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "JEAN MUGISHA", "JEAN MUGISHA MOMO", "JEAN MUGISHA MOMO PAY", "JEAN MUGISHA MOMO WALLET TOP UP",
            "Mugisha Jean, momo - cash for the week", "JEAN MUGISHA 0780000000 MOMO TRANSFER", "JEAN MUGISHA FOOD AND MOTO",
        ],
    )
    fun `an eKash transfer that names you went to your MoMo, whatever follows your name`(to: String) {
        assertEquals(listOf(Categories.TRANSFERS), categories(fromBank(50_000, to)))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "JEAN BOSCO MUGISHA NDOLI", "JEAN PAUL NDOLI MOMO", "ALICE MUGISHA MOMO PAY", "JEAN MOMO TOP UP", "MUGISHA MOMO TOP UP",
            "JEANNE MUGISHA MOMO PAY", "JEAN MUGISHAWIMANA MOMO PAY", "ANGEL RUSARO FROM JEAN MUGISHA", "ANGEL RUSARO MOMO JEAN MUGISHA",
        ],
    )
    fun `someone who shares a name with you, or got money with your name as the reason, is someone else`(to: String) {
        assertEquals(listOf(Categories.SENT_PEOPLE), categories(fromBank(50_000, to)))
    }

    @Test
    fun `other bank lines that start with your name are yours only when they speak of MoMo or eKash`() {
        assertEquals(Categories.TRANSFERS, categories(bankLine("JEAN MUGISHA MOMO WALLET TRANSFER")).single())
        assertEquals(Categories.TRANSFERS, categories(bankLine("MUGISHA JEAN MOBILE MONEY REF 1", direction = Direction.CREDIT)).single())
        // The loan you pay back is still money you pay.
        assertEquals(CategoryType.SPENDING, categories(bankLine("JEAN MUGISHA LOAN REPAYMENT DECEMBER")).single().type)
        assertEquals(CategoryType.SPENDING, categories(bankLine("LOAN REPAYMENT DECEMBER JEAN MUGISHA")).single().type)
    }

    @Test
    fun `a transfer to your MoMo that I&M gives back isn't a refund`() {
        val back = bankLine("REVERSED : MB EKASH TO JEAN MUGISHA MOMO TOP UP PFZ", direction = Direction.CREDIT)
            .copy(kind = TxKind.REFUND, counterparty = "JEAN MUGISHA MOMO TOP UP")
        assertEquals(listOf(Categories.TRANSFERS), categories(back))
    }

    @Test
    fun `someone you lend to is found the same way`() {
        val rules = mapOf(PersonNames.ruleKey("Sandrine Uwera") to Categories.LOANS.key)
        assertEquals(
            listOf(Categories.LOANS, Categories.SENT_PEOPLE),
            categories(fromBank(20_000, "SANDRINE UWERA HELP FOR RENT"), fromBank(20_000, "SANDRINE MUKAMANA UWERA MOMO PAY"), rules = rules),
        )
    }

    // The same money on both sides

    @Test
    fun `what left I&M and reached MoMo from you minutes later is your own, whoever I&M names`() {
        assertEquals(listOf(Categories.TRANSFERS, Categories.TRANSFERS), categories(fromBank(50_000, "MY PHONE"), toMoMo(50_000)))
        // An alert the app could only read the amount of.
        assertEquals(listOf(Categories.TRANSFERS, Categories.TRANSFERS), categories(fromBank(50_000, null), toMoMo(50_000)))
        // MoMo's clock can be ahead of the bank's.
        assertEquals(Categories.TRANSFERS, categories(fromBank(50_000, "MY PHONE", at(13, 26)), toMoMo(50_000)).first())
    }

    @Test
    fun `another amount or another hour is another payment`() {
        assertEquals(Categories.SENT_PEOPLE, categories(fromBank(49_000, "ANGEL RUSARO"), toMoMo(50_000)).first())
        assertEquals(Categories.SENT_PEOPLE, categories(fromBank(50_000, "ANGEL RUSARO", at(12, 40)), toMoMo(50_000)).first())
        assertEquals(Categories.SENT_PEOPLE, categories(fromBank(50_000, "ANGEL RUSARO", at(13, 40)), toMoMo(50_000)).first())
    }

    @Test
    fun `each arrival explains one transfer, your own first`() {
        // 50,000 to a friend, and 50,000 to yourself in the same minutes: the friend's stays spending.
        val c = categories(fromBank(50_000, "ANGEL RUSARO", at(13, 24)), fromBank(50_000, "JEAN MUGISHA", at(13, 20)), toMoMo(50_000))
        assertEquals(listOf(Categories.SENT_PEOPLE, Categories.TRANSFERS, Categories.TRANSFERS), c)
        // Neither names you: the closest in time is the one that arrived.
        val closest = categories(fromBank(50_000, "ANGEL RUSARO", at(13, 16)), fromBank(50_000, "MY PHONE", at(13, 23)), toMoMo(50_000))
        assertEquals(listOf(Categories.SENT_PEOPLE, Categories.TRANSFERS, Categories.TRANSFERS), closest)
    }

    @Test
    fun `money from someone else's I&M account is theirs`() {
        assertEquals(
            listOf(Categories.SENT_PEOPLE, Categories.FROM_PEOPLE),
            categories(fromBank(50_000, "ANGEL RUSARO"), toMoMo(50_000, "PATRICK NSHUTI")),
        )
    }

    @Test
    fun `MoMo's old message for a bank deposit names no one, and still tells which transfer it was`() {
        val deposit = txn(
            day, 50_000, Template.MOMO_BANK_DEPOSIT, null, direction = Direction.CREDIT, kind = TxKind.INTERNAL_TRANSFER, time = at(13, 25),
        )
        assertEquals(listOf(Categories.TRANSFERS, Categories.TRANSFERS), categories(fromBank(50_000, "MY PHONE"), deposit))
    }

    @Test
    fun `an I&M credit that quotes your MoMo payment is that payment arriving`() {
        val sent = txn(day, 280_000, Template.MOMO_BANK_TRANSFER, "J M SAVINGS", fee = 20).copy(counterpartyBank = "IMBANK", reference = "32602282630")
        val arrived = bankLine("EKASH 32602282630 FROM ALICE UWASE", 280_000, Direction.CREDIT).copy(counterparty = "ALICE UWASE", linkedReference = "32602282630")
        val other = bankLine("EKASH 32602282631 FROM ALICE UWASE", 280_000, Direction.CREDIT).copy(counterparty = "ALICE UWASE", linkedReference = "32602282631")
        assertEquals(listOf(Categories.TRANSFERS, Categories.TRANSFERS, Categories.FROM_PEOPLE), categories(sent, arrived, other))
    }

    @Test
    fun `so is one that MoMo calls a bill paid to eKash`() {
        val sent = txn(day, 50_000, Template.MOMO_BILL_PAYMENT, "eKash", fee = 20).copy(reference = "32602282630")
        val arrived = bankLine("EKASH 32602282630 FROM J M SAVINGS", 50_000, Direction.CREDIT).copy(counterparty = "J M SAVINGS", linkedReference = "32602282630")
        val another = txn(day, 50_000, Template.MOMO_BILL_PAYMENT, "eKash", fee = 20).copy(reference = "32602282631")
        assertEquals(listOf(Categories.TRANSFERS, Categories.TRANSFERS, Categories.OTHER), categories(sent, arrived, another))
    }

    // What you say still wins

    @Test
    fun `your pick, your rule and a loan win, and leave the arrival to the transfer it belongs to`() {
        val picked = fromBank(50_000, "ANGEL RUSARO", at(13, 24)).copy(categoryOverride = Categories.GIFTS.key)
        assertEquals(
            listOf(Categories.GIFTS, Categories.TRANSFERS, Categories.TRANSFERS),
            categories(picked, fromBank(50_000, "MY PHONE", at(13, 20)), toMoMo(50_000)),
        )
        assertEquals(
            listOf(Categories.HOME_RENT, Categories.TRANSFERS, Categories.TRANSFERS),
            categories(
                fromBank(50_000, "ERIC HABIMANA", at(13, 24)), fromBank(50_000, "MY PHONE", at(13, 20)), toMoMo(50_000),
                rules = mapOf("n:ERIC HABIMANA" to Categories.HOME_RENT.key),
            ),
        )
        assertEquals(
            listOf(Categories.LOANS, Categories.TRANSFERS, Categories.TRANSFERS),
            categories(
                fromBank(50_000, "UWERA SANDRINE", at(13, 24)), fromBank(50_000, "MY PHONE", at(13, 20)), toMoMo(50_000),
                rules = mapOf(PersonNames.ruleKey("Sandrine Uwera") to Categories.LOANS.key),
            ),
        )
    }

    @Test
    fun `filing one side under your own accounts tells the app about the other`() {
        val filed = fromBank(50_000, "MY PHONE").copy(categoryOverride = Categories.TRANSFERS.key)
        val c = categorize(filed, toMoMo(50_000, "J. M."), settings = CategorizerSettings())
        assertEquals(listOf(Categories.TRANSFERS, Categories.TRANSFERS), c.map { it.category })
        assertEquals(listOf(CategorySource.YOU, CategorySource.AUTO), c.map { it.source })
    }

    @Test
    fun `money that bought USDT isn't the money that reached MoMo`() {
        val bought = fromBank(50_000, "ANGEL RUSARO", at(13, 24)).copy(conversionId = 900)
        assertEquals(
            listOf(Categories.SAVINGS, Categories.TRANSFERS, Categories.TRANSFERS),
            categories(bought, fromBank(50_000, "MY PHONE", at(13, 20)), toMoMo(50_000)),
        )
    }
}
