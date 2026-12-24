package app.myfinance.ingest.binance

import android.app.Application
import androidx.room.Room
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.TxStatus
import app.myfinance.data.db.WalletEntity
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * P2P orders read from Binance go in the ledger once, matched to the MoMo or I&M money that went with them,
 * without counting a buy you typed in twice. Names, numbers and order ids are made up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BinanceOrdersTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private val dao = db.transactions()
    private val kigali = ZoneId.of("Africa/Kigali")
    private val orders = BinanceOrders(dao, db.wallets(), kigali)
    private val now = at(21, 12, 0)

    private val momo = wallet(Wallet.MOMO, "RWF")
    private val bank = wallet(Wallet.IM_BANK, "RWF")
    private val binance = wallet(Wallet.BINANCE, "USDT")

    @After
    fun close() = db.close()

    private fun wallet(type: Wallet, currency: String) =
        runBlocking { db.wallets().insert(WalletEntity(type = type, currency = currency, displayName = type.name)) }

    private fun at(day: Int, hour: Int, minute: Int) = LocalDateTime.of(2026, 12, day, hour, minute).toInstant(ZoneOffset.ofHours(2)).toEpochMilli()

    private fun order(
        number: String,
        atMs: Long,
        buy: Boolean = true,
        usdt: String = "60",
        rwf: String = "87600",
        status: String = "COMPLETED",
        asset: String = "USDT",
        fee: String = "0",
    ) = P2pOrder(
        number = number,
        buy = buy,
        asset = asset,
        fiat = "RWF",
        amount = BigDecimal(usdt),
        totalPrice = BigDecimal(rwf),
        unitPrice = BigDecimal(rwf).divide(BigDecimal(usdt), 2, java.math.RoundingMode.HALF_UP),
        status = status,
        createdAtMs = atMs,
        fee = BigDecimal(fee),
        counterparty = "CryptoKigali",
    )

    private fun money(
        walletId: Long,
        amount: Long,
        atMs: Long,
        key: String,
        direction: Direction = Direction.DEBIT,
        template: Template = if (direction == Direction.DEBIT) Template.MOMO_P2P_SENT else Template.MOMO_RECEIVED,
        source: SourceChannel = SourceChannel.SMS,
        currency: String = "RWF",
        kind: TxKind = if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.INCOME,
        person: String = "ALICE UWASE",
    ): Long = runBlocking {
        dao.insert(
            TransactionEntity(
                walletId = walletId, direction = direction, kind = kind, amountMinor = amount, currency = currency, feeMinor = 0,
                balanceAfterMinor = null, occurredAt = atMs, utcOffsetSeconds = 7200, counterparty = person,
                counterpartyPhone = null, counterpartyBank = null, counterpartyWallet = null, description = null,
                source = source, template = template.takeIf { source != SourceChannel.MANUAL }, externalId = key, dedupKey = key,
                linkedExternalId = null, valueDate = null, overdraftAvailableMinor = null, token = null, createdAt = atMs,
            ),
        )
    }

    private fun typedBuy(usdtMinor: Long, atMs: Long, key: String, note: String? = null): Long = runBlocking {
        val id = money(binance, usdtMinor, atMs, key, Direction.CREDIT, source = SourceChannel.MANUAL, currency = "USDT", kind = TxKind.INTERNAL_TRANSFER)
        if (note != null) dao.setNote(id, note)
        id
    }

    private fun synced(number: String) = runBlocking { dao.findByDedupKey(BinanceOrders.dedupKey(number)) }

    private fun byId(id: Long) = runBlocking { dao.byId(id)!! }

    private fun binanceEntries() = runBlocking { dao.allActive().filter { it.walletId == binance } }

    @Test
    fun `a P2P buy becomes a Binance entry linked to the MoMo payment of its total`() = runBlocking {
        val payment = money(momo, 87_600, at(10, 9, 52), "momo-1")
        money(momo, 87_600, at(12, 9, 52), "momo-2-days-later")
        val applied = orders.apply(listOf(order("901", at(10, 9, 50), fee = "0")), now)
        assertEquals(OrdersApplied(orders = 1, added = 1, adopted = 0, matched = 1), applied)

        val entry = synced("901")!!
        assertEquals(binance, entry.walletId)
        assertEquals(Direction.CREDIT, entry.direction)
        assertEquals(TxKind.INTERNAL_TRANSFER, entry.kind)
        assertEquals(60_000_000L, entry.amountMinor)
        assertEquals(SourceChannel.API, entry.source)
        assertEquals("901", entry.externalId)
        assertEquals("CryptoKigali", entry.counterparty)
        assertEquals("Paid 87,600 RWF, 1,460 RWF per USDT", entry.description)
        assertEquals(7200, entry.utcOffsetSeconds)
        assertEquals(payment, entry.conversionId)
        assertEquals(entry.id, byId(payment).conversionId)

        // Reading the same orders again changes nothing.
        assertEquals(OrdersApplied(1, 0, 0, 1), orders.apply(listOf(order("901", at(10, 9, 50))), now))
        assertEquals(1, binanceEntries().size)
    }

    @Test
    fun `a maker's fee comes off what arrived, and a sale takes its fee on top and links the money that came in`() = runBlocking {
        orders.apply(listOf(order("902", at(11, 8, 0), usdt = "60", fee = "0.06")), now)
        assertEquals(59_940_000L, synced("902")!!.amountMinor)

        val received = money(bank, 29_400, at(12, 15, 20), "im-credit", Direction.CREDIT, template = Template.IMBANK_EMAIL_ALERT)
        orders.apply(listOf(order("903", at(12, 15, 5), buy = false, usdt = "20", rwf = "29400", fee = "0.02")), now)
        val sale = synced("903")!!
        assertEquals(Direction.DEBIT, sale.direction)
        assertEquals(20_000_000L, sale.amountMinor)
        assertEquals(20_000L, sale.feeMinor)
        assertEquals("Got 29,400 RWF, 1,470 RWF per USDT, fee 0.02 USDT", sale.description)
        assertEquals(received, sale.conversionId)
        assertEquals(sale.id, byId(received).conversionId)
    }

    @Test
    fun `a sale paid in parts takes every part from that buyer, and nothing else`() = runBlocking {
        val tried = money(momo, 500, at(12, 15, 2), "try", Direction.CREDIT)
        val first = money(momo, 174_000, at(12, 15, 4), "part-1", Direction.CREDIT)
        money(momo, 120_000, at(12, 15, 5), "someone-else", Direction.CREDIT, person = "PAUL NDAYISABA")
        val second = money(momo, 120_000, at(12, 15, 11), "part-2", Direction.CREDIT)
        val sale = order("915", at(12, 14, 50), buy = false, usdt = "200", rwf = "294000")
        assertEquals(OrdersApplied(orders = 1, added = 1, adopted = 0, matched = 1), orders.apply(listOf(sale), now))
        val entry = synced("915")!!
        assertEquals(first, entry.conversionId)
        assertEquals(listOf(entry.id, entry.id), listOf(first, second).map { byId(it).conversionId })
        assertNull(byId(tried).conversionId)
        // Reading it again leaves the parts as they are.
        assertEquals(OrdersApplied(1, 0, 0, 1), orders.apply(listOf(sale), now))
        assertEquals(entry.id, byId(second).conversionId)
    }

    @Test
    fun `payments to different people never add up to one order`() = runBlocking {
        money(momo, 40_000, at(10, 9, 52), "one")
        money(momo, 47_600, at(10, 9, 53), "two", person = "PAUL NDAYISABA")
        assertEquals(0, orders.apply(listOf(order("916", at(10, 9, 50))), now).matched)
        assertNull(synced("916")!!.conversionId)
    }

    @Test
    fun `only completed USDT orders count, and money too far from the order or of another amount isn't matched`() = runBlocking {
        money(momo, 87_600, at(10, 14, 0), "four-hours-later")
        money(momo, 87_000, at(10, 10, 0), "other-amount")
        val applied = orders.apply(
            listOf(
                order("904", at(10, 9, 50)),
                order("905", at(10, 9, 55), status = "CANCELLED"),
                order("906", at(10, 9, 56), asset = "BTC"),
            ),
            now,
        )
        assertEquals(OrdersApplied(orders = 1, added = 1, adopted = 0, matched = 0), applied)
        assertNull(synced("904")!!.conversionId)
        assertNull(synced("905"))
        assertNull(synced("906"))
    }

    @Test
    fun `two orders of the same total each take their own payment, the closest first`() = runBlocking {
        val first = money(momo, 87_600, at(10, 9, 51), "first")
        val second = money(momo, 87_600, at(10, 10, 31), "second")
        orders.apply(listOf(order("907", at(10, 10, 30)), order("908", at(10, 9, 50))), now)
        assertEquals(first, synced("908")!!.conversionId)
        assertEquals(second, synced("907")!!.conversionId)
    }

    @Test
    fun `money you moved to MoMo to buy with isn't the payment, the cash-out to the seller is`() = runBlocking {
        // Moved from I&M for exactly the order, then handed to the seller's agent a little later.
        val moved = money(bank, 87_600, at(10, 9, 48), "bank-1", template = Template.IMBANK_EMAIL_ALERT, source = SourceChannel.EMAIL)
        val known = money(
            bank, 87_600, at(10, 9, 49), "bank-2", template = Template.IMBANK_EMAIL_ALERT, source = SourceChannel.EMAIL,
            kind = TxKind.INTERNAL_TRANSFER,
        )
        val paid = money(momo, 87_600, at(10, 10, 5), "momo-1", template = Template.MOMO_CASH_OUT)
        orders.apply(listOf(order("901", at(10, 9, 50))), now, ownTransfers = setOf(moved))
        assertEquals(paid, synced("901")!!.conversionId)
        assertNull(byId(moved).conversionId)
        assertNull(byId(known).conversionId)
    }

    @Test
    fun `a buy you recorded from its payment is taken over, not counted twice`() = runBlocking {
        val payment = money(momo, 87_600, at(10, 9, 52), "momo-typed")
        val typed = typedBuy(59_500_000, at(10, 9, 52), "BINANCE:manual:1", note = "For school fees")
        dao.setConversion(typed, payment)
        dao.setConversion(payment, typed)

        val applied = orders.apply(listOf(order("909", at(10, 9, 50))), now)
        assertEquals(OrdersApplied(orders = 1, added = 0, adopted = 1, matched = 1), applied)
        val entries = binanceEntries()
        assertEquals(1, entries.size)
        val entry = entries.single()
        assertEquals(typed, entry.id)
        assertEquals(SourceChannel.API, entry.source)
        assertEquals(60_000_000L, entry.amountMinor)
        assertEquals("For school fees", entry.note)
        assertEquals(payment, entry.conversionId)
        assertEquals(BinanceOrders.dedupKey("909"), entry.dedupKey)
    }

    @Test
    fun `a buy you typed in by hand near the order is taken over too`() = runBlocking {
        val typed = typedBuy(59_800_000, at(10, 18, 0), "BINANCE:manual:2")
        typedBuy(25_000_000, at(10, 18, 5), "BINANCE:manual:other-amount")
        val applied = orders.apply(listOf(order("910", at(10, 9, 50))), now)
        assertEquals(1, applied.adopted)
        assertEquals(typed, synced("910")!!.id)
        assertEquals(2, binanceEntries().size)
    }

    @Test
    fun `a payment that arrives after the sync is matched on the next one`() = runBlocking {
        orders.apply(listOf(order("911", at(10, 9, 50))), now)
        assertNull(synced("911")!!.conversionId)
        val payment = money(bank, 87_600, at(10, 11, 30), "late-email", template = Template.IMBANK_EMAIL_ALERT)
        assertEquals(1, orders.apply(listOf(order("911", at(10, 9, 50))), now).matched)
        assertEquals(payment, synced("911")!!.conversionId)
    }

    @Test
    fun `a buy you typed in after the sync read it is merged into the synced one`() = runBlocking {
        orders.apply(listOf(order("912", at(10, 9, 50))), at(10, 9, 55))
        val payment = money(momo, 87_600, at(10, 9, 52), "momo-after")
        val typed = typedBuy(60_000_000, at(10, 9, 52), "BINANCE:manual:3", note = "P2P")
        dao.setConversion(typed, payment)
        dao.setConversion(payment, typed)

        val applied = orders.apply(listOf(order("912", at(10, 9, 50))), now)
        assertEquals(OrdersApplied(orders = 1, added = 0, adopted = 1, matched = 1), applied)
        val entry = synced("912")!!
        assertEquals(payment, entry.conversionId)
        assertEquals(entry.id, byId(payment).conversionId)
        assertEquals("P2P", entry.note)
        assertEquals(TxStatus.VOID, byId(typed).status)
        assertEquals(1, binanceEntries().size)
    }

    @Test
    fun `an entry you removed stays removed, and one you said no payment went with isn't matched`() = runBlocking {
        orders.apply(listOf(order("913", at(10, 9, 50)), order("914", at(11, 9, 50))), at(11, 10, 0))
        dao.markVoid(synced("913")!!.id)
        val none = synced("914")!!.id
        dao.setConversion(none, none)
        money(momo, 87_600, at(10, 9, 52), "would-match-913")
        money(momo, 87_600, at(11, 9, 52), "would-match-914")

        val applied = orders.apply(listOf(order("913", at(10, 9, 50)), order("914", at(11, 9, 50))), now)
        assertEquals(OrdersApplied(orders = 2, added = 0, adopted = 0, matched = 0), applied)
        assertEquals(TxStatus.VOID, synced("913")!!.status)
        assertEquals(none, synced("914")!!.conversionId)
    }

    @Test
    fun `without a Binance wallet nothing is written`() = runBlocking {
        val empty = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val applied = BinanceOrders(empty.transactions(), empty.wallets(), kigali).apply(listOf(order("915", at(10, 9, 50))), now)
            assertEquals(OrdersApplied(1, 0, 0, 0), applied)
            assertEquals(0, empty.transactions().count())
        } finally {
            empty.close()
        }
    }

    @Test
    fun `the rate is the order's own price, for RWF orders only`() {
        assertEquals(0, BigDecimal("1460.00").compareTo(BinanceOrders.rwfRate(order("916", 0))))
        assertNull(BinanceOrders.rwfRate(order("917", 0).copy(fiat = "USD")))
    }
}
