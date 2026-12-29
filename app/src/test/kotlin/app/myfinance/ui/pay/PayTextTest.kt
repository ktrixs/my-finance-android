package app.myfinance.ui.pay

import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.Network
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
        assertEquals("Pick someone, or type a number", PayText.missing(PayUiState()))
        assertEquals("Pick a shop, or type its code", PayText.missing(PayUiState(kind = PayeeKind.SHOP)))
        assertEquals("Type their number", PayText.missing(PayUiState(payee = diane.copy(digits = null), missing = Missing.DIGITS)))
        assertEquals("Add your account first", PayText.missing(PayUiState(kind = PayeeKind.BANK, missing = Missing.PAYEE)))
        assertEquals("Type how much", PayText.missing(PayUiState(payee = diane, missing = Missing.AMOUNT)))
        assertEquals("At most 10,000,000 RWF at a time", PayText.missing(PayUiState(payee = diane, tooLarge = true, missing = Missing.AMOUNT)))
        assertEquals("Choose the SIM your MoMo is on", PayText.missing(PayUiState(payee = diane, missing = Missing.SIM)))
        assertNull(PayText.missing(PayUiState(payee = diane, missing = null)))
    }

    @Test
    fun `says what the one field found`() {
        assertEquals("MTN, 0780 000 202", PayText.found(diane))
        assertEquals("Airtel, 0780 000 202", PayText.found(diane.copy(network = Network.AIRTEL)))
        assertEquals("Number ends in 996", PayText.found(diane.copy(digits = null, numberEnd = "996")))
        assertEquals("A new number, on MTN", PayText.found(new))
        assertEquals("A new number", PayText.found(new.copy(digits = "0750000001")))
        assertEquals("A number you paid, on MTN", PayText.found(new.copy(times = 1)))
        assertEquals("Shop, code 052341", PayText.found(KnownPayee(PayeeKind.SHOP, "052341", momoName = "HILLVIEW MARKET 052341")))
        assertEquals("Shop, code needed", PayText.found(KnownPayee(PayeeKind.SHOP, null, momoName = "INZOZI LTD")))
        assertEquals("A MoMoPay code", PayText.found(KnownPayee(PayeeKind.SHOP, "052346")))
        assertEquals("Your own account, •••• 123", PayText.found(account))
        assertEquals("Electricity, meter 12345678901", PayText.found(KnownPayee(PayeeKind.METER, "12345678901", given = "Home")))
    }

    @Test
    fun `says what is missing where anyone fits`() {
        val anyone = PayUiState(anyone = true)
        assertEquals("Choose who gets it", PayText.missing(anyone))
        assertEquals("Choose MTN or Airtel", PayText.missing(anyone.copy(payee = new, missing = Missing.NETWORK)))
        assertEquals("No one like that yet. Type the whole number, or a shop's code.", PayText.nobody(nothingTyped = false, route = null))
        assertEquals("the network is under the name already", null, PayText.network(anyone.copy(payee = new, network = Network.AIRTEL, networkByStart = true)))
        assertEquals("It's on MTN MoMo" to PayRoute.MOMO_NUMBER, PayText.otherNetwork(anyone.copy(payee = new, network = Network.AIRTEL, networkByStart = true)))
        assertNull("a payment showed it", PayText.otherNetwork(anyone.copy(payee = new, network = Network.AIRTEL)))
        assertEquals(listOf("MTN MoMo" to PayRoute.MOMO_NUMBER, "Airtel Money" to PayRoute.EKASH_NUMBER), PayText.WALLETS)
    }

    @Test
    fun `says how the money gets to the other network, and how to correct that`() {
        fun words(network: Network, startsLike: Network? = null) = PayUiState(network = network, startsLike = startsLike).let { PayText.network(it) to PayText.otherNetwork(it) }
        val toMomo = "It's on MTN MoMo" to PayRoute.MOMO_NUMBER
        val toAirtel = "It's on Airtel Money" to PayRoute.EKASH_NUMBER
        assertEquals(null to null, words(Network.MTN))
        assertEquals("By eKash, from your MoMo to their Airtel Money." to null, words(Network.AIRTEL))
        assertEquals("This number starts like an Airtel number, so it goes by eKash." to toMomo, words(Network.AIRTEL, startsLike = Network.AIRTEL))
        assertEquals("This number starts like an MTN number, so it goes by MoMo." to toAirtel, words(Network.MTN, startsLike = Network.MTN))
        assertEquals("This number starts like an MTN number. Is it really on Airtel Money?" to toMomo, words(Network.AIRTEL, startsLike = Network.MTN))
        assertEquals("This number starts like an Airtel number. Is it really on MTN MoMo?" to toAirtel, words(Network.MTN, startsLike = Network.AIRTEL))
        val shop = PayUiState(kind = PayeeKind.SHOP)
        assertEquals("a shop is on neither", null to null, PayText.network(shop) to PayText.otherNetwork(shop))
    }

    @Test
    fun `says once more who gets it, over how much`() {
        assertEquals("0780 000 202 · MTN", PayText.goesTo(PayUiState(network = Network.MTN), diane))
        assertEquals("New number · Airtel", PayText.goesTo(PayUiState(network = Network.AIRTEL), new))
        assertEquals("Code 052341", PayText.goesTo(PayUiState(kind = PayeeKind.SHOP), KnownPayee(PayeeKind.SHOP, "052341", momoName = "HILLVIEW MARKET 052341")))
        assertEquals("•••• 123", PayText.goesTo(PayUiState(kind = PayeeKind.BANK), account))
    }

    @Test
    fun `says what it will be filed under, and asks where the app can't tell`() {
        assertEquals("Groceries", PayText.filed(Filed(Categories.GROCERIES, CategorySource.RULE)))
        assertEquals("Transport (guess)", PayText.filed(Filed(Categories.TRANSPORT, CategorySource.GUESS)))
        assertEquals("What is it for?", PayText.filed(Filed(Categories.OTHER, CategorySource.UNSORTED)))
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
