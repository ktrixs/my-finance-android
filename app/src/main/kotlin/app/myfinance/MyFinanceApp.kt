package app.myfinance

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.db.DatabaseFile
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.di.ApplicationScope
import app.myfinance.ingest.MessageIngestor
import app.myfinance.ingest.imap.GmailWatch
import app.myfinance.ingest.imap.SyncScheduler
import app.myfinance.lock.AppLock
import app.myfinance.reminders.PaymentQuestions
import app.myfinance.reminders.Reminders
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.InFront
import app.myfinance.widget.WidgetUpdater
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltAndroidApp
class MyFinanceApp : Application(), Configuration.Provider {
    @Inject lateinit var appLock: AppLock

    // Lazy: these bring WorkManager and most of the app's classes with them, which would hold up the first screen.
    @Inject lateinit var workerFactory: Lazy<HiltWorkerFactory>

    @Inject lateinit var settings: Lazy<SettingsRepository>

    @Inject lateinit var syncScheduler: Lazy<SyncScheduler>

    @Inject lateinit var analytics: Lazy<AnalyticsRepository>

    @Inject lateinit var gmail: Lazy<GmailWatch>

    @Inject lateinit var sms: Lazy<SmsFeature>

    @Inject lateinit var ingestor: Lazy<MessageIngestor>

    @Inject lateinit var reminders: Lazy<Reminders>

    @Inject lateinit var widgets: Lazy<WidgetUpdater>

    @Inject lateinit var questions: Lazy<PaymentQuestions>

    @Inject lateinit var inFront: InFront

    @Inject lateinit var database: Lazy<DatabaseFile>

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    private companion object {
        /** The first screen is being drawn by then. The bank's balance is what you came for, so it doesn't wait for more. */
        const val DRAWN_AFTER_MS = 400L

        /** Long enough for the first screen to be up. */
        const val SETTLED_AFTER_MS = 2_000L
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory.get()).build()

    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(appLock)
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    inFront.now.value = true
                }

                // Leaving the app brings what it shows outside up to date with whatever changed in it.
                override fun onStop(owner: LifecycleOwner) {
                    inFront.now.value = false
                    scope.launch { widgets.get().refresh() }
                    scope.launch { questions.get().tidy() }
                }
            },
        )
        scope.launch {
            inFront.now.first { it }
            delay(DRAWN_AFTER_MS)
            gmail.get().follow(inFront.now)
        }
        scope.launch {
            inFront.now.collectLatest { open ->
                if (!open) return@collectLatest
                delay(SETTLED_AFTER_MS)
                // During setup you are asked before the inbox is read.
                if (!settings.get().current().onboarded) return@collectLatest
                sms.get().readLatest()
                sms.get().catchUp()
                ingestor.get().readKeptAgain()
            }
        }
        scope.launch {
            delay(SETTLED_AFTER_MS)
            analytics.get().dropPlansTinyBudgets()
            reminders.get().schedule()
            val current = settings.get().current()
            if (current.imapEmail != null) syncScheduler.get().schedulePeriodic()
            // An SMS that comes in starts the app as well, without opening it.
            if (current.onboarded && !current.smsUpToDate) sms.get().catchUp()
            database.get().finishKey()
        }
    }
}
