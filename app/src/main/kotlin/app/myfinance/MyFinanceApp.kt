package app.myfinance

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import app.myfinance.di.ApplicationScope
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.imap.SyncScheduler
import app.myfinance.lock.AppLock
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MyFinanceApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var appLock: AppLock

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var syncScheduler: SyncScheduler

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(appLock)
        scope.launch {
            if (settings.current().imapEmail != null) syncScheduler.schedulePeriodic()
        }
    }
}
