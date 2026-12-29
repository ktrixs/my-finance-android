package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What a payment was most likely for. All names are made up. */
class LikelyTest {
    private val day = LocalDate.of(2026, 12, 10)

    /** A payment the app has no category for. */
    private fun payment(name: String?, amount: Long, time: LocalTime = LocalTime.of(16, 0), template: Template? = Template.MOMO_MERCHANT_PAYMENT, currency: String = "RWF") =
        Categorizer().categorize(txn(day, amount, template, name, time = time, currency = currency))

    /** Payments to [name], filed under [category] by hand. */
    private fun filed(name: String, category: Category, amount: Long, times: Int = 1, time: LocalTime = LocalTime.of(16, 0)): List<Categorized> =
        List(times) { Categorizer().categorize(txn(day.minusDays(it.toLong()), amount, counterparty = name, override = category.key, time = time)) }

    private val nothingKnown = Likely(emptyList())

    @Test
    fun `without anything else it goes by the amount`() {
        assertEquals(listOf(Categories.TRANSPORT, Categories.GROCERIES, Categories.EATING_OUT), nothingKnown.of(payment("KAZE VEDASTE", 1_000)))
        assertEquals(listOf(Categories.GROCERIES, Categories.EATING_OUT, Categories.SHOPPING), nothingKnown.of(payment("KAZE VEDASTE", 12_500)))
        assertEquals(listOf(Categories.HOME_RENT, Categories.SHOPPING, Categories.EDUCATION), nothingKnown.of(payment("KAZE VEDASTE", 250_000)))
    }

    @Test
    fun `money put on MTN's card was for the internet, or for fees, whatever you pay shops for by phone`() {
        fun card(amount: Long) = payment("MOBILE MONEY RWANDA Limited", amount, template = Template.MOMO_REQUEST_TO_PAY)
        assertEquals(CategorySource.UNSORTED, card(20_000).source)
        // One answer goes for every time, so all three are offered whatever this one came to.
        assertEquals(listOf(Categories.SHOPPING, Categories.TV_SUBSCRIPTIONS, Categories.EDUCATION), nothingKnown.of(card(20_000)))
        assertEquals(listOf(Categories.EDUCATION, Categories.SHOPPING, Categories.TV_SUBSCRIPTIONS), nothingKnown.of(card(300_000)))
        val butchers = Likely(filed("KAZE BUTCHERY", Categories.GROCERIES, 20_000, times = 6) + filed("AMAHORO BAR", Categories.EATING_OUT, 20_000, times = 6))
        assertEquals(nothingKnown.of(card(20_000)), butchers.of(card(20_000)))
    }

    @Test
    fun `at night it is a night out`() {
        assertEquals(Categories.EATING_OUT, nothingKnown.of(payment("KAZE VEDASTE", 9_000, LocalTime.of(23, 30))).first())
        assertTrue(Categories.ENTERTAINMENT in nothingKnown.of(payment("KAZE VEDASTE", 9_000, LocalTime.of(23, 30))))
    }

    @Test
    fun `a word in the name that hints at something comes first`() {
        assertEquals(Categories.PERSONAL_CARE, nothingKnown.of(payment("NEZA HAIR DESIGNERS", 5_000)).first())
        assertEquals(Categories.EATING_OUT, nothingKnown.of(payment("Blue Lake Gardens Ltd", 25_000)).first())
        assertEquals(setOf(Categories.GROCERIES, Categories.SHOPPING), nothingKnown.of(payment("KAMALIZA TRADING", 12_500)).take(2).toSet())
        assertEquals(Categories.HEALTH, nothingKnown.of(payment("NEZAPHARMA B2", 41_000)).first())
        assertEquals(Categories.EATING_OUT, nothingKnown.of(payment("KAZECOFFEESHOPLtd", 200_000)).first())
    }

    @Test
    fun `a word that MTN cut in the middle still says what it began to`() {
        val cut = "HILLVIEW GARDENS AND PHARMACEU".also { assertEquals(30, it.length) }
        assertTrue(Categories.HEALTH in nothingKnown.of(payment(cut, 8_000)))
        // A short name wasn't cut: its last word is whole.
        assertFalse(Categories.TAXES_GOV in nothingKnown.of(payment("KAZE MIN", 8_000)))
    }

