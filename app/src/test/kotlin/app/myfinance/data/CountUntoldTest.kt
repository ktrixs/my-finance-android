package app.myfinance.data

import android.app.Application
import app.myfinance.ingest.imap.AlertEmail
import app.myfinance.ingest.imap.AlertEmails
import app.myfinance.insights.Analytics
import app.myfinance.insights.Untold
import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Money that left I&M without an alert is counted once you say so, and never twice. Names, references and amounts are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class CountUntoldTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }
    private val template = requireNotNull(javaClass.getResource("/fixtures/imbank/alert_layout_2026_12.html")).readText()
    private val today = LocalDate.of(2026, 12, 21)

    @After
    fun close() = app.close()

    private suspend fun alert(amount: String, reference: String, at: String, balance: String, day: String = "09") {
        val body = mapOf(
            "BANNER" to "Debit", "GREETING_NAME" to "MUGISHA JEAN", "ACCOUNT" to "1234*****56", "REFERENCE" to reference, "BRANCH" to "KIGALI HQ",
            "DESCRIPTION" to "MB EKASH TO ALICE UWASE PDF", "AMOUNT" to amount, "CURRENCY" to "RWF", "VALUE_DATE" to "$day-12-2026", "AS_AT" to at, "BALANCE" to balance,
        ).entries.fold(template) { acc, (k, v) -> acc.replace("{{$k}}", v) }
        val (hour, minute) = at.split(":").map(String::toInt)
        val sent = Instant.parse("2026-12-${day}T%02d:%02d:30Z".format(hour - 2, minute))
        app.ingestor.ingest(AlertEmails.toRawMessage(AlertEmail("iMbanking@imbank.co.rw", "IMBank RW Transaction Alert [Debit: $amount RWF]", body, sent)), checkBudgets = false)
    }

    private fun ledgerWith(what: String, test: (Ledger) -> Boolean): Ledger = runBlocking {
        try {
            withTimeout(10_000) { app.analytics.ledger.filterNotNull().first(test) }
        } catch (e: TimeoutCancellationException) {
            throw AssertionError("never came: $what, but " + app.analytics.ledger.value?.rows?.map { "${it.entity.occurredAt} ${it.entity.source} ${it.entity.amountMinor}" }, e)
        }
    }

    private fun Ledger.spent() = Analytics.month(inRwf, YearMonth.from(today), "RWF", today).spentMinor

    private fun missing(ledger: Ledger): List<Untold> = ledger.untold(today)

    @Test
    fun `a payment without an alert counts once you say so, and no longer once you take it out`() {
        runBlocking {
            alert("2,000.00", "2010 / 0268301", "07:30", "240,300.00")
            alert("2,000.00", "2010 / 0268309", "19:40", "58,260.00")
        }
        val before = ledgerWith("two alerts") { it.rows.size == 2 }
        assertEquals(4_000L, before.spent())
        val untold = missing(before).single()
        assertEquals(-180_040L, untold.minor)

        val id = runBlocking { app.ledger.count(untold) }
        val counted = ledgerWith("the payment itself") { it.rows.size == 3 }
        val row = counted.rows.first { it.id == id }
        assertEquals(184_040L, counted.spent())
        assertEquals(emptyList<Untold>(), missing(counted))
        assertEquals("on the day the balance first showed it", LocalDate.of(2026, 12, 9), row.categorized.txn.date)
        assertTrue("it asks what it was for", row.unsorted && row.countedByYou && row.entity.direction == Direction.DEBIT)
        val bank = runBlocking { app.ledger.walletSummaries.first() }.single { it.wallet.type == Wallet.IM_BANK }
        assertEquals("the bank says what is on the account, not this", 58_260L, bank.balanceMinor)

        runBlocking { app.ledger.remove(id) }
        val after = ledgerWith("it gone again") { it.rows.size == 2 }
        assertEquals(4_000L, after.spent())
        assertEquals(listOf(untold), missing(after))
    }

    @Test
    fun `an alert that comes after all takes its place`() {
        runBlocking {
            alert("2,000.00", "2010 / 0268301", "07:30", "240,300.00")
            alert("2,000.00", "2010 / 0268309", "19:40", "58,260.00")
        }
        val untold = missing(ledgerWith("two alerts") { it.rows.size == 2 }).single()
        val id = runBlocking { app.ledger.count(untold) }
        ledgerWith("it counted") { ledger -> ledger.rows.any { it.id == id } }
        runBlocking { alert("180,000.00", "2010 / 0268305", "12:10", "60,280.00") }
        val told = ledgerWith("the alert in its place") { ledger -> ledger.rows.none { it.id == id } && ledger.rows.size == 3 }
        assertEquals("the same left the account, however it is told", 184_040L, told.spent())
        assertEquals(emptyList<Untold>(), missing(told))
    }

    @Test
    fun `tapped twice it still counts once`() {
        runBlocking {
            alert("2,000.00", "2010 / 0268301", "07:30", "240,300.00")
            alert("2,000.00", "2010 / 0268309", "19:40", "58,260.00")
        }
        val untold = missing(ledgerWith("two alerts") { it.rows.size == 2 }).single()
        val ids = runBlocking { listOf(app.ledger.count(untold), app.ledger.count(untold)) }
        val ledger = ledgerWith("one of the two") { found -> found.rows.count { it.id in ids } == 1 && runBlocking { app.db.transactions().byId(ids[1]) } != null }
        assertEquals(184_040L, ledger.spent())
    }
}
