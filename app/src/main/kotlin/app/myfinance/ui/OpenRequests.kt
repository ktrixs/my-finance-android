package app.myfinance.ui

import androidx.lifecycle.ViewModel
import app.myfinance.reminders.Opens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Where a tapped reminder or shortcut asked to go, for the screens to pick up. It belongs to the activity that was
 * asked: a shortcut starts the app's window anew, and the one it replaces must not take the request with it.
 */
class OpenRequests : ViewModel() {
    private val pending = MutableStateFlow<Opens?>(null)
    val requests: StateFlow<Opens?> = pending

    fun ask(opens: Opens?) {
        if (opens != null && opens != Opens.HOME) pending.value = opens
    }

    fun done() {
        pending.value = null
    }
}