    @Test
    fun `nobody has a limited company on the back of a motorcycle`() {
        assertEquals(Categories.TRANSPORT, nothingKnown.of(payment("KAZE VEDASTE", 1_000)).first())
        assertFalse(Categories.TRANSPORT in nothingKnown.of(payment("KAZE AND SONS LTD", 1_000)))
    }

    @Test
    fun `what you filed others under says more than what is usual`() {
        val likely = Likely(
            filed("UMUTONI ROSE", Categories.HEALTH, 11_000, times = 3) + filed("MUGISHA ELOI", Categories.HEALTH, 13_000) +
                filed("NEZA CLARISSE", Categories.HEALTH, 15_000),
        )
        assertEquals(Categories.HEALTH, likely.of(payment("KAZE VEDASTE", 12_500)).first())
        // For a payment of another size they say less.
        assertEquals(Categories.TRANSPORT, likely.of(payment("KAZE VEDASTE", 500)).first())
    }

    @Test
    fun `the shop you go to every day says no more about a new one than others`() {
        val everyDay = filed("UMUTONI ROSE", Categories.EDUCATION, 2_000, times = 40)
        val others = filed("MUGISHA ELOI", Categories.PERSONAL_CARE, 2_000) + filed("NEZA CLARISSE", Categories.PERSONAL_CARE, 2_000)
        val said = Likely(everyDay + others).of(payment("KAZE VEDASTE", 2_000), count = 5)
        assertTrue(said.indexOf(Categories.PERSONAL_CARE) in 0 until said.indexOf(Categories.EDUCATION), "$said")
    }

    @Test
    fun `the time of the day counts`() {
        val likely = Likely(
            filed("UMUTONI ROSE", Categories.EATING_OUT, 2_000, time = LocalTime.of(12, 30)) + filed("MUGISHA ELOI", Categories.TRANSPORT, 2_000, time = LocalTime.of(7, 0)) +
                filed("NEZA CLARISSE", Categories.EATING_OUT, 2_000, time = LocalTime.of(13, 0)) + filed("GATERA PAUL", Categories.TRANSPORT, 2_000, time = LocalTime.of(8, 0)),
        )
        assertEquals(Categories.EATING_OUT, likely.of(payment("KAZE VEDASTE", 2_000, LocalTime.of(12, 45))).first())
        assertEquals(Categories.TRANSPORT, likely.of(payment("KAZE VEDASTE", 2_000, LocalTime.of(7, 30))).first())
    }

    @Test
    fun `a bet is never suggested, however many there were`() {
        val bets = (1..20).flatMap { filed("LUCKY $it", Categories.BETTING, 5_000) }
        val said = Likely(bets).of(payment("KAZE VEDASTE", 5_000), count = 20)
        assertFalse(Categories.BETTING in said)
        listOf(Categories.OTHER, Categories.FEES, Categories.CARD_PAYMENTS).forEach { assertFalse(it in said) }
        assertTrue(said.all { it.type == CategoryType.SPENDING })
    }

    @Test
    fun `what comes in says nothing about what goes out`() {
        val paidIn = List(5) { Categorizer().categorize(txn(day, 5_000, Template.MOMO_RECEIVED, "UMUTONI ROSE $it", Direction.CREDIT)) }
        assertEquals(nothingKnown.of(payment("KAZE VEDASTE", 5_000)), Likely(paidIn).of(payment("KAZE VEDASTE", 5_000)))
    }

    @Test
    fun `a card pays for things on the internet`() {
        val card = Categorizer().categorize(txn(day, 1_299, Template.BINANCE_CARD_PAYMENT, "ZZTEST 4411", wallet = Wallet.BINANCE, currency = "USDT"))
        assertEquals(listOf(Categories.SHOPPING, Categories.ONLINE_PAYMENTS, Categories.TV_SUBSCRIPTIONS), nothingKnown.of(card))
    }

    @Test
    fun `there are always three, and never one twice`() {
        for (amount in listOf(1L, 100L, 1_500L, 1_501L, 5_000L, 19_999L, 60_000L, 5_000_000L)) for (hour in 0..23) {
            for (name in listOf("KAZE VEDASTE", "KAZE TRADING LTD", null)) {
                val said = nothingKnown.of(payment(name, amount, LocalTime.of(hour, 0)))
                assertEquals(3, said.toSet().size, "$name $amount at $hour")
            }
        }
    }
}
