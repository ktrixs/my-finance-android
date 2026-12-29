package app.myfinance.ui.payee

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.db.TransactionEntity
import app.myfinance.insights.Analytics
import app.myfinance.insights.Categories
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.screenshots.SampleData
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the page of one shop or person says, on the made-up half year: the same as every list that leads to it. */
class PayeeStateTest {
    private val data = SampleData
    private val december = YearMonth.of(2026, 12)
    private val october = YearMonth.of(2026, 10)

    private fun page(payee: String, ledger: Ledger = data.ledger, asked: YearMonth? = null, picked: YearMonth? = null, currency: String = "RWF") =
        PayeeStateBuilder.build(ledger, payee, data.today, asked, picked, currency)

    private fun link(payee: String, ledger: Ledger = data.ledger): PayeeLink = PayeeStateBuilder.link(ledger, payee, data.today)

    private fun TransactionEntity.day(): LocalDate = Instant.ofEpochMilli(occurredAt).atOffset(data.offset).toLocalDate()

    private fun payments(name: String): List<TransactionEntity> = data.transactions.filter { it.counterparty == name }

    /** The same half year without some of it. */
    private fun without(gone: (TransactionEntity) -> Boolean): Ledger =
        AnalyticsRepository.build(data.transactions.filterNot(gone), data.wallets, data.rules, settings = data.settings)

    @Test
    fun `a month comes to what every list says it did, for every shop and person`() {
        var compared = 0
        for (ledger in listOf(data.ledger, data.bettingLedger, data.cardLedger())) for (currency in listOf("RWF", "USDT")) for (back in 0L..5L) {
            val month = december.minusMonths(back)
            for (place in Analytics.month(ledger.countedIn(currency), month, currency, data.today, ledger.people).places) {
                val page = page(place.matchKey!!, ledger, asked = month, currency = currency)
                assertFalse(page.paysYou)
                assertEquals("${place.name} in $month", place.amountMinor to place.count, page.shown.minor to page.shown.times)
                assertEquals(month, page.month)
                compared++
            }
        }
        assertTrue("only $compared", compared > 150)
    }

    @Test
    fun `it opens at the month it was asked for, else at the latest one with anything in it`() {
        val market = "n:HILLVIEW MARKET"
        assertEquals(december, page(market).month)
        assertEquals(october, page(market, asked = october).month)
        val sixMonths = (5L downTo 0).map(december::minusMonths)
        assertEquals("the bars stay those of the last six months", sixMonths, page(market, asked = october).months.map { it.first })
        val stopped = without { it.counterparty == "Hillview Market" && it.day() > LocalDate.of(2026, 10, 31) }
        assertEquals(october, page(market, stopped).month)
        assertTrue("asked for, a month with nothing says so", page(market, stopped, asked = december).shown.nothing)
        val nextYear = PayeeStateBuilder.build(data.ledger, market, LocalDate.of(2027, 4, 10), asked = october)
        assertEquals("a month from longer ago has the ones before it, since the first there is anything of", (3L downTo 0).map(october::minusMonths) to october, nextYear.months.map { it.first } to nextYear.month)
    }

    @Test
    fun `another month's bar changes what stands on top, and nothing else`() {
        val opened = page("n:HILLVIEW MARKET")
        val picked = page("n:HILLVIEW MARKET", picked = october)
        assertEquals(opened.months.first { it.first == october }.second, picked.shown.minor)
        assertEquals(opened, picked.copy(month = opened.month, shown = opened.shown))
        assertEquals("picked on the page goes before what it was asked for", october, page("n:HILLVIEW MARKET", asked = december, picked = october).month)
    }

