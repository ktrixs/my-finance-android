package app.myfinance.ingest.imap

import android.app.Application
import app.myfinance.data.TestLedger
import app.myfinance.data.db.TxStatus
import app.myfinance.ingest.IngestSummary
import app.myfinance.parser.Wallet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/** A Gmail check against a small mail server, with made-up names, references and amounts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class GmailSyncTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }
    private val db get() = app.db
    private val settings get() = app.settings
    private val now = Instant.parse("2026-12-22T20:00:00Z")

    @After
    fun close() = app.close()

    /** Signs in, checks once and signs out, as in the background. */
    private fun check(mailbox: FakeMailbox, at: Instant = now): IngestSummary = runBlocking {
        val sync = GmailSync(settings, ImapAlertClient(mailbox.server), app.ingestor)
        sync.open("jean@mail.example", "app password").use { sync.check(it, at) }
    }

    /** One a day up to today: 1,000 RWF first, then 2,000, and so on. */
    private fun alerts(count: Int, hoursApart: Long = 24) = (1..count).map {
        BankAlerts.debit(220_500 + it, "${it},000", "${500 - it},000", now.minusSeconds(3_600L * hoursApart * (count - it) + 40))
    }

    private fun current() = runBlocking { settings.current() }

    private fun bankBalance(): Long? = runBlocking {
        app.ledger.walletSummaries.first().single { it.wallet.type == Wallet.IM_BANK }.balanceMinor
    }

    @Test
    fun `every alert is read in full, once`() = runBlocking {
        FakeMailbox(alerts(3)).use { mailbox ->
            assertEquals(3, check(mailbox).saved)
            val rows = db.transactions().everything()
            assertEquals(listOf(1_000L, 2_000L, 3_000L), rows.map { it.amountMinor }.sorted())
            assertTrue(rows.all { it.counterparty == "ALICE UWASE" && it.balanceAfterMinor != null })
            assertTrue(current().alertsUpToDate)
            assertEquals(now.toEpochMilli(), current().imapLastSyncMs)

            assertEquals(0, check(mailbox, now.plusSeconds(1_800)).saved)
            assertEquals(3, db.transactions().count())
        }
    }

    @Test
    fun `only what is new is downloaded, in few questions`() {
        FakeMailbox(alerts(12, hoursApart = 4)).use { mailbox ->
            check(mailbox)
            assertEquals((1..12).toList(), mailbox.sent.sorted())

            mailbox.deliver(BankAlerts.debit(220_600, "700", "480,000", now.plusSeconds(60)))
            mailbox.sent.clear()
            mailbox.asked.clear()
            assertEquals(1, check(mailbox, now.plusSeconds(120)).saved)
            assertEquals(listOf(13), mailbox.sent)
            assertEquals(480_000L, bankBalance())
            assertEquals(
                "every question is a trip to Gmail and back",
                listOf("LOGIN", "EXAMINE", "UID SEARCH", "UID FETCH", "UID FETCH", "CLOSE", "LOGOUT"),
                mailbox.asked.filter { it != "CAPABILITY" }.map { Regex("(UID )?[A-Z]+").find(it)!!.value },
            )

            mailbox.asked.clear()
            check(mailbox, now.plusSeconds(180))
            assertEquals("nothing new, so nothing to fetch", 0, mailbox.asked.count { "FETCH" in it })
        }
    }

    @Test
    fun `of many alerts the newest come first, with the balance of now`() {
        FakeMailbox(alerts(50)).use { mailbox ->
            mailbox.dropAfter = 5
            assertThrows(ImapProblem.Dropped::class.java) { check(mailbox) }
            assertEquals((46..50).toList(), mailbox.sent.sorted())
            assertEquals(450_000L, bankBalance())

            mailbox.dropAfter = null
            assertEquals("and then all the others", 45, check(mailbox, now.plusSeconds(60)).saved)
            assertEquals(450_000L, bankBalance())
        }
    }

    @Test
    fun `a connection that drops saves nothing by halves, and the next check goes on from there`() = runBlocking {
        FakeMailbox(alerts(50)).use { mailbox ->
            // The newest five and the first 20 alerts are saved; the connection goes away in the middle of the next lot.
            mailbox.dropAfter = 27
            assertThrows(ImapProblem.Dropped::class.java) { check(mailbox) }
            assertEquals(25, db.transactions().count())
            assertTrue(db.transactions().everything().all { it.externalId != null })
            assertNull("the check didn't get to the end", current().imapLastSyncMs)
            assertFalse(current().alertsUpToDate)

            mailbox.dropAfter = null
            mailbox.sent.clear()
            check(mailbox, now.plusSeconds(60))
            // From two days before the 20th alert, not from the start.
            assertEquals((18..50).toList(), mailbox.sent.sorted())
            assertEquals(50, db.transactions().count())
            assertTrue(db.transactions().everything().all { it.externalId != null && it.status == TxStatus.ACTIVE })
            assertNull(current().imapReachedMs)
        }
    }

    @Test
    fun `an email that is empty is saved from its subject, once, until its details come`() = runBlocking {
        val full = BankAlerts.debit(220_501, "15,000", "120,000", now.minusSeconds(7_200))
        FakeMailbox(listOf(full.copy(body = ""))).use { mailbox ->
            val sync = GmailSync(settings, ImapAlertClient(mailbox.server), app.ingestor)
            val fetched = { mailbox.asked.count { "FETCH" in it } }
            sync.open("jean@mail.example", "app password").use {
                assertEquals(1, sync.check(it, now).saved)
                assertEquals(1, fetched())
                sync.check(it, now.plusSeconds(20))
                assertEquals("the same connection would bring the same", 1, fetched())
            }
            assertEquals(0, check(mailbox, now.plusSeconds(1_800)).saved)
            assertEquals("another one may bring more", 2, fetched())
        }
        FakeMailbox(listOf(full)).use { assertEquals(1, check(it, now.plusSeconds(3_600)).completed) }
        val row = db.transactions().everything().single()
        assertEquals("ALICE UWASE", row.counterparty)
        assertEquals(120_000L, row.balanceAfterMinor)
    }

    @Test
    fun `the numbers of read emails go by the mailbox they are in`() {
        val alerts = alerts(3, hoursApart = 4)
        FakeMailbox(alerts).use { mailbox ->
            check(mailbox)
            mailbox.sent.clear()
            mailbox.uidValidity = 2
            check(mailbox, now.plusSeconds(60))
            assertEquals("the same numbers can mean other emails now", listOf(1, 2, 3), mailbox.sent.sorted())
        }
        runBlocking { settings.setImapEmail("another@mail.example") }
        assertEquals(ReadEmails.NONE, current().imapRead)
        assertNull(current().imapFolder)
    }

    @Test
    fun `the folder is opened by its name, and looked for when it is called something else`() {
        FakeMailbox(alerts(1)).use { mailbox ->
            mailbox.allMail = "[Gmail]/Tous les messages"
            check(mailbox)
            assertEquals("[Gmail]/Tous les messages", current().imapFolder)

            mailbox.asked.clear()
            check(mailbox, now.plusSeconds(60))
            assertEquals(0, mailbox.asked.count { it.startsWith("LIST") })

            // As when the language of the mailbox is changed.
            mailbox.allMail = "[Gmail]/All Mail"
            check(mailbox, now.plusSeconds(120))
            assertEquals("[Gmail]/All Mail", current().imapFolder)
            assertEquals("looking for it takes no second sign-in", 2, mailbox.signIns)
        }
    }

    @Test
    fun `a refused password is told from a Gmail that has no time`() {
        FakeMailbox(alerts(1)).use { mailbox ->
            mailbox.refusal = FakeMailbox.WRONG_PASSWORD
            assertThrows(ImapProblem.WrongPassword::class.java) { check(mailbox) }
            for (busy in listOf("[ALERT] Too many simultaneous connections. (Failure)", "[UNAVAILABLE] Temporary System Error")) {
                mailbox.refusal = busy
                assertThrows(ImapProblem.Unreachable::class.java) { check(mailbox) }
            }
        }
    }

    /** What 0.5.3 left on a phone after a dropped connection: each payment, and a copy of it without a payee. */
    @Test
    fun `after the update, payments saved twice are read again and left once`() = runBlocking {
        val payments = alerts(6)
        FakeMailbox(payments).use { check(it) }
        val byHand = db.transactions().everything().first { it.amountMinor == 2_000L }
        for (row in db.transactions().everything()) {
            val email = payments.single { it.subject!!.contains(" ${row.amountMinor / 1_000},000 ") }
            db.transactions().insert(
                row.copy(
                    id = 0, counterparty = null, description = null, externalId = null, balanceAfterMinor = null, valueDate = null,
                    occurredAt = email.sentAt.toEpochMilli(), dedupKey = "IM_BANK:h:${row.id}",
                    categoryKey = if (row.id == byHand.id) "groceries" else null,
                ),
            )
        }
        assertEquals(12, db.transactions().allActive().size)
        settings.rereadAllAlerts() // As after an update from 0.5.3.

        FakeMailbox(payments).use { mailbox ->
            val summary = check(mailbox, now.plusSeconds(1_800))
            assertEquals(6, summary.merged)
            assertEquals(0, summary.saved)
            assertEquals(6, current().imapLastMerged)
        }
        val left = db.transactions().allActive()
        assertEquals(listOf(1_000L, 2_000L, 3_000L, 4_000L, 5_000L, 6_000L), left.map { it.amountMinor }.sorted())
        assertTrue(left.all { it.counterparty == "ALICE UWASE" })
        assertEquals("groceries", left.single { it.id == byHand.id }.categoryKey)
    }
}
