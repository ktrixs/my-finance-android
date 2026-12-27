package app.myfinance.ingest.imap

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.myfinance.data.security.SecretStore
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.binance.CardEmailSync
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

/**
 * Fetches new I&M alert emails from Gmail and saves them, then Binance's about card payments if you turned those on. For
 * when the app isn't open; [SyncScheduler] says when.
 */
@HiltWorker
class ImapSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val settings: SettingsRepository,
    private val secrets: SecretStore,
    private val sync: GmailSync,
    private val cards: CardEmailSync,
    private val watch: GmailWatch,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (watch.state.value != GmailState.OFF) return Result.success()
        val email = settings.current().imapEmail ?: return Result.success()
        val password = secrets.getString(SecretStore.IMAP_PASSWORD) ?: return Result.success()
        val again = runAttemptCount < 3
        return try {
            sync.open(email, password).use { mailbox ->
                sync.check(mailbox)
                // Why the card emails couldn't be read is told on the Binance page; I&M's were.
                if (cards.check(mailbox) && again) Result.retry() else Result.success()
            }
        } catch (e: ImapProblem.WrongPassword) {
            settings.recordImapError(e.message)
            Result.failure()
        } catch (e: ImapProblem) {
            // Nothing to tell yet: the next try is a moment away and goes on from here.
            if (!again) settings.recordImapError(e.message)
            if (again) Result.retry() else Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            settings.recordImapError("Gmail sync failed: ${e.javaClass.simpleName}")
            Result.failure()
        }
    }
}
