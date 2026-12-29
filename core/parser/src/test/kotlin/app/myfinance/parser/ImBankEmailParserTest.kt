package app.myfinance.parser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.OffsetDateTime

class ImBankEmailParserTest {

    private val engine = ParserEngine.default()
    private val ctx = ParserContext(ownerName = "Jean Mugisha")

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/fixtures/imbank/$name")) { "missing fixture $name" }.readText()

    private fun email(subject: String, html: String, receivedAt: OffsetDateTime? = null) =
        RawMessage(SourceChannel.EMAIL, html, sender = "alerts@imbank.example", subject = subject, receivedAt = receivedAt)

    private fun parsed(message: RawMessage): ParsedTransaction {
        val result = engine.parse(message, ctx)
        return assertInstanceOf(ParseResult.Parsed::class.java, result, "result was $result").transaction
    }

    @Test
    fun `debit alert extracts all fields`() {
        val tx = parsed(email("IMBank RW Transaction Alert [Debit: 25,900 RWF]", fixture("debit_rwf.html")))
        assertEquals(Wallet.IM_BANK, tx.wallet)
        assertEquals(Direction.DEBIT, tx.direction)
        assertEquals(TxKind.EXPENSE, tx.kind)
        assertEquals(0, BigDecimal("25900").compareTo(tx.amount))
        assertEquals("RWF", tx.currency)
        assertEquals("1234*****56", tx.accountMasked)
        assertEquals("2010 / 0268305", tx.externalId)
        assertEquals("IM_BANK:id:2010/0268305:2026-12-15:D:25900", tx.dedupKey)
        assertEquals("KIGALI HQ", tx.branch)
        assertEquals("MB EKASH TO ALICE UWASE PDF", tx.description)
        assertEquals("ALICE UWASE", tx.counterparty)
        assertEquals(java.time.LocalDate.of(2026, 12, 15), tx.valueDate)
        assertEquals(OffsetDateTime.parse("2026-12-15T19:04+02:00"), tx.timestamp)
        assertEquals(0, BigDecimal("35").compareTo(tx.balanceAfter))
    }

    @Test
    fun `a balance below zero is read as one`() {
        for (minus in listOf("-", "\u2212")) {
            val html = fixture("debit_rwf.html").replace("> 35 RWF <", "> ${minus}1,250.00 RWF <")
            val tx = parsed(email("IMBank RW Transaction Alert [Debit: 25,900 RWF]", html))
            assertEquals(0, BigDecimal("-1250").compareTo(tx.balanceAfter), minus)
            assertEquals(0, BigDecimal("25900").compareTo(tx.amount), minus)
        }
    }

    @Test
    fun `credit alert in USD with compact layout`() {
        val tx = parsed(email("IMBank RW Transaction Alert [Credit: 1,250.50 USD]", fixture("credit_usd_compact.html")))
        assertEquals(Direction.CREDIT, tx.direction)
        assertEquals(TxKind.INCOME, tx.kind)
        assertEquals(0, BigDecimal("1250.50").compareTo(tx.amount))
        assertEquals("USD", tx.currency)
        assertEquals("2004*****17", tx.accountMasked)
        assertEquals("KIGALI HQ", tx.branch)
        assertEquals("INWARD TRF FROM ACME LTD", tx.description)
        assertEquals("INWARD TRF FROM ACME LTD", tx.counterparty)
        assertEquals(OffsetDateTime.parse("2026-12-16T09:15+02:00"), tx.timestamp)
        assertEquals(0, BigDecimal("4010.75").compareTo(tx.balanceAfter))
    }

    @Test
    fun `direction falls back to the banner when the subject is unusual`() {
        val tx = parsed(email("I&M Bank alert", fixture("debit_rwf.html")))
        assertEquals(Direction.DEBIT, tx.direction)
        assertEquals(0, BigDecimal("25900").compareTo(tx.amount))
    }

    @Test
    fun `same email twice gives the same dedup key`() {
        val a = parsed(email("IMBank RW Transaction Alert [Debit: 25,900 RWF]", fixture("debit_rwf.html")))
        val b = parsed(email("Fwd: IMBank RW Transaction Alert [Debit: 25,900 RWF]", fixture("debit_rwf.html")))
        assertEquals(a.dedupKey, b.dedupKey)
    }

