package app.myfinance.ingest.imap

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.security.SecretStore
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.MessageIngestor
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

/** Fetches new I&M alert emails from Gmail and saves them. Runs every half hour, and on "Sync now". */
@HiltWorker
class ImapSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val settings: SettingsRepository,
    private val secrets: SecretStore,
    private val client: ImapAlertClient,
    private val ingestor: MessageIngestor,
    private val transactions: TransactionDao,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val current = settings.current()
        val email = current.imapEmail ?: return Result.success()
        val password = secrets.getString(SecretStore.IMAP_PASSWORD) ?: return Result.success()
        val startedAt = Instant.now()
        // Alerts saved without their details (before v0.3.7) are read again once, from the oldest of them.
        val rereadFrom = if (current.imapDetailsReread) null else transactions.oldestAlertMissingDetails()?.let(Instant::ofEpochMilli)
        val since = AlertEmails.syncSince(current.imapLastSyncMs, startedAt, rereadFrom)
        return try {
            val emails = withContext(Dispatchers.IO) { client.fetch(email, password, since) }
            val summary = ingestor.ingestAll(emails.map(AlertEmails::toRawMessage))
            settings.recordImapSync(
                atMs = startedAt.toEpochMilli(),
                found = emails.size,
                saved = summary.saved,
                completed = summary.completed,
                detailsReread = true,
            )
            Result.success()
        } catch (e: ImapProblem.WrongPassword) {
            settings.recordImapSync(startedAt.toEpochMilli(), error = e.message)
            Result.failure()
        } catch (e: ImapProblem.Unreachable) {
            settings.recordImapSync(startedAt.toEpochMilli(), error = e.message)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            settings.recordImapSync(startedAt.toEpochMilli(), error = "Gmail sync failed: ${e.javaClass.simpleName}")
            Result.failure()
        }
    }
}
