package app.myfinance.parser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** Binance's email about a payment with its card, laid out as it is, with made-up shops and amounts. */
class BinanceCardEmailTest {
    private val subject = "Binance Card - Transaction Successful - 2026-12-05 16:20:45 (UTC)"
    private val sentAt = OffsetDateTime.of(2026, 12, 5, 16, 21, 20, 0, ZoneOffset.UTC)

    private fun email(paid: String) = """
        <html><head><style>p { margin: 0 }</style></head><body><table><tr><td>
          <p>Dear User,</p>
          <p>You&rsquo;ve paid&nbsp;$paid. If this wasn&rsquo;t you, please contact
             <a href="https://support.example">Customer Support</a> right away.</p>
          <a href="https://card.example">View Transactions</a>
          <p>Stay safe. Never pay 5.00 USD at a link someone sent you.</p>
        </td></tr></table></body></html>
    """.trimIndent()

    @Test
    fun `a payment tells its time, amount, currency and shop`() {
        val payment = BinanceCardEmail.parse(subject, email("12.50 USD at STREAMLY *PREMIUM"), sentAt)
        assertEquals(
            CardPayment(OffsetDateTime.of(2026, 12, 5, 16, 20, 45, 0, ZoneOffset.UTC), BigDecimal("12.50"), "USD", "STREAMLY *PREMIUM"),
            payment,
        )
    }

    @Test
    fun `amounts can have thousands, and shops can have dots, numbers and an apostrophe`() {
        val fees = BinanceCardEmail.parse(subject, email("1,250.75 EUR at WWW.PORTAL.EXAMPLE.EDU"), sentAt)!!
        assertEquals(BigDecimal("1250.75"), fees.amount)
        assertEquals("EUR", fees.currency)
        assertEquals("WWW.PORTAL.EXAMPLE.EDU", fees.merchant)
        assertEquals("MR. BEAN'S CAFE NO. 7", BinanceCardEmail.parse(subject, email("8 USD at MR. BEAN&#39;S CAFE NO. 7"), sentAt)!!.merchant)
    }

    @Test
    fun `plain text works too, with a straight apostrophe or without the question after it`() {
        val asked = "Dear User, You've paid 9 USD at BOOKLY. If this wasn't you, please contact Customer Support right away."
        assertEquals("BOOKLY", BinanceCardEmail.parse(subject, asked, sentAt)!!.merchant)
        assertEquals("BOOKLY", BinanceCardEmail.parse(subject, "Dear User, You've paid 9 USD at BOOKLY.", sentAt)!!.merchant)
        assertEquals("BOOKLY", BinanceCardEmail.parse(subject, "You've paid 9 USD at BOOKLY. View Transactions", sentAt)!!.merchant)
    }

    @Test
    fun `without a time in the subject, the email's own stands in`() {
        assertEquals(sentAt, BinanceCardEmail.parse("Binance Card - Transaction Successful", email("9 USD at BOOKLY"), sentAt)!!.at)
    }

    @Test
    fun `what isn't said the known way is not guessed`() {
        assertNull(BinanceCardEmail.parse(subject, email("your card bill at BOOKLY"), sentAt))
        assertNull(BinanceCardEmail.parse(subject, email("0.00 USD at BOOKLY"), sentAt))
        assertNull(BinanceCardEmail.parse(subject, "", sentAt))
    }

    @Test
    fun `only Binance's email about a payment that went through is one`() {
        assertTrue(BinanceCardEmail.isPayment(BinanceCardEmail.SENDER, subject))
        assertTrue(BinanceCardEmail.isPayment("Do-Not-Reply@ses.binance.com ", subject.uppercase()))
        assertFalse(BinanceCardEmail.isPayment("do-not-reply@ses.binance.example", subject))
        assertFalse(BinanceCardEmail.isPayment(null, subject))
        assertFalse(BinanceCardEmail.isPayment(BinanceCardEmail.SENDER, null))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "Binance Card - Transaction Failed - 2026-12-05 16:20:45 (UTC)",
            "Binance Card - Low Card Balance",
            "Binance Card - Monthly Cashback Distributed!",
            "Binance Card Transaction Verification Link",
            "[Binance] USDT Withdrawal Successful - 2026-12-05 16:20:45 (UTC)",
        ],
    )
    fun `Binance's other emails are left alone`(other: String) = assertFalse(BinanceCardEmail.isPayment(BinanceCardEmail.SENDER, other))

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        "STREAMLY *PREMIUM, STREAMLY PREMIUM",
        "STREAMLY* STREAMLY SUB, STREAMLY SUB",
        "MARKETLY*AB12CD34E, MARKETLY",
        "RIDELY TRIP 20261205-0007, RIDELY TRIP",
        "WWW.PORTAL.EXAMPLE.COM, portal.example.com",
        "PORTAL.EXAMPLE.COM/, portal.example.com",
        "24SHOPPING, 24SHOPPING",
        "CAFE NO. 7, CAFE NO. 7",
        "***, ***",
    )
    fun `a shop's name loses what the card network adds`(merchant: String, name: String) =
        assertEquals(name, BinanceCardEmail.shopName(merchant))
}
