package app.myfinance.ingest

import app.myfinance.data.db.TxStatus
import app.myfinance.parser.Direction
import app.myfinance.parser.ParseResult
import app.myfinance.parser.ParserContext
import app.myfinance.parser.ParserEngine
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

/** Made-up messages in MoMo's real layouts. */
class TransactionMapperTest {
    private val engine = ParserEngine.default()

    private fun parse(body: String) = (
        engine.parse(
            RawMessage(SourceChannel.NOTIFICATION, body, sender = "M-Money"),
            ParserContext(ownerName = "Jean Mugisha"),
        ) as ParseResult.Parsed
        ).transaction

    @Test
    fun `a MoMo payment becomes a row in whole francs, at Kigali time`() {
        val tx = parse(
            "TxId:12345678901*S*Your payment of 2,000 RWF to Test Shop 01234 was completed at " +
                "2026-12-15 09:05:24. Balance: 2,865 RWF. Fee 0 RWF.*EN#",
        )
        val row = TransactionMapper.toEntity(tx, walletId = 7, source = SourceChannel.NOTIFICATION, nowMs = 42)

        assertEquals(7L, row.walletId)
        assertEquals(Direction.DEBIT, row.direction)
        assertEquals(TxKind.EXPENSE, row.kind)
        assertEquals(2_000L, row.amountMinor)
        assertEquals(0L, row.feeMinor)
        assertEquals(2_865L, row.balanceAfterMinor)
        assertEquals(OffsetDateTime.parse("2026-12-15T09:05:24+02:00").toInstant().toEpochMilli(), row.occurredAt)
        assertEquals(7_200, row.utcOffsetSeconds)
        assertEquals("MOMO:id:12345678901", row.dedupKey)
        assertEquals(Template.MOMO_MERCHANT_PAYMENT, row.template)
        assertEquals(SourceChannel.NOTIFICATION, row.source)
        assertEquals(TxStatus.ACTIVE, row.status)
        assertEquals(42L, row.createdAt)
    }

    @Test
    fun `a transfer to a person keeps the fee apart from the amount`() {
        val tx = parse(
            "*165*S*2500 RWF transferred to ALICE UWASE (250780000001) at 2026-03-02 10:15:20 " +
                ".Fee : 100 RWF. Balance: 7400 RWF. *EN#",
        )
        val row = TransactionMapper.toEntity(tx, walletId = 1, source = SourceChannel.SMS, nowMs = 0)
        assertEquals(2_500L, row.amountMinor)
        assertEquals(100L, row.feeMinor)
        assertEquals(7_400L, row.balanceAfterMinor)
        assertEquals("ALICE UWASE", row.counterparty)
        assertTrue(row.dedupKey.startsWith("MOMO:"))
        assertNull(row.valueDate)
    }

    @Test
    fun `wallets get readable names and their usual currency`() {
        assertEquals("MoMo", TransactionMapper.walletDisplayName(Wallet.MOMO, "RWF"))
        assertEquals("MoMo overdraft", TransactionMapper.walletDisplayName(Wallet.MOMO_ADVANCE, "RWF"))
        assertEquals("MoKash", TransactionMapper.walletDisplayName(Wallet.MOKASH, "RWF"))
        assertEquals("I&M Bank", TransactionMapper.walletDisplayName(Wallet.IM_BANK, "RWF"))
        assertEquals("I&M Bank USD", TransactionMapper.walletDisplayName(Wallet.IM_BANK, "USD"))
        assertEquals("USDT", TransactionMapper.defaultCurrency(Wallet.BINANCE))
        assertEquals("RWF", TransactionMapper.defaultCurrency(Wallet.MOMO))
    }
}