    @Test
    fun `a shop says what is usual there, and how often you go`() {
        val market = page("n:HILLVIEW MARKET")
        val paid = payments("Hillview Market")
        assertEquals("every Saturday", market.rhythm)
        assertEquals("the one in the middle of the last fifteen", paid.take(15).map { it.amountMinor }.sorted()[7], market.usualMinor)
        assertFalse(market.sameEachTime)
        assertEquals(paid.size to paid.sumOf { it.amountMinor }, market.ever.times to market.ever.minor)
        assertEquals(paid.map { it.id }, market.entries.map { it.txnId })
        assertEquals(paid.last().day(), market.since)
        assertTrue(market.shop && !market.person && !market.paysYou)
        val rent = page("n:ERIC HABIMANA")
        assertEquals("every month, around the 2nd", rent.rhythm)
        assertEquals(250_000L to true, rent.usualMinor to rent.sameEachTime)
        assertTrue("your own rule says so", rent.always)
        val twice = payments("Hillview Market").take(2).map { it.id }.toSet()
        val seldom = page("n:HILLVIEW MARKET", without { it.counterparty == "Hillview Market" && it.id !in twice })
        assertNull("two payments say nothing", seldom.usualMinor)
        assertNull(seldom.rhythm)
    }

    @Test
    fun `someone's page has every spelling of them, and what is open between you`() {
        for (spelling in listOf("n:SANDRINE UWERA", "n:UWERA SANDRINE")) {
            val page = page(spelling)
            assertEquals("Sandrine Uwera", page.name)
            assertTrue(page.person)
            assertEquals(listOf("You lent", "Paid you back", "You lent", "Paid you back", "You lent"), page.entries.map { it.title })
            val loan = page.loan!!
            assertEquals(20_000L, loan.balanceMinor)
            assertEquals("only since it was last at nothing", LocalDate.of(2026, 11, 30), loan.since)
            assertEquals(Triple(25_000L, 5_000L, true), Triple(loan.lentMinor, loan.backMinor, loan.youLent))
            assertEquals("a loan isn't spent", 0, page.ever.times)
            assertEquals(45_000L to 25_000L, page.outMinor to page.inMinor)
        }
    }

    @Test
    fun `what you owe someone says so too`() {
        val loan = page("n:GRACE INGABIRE").loan!!
        assertEquals(-20_000L to false, loan.balanceMinor to loan.youLent)
        assertEquals(30_000L to 10_000L, loan.lentMinor to loan.backMinor)
    }

    @Test
    fun `a loan that is paid back only stands there when there is nothing else`() {
        val aline = page("n:ALINE UWASE")
        assertTrue(aline.ever.times > 0)
        assertNull(aline.loan)
        val onlyTheLoan = without { it.counterparty == "ALINE UWASE" && it.day() !in listOf(LocalDate.of(2026, 8, 22), LocalDate.of(2026, 9, 6)) }
        val settled = page("n:ALINE UWASE", onlyTheLoan).loan!!
        assertEquals(Triple(0L, 15_000L, 15_000L), Triple(settled.balanceMinor, settled.lentMinor, settled.backMinor))
    }

    @Test
    fun `who pays you has what came from them`() {
        val salary = page("n:BRIGHTWAVE LTD")
        assertTrue(salary.paysYou)
        assertEquals(865_000L to 1, salary.shown.minor to salary.shown.times)
        assertEquals(List(6) { 865_000L }, salary.months.map { it.second })
        assertEquals(Categories.SALARY, salary.category)
        assertNull("money that comes can't be paid again", salary.payAgain)
    }

    @Test
    fun `who sent you more than you sent them has either, as the list says that leads there`() {
        fun between(id: Long, direction: Direction, template: Template, amount: Long) = data.transactions.first { it.template == template && it.categoryKey == null }.copy(
            id = id, direction = direction, dedupKey = "between-$id", externalId = "between-$id", counterparty = "JEAN HABIMANA", counterpartyPhone = null,
            amountMinor = amount, occurredAt = data.transactions.first().occurredAt,
        )
        val sent = between(9_000_001, Direction.DEBIT, Template.MOMO_P2P_SENT, 12_000)
        val came = between(9_000_002, Direction.CREDIT, Template.MOMO_RECEIVED, 400_000)
        val ledger = AnalyticsRepository.build(listOf(sent, came) + data.transactions, data.wallets, data.rules, settings = data.settings)

        val searched = page("n:JEAN HABIMANA", ledger)
        assertTrue(searched.paysYou)
        assertEquals(PayeeSum(400_000, 1, wentOutMinor = 12_000), searched.shown)
        val fromPaidMost = page("n:JEAN HABIMANA", ledger, asked = december)
        assertFalse("what you paid them stands in that list", fromPaidMost.paysYou)
        assertEquals(PayeeSum(12_000, 1, cameInMinor = 400_000), fromPaidMost.shown)
        assertTrue("who was never paid", page("n:BRIGHTWAVE LTD", asked = december).paysYou)
    }

