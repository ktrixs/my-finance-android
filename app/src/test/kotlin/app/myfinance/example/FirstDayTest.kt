package app.myfinance.example

import android.app.Application
import app.myfinance.data.Ledger
import app.myfinance.data.TestLedger
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Wallet
import java.math.BigDecimal
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** When the pages show an example, and when they go by what is yours. The message is made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class FirstDayTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }

    @After
    fun close() = app.close()

    private fun setUp(momo: Boolean = true, bank: Boolean = false, binance: Boolean = false) = runBlocking { app.ledger.setUpWallets(momo, bank, binance) }

    private fun shown(what: String, fits: (Ledger) -> Boolean): Ledger = runBlocking {
        try {
            withTimeout(10_000) { app.firstDay.ledger.first(fits) }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("never came: $what", e)
        }
    }

    private fun example() = shown("the example") { it.example != null }

    private fun nothing() = shown("a page with nothing on it") { it.example == null && it.rows.isEmpty() }

    private fun pay() = runBlocking {
        val now = OffsetDateTime.now()
        val at = now.toLocalDateTime().toString().replace('T', ' ').take(19)
        app.ingestor.ingest(
            RawMessage(SourceChannel.SMS, "TxId:3271481001*S*Your payment of 4,000 RWF to HILLVIEW CORNER 052341 was completed at $at. Balance: 50,000 RWF. Fee: 0 RWF.*EN#", sender = "M-Money", receivedAt = now),
            checkBudgets = false,
        )
    }

    @Test
    fun `with MoMo and nothing on it there is an example, until the first message comes`() {
        setUp()
        assertTrue(example().rows.all { Example.has(it.id) })
        pay()
        val yours = shown("the first payment") { it.example == null && it.rows.isNotEmpty() }
        assertEquals(listOf("HILLVIEW CORNER 052341"), yours.rows.map { it.entity.counterparty })
        assertFalse(Example.has(yours.rows.single().id))
    }

    @Test
    fun `all pages show the same one`() {
        setUp()
        assertSame(example(), example())
    }

    @Test
    fun `the bank beside MoMo is no reason against it`() {
        setUp(bank = true)
        assertEquals(setOf(Wallet.MOMO), example().rows.map { it.wallet.type }.toSet())
    }

    @Test
    fun `there is none without MoMo`() {
        setUp(momo = false, bank = true)
        nothing()
    }

    @Test
    fun `there is none once you took it away`() {
        setUp()
        example()
        runBlocking { app.settings.takeExampleAway() }
        nothing()
    }

    @Test
    fun `there is none beside a balance on Binance, which is yours`() {
        setUp(binance = true)
        example()
        runBlocking { app.binance.checkBalance(BigDecimal("120.5")) }
        nothing()
    }

    @Test
    fun `nothing of it gets into what the widget, notifications and backups go by`() {
        setUp()
        example()
        assertTrue(runBlocking { app.analytics.snapshot() }.rows.isEmpty())
        val home = runBlocking { app.home.read() }
        assertNull(home.firstSteps)
        assertNull(home.totalMinor)
        assertTrue(runBlocking { app.db.transactions().observeAll().first() }.isEmpty())
    }
}
