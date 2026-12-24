package app.myfinance.ui.components

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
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
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.theme.moneyInColor

/** A titled block of settings or setup text. */
@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AppCard(modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
fun StatusLine(ok: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (ok) moneyInColor() else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * How MoMo's SMS reach the app. Where the build may read SMS, that is enough by itself; reading notifications is
 * then only offered as the other way, until SMS reading is allowed. Re-checked whenever you come back.
 */
@Composable
fun MomoSections(sms: SmsFeature, importStatus: SmsImportStatus, onImport: () -> Unit) {
    val context = LocalContext.current
    fun smsAllowed() = sms.available &&
        sms.permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var smsGranted by remember { mutableStateOf(smsAllowed()) }
    var accessGranted by remember { mutableStateOf(SystemSettings.notificationAccessGranted(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        smsGranted = smsAllowed()
        accessGranted = SystemSettings.notificationAccessGranted(context)
    }

    if (sms.available) {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { smsGranted = smsAllowed() }
        SmsSection(
            permissionGranted = smsGranted,
            onRequestPermission = { launcher.launch(sms.permissions.toTypedArray()) },
            importStatus = importStatus,
            onImport = onImport,
        )
    }
    if (!smsGranted || accessGranted) MomoAccessSection(accessGranted, otherWay = sms.available)
}

/** Notification access, which lets the app read MoMo's SMS as they arrive. */
@Composable
private fun MomoAccessSection(granted: Boolean, otherWay: Boolean) {
    val context = LocalContext.current
    SectionCard(if (otherWay) "MoMo from notifications" else "MoMo alerts") {
        Text(
            (if (otherWay) "Without SMS reading, My Finance can read" else "My Finance reads") +
                " MoMo's SMS from your messages app's notifications. It looks only at messages " +
                "from M-Money and MoKash; chats with people are skipped without being read or saved.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (granted || !otherWay) StatusLine(granted, if (granted) "Notification access is on" else "Notification access is off")
        if (!granted) {
            val turnOn = { SystemSettings.openNotificationAccess(context) }
            if (otherWay) {
                OutlinedButton(onClick = turnOn) { Text("Turn on notification access") }
            } else {
                Button(onClick = turnOn) { Text("Turn on notification access") }
            }
            Text(
                "If Android says this setting is restricted: open App info, tap the three dots at the top right, " +
                    "choose Allow restricted settings, then come back and try again. Android asks this for apps " +
                    "installed outside Google Play.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { SystemSettings.openAppInfo(context) }) { Text("Open App info") }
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
) {
    SectionCard("MoMo SMS") {
        Text(
            "My Finance reads MoMo's SMS as they arrive, and can read the ones already in your inbox. " +
                "It looks only at messages from M-Money and MoKash; chats with people are skipped without being read or saved.",
            style = MaterialTheme.typography.bodyMedium,
        )
        StatusLine(permissionGranted, if (permissionGranted) "SMS reading is allowed" else "SMS reading is not allowed yet")
        if (!permissionGranted) {
            Button(onClick = onRequestPermission) { Text("Allow SMS reading") }
        } else {
            when (importStatus) {
                SmsImportStatus.Idle -> Button(onClick = onImport) { Text("Import MoMo SMS from the inbox") }
                SmsImportStatus.Running -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Reading your MoMo SMS…")
                }
                is SmsImportStatus.Done -> {
                    StatusLine(true, importStatus.summary.describe())
                    TextButton(onClick = onImport) { Text("Import again") }
                }
                is SmsImportStatus.Failed -> {
                    StatusLine(false, importStatus.message)
                    TextButton(onClick = onImport) { Text("Try again") }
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

/** Email and app password for the Gmail account that receives I&M's alerts. */
@Composable
fun GmailSetupSection(
    email: String,
    onEmailChange: (String) -> Unit,
    status: GmailStatus,
    onConnect: (appPassword: String) -> Unit,
    extra: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    var showPassword by remember { mutableStateOf(false) }
    val password = rememberTextFieldState()
    // Once Gmail accepts it, the password is kept encrypted by the app and cleared from the screen.
    LaunchedEffect(status) { if (status is GmailStatus.Connected) password.clearText() }
    SectionCard("I&M alerts from Gmail") {
        Text(
            "I&M emails an alert for every transaction. My Finance signs in to that Gmail with an app password, " +
                "a separate 16-letter password you can delete at any time, and downloads only emails from " +
                "imbank.co.rw, and Binance's about card payments if you turn that on. Nothing is sent anywhere else.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "1. 2-Step Verification must be on for the account.\n" +
                "2. Create an app password named My Finance.\n" +
                "3. Paste it below.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = { SystemSettings.openUrl(context, GmailConnection.APP_PASSWORDS_URL) }) {
            Text("Open Google app passwords")
        }
        OutlinedTextField(
            value = email,
            onValueChange = onEmailChange,
            label = { Text("Gmail address") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedSecureTextField(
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
            GmailStatus.Idle -> Unit
            GmailStatus.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text("Signing in to Gmail…")
            }
            is GmailStatus.Connected -> StatusLine(true, "Connected to ${status.email}. Alerts are being fetched.")
            is GmailStatus.Failed -> StatusLine(false, status.message)
        }
        Button(
            onClick = { onConnect(password.text.toString()) },
            enabled = status != GmailStatus.Checking && email.isNotBlank() && password.text.isNotBlank(),
        ) { Text("Check and connect") }
        extra()
    }
}

/** A highlighted notice at the top of the home screen. */
