package app.myfinance.ingest.imap

import app.myfinance.data.settings.AppSettings
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.IngestSummary
import app.myfinance.ingest.MessageIngestor
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the I&M alerts in Gmail and saves them. Each few are saved as soon as they are read and the place is
 * remembered, so a weak connection still gets to the end, one check after another. Two checks at once do no harm: an
 * alert is saved once, however often it is read.
 */
@Singleton
class GmailSync @Inject constructor(
    private val settings: SettingsRepository,
    private val client: ImapAlertClient,
    private val ingestor: MessageIngestor,
) {
    /** Opens the mailbox. Throws an [ImapProblem] when Gmail can't be reached or refuses. */
    suspend fun open(email: String, appPassword: String): AlertMailbox {
        val known = settings.current().imapFolder
        val mailbox = client.open(email, appPassword, known)
        if (mailbox.folderName != known) settings.setImapFolder(mailbox.folderName)
        return mailbox
    }

    /** Throws an [ImapProblem] when Gmail can't be read to the end. What was read until then is saved. */
    suspend fun check(mailbox: AlertMailbox, startedAt: Instant = Instant.now()): IngestSummary {
        val before = settings.current()
        val since = AlertEmails.syncSince(
            now = startedAt,
            lastSyncMs = before.imapLastSyncMs.takeIf { before.alertsUpToDate },
            reachedMs = before.imapReachedMs,
        )
        val found = mailbox.find(MailSearch.BANK, since)
        // When everything is to be read again, that goes for these as well.
        val known = if (before.alertsUpToDate) before.imapRead.within(mailbox.validity) else emptySet()
        val new = found.filter { it !in known && it !in mailbox.empty }
        if (new.isEmpty() && before.saysAllThereIs(startedAt)) return IngestSummary()

        var summary = IngestSummary()
        try {
            for ((uids, inOrder) in AlertEmails.batches(new)) {
                val emails = mailbox.read(uids)
                summary += ingestor.ingestSome(emails.map(AlertEmails::toRawMessage))
                emails.filter { it.body.isBlank() }.mapTo(mailbox.empty) { it.uid }
                if (inOrder) emails.lastOrNull()?.let { settings.recordImapReached(it.sentAt.toEpochMilli()) }
            }
            settings.recordImapSync(
                startedAt.toEpochMilli(), new.size, summary.saved, summary.completed, summary.merged,
                ReadEmails.after(mailbox.validity, found, toReadAgain = mailbox.empty),
            )
        } finally {
            ingestor.finish(summary)
        }
        return summary
    }

    /** While the app is open it checks again and again: one that finds nothing new isn't worth writing down each time. */
    private fun AppSettings.saysAllThereIs(now: Instant): Boolean =
        alertsUpToDate && imapLastError == null && imapReachedMs == null &&
            imapLastSyncMs?.let { now.toEpochMilli() - it in 0..WRITTEN_DOWN_EVERY.toMillis() } == true

    private companion object {
        val WRITTEN_DOWN_EVERY: Duration = Duration.ofMinutes(5)
    }
}
