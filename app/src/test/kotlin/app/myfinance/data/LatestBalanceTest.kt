package app.myfinance.data

import android.app.Application
import app.myfinance.data.db.TransactionEntity
import app.myfinance.ingest.imap.AlertEmails
import app.myfinance.ingest.imap.BankAlerts
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** The balances that Home shows: the newest one stated for each account. Names, references and amounts are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class LatestBalanceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }

    @After
    fun close() = app.close()

    private fun summary(type: Wallet) = runBlocking { app.ledger.walletSummaries.first().single { it.wallet.type == type } }

    @Test
    fun `two alerts of the same minute can come in either order`() {
        val first = BankAlerts.debit(220_501, "10,000", "90,000", Instant.parse("2026-12-22T10:15:05Z"))
        val second = BankAlerts.debit(220_502, "5,000", "84,980", Instant.parse("2026-12-22T10:15:50Z"))
        // The email about the first payment took longer.
        for (alert in listOf(second, first)) runBlocking { app.ingestor.ingest(AlertEmails.toRawMessage(alert)) }
        val bank = summary(Wallet.IM_BANK)
        assertEquals(84_980L, bank.balanceMinor)
        assertEquals("I&M's time has no seconds", Instant.parse("2026-12-22T10:15:00Z").toEpochMilli(), bank.balanceAt)
    }

    /** Home waits for this each time it opens and after every message; it once took seconds with a year of messages. */
    @Test
    fun `thousands of transactions don't make it slow`() {
        val many = 3_000
        runBlocking {
            val momo = app.ingestor.walletId(Wallet.MOMO, "RWF")
            val bank = app.ingestor.walletId(Wallet.IM_BANK, "RWF")
            app.ingestor.walletId(Wallet.BINANCE, "USDT")
            for (i in 1..many) {
                app.db.transactions().insert(
                    TransactionEntity(
                        walletId = if (i % 5 == 0) bank else momo, direction = Direction.DEBIT, kind = TxKind.EXPENSE, amountMinor = 100, currency = "RWF",
                        feeMinor = 0, balanceAfterMinor = 1_000_000L - i, occurredAt = i * 60_000L, utcOffsetSeconds = 7_200, counterparty = "SHOP $i",
                        counterpartyPhone = null, counterpartyBank = null, counterpartyWallet = null, description = null, source = SourceChannel.SMS,
                        template = Template.MOMO_MERCHANT_PAYMENT, externalId = "$i", dedupKey = "$i", linkedExternalId = null, valueDate = null,
                        overdraftAvailableMinor = if (i % 7 == 1) 25_000L - i else null, token = null, createdAt = 0,
                    ),
                )
            }
        }
        val took = measureTime {
            assertEquals(1_000_000L - many, summary(Wallet.IM_BANK).balanceMinor)
            val momo = summary(Wallet.MOMO)
            assertEquals(1_000_000L - (many - 1), momo.balanceMinor)
            assertEquals((many - 1) * 60_000L, momo.balanceAt)
        }
        assertTrue("took $took", took < 1.seconds)
    }
}
