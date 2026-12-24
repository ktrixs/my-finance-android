package app.myfinance.data

import android.app.Application
import app.myfinance.data.db.TransactionEntity
import app.myfinance.ingest.binance.BinanceEntries
import app.myfinance.ingest.binance.BinanceMoves
import app.myfinance.ingest.binance.CryptoMove
import app.myfinance.ingest.binance.PayRecord
import app.myfinance.ingest.binance.UsdtPrices
import app.myfinance.insights.BinanceBook
import app.myfinance.insights.UsdtBuy
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Saying which payment bought USDT, when Binance has already told the app of that USDT: it must not be there twice.
 * Names and amounts are made up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RecordBuyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }
    private val transactions get() = app.db.transactions()
    private val paidAt = Instant.parse("2026-12-05T15:00:00Z")
    private val hour = 60 * 60 * 1000L
    private var payment = 0L

    @Before
    fun payTheAgent() = runBlocking {
        app.ledger.setUpWallets(momo = true, imBank = false, binance = true)
        payment = app.ledger.addManual(
            ManualEntry(
                wallet = Wallet.MOMO, currency = "RWF", direction = Direction.DEBIT, kind = TxKind.EXPENSE, amount = BigDecimal(73_000),
                fee = BigDecimal.ZERO, description = "Cash for the agent", at = paidAt.atOffset(ZoneOffset.ofHours(2)),
            ),
        )
    }

    @After
    fun close() = app.close()

    private suspend fun moves() =
        BinanceMoves(BinanceEntries(transactions, app.db.wallets(), ZoneId.of("Africa/Kigali")), UsdtPrices { _, _ -> null })

    /** What an agent sends by Binance Pay, [after] the payment. */
    private fun sentByAgent(usdt: String, after: Long = hour, id: String = "P1") = runBlocking {
        moves().save(PayRecord(id, paid = false, refund = false, purchase = false, paidAt.toEpochMilli() + after, mapOf("USDT" to BigDecimal(usdt)), "River_Fox"), paidAt.toEpochMilli() + after)
    }

    private fun bought(usdt: String) = runBlocking { app.binance.recordBuy(payment, BigDecimal(usdt)) }

    private fun onBinance(): List<TransactionEntity> = runBlocking { transactions.allActive().filter { it.currency == BinanceBook.CURRENCY } }

    private fun paymentRow() = runBlocking { transactions.byId(payment)!! }

    @Test
    fun `USDT the agent sent is the USDT you bought`() {
        sentByAgent("49.9")
        val id = bought("50")
        val row = onBinance().single()
        assertEquals(row.id, id)
        assertEquals("what Binance says stays", 49_900_000L, row.amountMinor)
        assertEquals(payment, row.conversionId)
        assertEquals(row.id, paymentRow().conversionId)
    }

    @Test
    fun `a transfer from the agent's wallet is too`() {
        runBlocking { moves().save(CryptoMove("7001", deposit = true, "USDT", BigDecimal("50"), paidAt.toEpochMilli() - hour, network = "BSC"), paidAt.toEpochMilli()) }
        assertEquals(onBinance().single().id, bought("50"))
        assertEquals(payment, onBinance().single().conversionId)
    }

    @Test
    fun `the closest in time is taken, and only once`() {
        sentByAgent("50", after = 5 * hour, id = "P1")
        sentByAgent("50", after = 2 * hour, id = "P2")
        val id = bought("50")
        assertEquals("P2", onBinance().single { it.id == id }.externalId)
        assertNull("a payment buys once", bought("50"))
        assertEquals(2, onBinance().size)
    }

    @Test
    fun `other USDT is not taken for it, so what you say is added`() {
        sentByAgent("48", id = "P1")
        sentByAgent("50", after = 30 * hour, id = "P2")
        runBlocking {
            moves().save(PayRecord("P3", paid = false, refund = true, purchase = true, paidAt.toEpochMilli() + hour, mapOf("USDT" to BigDecimal("50")), "NOVA SHOP"), paidAt.toEpochMilli() + hour)
        }
        val id = bought("50")
        val row = onBinance().single { it.id == id }
        assertEquals(SourceChannel.MANUAL, row.source)
        assertEquals(50_000_000L, row.amountMinor)
        assertEquals(4, onBinance().size)
    }

    @Test
    fun `undone, the USDT Binance told of stays and the payment counts as spending again`() {
        sentByAgent("50")
        val id = bought("50")!!
        val buy = UsdtBuy(payment, id, Wallet.MOMO, rwfMinor = 73_000, usdtMinor = 50_000_000, paidAt.atOffset(ZoneOffset.UTC).toLocalDateTime())
        runBlocking { app.binance.undoBuy(buy) }
        assertNull(paymentRow().conversionId)
        assertEquals("linked to itself, so a sync doesn't pair it again", id, onBinance().single().conversionId)
        assertNotEquals("said again, it is added", id, bought("50"))
    }
}
