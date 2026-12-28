package app.myfinance.ui.components

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.myfinance.ingest.IngestSummary
import app.myfinance.ingest.imap.GmailConnection
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.theme.AppTheme

/** A part of a page that is words, fields and buttons, with none that goes from one side of the screen to the other. */
@Composable
fun PageWords(title: String, modifier: Modifier = Modifier, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) = PagePart(title, modifier, subtitle) {
    Column(Modifier.padding(horizontal = PageEdge), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/** What a page asks, and why. */
@Composable
fun PageAsks(title: String, words: String) {
    Column(Modifier.padding(horizontal = PageEdge).padding(bottom = 16.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(6.dp))
        Text(words, style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.muted)
    }
}

/** Why the app asks for something, with what to answer by under it: a page [alone] in the setup, part of one in Settings. */
@Composable
private fun AskingPart(title: String, words: String, alone: Boolean, content: @Composable ColumnScope.() -> Unit) {
    if (alone) {
        PageAsks(title, words)
        Column(Modifier.padding(horizontal = PageEdge), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    } else {
        PageWords(title) {
            Text(words, style = MaterialTheme.typography.bodyMedium)
            content()
        }
    }
}

/** Whether something works, and what there is to say about it. */
@Composable
fun StatusLine(ok: Boolean, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            if (ok) AppIcons.CheckCircle else AppIcons.WarningCircle,
            contentDescription = null,
            tint = if (ok) AppTheme.colors.moneyIn else AppTheme.colors.bad,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** The same while it isn't known yet. */
@Composable
fun BusyLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** What Android lets the app read MoMo's messages from. */
data class MomoAccess(val sms: Boolean, val notifications: Boolean)

/** Looked at again whenever you come back, since both are turned on outside the app. */
@Composable
fun rememberMomoAccess(sms: SmsFeature): MomoAccess {
    val context = LocalContext.current
    fun look() = MomoAccess(
        sms = sms.available && sms.permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED },
        notifications = SystemSettings.notificationAccessGranted(context),
    )
    var access by remember { mutableStateOf(look()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = look() }
    return access
}

/**
 * How MoMo's SMS reach the app. Where the build may read SMS, that is enough by itself; reading notifications is
 * then only offered as the other way, until SMS reading is allowed. Re-checked whenever you come back. While the app is
 * set up this is a page [alone], and nobody has done anything yet: what is still off there isn't shown as a fault.
 */
@Composable
fun MomoSections(sms: SmsFeature, importStatus: SmsImportStatus, onImport: () -> Unit, alone: Boolean = false) {
    val access = rememberMomoAccess(sms)
    if (sms.available) {
        // Android's question covers the app, so its answer is seen on coming back.
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
        SmsSection(
            permissionGranted = access.sms,
            onRequestPermission = { launcher.launch(sms.permissions.toTypedArray()) },
            importStatus = importStatus,
            onImport = onImport,
            alone = alone,
        )
    }
    if (!access.sms || access.notifications) MomoAccessSection(access.notifications, otherWay = sms.available, alone = alone && !sms.available)
}

/** Notification access, which lets the app read MoMo's SMS as they arrive. */
@Composable
private fun MomoAccessSection(granted: Boolean, otherWay: Boolean, alone: Boolean) {
    val context = LocalContext.current
    AskingPart(
        if (otherWay) "MoMo from notifications" else "MoMo alerts",
        (if (otherWay) "Without SMS reading, My Finance can read" else "My Finance reads") +
            " MoMo's SMS from your messages app's notifications. It looks only at messages " +
            "from M-Money and MoKash; chats with people are skipped without being read or saved.",
        alone,
    ) {
        if (granted || !otherWay && !alone) StatusLine(granted, if (granted) "Notification access is on" else "Notification access is off")
        if (!granted) SmallButton("Turn on notification access", { SystemSettings.openNotificationAccess(context) }, strong = !otherWay)
        if (!granted && SystemSettings.accessMayBeRestricted(context)) {
            Text(
                "If Android says this setting is restricted: open App info, tap the three dots at the top right, " +
                    "choose Allow restricted settings, then come back and try again. Android asks this for apps " +
                    "installed outside Google Play.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SmallButton("Open App info", { SystemSettings.openAppInfo(context) })
        }
    }
}

/** Where an SMS inbox import stands. */
sealed interface SmsImportStatus {
    data object Idle : SmsImportStatus

    data object Running : SmsImportStatus

    data class Done(val summary: IngestSummary) : SmsImportStatus

    data class Failed(val message: String) : SmsImportStatus
}

fun IngestSummary.describe(): String = buildString {
    append("Saved $saved new transaction${if (saved == 1) "" else "s"}")
    if (duplicates > 0) append(", $duplicates already saved")
    if (review > 0) append(", $review to review")
    append(".")
}

/** Reading MoMo SMS directly, in the build that has the SMS permission. */
@Composable
private fun SmsSection(
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    importStatus: SmsImportStatus,
    onImport: () -> Unit,
    alone: Boolean,
) {
    AskingPart(
        "MoMo SMS",
        "My Finance reads MoMo's SMS as they arrive, and can read the ones already in your inbox. " +
            "It looks only at messages from M-Money and MoKash; chats with people are skipped without being read or saved.",
        alone,
    ) {
        if (permissionGranted || !alone) StatusLine(permissionGranted, if (permissionGranted) "SMS reading is allowed" else "SMS reading is not allowed yet")
        if (!permissionGranted) {
            SmallButton("Allow SMS reading", onRequestPermission, strong = true)
        } else {
            when (importStatus) {
                SmsImportStatus.Idle -> SmallButton("Import MoMo SMS from the inbox", onImport)
                SmsImportStatus.Running -> BusyLine("Reading your MoMo SMS…")
                is SmsImportStatus.Done -> {
                    StatusLine(true, importStatus.summary.describe())
                    SmallButton("Import again", onImport)
                }
                is SmsImportStatus.Failed -> {
                    StatusLine(false, importStatus.message)
                    SmallButton("Try again", onImport)
                }
            }
        }
    }
}

/** Where connecting Gmail stands. */
sealed interface GmailStatus {
    data object Idle : GmailStatus

    data object Checking : GmailStatus

    data class Connected(val email: String) : GmailStatus

    data class Failed(val message: String) : GmailStatus
}

/** Email and app password for the Gmail account that receives I&M's alerts. That it is connected is for [extra] to say. */
@Composable
fun GmailSetupSection(
    email: String,
    onEmailChange: (String) -> Unit,
    status: GmailStatus,
    onConnect: (appPassword: String) -> Unit,
    title: String = "I&M alerts from Gmail",
    alone: Boolean = false,
    extra: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    var showPassword by remember { mutableStateOf(false) }
    val password = rememberTextFieldState()
    // Once Gmail accepts it, the password is kept encrypted by the app and cleared from the screen.
    LaunchedEffect(status) { if (status is GmailStatus.Connected) password.clearText() }
    AskingPart(
        title,
        "I&M emails an alert for every transaction. My Finance signs in to that Gmail with an app password, " +
            "a separate 16-letter password you can delete at any time, and downloads only emails from " +
            "imbank.co.rw, and Binance's about card payments if you turn that on. Nothing is sent anywhere else.",
        alone,
    ) {
        Text(
            "1. 2-Step Verification must be on for the account.\n" +
                "2. Create an app password named My Finance.\n" +
                "3. Paste it below.",
            style = MaterialTheme.typography.bodyMedium,
        )
        SmallButton("Open Google app passwords", { SystemSettings.openUrl(context, GmailConnection.APP_PASSWORDS_URL) })
        AppTextField(
            value = email,
            onValueChange = onEmailChange,
            label = { Text("Gmail address") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        AppSecretField(
            state = password,
            label = { Text("App password") },
            textObfuscationMode = if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                TextButton(onClick = { showPassword = !showPassword }) { Text(if (showPassword) "Hide" else "Show") }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        when (status) {
            GmailStatus.Idle, is GmailStatus.Connected -> Unit
            GmailStatus.Checking -> BusyLine("Signing in to Gmail…")
            is GmailStatus.Failed -> StatusLine(false, status.message)
        }
        SmallButton(
            "Check and connect",
            { onConnect(password.text.toString()) },
            strong = true,
            enabled = status != GmailStatus.Checking && email.isNotBlank() && password.text.isNotBlank(),
        )
        extra()
    }
}
