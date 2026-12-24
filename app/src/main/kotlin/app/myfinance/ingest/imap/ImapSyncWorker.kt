package app.myfinance.ingest.imap

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.myfinance.data.security.SecretStore
import app.myfinance.data.settings.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

/** Fetches new I&M alert emails from Gmail and saves them. Runs every half hour, and on "Sync now". */
@HiltWorker
class ImapSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val settings: SettingsRepository,
    private val secrets: SecretStore,
    private val sync: GmailSync,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val email = settings.current().imapEmail ?: return Result.success()
        val password = secrets.getString(SecretStore.IMAP_PASSWORD) ?: return Result.success()
        val again = runAttemptCount < 3
        return try {
            sync.run(email, password)
            Result.success()
        } catch (e: ImapProblem.WrongPassword) {
            settings.recordImapError(e.message)
            Result.failure()
        } catch (e: ImapProblem.Dropped) {
            // Nothing to tell yet: the next try is a moment away and goes on from here.
            if (!again) settings.recordImapError(e.message)
            if (again) Result.retry() else Result.failure()
        } catch (e: ImapProblem.Unreachable) {
            settings.recordImapError(e.message)
            if (again) Result.retry() else Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            settings.recordImapError("Gmail sync failed: ${e.javaClass.simpleName}")
            Result.failure()
        }
    }
}
