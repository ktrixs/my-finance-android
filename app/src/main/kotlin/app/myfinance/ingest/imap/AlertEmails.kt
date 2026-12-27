package app.myfinance.ingest.imap

import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Pure helpers for the Gmail sync, kept apart from the network code so they can be tested. */
object AlertEmails {
    private val KIGALI: ZoneId = ZoneId.of("Africa/Kigali")

    /** Checks look back a little before where the last one got to, in case an email was delayed. */
    val OVERLAP: Duration = Duration.ofDays(2)

    /** The furthest back a check reads: the first one, and one that reads everything again. */
    val LONGEST_WINDOW: Duration = Duration.ofDays(400)

    /** Emails read before they are saved. */
    const val BATCH = 20

    /** Emails that are read before the others when there are many: enough for one with the balance. */
    private const val NEWEST = 5

    /** Emails to read together. Those [inOrder] follow each other from the oldest on, with none left out in between. */
    data class Batch(val uids: List<Long>, val inOrder: Boolean)

    /**
     * How to read the emails with these numbers, the oldest first. Many are read a few at a time. The newest come before
     * all others then, because they say what the balance is now; the others follow from the oldest on, so that a check
     * that has to stop can be taken up again where it got to.
     */
    fun batches(uids: List<Long>): List<Batch> {
        if (uids.size <= BATCH) return if (uids.isEmpty()) emptyList() else listOf(Batch(uids, inOrder = true))
        return listOf(Batch(uids.takeLast(NEWEST), inOrder = false)) + uids.dropLast(NEWEST).chunked(BATCH) { Batch(it.toList(), inOrder = true) }
    }

    /**
     * Where a check starts reading. [lastSyncMs] is when the last whole check started, null before the first and
     * when everything is to be read again. [reachedMs] is the newest email a check read before its connection dropped,
     * so that the next one goes on from there instead of starting over.
     */
    fun syncSince(now: Instant, lastSyncMs: Long?, reachedMs: Long? = null): Instant {
        val earliest = now.minus(LONGEST_WINDOW)
        val from = reachedMs ?: lastSyncMs ?: return earliest
        return maxOf(Instant.ofEpochMilli(from).minus(OVERLAP), earliest)
    }

    /**
     * The message the parser reads. Its time is the email's Date header: I&M's value date can fall days
     * after the transaction, so the parser combines this date with the alert's "as at HH:mm".
     */
    fun toRawMessage(email: AlertEmail, zone: ZoneId = KIGALI): RawMessage = RawMessage(
        channel = SourceChannel.EMAIL,
        body = email.body,
        sender = email.from,
        subject = email.subject,
        receivedAt = email.sentAt.atZone(zone).toOffsetDateTime(),
    )
}
