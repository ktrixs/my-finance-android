package app.myfinance.ingest.imap

import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.IngestSummary
import app.myfinance.ingest.MessageIngestor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the I&M alerts in Gmail and saves them. Each few are saved as soon as they are read and the place is
 * remembered, so a weak connection still gets to the end, one check after another.
 */
@Singleton
class GmailSync @Inject constructor(
    private val settings: SettingsRepository,
    private val client: ImapAlertClient,
    private val ingestor: MessageIngestor,
) {
    /** The half-hourly check and "Sync now" can come at once; the second then has little left to read. */
    private val running = Mutex()

    /** Throws an [ImapProblem] when Gmail can't be read to the end. What was read until then is saved. */
    suspend fun run(email: String, appPassword: String, startedAt: Instant = Instant.now()): IngestSummary = running.withLock {
        val before = settings.current()
        val since = AlertEmails.syncSince(
            now = startedAt,
            lastSyncMs = before.imapLastSyncMs.takeIf { before.alertsUpToDate },
            reachedMs = before.imapReachedMs,
        )
        var summary = IngestSummary()
        try {
            val found = withContext(Dispatchers.IO) {
                client.read(email, appPassword, since) { emails ->
                    summary += ingestor.ingestSome(emails.map(AlertEmails::toRawMessage))
                    settings.recordImapReached(emails.last().sentAt.toEpochMilli())
                }
            }
            settings.recordImapSync(startedAt.toEpochMilli(), found, summary.saved, summary.completed, summary.merged)
        } finally {
            ingestor.finish(summary)
        }
        summary
    }
}
