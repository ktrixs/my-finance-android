package app.myfinance.ui.system

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import app.myfinance.sms.SmsFeature

/**
 * Asks whether the app may read SMS, in the way Android has it. Once you have refused twice it doesn't put the question any
 * more: then App info opens, where it can still be allowed. [onAllowed] hears of every yes. For the build that reads SMS.
 */
@Composable
fun rememberSmsQuestion(sms: SmsFeature, onAllowed: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val allowed by rememberUpdatedState(onAllowed)
    var asked by rememberSaveable { mutableLongStateOf(0L) }
    // True after one refusal, for as long as Android would still ask a second time.
    val mayAskAgain = {
        val activity = context.findFragmentActivity()
        activity != null && sms.permissions.any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
    }
    var couldAskAgain by rememberSaveable { mutableStateOf(false) }
    // Android's question covers the app, so its answer is also seen on coming back.
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        val refusedByItself = !couldAskAgain && !mayAskAgain() && SystemClock.elapsedRealtime() - asked < NOBODY_ANSWERS_SO_FAST_MS
        when {
            // The question was taken away before anybody could answer it.
            answers.isEmpty() -> Unit
            answers.values.all { it } -> allowed()
            refusedByItself -> SystemSettings.openAppInfo(context)
        }
    }
    return {
        asked = SystemClock.elapsedRealtime()
        couldAskAgain = mayAskAgain()
        question.launch(sms.permissions.toTypedArray())
    }
}
