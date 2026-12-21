package app.myfinance.lock

import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether the app is locked. It starts locked, and locks again when it has been in the
 * background for more than a minute. Observes the whole process's lifecycle.
 */
@Singleton
class AppLock @Inject constructor() : DefaultLifecycleObserver {
    private val _locked = MutableStateFlow(true)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()
    private var backgroundedAt: Long? = null

    fun unlock() {
        _locked.value = false
    }

    fun lock() {
        _locked.value = true
    }

    override fun onStop(owner: LifecycleOwner) {
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart(owner: LifecycleOwner) {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        if (SystemClock.elapsedRealtime() - since > LOCK_AFTER_MS) _locked.value = true
    }

    private companion object {
        const val LOCK_AFTER_MS = 60_000L
    }
}
