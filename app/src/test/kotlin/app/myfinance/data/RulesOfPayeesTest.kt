package app.myfinance.data

import android.app.Application
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.ui.loans.LoansStateBuilder
import app.myfinance.ui.rules.RulesStateBuilder
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What is filed for good is filed by one rule for each shop or person, whatever their messages call them. Names and amounts are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RulesOfPayeesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }

    @Before
    fun pay() = runBlocking {
        sent("ALINE UWASE", 30_000, day = 10)
        sent("UWASE ALINE", 20_000, day = 12)
        paid("HILLVIEW CORNER 052341", 4_000, day = 13)
        paid("HILLVIEW CORNER 052342", 6_000, day = 14)
    }

    @After
    fun close() = app.close()

    private suspend fun read(text: String, day: Int) {
        val at = OffsetDateTime.of(2026, 12, day, 12, 30, 5, 0, ZoneOffset.ofHours(2))
        app.ingestor.ingest(RawMessage(SourceChannel.SMS, text, sender = "M-Money", receivedAt = at), checkBudgets = false)
    }

    private suspend fun sent(person: String, amount: Int, day: Int) =
        read("*165*S*$amount RWF transferred to $person (250780000001) at 2026-12-$day 12:30:05 .Fee: 100RWF. Balance: 90000RWF.Dial *182*1*3# and send money abroad *EN#", day)

    private suspend fun paid(shop: String, amount: Int, day: Int) =
        read("TxId:327148$day*S*Your payment of $amount RWF to $shop was completed at 2026-12-$day 12:30:05. Balance: 50000 RWF. Fee: 0 RWF.*EN#", day)

    /** What went to Aline by her two spellings, and to the two tills of the shop, once all of it is as the test wants it. */
    private fun ledgerWith(aline: List<Category>? = null, corner: List<Category>? = null): Ledger = runBlocking {
        try {
            withTimeout(10_000) {
                app.analytics.ledger.filterNotNull().first { ledger ->
                    ledger.rows.size == 4 && (aline == null || ledger.of("UWASE") == aline) && (corner == null || ledger.of("HILLVIEW") == corner)
                }
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("never came, but " + app.analytics.ledger.value?.rows?.map { "${it.entity.counterparty}: ${it.categorized.category.name}" } + rules(), e)
        }
    }

    private fun Ledger.of(name: String): List<Category> = rows.filter { name in it.entity.counterparty!! }.map { it.categorized.category }

    private fun Ledger.newest(name: String): LedgerRow = rows.first { name in it.entity.counterparty!! }

    private fun rules(): Map<String, String> = runBlocking { app.db.categoryRules().all() }.associate { it.matchKey to it.categoryKey }

    private fun file(name: String, category: Category): AnalyticsRepository.Before =
        runBlocking { app.analytics.setCategory(ledgerWith().newest(name), category.key, everyTime = true) }

    private fun takeBack(before: AnalyticsRepository.Before) = runBlocking { app.analytics.takeBack(before) }

    private fun twice(category: Category) = listOf(category, category)

    @Test
    fun `someone is filed by one rule, however their name is spelled`() {
        val before = file("UWASE", Categories.HOME_RENT)
        ledgerWith(aline = twice(Categories.HOME_RENT))
        assertEquals(mapOf("n:UWASE ALINE" to "home_rent"), rules())
        // Another answer under the other spelling takes the place of the first.
        val ledger = ledgerWith()
        runBlocking { app.analytics.setCategory(ledger.rows.first { it.entity.counterparty == "ALINE UWASE" }, Categories.EDUCATION.key, everyTime = true) }
        ledgerWith(aline = twice(Categories.EDUCATION))
        assertEquals(mapOf("n:ALINE UWASE" to "education"), rules())
        takeBack(before)
        assertEquals("taken back twice over, nothing is left but what the other answer made", mapOf("n:ALINE UWASE" to "education"), rules())
    }

    @Test
    fun `everything a loan puts them with the people you lend to, and Undo takes them off again`() {
        file("UWASE", Categories.HOME_RENT)
        ledgerWith(aline = twice(Categories.HOME_RENT))
        val before = file("UWASE", Categories.LOANS)
        val ledger = ledgerWith(aline = twice(Categories.LOANS))
        val lendTo = LoansStateBuilder.build(ledger, runBlocking { app.db.categoryRules().all() }).lendPeople.single()
        assertEquals("Uwase Aline", lendTo.name)
        assertEquals("a tap on them opens their page", 2, ledger.byPayee.getValue(lendTo.payee!!).size)
        assertEquals("no other rule is in the way", 1, rules().size)
        takeBack(before)
        ledgerWith(aline = twice(Categories.HOME_RENT))
        assertEquals(mapOf("n:UWASE ALINE" to "home_rent"), rules())
    }

    @Test
    fun `filed elsewhere they are off that list, and Undo puts them back`() {
        runBlocking { app.analytics.addLendPerson("Aline Uwase") }
        ledgerWith(aline = twice(Categories.LOANS))
        val before = file("UWASE", Categories.GIFTS)
        ledgerWith(aline = twice(Categories.GIFTS))
        assertEquals(mapOf("n:UWASE ALINE" to "gifts"), rules())
        takeBack(before)
        ledgerWith(aline = twice(Categories.LOANS))
        assertEquals(mapOf("p:ALINE UWASE" to "loans"), rules())
    }

    @Test
    fun `any rule can be removed on the page of rules`() {
        runBlocking { app.analytics.addLendPerson("Aline Uwase") }
        file("HILLVIEW", Categories.SHOPPING)
        val ledger = ledgerWith(aline = twice(Categories.LOANS), corner = twice(Categories.SHOPPING))
        val listed = RulesStateBuilder.build(runBlocking { app.db.categoryRules().all() }, ledger).rules
        assertEquals(setOf("Aline Uwase" to 2, "Hillview Corner" to 2), listed.map { it.name to it.count }.toSet())
        listed.forEach { runBlocking { app.analytics.removeRule(it.rule.matchKey) } }
        assertEquals(emptyMap<String, String>(), rules())
        ledgerWith(corner = twice(Categories.OTHER))
    }

    @Test
    fun `rules from when every till was a shop of its own go for one, and come back with Undo`() {
        val old = listOf("n:HILLVIEW CORNER 052341" to "shopping", "n:HILLVIEW CORNER 052342" to "eating_out")
        runBlocking {
            old.forEachIndexed { i, (key, category) -> app.db.categoryRules().upsert(CategoryRuleEntity(key, category, "Hillview Corner 05234${i + 1}", i.toLong())) }
        }
        val both = ledgerWith(corner = twice(Categories.EATING_OUT))
        val listed = RulesStateBuilder.build(runBlocking { app.db.categoryRules().all() }, both).rules
        assertEquals(setOf(Triple("Hillview Corner", "052341", 0), Triple("Hillview Corner", "052342", 2)), listed.map { Triple(it.name, it.code, it.count) }.toSet())
        val before = file("HILLVIEW", Categories.GROCERIES)
        ledgerWith(corner = twice(Categories.GROCERIES))
        assertEquals(mapOf("n:HILLVIEW CORNER" to "groceries"), rules())
        takeBack(before)
        ledgerWith(corner = twice(Categories.EATING_OUT))
        assertEquals(old.toMap(), rules())
    }
}
