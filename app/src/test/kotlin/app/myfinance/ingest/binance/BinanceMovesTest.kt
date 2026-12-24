package app.myfinance.ingest.binance

import android.app.Application
import androidx.room.Room
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletEntity
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import kotlinx.coroutines.runBlocking
import org.json.JSONException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId

/**
 * Deposits, withdrawals and Binance Pay go in the ledger once each, valued in USDT, and take over what you had typed in
 * for them. Names, addresses and amounts are made up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BinanceMovesTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java).allowMainThreadQueries().build()
    private val dao = db.transactions()
    private val binance = runBlocking { db.wallets().insert(WalletEntity(type = Wallet.BINANCE, currency = "USDT", displayName = "Binance")) }
    private val entries = BinanceEntries(dao, db.wallets(), ZoneId.of("Africa/Kigali"))
    private val priced = HashMap(mapOf("SOLUSDT" to BigDecimal("126.4"), "BNBUSDT" to BigDecimal("600")))
    private val at = Instant.parse("2026-12-05T16:20:45Z").toEpochMilli()
    private val now = at + 24 * 60 * 60 * 1000

    @After
    fun close() = db.close()

    /** As one sync does it: prices are asked for afresh. */
    private fun moves() = BinanceMoves(entries, UsdtPrices { symbol, _ -> priced[symbol] })

    private fun save(move: CryptoMove) = runBlocking { moves().save(move, now) }

    private fun save(payment: PayRecord) = runBlocking { moves().save(payment, now) }

    private fun rows() = runBlocking { dao.allActive() }

    private fun typed(
        usdt: String,
        direction: Direction,
        kind: TxKind,
        atMs: Long = at - 3 * 60 * 60 * 1000,
        change: TransactionEntity.() -> TransactionEntity = { this },
    ): Long = runBlocking {
        dao.insert(
            TransactionEntity(
                walletId = binance, direction = direction, kind = kind, amountMinor = BigDecimal(usdt).movePointRight(6).toLong(), currency = "USDT",
                feeMinor = 0, balanceAfterMinor = null, occurredAt = atMs, utcOffsetSeconds = 7200, counterparty = null, counterpartyPhone = null,
                counterpartyBank = null, counterpartyWallet = null, description = "Typed in", source = SourceChannel.MANUAL, template = null,
                externalId = null, dedupKey = "typed:$usdt:$atMs", linkedExternalId = null, valueDate = null, overdraftAvailableMinor = null,
                token = null, createdAt = 5,
            ).change(),
        )
    }

    private val deposit = CryptoMove("7001", deposit = true, "USDT", BigDecimal("42.5"), at, network = "BSC")
    private val withdrawal = CryptoMove(
        "w1", deposit = false, "SOL", BigDecimal("0.5"), at,
        fee = BigDecimal("0.01"), network = "SOL", sentTo = "0x12ab34cd56ef7890ab12cd34ef567890ab12cd34",
    )

    @Test
    fun `crypto from another wallet is on Binance, and neither spending nor income`() {
        assertTrue(save(deposit))
        val row = rows().single()
        assertEquals(42_500_000L, row.amountMinor)
        assertEquals(Direction.CREDIT, row.direction)
        assertEquals(TxKind.INTERNAL_TRANSFER, row.kind)
        assertEquals(Template.BINANCE_DEPOSIT, row.template)
        assertEquals(SourceChannel.API, row.source)
        assertEquals(at, row.occurredAt)
        assertEquals(7200, row.utcOffsetSeconds)
        assertEquals("On BSC", row.description)
        assertNull("Binance doesn't say where it came from", row.counterparty)
    }

    @Test
    fun `other coins count in USDT at the price of their day, and so does what sending took`() {
        assertTrue(save(withdrawal))
        val row = rows().single()
        assertEquals(63_200_000L, row.amountMinor)
        assertEquals(1_264_000L, row.feeMinor)
        assertEquals(Direction.DEBIT, row.direction)
        assertEquals("0x12ab…cd34", row.counterparty)
        assertEquals("0.5 SOL on SOL, at 126.4 USDT each", row.description)
    }

    @Test
    fun `a coin without a price waits for a sync that finds one`() {
        val price = priced.remove("SOLUSDT")!!
        assertFalse(save(withdrawal))
        assertTrue(rows().isEmpty())
        priced["SOLUSDT"] = price
        assertTrue(save(withdrawal))
        assertEquals(1, rows().size)
    }

    @Test
    fun `what was read is not added again, nor what you removed`() {
        assertTrue(save(deposit))
        assertFalse(save(deposit))
        assertEquals(1, rows().size)
        runBlocking { dao.markVoid(rows().single().id) }
        assertFalse(save(deposit))
        assertTrue(rows().isEmpty())
    }

    @Test
    fun `USDT you typed in as bought is taken over with its link, note and category`() {
        val id = typed("42", Direction.CREDIT, TxKind.INTERNAL_TRANSFER) { copy(conversionId = 77, note = "From the agent", categoryKey = "savings") }
        assertTrue(save(deposit))
        val row = rows().single()
        assertEquals(id, row.id)
        assertEquals("BINANCE:deposit:7001", row.dedupKey)
        assertEquals(42_500_000L, row.amountMinor)
        assertEquals(at, row.occurredAt)
        assertEquals(77L, row.conversionId)
        assertEquals("From the agent", row.note)
        assertEquals("savings", row.categoryKey)
        assertEquals(5L, row.createdAt)
        assertFalse("read again, it is still the same one", save(deposit))
    }

    @Test
    fun `what you typed keeps its own words as a note, and what it was`() {
        typed("63.2", Direction.DEBIT, TxKind.EXPENSE)
        // You said it was spending; a transfer of the same amount could be another one.
        assertTrue(save(withdrawal))
        assertEquals(2, rows().size)

        typed("20", Direction.CREDIT, TxKind.INCOME, atMs = at + 1_000)
        assertTrue(save(deposit.copy(id = "7002", amount = BigDecimal("20"))))
        val income = rows().single { it.amountMinor == 20_000_000L }
        assertEquals(TxKind.INCOME, income.kind)
        assertEquals("Typed in", income.note)
        assertEquals("On BSC", income.description)
    }

    @Test
    fun `another amount or another day is another one`() {
        typed("41", Direction.CREDIT, TxKind.INTERNAL_TRANSFER)
        typed("42.5", Direction.CREDIT, TxKind.INTERNAL_TRANSFER, atMs = at - 25 * 60 * 60 * 1000)
        typed("42.5", Direction.DEBIT, TxKind.INTERNAL_TRANSFER)
        assertTrue(save(deposit))
        assertEquals(4, rows().size)
    }

    private val bought = PayRecord("P1", paid = true, refund = false, purchase = true, at, mapOf("USDT" to BigDecimal("10"), "BNB" to BigDecimal("0.01")), "NOVA SHOP")

    @Test
    fun `what you buy with Binance Pay is spending, in all the coins it took`() {
        assertTrue(save(bought))
        val row = rows().single()
        assertEquals(16_000_000L, row.amountMinor)
        assertEquals(TxKind.EXPENSE, row.kind)
        assertEquals(Template.BINANCE_PAY_PURCHASE, row.template)
        assertEquals("NOVA SHOP", row.counterparty)
        assertEquals("Binance Pay, 0.01 BNB", row.description)
    }

    @Test
    fun `money between people and a refund say which way they went`() {
        fun pay(id: String, paid: Boolean, refund: Boolean = false, purchase: Boolean = false) =
            PayRecord(id, paid, refund, purchase, at, mapOf("USDT" to BigDecimal(5 + rows().size)), "River_Fox")
        save(pay("A", paid = true))
        save(pay("B", paid = false))
        save(pay("C", paid = false, refund = true, purchase = true))
        // Paid by the app of a shop to you: that is income, not a purchase.
        save(pay("D", paid = false, purchase = true))
        val (a, b, c, d) = listOf("A", "B", "C", "D").map { id -> rows().single { it.externalId == id } }
        assertEquals(listOf(TxKind.EXPENSE, TxKind.INCOME, TxKind.REFUND, TxKind.INCOME), listOf(a, b, c, d).map { it.kind })
        assertEquals(
            listOf(Template.BINANCE_PAY_TRANSFER, Template.BINANCE_PAY_TRANSFER, Template.BINANCE_PAY_PURCHASE, Template.BINANCE_PAY_TRANSFER),
            listOf(a, b, c, d).map { it.template },
        )
        assertEquals("Binance Pay", a.description)
    }

    @Test
    fun `a purchase in both Binance's emails and its history counts once`() {
        val card = BinanceEntry(
            Template.BINANCE_CARD_PAYMENT, Direction.DEBIT, TxKind.EXPENSE, BigDecimal("16.3"), at - 60_000, SourceChannel.EMAIL,
            dedupKey = "BINANCE:card:1", with = "NOVA SHOP",
        )
        assertTrue(runBlocking { entries.save(card, now) })
        assertFalse(save(bought))
        assertEquals(Template.BINANCE_CARD_PAYMENT, rows().single().template)
        // The same amount with the card an hour later is another purchase, and so is the same one twice.
        assertTrue(runBlocking { entries.save(card.copy(atMs = at + 60 * 60_000, dedupKey = "BINANCE:card:2"), now) })
        assertTrue(runBlocking { entries.save(card.copy(atMs = at + 61 * 60_000, dedupKey = "BINANCE:card:3"), now) })
        assertEquals(3, rows().size)
    }

    private class Reader(
        private val deposits: (Long, Long) -> List<CryptoMove> = { _, _ -> emptyList() },
        private val withdrawals: (Long, Long) -> List<CryptoMove> = { _, _ -> emptyList() },
        private val payments: (Long, Long) -> List<PayRecord> = { _, _ -> emptyList() },
    ) : BinanceReader {
        override fun permissions() = error("Not asked for")
        override fun wallets() = error("Not asked for")
        override fun btcPriceInUsdt() = error("Not asked for")
        override fun p2pOrders(buy: Boolean, fromMs: Long, toMs: Long) = error("Not asked for")
        override fun deposits(fromMs: Long, toMs: Long) = deposits.invoke(fromMs, toMs)
        override fun withdrawals(fromMs: Long, toMs: Long) = withdrawals.invoke(fromMs, toMs)
        override fun payments(fromMs: Long, toMs: Long) = payments.invoke(fromMs, toMs)
    }

    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `half a year is read in stretches that leave no gap`() {
        val asked = ArrayList<Pair<Long, Long>>()
        val reader = Reader(deposits = { from, to -> asked += from to to; emptyList() })
        assertEquals(MovesRead(0, null), runBlocking { moves().read(reader, now - 179 * day, now) })
        assertEquals(3, asked.size)
        assertEquals(now - 179 * day, asked.first().first)
        assertEquals(now, asked.last().second)
        assertTrue(asked.all { (from, to) -> to - from < 90 * day })
        assertTrue(asked.zipWithNext().all { (a, b) -> b.first == a.second + 1 })
    }

    @Test
    fun `what Binance doesn't give holds back nothing else, and is told`() {
        fun read(reader: Reader) = runBlocking { moves().read(reader, now - 40 * day, now) }
        val noWithdrawals = read(
            Reader(
                deposits = { _, _ -> listOf(deposit) },
                withdrawals = { _, _ -> throw BinanceProblem("Binance asked the app to slow down.", retry = true) },
                payments = { _, _ -> listOf(bought) },
            ),
        )
        assertEquals(MovesRead(2, "Your withdrawals couldn't be read. Binance asked the app to slow down."), noWithdrawals)
        assertNotNull(rows().single { it.externalId == "7001" })

        val oddly = read(Reader(deposits = { _, _ -> throw JSONException("?") }, payments = { _, _ -> throw JSONException("?") }))
        assertEquals("Your deposits and Binance Pay payments couldn't be read. Binance answered in a way the app doesn't understand.", oddly.error)
        assertEquals(MovesRead(0, null), read(Reader(deposits = { _, _ -> listOf(deposit) }, payments = { _, _ -> listOf(bought) })))
    }

    @Test
    fun `an address is short enough to read and an email stays whole`() {
        assertEquals("0x12ab…cd34", BinanceMoves.shortAddress("0x12ab34cd56ef7890ab12cd34ef567890ab12cd34"))
        assertEquals("someone.with.a.long.name@mail.example", BinanceMoves.shortAddress("someone.with.a.long.name@mail.example"))
        assertEquals("123456789", BinanceMoves.shortAddress("123456789"))
    }
}
