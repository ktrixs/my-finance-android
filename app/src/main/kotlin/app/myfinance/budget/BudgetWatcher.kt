package app.myfinance.budget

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
import app.myfinance.MainActivity
import app.myfinance.R
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Money
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.di.ApplicationScope
import app.myfinance.insights.BudgetMath
import app.myfinance.insights.BudgetStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * After new spending is saved, checks this month's budgets and sends one notification when a budget
 * reaches 80% and one when it is used up. Each fires at most once a month.
 */
@Singleton
class BudgetWatcher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val analytics: AnalyticsRepository,
    private val settings: SettingsRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val lock = Mutex()

    /** Checks in the background; safe to call after every saved transaction. */
    fun checkSoon() {
        scope.launch {
            try {
                check()
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                Log.w(TAG, "Budget check failed", e)
            }
        }
    }

    suspend fun check(today: LocalDate = LocalDate.now(ZoneId.of("Africa/Kigali"))) = lock.withLock {
        if (!settings.current().budgetAlerts) return@withLock
        val budgets = analytics.budgetsNow().ifEmpty { return@withLock }
        val month = YearMonth.from(today)
        // Payments to make that were paid are set aside by the plan, so they don't count against budgets.
        val summary = analytics.snapshot().budgetMonth(month, "RWF", today)
        val sent = settings.budgetAlertsSent()
        for (budget in budgets) {
            val status = BudgetMath.status(budget, summary)
            val level = when {
                status.used >= 1.0 -> 100
                status.used >= BudgetMath.WATCH_AT -> 80
                else -> continue
            }
            val key = "$month|${budget.categoryKey ?: "*"}|$level"
            // Reaching 100% first means the 80% alert has nothing left to say.
            if (key in sent || (level == 80 && "$month|${budget.categoryKey ?: "*"}|100" in sent)) continue
            if (notify(status, level)) settings.markBudgetAlertSent(key, month.toString())
        }
    }

    private fun notify(status: BudgetStatus, level: Int): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        ensureChannel(context)
        val name = status.category?.name ?: "Monthly"
        val title = if (level >= 100) "$name budget used up" else "$name budget ${(status.used * 100).toInt()}% used"
        val spent = Money.format(status.spentMinor, "RWF")
        val limit = Money.format(status.limitMinor, "RWF")
        val text = if (level >= 100) {
            "You've spent $spent of $limit this month."
        } else {
            "$spent of $limit spent, ${status.daysLeft} days to go."
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_app)
            .setContentTitle(title)
            .setContentText(text)
            .setColor(context.getColor(R.color.notification))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        val id = (status.budget.categoryKey ?: "*").hashCode()
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifications not allowed", e)
            false
        }
    }

    companion object {
        private const val TAG = "BudgetWatcher"
        const val CHANNEL_ID = "budgets"

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Budget alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When a budget reaches 80% and when it is used up"
                },
            )
        }
    }
}
