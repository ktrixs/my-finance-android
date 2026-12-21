package app.myfinance.ingest.imap

import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Pure helpers for the Gmail sync, kept apart from the network code so they can be tested. */
object AlertEmails {
    private val KIGALI: ZoneId = ZoneId.of("Africa/Kigali")

    /** How far back the first sync looks. */
    val FIRST_SYNC_WINDOW: Duration = Duration.ofDays(120)

    /** Later syncs look back a little before the last one, in case an email was delayed. */
    val OVERLAP: Duration = Duration.ofDays(2)

    /** The furthest back a check ever reads. */
    val LONGEST_WINDOW: Duration = Duration.ofDays(400)

    /**
     * Where a check starts reading. [rereadFrom] goes further back when alerts were saved without their
     * details, so they can be read again in full.
     */
    fun syncSince(lastSyncMs: Long?, now: Instant, rereadFrom: Instant? = null): Instant {
        val normal = if (lastSyncMs == null) now.minus(FIRST_SYNC_WINDOW) else Instant.ofEpochMilli(lastSyncMs).minus(OVERLAP)
        val earliest = rereadFrom?.minus(OVERLAP)?.takeIf { it.isBefore(normal) } ?: normal
        return maxOf(earliest, now.minus(LONGEST_WINDOW))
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
