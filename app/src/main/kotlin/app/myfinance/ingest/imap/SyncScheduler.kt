package app.myfinance.ingest.imap

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Schedules the Gmail checks for when the app isn't open. While it is, [GmailWatch] keeps up with it. */
@Singleton
class SyncScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    private val workManager get() = WorkManager.getInstance(context)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Every quarter of an hour, the most often Android lets an app do something; it can make that longer. */
    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<ImapSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /**
     * What was still being [reading] as you left the app is read on. Otherwise one more check follows a little later: you
     * may have looked right after paying, and the bank takes a minute or two to send its email.
     */
    fun afterLeaving(reading: Boolean) {
        if (reading) check(0) else check(BANK_TAKES_S)
    }

    /** Money has just moved between I&M and MoMo, says MoMo; the bank's email about it is on its way. */
    fun checkForBank() = check(BANK_TAKES_S)

    private fun check(afterSeconds: Long) {
        val request = OneTimeWorkRequestBuilder<ImapSyncWorker>()
            .setConstraints(online)
            .setInitialDelay(afterSeconds, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel() {
        workManager.cancelUniqueWork(PERIODIC)
        workManager.cancelUniqueWork(ONCE)
    }

    private companion object {
        const val PERIODIC = "gmail-sync"
        const val ONCE = "gmail-sync-now"

        /** Most of I&M's emails are there by then. */
        const val BANK_TAKES_S = 120L
    }
}
