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
        assertEquals("2010 / 0269191", tx.externalId)
        assertEquals("IM_BANK:id:2010/0269191", tx.dedupKey)
        assertEquals("KIGALI HQ", tx.branch)
        assertEquals("MB EKASH TO ALICE UWASE PDF", tx.description)
        assertEquals("ALICE UWASE", tx.counterparty)
        assertEquals(java.time.LocalDate.of(2026, 12, 15), tx.valueDate)
        assertEquals(OffsetDateTime.parse("2026-12-15T19:04+02:00"), tx.timestamp)
        assertEquals(0, BigDecimal("35").compareTo(tx.balanceAfter))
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
