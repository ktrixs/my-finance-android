package app.myfinance.ingest

import android.app.Application
import androidx.room.Room
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.TxStatus
import app.myfinance.data.db.WalletEntity
import app.myfinance.ingest.imap.AlertEmail
import app.myfinance.ingest.imap.AlertEmails
import app.myfinance.parser.ParseResult
import app.myfinance.parser.ParserContext
import app.myfinance.parser.ParserEngine
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Wallet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * I&M alerts saved from their subject alone (before v0.3.7) get their details when the same email is read
 * again in full, keeping what you sorted. Names, accounts and references are made up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class EarlierAlertsTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private val dao = db.transactions()
    private val engine = ParserEngine.default()
    private val context = ParserContext(ownerName = "Jean Mugisha")
    private val template = requireNotNull(javaClass.getResource("/fixtures/imbank/alert_layout_2026_12.html")).readText()

    @After
    fun close() = db.close()

    private fun bankWallet() = runBlocking { db.wallets().insert(WalletEntity(type = Wallet.IM_BANK, currency = "RWF", displayName = "I&M Bank")) }

    private fun subject(amount: String, debit: Boolean = true) =
        "IMBank RW Transaction Alert [${if (debit) "Debit" else "Credit"}: $amount RWF]"

    private fun body(
        amount: String,
        reference: String,
        asAt: String,
        balance: String,
        description: String = "MB EKASH TO ALICE UWASE PDF",
        banner: String = "Debit",
    ) =
        mapOf(
            "BANNER" to banner, "GREETING_NAME" to "MUGISHA JEAN", "ACCOUNT" to "1234*****56",
            "REFERENCE" to reference, "BRANCH" to "KIGALI HQ", "DESCRIPTION" to description,
            "AMOUNT" to amount, "CURRENCY" to "RWF", "VALUE_DATE" to "21-12-2026", "AS_AT" to asAt,
            "BALANCE" to balance,
        ).entries.fold(template) { acc, (k, v) -> acc.replace("{{$k}}", v) }

    /** What the app saves for an email, as the ingestor maps it. */
    private fun entity(walletId: Long, subject: String, body: String, sentAt: String): Pair<TransactionEntity, Long> {
        val email = AlertEmail("iMbanking@imbank.co.rw", subject, body, Instant.parse(sentAt))
        val message = AlertEmails.toRawMessage(email)
        val parsed = engine.parse(message, context) as ParseResult.Parsed
        return TransactionMapper.toEntity(parsed.transaction, walletId, SourceChannel.EMAIL, 1_766_300_000_000) to
            message.receivedAt!!.toInstant().toEpochMilli()
    }

    @Test
    fun `an alert saved from its subject gets its details and keeps your category and note`() = runBlocking {
        val wallet = bankWallet()
        val (bare, _) = entity(wallet, subject("15,000.00"), "", "2026-12-21T07:13:05Z")
        assertNull(bare.externalId)
        assertNull(bare.balanceAfterMinor)
        val id = dao.insert(bare.copy(categoryKey = "groceries", note = "Market day"))
        assertEquals(1, dao.observeAlertsMissingDetails().first())

        val (full, received) = entity(wallet, subject("15,000.00"), body("15,000.00", "2010 / 0220521", "09:12", "120,000.00"), "2026-12-21T07:13:05Z")
        assertEquals(id, EarlierAlerts.complete(dao, full, received))

        val row = dao.everything().single()
        assertEquals(id, row.id)
        assertEquals("2010 / 0220521", row.externalId)
        assertEquals("ALICE UWASE", row.counterparty)
        assertEquals(120_000L, row.balanceAfterMinor)
        assertEquals(full.dedupKey, row.dedupKey)
        assertEquals(full.occurredAt, row.occurredAt)
        assertEquals("groceries", row.categoryKey)
        assertEquals("Market day", row.note)
        assertEquals(0, dao.observeAlertsMissingDetails().first())
        assertNull(dao.oldestAlertMissingDetails())

        // Read once more: nothing left to fill in, and saving it is a duplicate.
        assertNull(EarlierAlerts.complete(dao, full, received))
        assertEquals(-1L, dao.insert(full))
    }

    @Test
    fun `two alerts of the same amount each fill in the one closest in time`() = runBlocking {
        val wallet = bankWallet()
        val morning = dao.insert(entity(wallet, subject("5,000.00"), "", "2026-12-21T07:13:05Z").first)
        val evening = dao.insert(entity(wallet, subject("5,000.00"), "", "2026-12-21T13:40:10Z").first)

        val (late, lateAt) = entity(wallet, subject("5,000.00"), body("5,000.00", "2010 / 0220600", "15:39", "80,000.00"), "2026-12-21T13:40:10Z")
        assertEquals(evening, EarlierAlerts.complete(dao, late, lateAt))
        val (early, earlyAt) = entity(wallet, subject("5,000.00"), body("5,000.00", "2010 / 0220522", "09:12", "85,000.00"), "2026-12-21T07:13:05Z")
        assertEquals(morning, EarlierAlerts.complete(dao, early, earlyAt))

        val byId = dao.everything().associateBy { it.id }
        assertEquals(80_000L, byId.getValue(evening).balanceAfterMinor)
        assertEquals(85_000L, byId.getValue(morning).balanceAfterMinor)
    }

    @Test
    fun `an alert with another amount, direction or day is saved as new`() = runBlocking {
        val wallet = bankWallet()
        dao.insert(entity(wallet, subject("5,000.00"), "", "2026-12-21T07:13:05Z").first)

        val (otherAmount, at1) = entity(wallet, subject("6,000.00"), body("6,000.00", "2010 / 0220700", "09:12", "79,000.00"), "2026-12-21T07:13:05Z")
        assertNull(EarlierAlerts.complete(dao, otherAmount, at1))
        val (credit, at2) = entity(
            wallet, subject("5,000.00", debit = false),
            body("5,000.00", "2010 / 0220701", "09:12", "90,000.00", description = "EKASH 32602282630 FROM ALICE UWASE", banner = "Credit"),
            "2026-12-21T07:13:05Z",
        )
        assertNull(EarlierAlerts.complete(dao, credit, at2))
        val (nextDay, at3) = entity(wallet, subject("5,000.00"), body("5,000.00", "2010 / 0220702", "09:12", "75,000.00"), "2026-12-22T07:13:05Z")
        assertNull(EarlierAlerts.complete(dao, nextDay, at3))
        assertEquals(1, dao.observeAlertsMissingDetails().first())
    }

    @Test
    fun `a row you removed gets its details and stays removed`() = runBlocking {
        val wallet = bankWallet()
        val id = dao.insert(entity(wallet, subject("2,500.00"), "", "2026-12-20T16:03:00Z").first.copy(status = TxStatus.VOID))
        assertEquals(0, dao.observeAlertsMissingDetails().first())
        assertNotNull(dao.oldestAlertMissingDetails())

        val (full, received) = entity(wallet, subject("2,500.00"), body("2,500.00", "2010 / 0220400", "18:03", "40,000.00"), "2026-12-20T16:03:00Z")
        assertEquals(id, EarlierAlerts.complete(dao, full, received))
        assertEquals(TxStatus.VOID, dao.everything().single().status)
    }
}
