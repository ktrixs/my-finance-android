package app.myfinance.ui.system

import android.Manifest
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.myfinance.reminders.Reminders

/** Whether Android lets the app notify you, and how to ask for it. */
@Stable
class NotifyAccess internal constructor(can: Boolean) {
    var can by mutableStateOf(can)
        internal set
    internal var asks: (insists: Boolean) -> Unit = {}

    /**
     * Asks in the way Android has it. Once you have refused twice it doesn't put the question any more: then its own page
     * with the app's notifications opens, for whoever tapped something that needs them ([insists]).
     */
    fun ask(insists: Boolean = true) = asks(insists)
}

/** [onAnswer] hears whether the app may, after each time it was asked. */
@Composable
fun rememberNotifyAccess(onAnswer: (Boolean) -> Unit): NotifyAccess {
    val context = LocalContext.current
    val access = remember { NotifyAccess(Reminders.canNotify(context)) }
    val answer by rememberUpdatedState(onAnswer)
    var asked by rememberSaveable { mutableLongStateOf(0L) }
    var insisted by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(ItsPage.CLOSED) }
    // True after one refusal, for as long as Android would still ask a second time.
    val mayAskAgain = {
        val activity = context.findFragmentActivity()
        Build.VERSION.SDK_INT >= 33 && activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
    }
    var couldAskAgain by rememberSaveable { mutableStateOf(false) }

    fun openPage() {
        if (SystemSettings.openNotifications(context)) page = ItsPage.OPENED else answer(false)
    }

    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        access.can = granted
        val refusedByItself = !granted && !couldAskAgain && !mayAskAgain() && SystemClock.elapsedRealtime() - asked < NOBODY_ANSWERS_SO_FAST_MS
        if (refusedByItself && insisted) openPage() else answer(granted)
    }
    LifecycleResumeEffect(context) {
        access.can = Reminders.canNotify(context)
        if (page == ItsPage.LEFT_FOR) {
            page = ItsPage.CLOSED
            answer(access.can)
        }
        onPauseOrDispose { if (page == ItsPage.OPENED) page = ItsPage.LEFT_FOR }
    }
    access.asks = { insists ->
        asked = SystemClock.elapsedRealtime()
        insisted = insists
        couldAskAgain = mayAskAgain()
        when {
            Build.VERSION.SDK_INT >= 33 -> question.launch(Manifest.permission.POST_NOTIFICATIONS)
            // Before Android 13 there is no question: the app may, unless you told Android otherwise on that page.
            insists -> openPage()
            else -> answer(false)
        }
    }
    return access
}

/** Android's page with the app's notifications: it comes a moment after it was asked for, and the app may be seen until then. */
private enum class ItsPage { CLOSED, OPENED, LEFT_FOR }

/** An answer that comes sooner is Android's own: it has stopped asking you. */
internal const val NOBODY_ANSWERS_SO_FAST_MS = 1_200L
