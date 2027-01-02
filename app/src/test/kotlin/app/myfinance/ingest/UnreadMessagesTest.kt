package app.myfinance.ingest

import android.app.Application
import app.myfinance.data.TestLedger
import app.myfinance.data.backup.BackupRepository
import app.myfinance.data.backup.BackupSettings
import app.myfinance.data.db.ReviewItemEntity
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.TxStatus
import app.myfinance.data.db.countedByHand
import app.myfinance.insights.Categories
import app.myfinance.parser.Direction
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.ui.review.CountDraft
import java.math.BigDecimal
import java.time.OffsetDateTime
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Messages about money in words the app doesn't know: kept, counted by you, and read once the app learned the words. All are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class UnreadMessagesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }

    @After
    fun close() = app.close()

    private fun sms(body: String, sender: String = "M-Money") = RawMessage(SourceChannel.SMS, body, sender, receivedAt = AT)

    private suspend fun items() = app.db.reviewItems().all()

    private suspend fun rows() = app.db.transactions().everything()

    /** As if an earlier version had kept [message], which this one can read. */
    private suspend fun keptEarlier(message: RawMessage): ReviewItemEntity {
        app.ingestor.keepForReview(message, "Kept by an earlier version")
        return items().single()
    }

    private suspend fun count(item: ReviewItemEntity): TransactionEntity {
        val id = app.ingestor.countByHand(item, CountDraft.of(item.rawText).said()!!)
        return app.db.transactions().byId(id)!!
    }

    @Test
    fun `a payment in new words is kept, and an advert isn't`() = runBlocking {
        assertEquals(IngestOutcome.NeedsReview, app.ingestor.ingest(sms(REWORDED), checkBudgets = false))
        app.ingestor.ingest(sms("Y'ello! Get 2GB for 1,000 RWF. Dial *345# now *EN#"), checkBudgets = false)
        assertEquals(listOf(REWORDED), items().map { it.rawText })
        assertEquals(0, rows().size)
    }

    @Test
    fun `counting it makes it a payment as the message tells it`() = runBlocking {
        app.ingestor.ingest(sms(REWORDED), checkBudgets = false)
        val row = count(items().single())
        assertEquals(emptyList<ReviewItemEntity>(), items())
        assertEquals(2_000L, row.amountMinor)
        assertEquals(100L, row.feeMinor)
        assertEquals(Direction.DEBIT, row.direction)
        assertEquals(TxKind.EXPENSE, row.kind)
        assertEquals("Silas S.", row.counterparty)
        assertEquals("250788000001", row.counterpartyPhone)
        assertEquals(AT.toInstant().toEpochMilli(), row.occurredAt)
        assertEquals(7_200, row.utcOffsetSeconds)
        assertTrue(row.countedByHand)

        // The checks of the last days read it again, and so does a reading of the whole inbox you ask for.
        app.ingestor.ingestAll(listOf(sms(REWORDED)), again = true)
        app.ingestor.ingest(sms(REWORDED), checkBudgets = false)
        assertEquals(emptyList<ReviewItemEntity>(), items())
        assertEquals(1, rows().size)
    }

    @Test
    fun `counting the same message twice counts it once`() = runBlocking {
        app.ingestor.ingest(sms(REWORDED), checkBudgets = false)
        val item = items().single()
        val first = count(item)
        app.db.reviewItems().insert(item.copy(id = 0))
        assertEquals(first.id, count(items().single()).id)
        assertEquals(1, rows().size)
        assertEquals(emptyList<ReviewItemEntity>(), items())
    }

    @Test
    fun `money that came in is income, and what goes to MoKash stays yours`() = runBlocking {
        app.ingestor.ingest(sms("Wakiriye 15 000 RWF. Asigaye: 19865 RWF."), checkBudgets = false)
        val came = count(items().single())
        assertEquals(Direction.CREDIT to TxKind.INCOME, came.direction to came.kind)
        assertEquals(15_000L, came.amountMinor)

        app.ingestor.ingest(sms("You have saved RWF 2,500 on MoKash. Your MoKash balance is RWF 6,180.", "MoKash"), checkBudgets = false)
        val item = items().single()
        val said = CountedByYou(Direction.CREDIT, BigDecimal("2500"))
        val saved = app.db.transactions().byId(app.ingestor.countByHand(item, said))!!
        assertEquals(TxKind.INTERNAL_TRANSFER, saved.kind)
        assertEquals(Wallet.MOKASH, app.db.wallets().all().single { it.id == saved.walletId }.type)
    }

    @Test
    fun `once the app can read it the message takes over, and keeps what you sorted`() = runBlocking {
        val counted = count(keptEarlier(sms(KNOWN)))
        app.db.transactions().setCategory(counted.id, Categories.GROCERIES.key)
        app.db.transactions().setNote(counted.id, "Rice")

        val summary = app.ingestor.ingestAll(listOf(sms(KNOWN)), again = true)

        assertEquals(1, summary.completed)
        val row = rows().single()
        assertEquals(counted.id, row.id)
        assertFalse(row.countedByHand)
        assertEquals(Template.MOMO_MERCHANT_PAYMENT, row.template)
        assertEquals(50_000L, row.balanceAfterMinor)
        assertEquals(Categories.GROCERIES.key to "Rice", row.categoryKey to row.note)

        assertEquals("and that is that", 1, app.ingestor.ingestAll(listOf(sms(KNOWN)), again = true).duplicates)
    }

    @Test
    fun `one you counted and removed stays away`() = runBlocking {
        val counted = count(keptEarlier(sms(KNOWN)))
        app.db.transactions().markVoid(counted.id)
        app.ingestor.ingestAll(listOf(sms(KNOWN)), again = true)
        assertEquals(listOf(TxStatus.VOID), rows().map { it.status })
    }

    @Test
    fun `a message read from elsewhere too leaves one payment`() = runBlocking {
        val counted = count(keptEarlier(sms(KNOWN)))
        app.db.transactions().setCategory(counted.id, Categories.GROCERIES.key)
        // The same one, as the notification of the SMS app had it.
        app.ingestor.ingest(RawMessage(SourceChannel.NOTIFICATION, KNOWN, "M-Money", receivedAt = AT), checkBudgets = false)
        assertEquals(2, app.db.transactions().allActive().size)

        app.ingestor.ingestAll(listOf(sms(KNOWN)), again = true)

        val left = app.db.transactions().allActive().single()
        assertEquals(Template.MOMO_MERCHANT_PAYMENT, left.template)
        assertEquals(Categories.GROCERIES.key, left.categoryKey)
    }

    @Test
    fun `a new version tries what was kept again, once`() = runBlocking {
        app.ingestor.ingest(sms(REWORDED), checkBudgets = false)
        app.ingestor.keepForReview(sms(KNOWN), "Kept by an earlier version")
        app.ingestor.keepForReview(sms("The payment of 2000 RWF to HILLVIEW MARKET failed."), "Kept by an earlier version")
        app.ingestor.keepForReview(RawMessage(SourceChannel.EMAIL, "<p>$KNOWN</p>", "alerts@example.com", "Alert", AT), "An email")

        val summary = app.ingestor.readKeptAgain(version = 41)

        assertEquals(1, summary.saved)
        assertEquals("what it can't read and emails stay", setOf(REWORDED, "Alert\n\n$KNOWN"), items().map { it.rawText }.toSet())
        assertEquals("when the message says", AT.minusSeconds(6).toInstant().toEpochMilli(), rows().single().occurredAt)

        app.ingestor.keepForReview(sms(KNOWN.replace("32600000001", "32600000002")), "Kept since")
        assertEquals("not with every opening", IngestSummary(), app.ingestor.readKeptAgain(version = 41))
        assertEquals(1, app.ingestor.readKeptAgain(version = 42).saved)
    }

    @Test
    fun `a backup knows what you counted`() = runBlocking {
        app.ingestor.ingest(sms(REWORDED), checkBudgets = false)
        val waiting = BackupRepository.collectFrom(app.db, BackupSettings(), nowMs = 1)
        count(items().single())
        val counted = BackupRepository.collectFrom(app.db, BackupSettings(), nowMs = 2)

        // An older backup doesn't ask about it again, and a phone that still asks takes the answer.
        BackupRepository.restoreInto(app.db, waiting)
        assertEquals(emptyList<ReviewItemEntity>(), items())

        TestLedger(folder.newFolder()).use { other ->
            other.ingestor.ingest(sms(REWORDED), checkBudgets = false)
            BackupRepository.restoreInto(other.db, counted)
            assertEquals(emptyList<ReviewItemEntity>(), other.db.reviewItems().all())
            assertEquals(1, other.db.transactions().everything().size)
        }
    }

    @Test
    fun `what you put right is what counts`() {
        val draft = CountDraft.of(REWORDED)
        assertEquals("250788000001", draft.said()!!.counterpartyPhone)
        val other = draft.withWho("Hillview Market").withAmount("3,500").withFee("").said()!!
        assertEquals(CountedByYou(Direction.DEBIT, BigDecimal("3500"), BigDecimal.ZERO, "Hillview Market", null), other)
        assertEquals(BigDecimal.ZERO, draft.copy(cameIn = true).said()!!.fee)
        assertNull("nothing to count without an amount", draft.withAmount("").said())
    }

    private companion object {
        val AT: OffsetDateTime = OffsetDateTime.parse("2026-12-14T17:40:50+02:00")
        const val REWORDED = "You sent RWF 2,000 to Silas S. (250788000001) on 2026-12-14 17:40:44. Charge RWF 100. New balance RWF 4,865."
        const val KNOWN = "TxId:32600000001*S*Your payment of 2,000 RWF to HILLVIEW MARKET 012345 was completed at 2026-12-14 17:40:44. Balance: 50,000 RWF. Fee 0 RWF.*EN#"
    }
}
