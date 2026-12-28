package app.myfinance.ui.sort

import android.app.Application
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.data.TestLedger
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** One tap files a payment and all others to its payee, and the next one takes that back. Shops and amounts are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SorterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }
    private val sorter by lazy { Sorter(app.analytics, app.scope) }

    @Before
    fun pay() = runBlocking {
        paid("KAMALIZA TRADING 000123", 12_500, day = 14)
        paid("INZOZI LTD 000456", 8_000, day = 15)
        paid("KAMALIZA TRADING 000123", 9_000, day = 16)
    }

    @After
    fun close() = app.close()

    private suspend fun paid(shop: String, amount: Int, day: Int) {
        val at = OffsetDateTime.of(2026, 12, day, 12, 30, 5, 0, ZoneOffset.ofHours(2))
        val text = "TxId:327148$day*S*Your payment of $amount RWF to $shop was completed at 2026-12-$day 12:30:05. Balance: 50000 RWF. Fee: 0 RWF.*EN#"
        app.ingestor.ingest(RawMessage(SourceChannel.SMS, text, sender = "M-Money", receivedAt = at), checkBudgets = false)
    }

    private fun ledgerWith(what: String, test: (Ledger) -> Boolean): Ledger = runBlocking {
        try {
            withTimeout(10_000) { app.analytics.ledger.filterNotNull().first(test) }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("never came: $what, but " + app.analytics.ledger.value?.rows?.map { it.says() }, e)
        }
    }

    private fun LedgerRow.says() = "${entity.counterparty} ${entity.amountMinor}: ${categorized.category.name}"

    private fun Ledger.categories(shop: String): List<Category> = rows.filter { it.entity.counterparty!!.startsWith(shop) }.map { it.categorized.category }

    private fun Ledger.newest(shop: String): LedgerRow = rows.first { it.entity.counterparty!!.startsWith(shop) }

    private fun all(): Ledger = ledgerWith("three payments") { it.rows.size == 3 }

    @Test
    fun `one tap files every payment to that shop, and Undo asks again`() {
        val ledger = all()
        assertTrue("the app can't tell what any of them was for", ledger.rows.all { it.unsorted })
        sorter.file(ledger.newest("KAMALIZA").id, Categories.GROCERIES)
        val filed = sorter.filed.value.values.single()
        assertEquals("said at once, before it is saved", "Filed, and the one before too", filed.says)
        val after = ledgerWith("both under Groceries") { it.categories("KAMALIZA") == listOf(Categories.GROCERIES, Categories.GROCERIES) }
        assertEquals("the other shop is still to be sorted", 1, after.rows.count { it.unsorted })

        sorter.undo(filed.id)
        assertTrue(sorter.filed.value.values.single().takenBack)
        ledgerWith("all three to be sorted again") { found -> found.rows.all { it.unsorted } }
        assertTrue("nothing of it is left", runBlocking { app.db.categoryRules().all() }.isEmpty())
    }

    @Test
    fun `only this one leaves the others as they were`() {
        val row = all().newest("KAMALIZA")
        sorter.file(row.id, Categories.HEALTH, everyTime = false)
        assertEquals("Filed, only this one", sorter.filed.value.getValue(row.id).says)
        ledgerWith("one under Health") { it.categories("KAMALIZA") == listOf(Categories.HEALTH, Categories.OTHER) }
        sorter.undo(row.id)
        ledgerWith("neither has a category") { found -> found.rows.all { it.unsorted } }
    }

    @Test
    fun `what was taken back stays in its place until the lists know it, on a slow phone too`() {
        val row = all().newest("KAMALIZA")
        sorter.file(row.id, Categories.GROCERIES)
        ledgerWith("both under Groceries") { it.categories("KAMALIZA").all { c -> c == Categories.GROCERIES } }
        // Nothing is worked out for longer than it is said that it was taken back.
        val busy = List(maxOf(2, Runtime.getRuntime().availableProcessors())) { app.scope.launch(Dispatchers.Default) { Thread.sleep(2_500) } }
        sorter.undo(row.id)
        runBlocking {
            withTimeout(10_000) { sorter.filed.first { it.isEmpty() } }
            assertTrue("gone from the list before it is asked about again", app.analytics.ledger.value!!.newest("KAMALIZA").unsorted)
            busy.joinAll()
        }
    }

    @Test
    fun `Undo brings back where the shop's payments went before`() {
        val row = all().newest("KAMALIZA")
        sorter.file(row.id, Categories.SHOPPING)
        ledgerWith("Shopping") { it.categories("KAMALIZA").all { c -> c == Categories.SHOPPING } }
        sorter.file(row.id, Categories.GROCERIES)
        ledgerWith("Groceries") { it.categories("KAMALIZA").all { c -> c == Categories.GROCERIES } }
        sorter.undo(row.id)
        ledgerWith("Shopping again") { it.categories("KAMALIZA").all { c -> c == Categories.SHOPPING } }
    }

    @Test
    fun `Undo brings back your own pick for one payment`() {
        val row = all().newest("KAMALIZA")
        sorter.file(row.id, Categories.HEALTH, everyTime = false)
        ledgerWith("one under Health") { it.newest("KAMALIZA").categorized.category == Categories.HEALTH }
        sorter.file(row.id, Categories.GROCERIES)
        ledgerWith("both under Groceries") { it.categories("KAMALIZA").all { c -> c == Categories.GROCERIES } }
        sorter.undo(row.id)
        ledgerWith("as it was") { it.categories("KAMALIZA") == listOf(Categories.HEALTH, Categories.OTHER) }
    }

    @Test
    fun `each of those you file can be taken back, in any order`() {
        val ledger = all()
        val kamaliza = ledger.newest("KAMALIZA").id
        val inzozi = ledger.newest("INZOZI").id
        sorter.file(kamaliza, Categories.GROCERIES)
        sorter.file(inzozi, Categories.EDUCATION)
        ledgerWith("both filed") { it.categories("KAMALIZA").all { c -> c == Categories.GROCERIES } && it.categories("INZOZI") == listOf(Categories.EDUCATION) }
        sorter.undo(kamaliza)
        val after = ledgerWith("Kamaliza is asked about again") { it.newest("KAMALIZA").unsorted }
        assertEquals(listOf(Categories.EDUCATION), after.categories("INZOZI"))
        assertEquals(listOf(false, true), listOf(inzozi, kamaliza).map { sorter.filed.value.getValue(it).takenBack })
    }

    @Test
    fun `another answer for the same shop ends the one before`() {
        val (newest, older) = all().rows.filter { it.entity.counterparty!!.startsWith("KAMALIZA") }
        sorter.file(older.id, Categories.GROCERIES)
        sorter.file(newest.id, Categories.HEALTH)
        assertEquals("what it said is no longer so", setOf(newest.id), sorter.filed.value.keys)
        ledgerWith("Health") { it.categories("KAMALIZA").all { c -> c == Categories.HEALTH } }
        sorter.undo(older.id)
        sorter.undo(newest.id)
        ledgerWith("where the first answer put them") { it.categories("KAMALIZA").all { c -> c == Categories.GROCERIES } }
    }

    @Test
    fun `a tap and Undo at once end where they began`() {
        val row = all().newest("KAMALIZA")
        repeat(3) {
            sorter.file(row.id, Categories.GROCERIES)
            sorter.undo(row.id)
            sorter.undo(row.id)
        }
        // What came last has to be what is there in the end.
        sorter.file(all().newest("INZOZI").id, Categories.EDUCATION)
        val after = ledgerWith("Inzozi is filed") { it.categories("INZOZI") == listOf(Categories.EDUCATION) }
        assertTrue(after.rows.filter { it.entity.counterparty!!.startsWith("KAMALIZA") }.all { it.unsorted })
    }

    @Test
    fun `on another page only the last few seconds can still be taken back`() {
        val ledger = all()
        val kamaliza = ledger.newest("KAMALIZA").id
        val inzozi = ledger.newest("INZOZI").id
        sorter.file(kamaliza, Categories.GROCERIES)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        sorter.file(inzozi, Categories.EDUCATION)
        assertEquals("nothing goes while you stay", setOf(kamaliza, inzozi), sorter.filed.value.keys)
        sorter.turnPage()
        assertEquals(setOf(inzozi), sorter.filed.value.keys)
        sorter.undo(kamaliza)
        ledgerWith("both stay filed") { it.categories("KAMALIZA").all { c -> c == Categories.GROCERIES } && it.categories("INZOZI") == listOf(Categories.EDUCATION) }
    }

    @Test
    fun `a list hears only of those that were on it`() = runBlocking {
        val ledger = all()
        sorter.file(ledger.newest("KAMALIZA").id, Categories.GROCERIES)
        assertEquals(setOf(ledger.newest("KAMALIZA").id), sorter.filed { it.unsorted }.first())
        assertEquals(emptySet<Long>(), sorter.filed { it.from == Categories.TRANSPORT }.first())
    }

    @Test
    fun `a payment that is gone can't be filed`() {
        all()
        sorter.file(-5, Categories.GROCERIES)
        assertTrue(sorter.filed.value.isEmpty())
    }
}