    @Test
    fun `a betting company costs what it kept, and asks for the money itself`() {
        val bets = page("n:KIVU BET LTD", data.bettingLedger)
        assertEquals("December: 24,000 in, 2,000 back", PayeeSum(22_000, 2, backMinor = 2_000), bets.shown)
        val november = page("n:KIVU BET LTD", data.bettingLedger, picked = YearMonth.of(2026, 11))
        assertEquals(-43_000L, november.shown.minor)
        assertEquals("the bars have it as it is", -43_000L, november.months.first { it.first == november.month }.second)
        assertNull(bets.payAgain)
    }

    @Test
    fun `paying again goes by the last payment that can be made from here`() {
        val market = page("n:HILLVIEW MARKET")
        assertEquals("Pay again" to payments("Hillview Market").first().id, market.payAgain to market.payAgainId)
        assertEquals("Buy again", page("n:MTN CASH POWER").payAgain)
        val sandrine = page("n:SANDRINE UWERA")
        assertEquals("the newest was from the bank", payments("SANDRINE UWERA").first { it.direction.name == "DEBIT" }.id, sandrine.payAgainId)
        assertNull("typed in for Binance", page("d:SPOTIFY FAMILY", currency = "USDT").payAgain)
    }

    @Test
    fun `it asks what they were for once, and stays while you look at it`() {
        val shop = "n:KAMALIZA TRADING"
        val newest = payments("Kamaliza Trading").first()
        val asks = page(shop).asks!!
        assertEquals(newest.id, asks.id)
        assertNotNull(asks.ask)
        val rules = data.rules + CategoryRuleEntity(shop, "groceries", "Kamaliza Trading", 1)
        val filed = AnalyticsRepository.build(data.transactions, data.wallets, rules, settings = data.settings)
        val after = PayeeStateBuilder.build(filed, shop, data.today, justFiled = setOf(newest.id))
        assertEquals("what was made of it is still said, and can be taken back", newest.id, after.asks!!.id)
        assertNull(after.asks.ask)
        assertEquals(Categories.GROCERIES to true, after.category to after.always)
        assertNull("another time there is nothing to say", page(shop, filed).asks)
    }

    @Test
    fun `in USDT it says what Binance paid`() {
        val music = page("d:SPOTIFY FAMILY", currency = "USDT")
        assertEquals(9_990_000L to 1, music.shown.minor to music.shown.times)
        assertEquals("USDT", music.currency)
        assertTrue(music.sameEachTime)
    }

    @Test
    fun `a name nothing went to has nothing to show`() {
        assertTrue(page("n:NOBODY").nothing)
    }

    @Test
    fun `what leads there says how often and how much`() {
        val paid = payments("Hillview Market")
        val total = Money.format(paid.sumOf { it.amountMinor }, LedgerRow.RWF)
        val market = link("n:HILLVIEW MARKET")
        assertEquals("All payments to Hillview Market" to "${paid.size} since July, $total in all", market.title to market.inShort)
        assertEquals("Everything from Brightwave Ltd" to "6 since July, 5,190,000 RWF in all", link("n:BRIGHTWAVE LTD").run { title to inShort })
        assertEquals("Everything with Sandrine Uwera" to "5 since October", link("n:SANDRINE UWERA").run { title to inShort })
        assertEquals("Everything with KIVU BET Ltd", link("n:KIVU BET LTD", data.bettingLedger).title)
        val once = without { it.counterparty == "Hillview Market" && it.id != paid[1].id }
        assertEquals("Once, on 12 December", link("n:HILLVIEW MARKET", once).inShort)
    }

    @Test
    fun `since when is only as exact as it needs to be`() {
        val today = data.today
        assertEquals("since 3 December", PayeeStateBuilder.since(LocalDate.of(2026, 12, 3), today))
        assertEquals("since July", PayeeStateBuilder.since(LocalDate.of(2026, 7, 4), today))
        assertEquals("since July 2025", PayeeStateBuilder.since(LocalDate.of(2025, 7, 4), today))
    }
}
