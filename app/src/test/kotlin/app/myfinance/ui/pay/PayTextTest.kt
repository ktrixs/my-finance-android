package app.myfinance.ui.pay

import app.myfinance.pay.KnownPayee
import app.myfinance.pay.Network
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

/** What the Pay screen says. Names and numbers are made up. */
class PayTextTest {
    private val diane = KnownPayee(PayeeKind.NUMBER, "0780000202", momoName = "Diane K.", times = 2)
    private val new = KnownPayee(PayeeKind.NUMBER, "0780000001")
    private val account = KnownPayee(PayeeKind.BANK, "20000000123", given = "I&M Bank")

    private fun check(payee: KnownPayee?, first: Boolean = false) = PayText.check(PayUiState(kind = payee?.kind ?: PayeeKind.NUMBER, payee = payee, first = first))

    @Test
    fun `says which name to expect in MTN's window`() {
        assertEquals("MTN should show the name Diane K.", check(diane))
        assertEquals("MTN should show the name Aline Uwase.", check(new.copy(given = "Sister", momoName = "ALINE UWASE")))
        assertEquals("MTN should show the name Hillview Market.", check(KnownPayee(PayeeKind.SHOP, "052341", momoName = "HILLVIEW MARKET 052341")))
        assertNull("your own name for them is not MTN's", check(new.copy(given = "Sister")))
        assertNull(check(diane.copy(digits = null)))
        assertNull(check(null))
    }

    @Test
    fun `asks for a closer look the first time, and for a small amount to an account`() {
        assertEquals("First time: check the name MTN shows before you type your PIN.", check(new, first = true))
        assertEquals("First time to this account: try a small amount, and check the name MTN shows before you type your PIN.", check(account, first = true))
        assertNull(check(account))
    }

    @Test
    fun `says how to find someone, and what is missing`() {
        fun words(payee: KnownPayee) = listOf(PayText.about(payee), PayText.number(payee))
        assertEquals(listOf("0780 000 202 · 2 payments", "0780 000 202"), words(diane))
        assertEquals(listOf("Number ends in 996 · 1 payment", "Number ends in 996"), words(diane.copy(digits = null, numberEnd = "996", times = 1)))
        assertEquals(listOf("New number", "New number"), words(new))
        assertEquals(listOf("•••• 123", "•••• 123"), words(account))
        assertEquals("Type the number of Diane K.", PayText.missing(PayUiState(payee = diane.copy(digits = null), missing = Missing.DIGITS)))
        assertEquals("Add your account first", PayText.missing(PayUiState(kind = PayeeKind.BANK, missing = Missing.PAYEE)))
        assertEquals("MoMo sends at most 10,000,000 RWF at a time", PayText.missing(PayUiState(payee = diane, tooLarge = true, missing = Missing.AMOUNT)))
        assertEquals("Choose the SIM your MoMo is on", PayText.missing(PayUiState(payee = diane, missing = Missing.SIM)))
        assertNull(PayText.missing(PayUiState(payee = diane, missing = null)))
    }

    @Test
    fun `says how the money gets to the other network`() {
        fun words(network: Network, startsLike: Network? = null) = PayText.network(PayUiState(network = network, startsLike = startsLike))
        assertNull(words(Network.MTN))
        assertEquals("By eKash, from your MoMo to their Airtel Money.", words(Network.AIRTEL))
        assertEquals(
            "This number starts like an Airtel number, so it goes by eKash. If they use MTN MoMo with it, tap MTN above.",
            words(Network.AIRTEL, startsLike = Network.AIRTEL),
        )
        assertEquals(
            "This number starts like an MTN number, so it goes by MoMo. If they use Airtel Money with it, tap Airtel above.",
            words(Network.MTN, startsLike = Network.MTN),
        )
        assertEquals(
            "This number starts like an MTN number. Keep Airtel only if they use Airtel Money with it.",
            words(Network.AIRTEL, startsLike = Network.MTN),
        )
        assertEquals(
            "This number starts like an Airtel number. Keep MTN only if they use MTN MoMo with it.",
            words(Network.MTN, startsLike = Network.AIRTEL),
        )
        assertNull("a shop is on neither", PayText.network(PayUiState(kind = PayeeKind.SHOP)))
        assertEquals("Pick someone, or type their Airtel number", PayText.missing(PayUiState(network = Network.AIRTEL)))
        assertEquals("Pick someone, or type their number", PayText.missing(PayUiState(network = Network.MTN)))
        assertEquals("every way to pay is offered, once", PayRoute.entries.toSet(), PayText.ROUTES.toSet())
        assertEquals(PayRoute.entries.size, PayText.ROUTES.size)
    }

    @Test
    fun `warns before the same payment twice`() {
        val at = LocalDateTime.of(2026, 12, 23, 9, 5)
        assertEquals("You already paid Diane K. this amount at 09:05. This would be a second payment.", PayText.same(SamePayment(at, confirmed = true), diane))
        assertEquals(
            "You opened this same payment at 09:05 and MoMo hasn't said how it went. Make sure before you pay again.",
            PayText.same(SamePayment(at, confirmed = false), diane),
        )
    }

    @Test
    fun `the button says what it does`() {
        assertEquals("Pay", PayText.button(PayUiState(), null))
        assertEquals("Pay 5,000 RWF", PayText.button(PayUiState(), 5_000))
        assertEquals("Move 50,000 RWF", PayText.button(PayUiState(kind = PayeeKind.BANK), 50_000))
    }
}
