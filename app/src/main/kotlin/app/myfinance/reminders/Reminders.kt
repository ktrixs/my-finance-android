package app.myfinance.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.myfinance.MainActivity
import app.myfinance.R
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.insights.RecurringDetector
import app.myfinance.ui.home.HomeNow
import app.myfinance.widget.WidgetUpdater
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The morning reminders: bills due tomorrow, payments to make that are still unpaid, and on the 1st the month in review. Runs
 * once a day around [SEND_AT]; each reminder is sent at most once. Also refreshes the home screen widget, so "a day" stays right.
 */
@Singleton
class Reminders @Inject constructor(
    @ApplicationContext private val context: Context,
    private val analytics: AnalyticsRepository,
    private val settings: SettingsRepository,
    private val widgets: WidgetUpdater,
    private val home: HomeNow,
) {
    /** Keeps the daily run scheduled; calling it again changes nothing. */
    fun schedule(now: ZonedDateTime = ZonedDateTime.now()) {
        val today = now.toLocalDate().atTime(SEND_AT).atZone(now.zone)
        val next = if (today.isAfter(now)) today else today.plusDays(1)
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    suspend fun run(today: LocalDate = LocalDate.now()) {
        val current = settings.current()
        if (current.billReminders || current.monthReview) {
            val ledger = analytics.snapshot()
            val all = ledger.inRwf
            val sent = settings.remindersSent()
            val notes = listOfNotNull(
                ReminderText.billsDue(RecurringDetector.detect(all, today, "RWF"), today).takeIf { current.billReminders },
                if (current.billReminders) ReminderText.unpaid(home.read(today, ledger).unpaid, sent) else null,
                ReminderText.monthReview(all, today).takeIf { current.monthReview },
            )
            for (note in notes) {
                if (note.key !in sent && notify(note)) note.tells.forEach { settings.markReminderSent(it, today) }
            }
        }
        widgets.update()
    }

    private fun notify(note: ReminderNote): Boolean {
        if (!canNotify(context)) return false
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            note.opens.ordinal,
            MainActivity.open(context, note.opens),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val hidden = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_app)
            .setContentTitle(note.publicTitle)
            .setColor(context.getColor(R.color.notification))
            .build()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_app)
            .setContentTitle(note.title)
            .setContentText(note.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(note.text))
            .setColor(context.getColor(R.color.notification))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(hidden)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_BASE + note.opens.ordinal, notification)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifications not allowed", e)
            false
        }
    }

    companion object {
        private const val TAG = "Reminders"
        const val WORK_NAME = "reminders-daily"
        const val CHANNEL_ID = "reminders"
        private const val NOTIFICATION_BASE = 2_000
        val SEND_AT: LocalTime = LocalTime.of(8, 0)

        /** Since Android 13 the app has to ask first, and on any Android you can turn its notifications off. */
        fun canNotify(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            // One that is there already takes the new words and keeps what you set for it.
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Bills due tomorrow, payments still to make, and your month in review on the 1st"
                },
            )
        }
    }
}

@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val reminders: Reminders,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            reminders.run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            // A reminder missed today is not worth retrying for: tomorrow's run looks again.
            Log.w("ReminderWorker", "Reminders failed", e)
        }
        return Result.success()
    }
}
