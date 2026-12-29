package app.myfinance.data.backup

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletEntity
import app.myfinance.insights.RateSource
import app.myfinance.insights.UsdtRate
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The spreadsheet export: one row per transaction, safe to open in Excel. Names are made up. */
class CsvExportTest {
    private val momo = WalletEntity(id = 1, type = Wallet.MOMO, currency = "RWF", displayName = "MoMo")
    private val binance = WalletEntity(id = 2, type = Wallet.BINANCE, currency = "USDT", displayName = "Binance")

    private fun tx(
        id: Long,
        wallet: WalletEntity,
        amount: Long,
        direction: Direction = Direction.DEBIT,
        counterparty: String? = null,
        description: String? = null,
        note: String? = null,
        fee: Long = 0,
        template: Template? = Template.MOMO_MERCHANT_PAYMENT,
    ) = TransactionEntity(
        id = id,
        walletId = wallet.id,
        direction = direction,
        kind = if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.INCOME,
        amountMinor = amount,
        currency = wallet.currency,
        feeMinor = fee,
        balanceAfterMinor = if (wallet.type == Wallet.MOMO) 41_500 else null,
        // 21 Dec 2026, 14:05 in Kigali.
        occurredAt = 1_797_854_700_000,
        utcOffsetSeconds = 7_200,
        counterparty = counterparty,
        counterpartyPhone = null,
        counterpartyBank = null,
        counterpartyWallet = null,
        description = description,
        source = if (wallet.type == Wallet.BINANCE) SourceChannel.MANUAL else SourceChannel.SMS,
        template = template,
        externalId = "ref$id",
        dedupKey = "k$id",
        linkedExternalId = null,
        valueDate = null,
        overdraftAvailableMinor = null,
        token = null,
        createdAt = 0,
        note = note,
    )

    private fun csv(vararg txs: TransactionEntity, rules: List<CategoryRuleEntity> = emptyList(), rate: UsdtRate? = null): List<String> {
        val rows = AnalyticsRepository.build(txs.toList(), listOf(momo, binance), rules, usdtRate = rate).rows
        val out = StringBuilder()
        CsvExport.write(rows, out)
        assertTrue(out.startsWith("\uFEFF"))
        return out.removePrefix("\uFEFF").split("\r\n").dropLast(1)
    }

    @Test
    fun `money out is negative, money in positive, with the category the app shows`() {
        val lines = csv(
            tx(1, momo, 3_500, counterparty = "SAMPLE SHOP", fee = 100),
            tx(2, binance, 12_500_000, direction = Direction.CREDIT, description = "Sold USDT", template = null),
            rules = listOf(CategoryRuleEntity("n:SAMPLE SHOP", "groceries", "Sample Shop", 0)),
        )
        assertEquals(CsvExport.HEADER.joinToString(","), lines[0])
        assertEquals("2026-12-21,14:05,MoMo,Sample Shop,Groceries,Spending,,-3500,100,RWF,41500,Sample Shop,,,,Your rule,ref1,-3500,-3500", lines[1])
        assertEquals("2026-12-21,14:05,Binance,Sold USDT,Other income,Income,,12.5,0,USDT,,,,Sold USDT,,Not sorted yet,ref2,,", lines[2])
        assertEquals(3, lines.size)
    }

    @Test
    fun `the last column adds up in RWF, with Binance at its rate`() {
        val rate = UsdtRate(BigDecimal("1460"), RateSource.TYPED, null)
        val card = tx(2, binance, 12_500_000, counterparty = "SUNSET BOOKS", template = Template.BINANCE_CARD_PAYMENT)
        val lines = csv(tx(1, momo, 3_500, counterparty = "SAMPLE SHOP"), card, rate = rate)
        assertEquals(listOf("Amount in RWF" to "Counted in RWF", "-3500" to "-3500", "-18250" to "-18250"), lines.map { line -> line.split(',').takeLast(2).let { it[0] to it[1] } })
        assertTrue(lines[2], ",-12.5,0,USDT," in lines[2])
    }

    @Test
    fun `commas, quotes and line breaks stay inside their cell`() {
        val line = csv(tx(1, momo, 500, counterparty = "SAMPLE SHOP", note = "Lunch, \"big\" one\nwith friends"))[1]
        assertTrue(line, line.endsWith(",\"Lunch, \"\"big\"\" one\nwith friends\",The app,ref1,-500,-500"))
    }

    @Test
    fun `text that looks like a formula can't run as one`() {
        assertEquals("'=HYPERLINK(\"x\")".let { "\"" + it.replace("\"", "\"\"") + "\"" }, CsvExport.text("=HYPERLINK(\"x\")"))
        assertEquals("'+250788", CsvExport.text("+250788"))
        assertEquals("'@SUM(A1)", CsvExport.text("@SUM(A1)"))
        assertEquals("'-5", CsvExport.text("-5"))
        assertEquals("Plain name", CsvExport.text("Plain name"))
        assertEquals("", CsvExport.text(null))
    }
}
