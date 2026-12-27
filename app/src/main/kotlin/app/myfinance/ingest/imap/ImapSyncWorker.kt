package app.myfinance.ingest.imap

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** Looks at Gmail while the app isn't open: [GmailLookIn] says how, [SyncScheduler] when. */
@HiltWorker
class ImapSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val gmail: GmailLookIn,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (gmail.look(lastTry = runAttemptCount >= TRIES)) {
        GmailLookIn.End.DONE -> Result.success()
        GmailLookIn.End.TRY_AGAIN -> Result.retry()
        GmailLookIn.End.FAILED -> Result.failure()
    }

    private companion object {
        const val TRIES = 3
    }
}