    @Test
    fun `missing balance time falls back to received time`() {
        val html = fixture("debit_rwf.html").replace("as at 19:04 ", "")
        val received = OffsetDateTime.parse("2026-12-15T19:05:10+02:00")
        val tx = parsed(email("IMBank RW Transaction Alert [Debit: 25,900 RWF]", html, received))
        assertEquals(received, tx.timestamp)
    }

    /** The same alert written out as text: what an email's plain-text copy can hold. */
    private val plainLines = listOf(
        "Account Credit Notification",
        "Dear MUGISHA JEAN, this alert was generated to notify you of a recent activity on your account.",
        "Detailed information on this transaction is shown below:",
        "Account" to "1234*****56",
        "Transaction reference" to "2010 / 0220417",
        "Branch" to "KIGALI HQ",
        "Description" to "EKASH 32600000630 FROM ALICE UWASE",
        "Amount" to "50,000",
        "Currency" to "RWF",
        "Value Date" to "21-12-2026",
        "The balances on this account as at 11:07 are as follows:",
        "Current Balance" to "954,955 RWF",
    )

    private fun plainText(separator: String) = plainLines.joinToString("\n") { line ->
        when (line) {
            is Pair<*, *> -> "${line.first}$separator${line.second}"
            else -> line.toString()
        }
    }

    @Test
    fun `an alert that comes as plain text is read line by line`() {
        // A table written out with tabs, with colons, or with each value under its label.
        for (separator in listOf("\t", ": ", " :  ", "\n")) {
            val received = OffsetDateTime.parse("2026-12-19T09:08:19Z")
            val tx = parsed(email("IMBank RW Transaction Alert [Credit: 50,000 RWF]", plainText(separator), received))
            assertEquals(Direction.CREDIT, tx.direction, separator)
            assertEquals(0, BigDecimal("50000").compareTo(tx.amount), separator)
            assertEquals("2010 / 0220417", tx.externalId, separator)
            assertEquals("IM_BANK:id:2010/0220417:2026-12-21:C:50000", tx.dedupKey, separator)
            assertEquals("1234*****56", tx.accountMasked, separator)
            assertEquals("KIGALI HQ", tx.branch, separator)
            assertEquals("EKASH 32600000630 FROM ALICE UWASE", tx.description, separator)
            assertEquals("ALICE UWASE", tx.counterparty, separator)
            assertEquals("32600000630", tx.linkedExternalId, separator)
            assertEquals(0, BigDecimal("954955").compareTo(tx.balanceAfter), separator)
            assertEquals(java.time.LocalDate.of(2026, 12, 21), tx.valueDate, separator)
            assertEquals(OffsetDateTime.parse("2026-12-19T11:07+02:00"), tx.timestamp, separator)
            assertEquals("MUGISHA JEAN", tx.accountHolder, separator)
        }
    }

    @Test
    fun `an alert with an empty body keeps what its subject says and nothing more`() {
        val received = OffsetDateTime.parse("2026-12-21T21:03:00+02:00")
        val tx = parsed(email("IMBank RW Transaction Alert [Debit: 2,000 RWF]", "", received))
        assertEquals(Direction.DEBIT, tx.direction)
        assertEquals(0, BigDecimal("2000").compareTo(tx.amount))
        assertEquals(received, tx.timestamp)
        assertEquals(null, tx.externalId)
        assertEquals(null, tx.description)
        assertEquals(null, tx.balanceAfter)
    }

    @Test
    fun `non-transaction email from the bank is ignored`() {
        val result = engine.parse(email("I&M Bank: Happy holidays", "<p>Season's greetings from I&M Bank</p>"), ctx)
        assertEquals(ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO), result)
    }

    @Test
    fun `MoMo parser does not claim emails`() {
        val result = engine.parse(
            RawMessage(SourceChannel.EMAIL, "Payment of 2,000 RWF", sender = "news@shop.example", subject = "Receipt"),
            ctx,
        )
        assertEquals(ParseResult.Ignored(IgnoreReason.NOT_SUPPORTED_PROVIDER), result)
    }
}
