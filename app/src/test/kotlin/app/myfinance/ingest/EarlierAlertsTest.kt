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
import java.time.Instant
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

/**
 * I&M alerts saved from their subject alone get their details when the same email is read again in full, keeping
 * what you sorted; one that was there in full already loses the copy. Names, accounts and references are made up.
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

        val (full, received) = entity(wallet, subject("15,000.00"), body("15,000.00", "2010 / 0220417", "09:12", "120,000.00"), "2026-12-21T07:13:05Z")
        assertEquals(IngestOutcome.Completed(id), EarlierAlerts.settle(dao, full, received))

        val row = dao.everything().single()
        assertEquals(id, row.id)
        assertEquals("2010 / 0220417", row.externalId)
        assertEquals("ALICE UWASE", row.counterparty)
        assertEquals(120_000L, row.balanceAfterMinor)
        assertEquals(full.dedupKey, row.dedupKey)
        assertEquals(full.occurredAt, row.occurredAt)
        assertEquals("groceries", row.categoryKey)
        assertEquals("Market day", row.note)
        assertEquals(0, dao.observeAlertsMissingDetails().first())
        assertNull(dao.oldestAlertMissingDetails())

        // Read once more: nothing left to fill in, and saving it is a duplicate.
        assertNull(EarlierAlerts.settle(dao, full, received))
        assertEquals(-1L, dao.insert(full))
    }

    @Test
    fun `an alert the app already has takes the name as it is read now, and keeps what you chose`() = runBlocking {
        val wallet = bankWallet()
        val (now, sentAt) = entity(
            wallet, subject("15,000.00"), body("15,000.00", "2010 / 0220417", "09:12", "120,000.00", "IB EKASH TO ALICE UWASE PAYEE"),
            "2026-12-21T07:13:05Z",
        )
        assertEquals("ALICE UWASE", now.counterparty)
        val id = dao.insert(now.copy(counterparty = "IB EKASH TO ALICE UWASE PAYEE", categoryKey = "groceries", note = "Market day"))

        assertNull(EarlierAlerts.settle(dao, now, sentAt))
        assertEquals(-1L, dao.insert(now))
        assertEquals(now.copy(id = id, categoryKey = "groceries", note = "Market day"), dao.everything().single())
    }

    @Test
    fun `a balance below zero that was read without its minus is put right`() = runBlocking {
        val wallet = bankWallet()
        val (now, sentAt) = entity(wallet, subject("275.00"), body("275.00", "2016 / S900001", "00:25", "-1,250.00", "LEDGER FEE"), "2026-12-21T22:25:10Z")
        assertEquals(-1_250L, now.balanceAfterMinor)
        val id = dao.insert(now.copy(balanceAfterMinor = 1_250))

        assertNull(EarlierAlerts.settle(dao, now, sentAt))
        assertEquals(-1L, dao.insert(now))
        assertEquals(now.copy(id = id), dao.everything().single())
    }

    @Test
    fun `two alerts of the same amount each fill in the one closest in time`() = runBlocking {
        val wallet = bankWallet()
        val morning = dao.insert(entity(wallet, subject("5,000.00"), "", "2026-12-21T07:13:05Z").first)
        val evening = dao.insert(entity(wallet, subject("5,000.00"), "", "2026-12-21T13:40:10Z").first)

        val (late, lateAt) = entity(wallet, subject("5,000.00"), body("5,000.00", "2010 / 0220600", "15:39", "80,000.00"), "2026-12-21T13:40:10Z")
        assertEquals(IngestOutcome.Completed(evening), EarlierAlerts.settle(dao, late, lateAt))
        val (early, earlyAt) = entity(wallet, subject("5,000.00"), body("5,000.00", "2010 / 0220522", "09:12", "85,000.00"), "2026-12-21T07:13:05Z")
        assertEquals(IngestOutcome.Completed(morning), EarlierAlerts.settle(dao, early, earlyAt))

        val byId = dao.everything().associateBy { it.id }
        assertEquals(80_000L, byId.getValue(evening).balanceAfterMinor)
        assertEquals(85_000L, byId.getValue(morning).balanceAfterMinor)
    }

    @Test
    fun `an alert with another amount, direction or day is saved as new`() = runBlocking {
        val wallet = bankWallet()
        dao.insert(entity(wallet, subject("5,000.00"), "", "2026-12-21T07:13:05Z").first)

        val (otherAmount, at1) = entity(wallet, subject("6,000.00"), body("6,000.00", "2010 / 0220700", "09:12", "79,000.00"), "2026-12-21T07:13:05Z")
        assertNull(EarlierAlerts.settle(dao, otherAmount, at1))
        val (credit, at2) = entity(
            wallet, subject("5,000.00", debit = false),
            body("5,000.00", "2010 / 0220701", "09:12", "90,000.00", description = "EKASH 32600000630 FROM ALICE UWASE", banner = "Credit"),
            "2026-12-21T07:13:05Z",
        )
        assertNull(EarlierAlerts.settle(dao, credit, at2))
        val (nextDay, at3) = entity(wallet, subject("5,000.00"), body("5,000.00", "2010 / 0220702", "09:12", "75,000.00"), "2026-12-22T07:13:05Z")
        assertNull(EarlierAlerts.settle(dao, nextDay, at3))
        assertEquals(1, dao.observeAlertsMissingDetails().first())
    }

    @Test
    fun `a row you removed gets its details and stays removed`() = runBlocking {
        val wallet = bankWallet()
        val id = dao.insert(entity(wallet, subject("2,500.00"), "", "2026-12-20T16:03:00Z").first.copy(status = TxStatus.VOID))
        assertEquals(0, dao.observeAlertsMissingDetails().first())
        assertNotNull(dao.oldestAlertMissingDetails())

        val (full, received) = entity(wallet, subject("2,500.00"), body("2,500.00", "2010 / 0220400", "18:03", "40,000.00"), "2026-12-20T16:03:00Z")
        assertEquals(IngestOutcome.Completed(id), EarlierAlerts.settle(dao, full, received))
        assertEquals(TxStatus.VOID, dao.everything().single().status)
    }

    private val sentAt = "2026-12-21T07:13:05Z"

    private fun full(wallet: Long, amount: String = "15,000.00", reference: String = "2010 / 0220417", asAt: String = "09:12", at: String = sentAt) =
        entity(wallet, subject(amount), body(amount, reference, asAt, "120,000.00"), at)

    @Test
    fun `a copy goes, and what you sorted on it moves to the full alert`() = runBlocking {
        val wallet = bankWallet()
        val (alert, received) = full(wallet)
        val kept = dao.insert(alert)
        val copy = dao.insert(entity(wallet, subject("15,000.00"), "", sentAt).first.copy(categoryKey = "groceries", note = "Market day"))
        assertEquals(1, dao.observeAlertsMissingDetails().first())

        assertEquals(IngestOutcome.Merged(kept), EarlierAlerts.settle(dao, alert, received))

        val row = dao.allActive().single()
        assertEquals(kept, row.id)
        assertEquals("groceries", row.categoryKey)
        assertEquals("Market day", row.note)
        assertEquals(TxStatus.VOID, dao.byId(copy)!!.status)
        assertEquals(0, dao.observeAlertsMissingDetails().first())
        // Read once more: nothing is left to do.
        assertNull(EarlierAlerts.settle(dao, alert, received))
    }

    @Test
    fun `your category on the full alert wins over the copy's`() = runBlocking {
        val wallet = bankWallet()
        val (alert, received) = full(wallet)
        val kept = dao.insert(alert.copy(categoryKey = "transport"))
        dao.insert(entity(wallet, subject("15,000.00"), "", sentAt).first.copy(categoryKey = "groceries"))
        EarlierAlerts.settle(dao, alert, received)
        assertEquals("transport", dao.byId(kept)!!.categoryKey)
    }

    @Test
    fun `when you removed one of the two yourself, the payment still counts once`() = runBlocking {
        val wallet = bankWallet()
        val (alert, received) = full(wallet)
        val kept = dao.insert(alert.copy(status = TxStatus.VOID))
        dao.insert(entity(wallet, subject("15,000.00"), "", sentAt).first.copy(categoryKey = "gifts"))
        EarlierAlerts.settle(dao, alert, received)
        assertEquals(kept, dao.allActive().single().id)
        assertEquals("gifts", dao.allActive().single().categoryKey)

        // The other way round: the copy was removed, and the full alert stays as it is.
        val (second, at) = full(wallet, amount = "4,000.00", reference = "2010 / 0220600", at = "2026-12-21T10:00:05Z", asAt = "12:00")
        val stays = dao.insert(second)
        dao.insert(entity(wallet, subject("4,000.00"), "", "2026-12-21T10:00:05Z").first.copy(status = TxStatus.VOID, categoryKey = "health"))
        EarlierAlerts.settle(dao, second, at)
        assertEquals(TxStatus.ACTIVE, dao.byId(stays)!!.status)
        assertNull(dao.byId(stays)!!.categoryKey)
    }

    @Test
    fun `a USDT buy that named the copy names the full alert`() = runBlocking {
        val wallet = bankWallet()
        val binance = db.wallets().insert(WalletEntity(type = Wallet.BINANCE, currency = "USDT", displayName = "Binance"))
        val (alert, received) = full(wallet)
        val kept = dao.insert(alert)
        val copy = dao.insert(entity(wallet, subject("15,000.00"), "", sentAt).first)
        val buy = dao.insert(alert.copy(id = 0, walletId = binance, currency = "USDT", dedupKey = "BINANCE:p2p:1", conversionId = copy))
        dao.setConversion(copy, buy)
        EarlierAlerts.settle(dao, alert, received)
        assertEquals(kept, dao.byId(buy)!!.conversionId)
        assertEquals(buy, dao.byId(kept)!!.conversionId)
        assertNull(dao.byId(copy)!!.conversionId)
    }

    @Test
    fun `an alert read from its subject isn't saved beside the full one, nor taken for another`() = runBlocking {
        val wallet = bankWallet()
        val (alert, _) = full(wallet)
        dao.insert(alert)
        val (bare, received) = entity(wallet, subject("15,000.00"), "", sentAt)
        assertEquals(IngestOutcome.Duplicate, EarlierAlerts.settle(dao, bare, received))
        // Another amount, or the same one an hour later, is a payment of its own.
        val (other, otherAt) = entity(wallet, subject("15,500.00"), "", sentAt)
        assertNull(EarlierAlerts.settle(dao, other, otherAt))
        val (later, laterAt) = entity(wallet, subject("15,000.00"), "", "2026-12-21T08:13:05Z")
        assertNull(EarlierAlerts.settle(dao, later, laterAt))
    }

    @Test
    fun `a payment left out until now doesn't take the copy of another of the same amount`() = runBlocking {
        val wallet = bankWallet()
        val (alert, received) = full(wallet)
        val kept = dao.insert(alert)
        dao.insert(entity(wallet, subject("15,000.00"), "", sentAt).first)
        // Five minutes earlier the same amount went to someone else.
        val (other, otherAt) = full(wallet, reference = "2010 / 0220520", asAt = "09:07", at = "2026-12-21T07:08:05Z")
        assertNull("it is saved as new", EarlierAlerts.settle(dao, other, otherAt))
        dao.insert(other)
        assertEquals(IngestOutcome.Merged(kept), EarlierAlerts.settle(dao, alert, received))
        assertEquals(2, dao.allActive().size)
    }
}
