package app.myfinance.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.BuildConfig
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.GmailSetupSection
import app.myfinance.ui.components.GmailStatus
import app.myfinance.ui.components.MomoAccessSection
import app.myfinance.ui.components.PinField
import app.myfinance.ui.components.SectionCard
import app.myfinance.ui.components.SmsSection
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.onboarding.SwitchRow
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.system.SystemSettings
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenSort: () -> Unit,
    onOpenLoans: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val wallets by viewModel.wallets.collectAsStateWithLifecycle()
    val reviewCount by viewModel.reviewCount.collectAsStateWithLifecycle()
    val ruleCount by viewModel.ruleCount.collectAsStateWithLifecycle()
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.setBudgetAlerts(granted)
    }
    val form by viewModel.form.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var changingPin by remember { mutableStateOf(false) }
    val current = settings ?: return

    Scaffold(
        topBar = { AppTopBar("Settings", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionCard("Your name") {
                Text(
                    "As your bank writes it. Used to recognise money moved between your own accounts.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = form.name ?: current.ownerName,
                    onValueChange = viewModel::setName,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (form.name != null && form.name != current.ownerName) {
                    Button(onClick = viewModel::saveName, enabled = !form.name.isNullOrBlank()) { Text("Save name") }
                }
            }

            SectionCard("Categories and budgets") {
                LinkRow("Category rules", if (ruleCount == 1) "1 rule" else "$ruleCount rules", onOpenRules)
                LinkRow("Sort unsorted spending", "Payees the app doesn't know yet", onOpenSort)
                LinkRow("Loans", "Who owes you, and who you owe", onOpenLoans)
                SwitchRow("Budget alerts", "A notification at 80% and when a budget runs out", current.budgetAlerts) { on ->
                    val needsPermission = on && Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    if (needsPermission) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.setBudgetAlerts(on)
                }
            }

            SectionCard("Privacy") {
                SwitchRow(
                    "Hide amounts",
                    "Dots instead of figures, until you tap the eye on Home",
                    current.hideAmounts,
                    viewModel::setHideAmounts,
                )
            }

            SectionCard("Accounts shown") {
                val shown = { type: Wallet -> wallets.any { it.type == type && it.enabled } }
                SwitchRow("MTN MoMo", null, shown(Wallet.MOMO)) { viewModel.setWalletShown(Wallet.MOMO, it) }
                SwitchRow("I&M Bank", null, shown(Wallet.IM_BANK)) { viewModel.setWalletShown(Wallet.IM_BANK, it) }
                SwitchRow("Binance", null, shown(Wallet.BINANCE)) { viewModel.setWalletShown(Wallet.BINANCE, it) }
            }

            MomoAccessSection()

            if (viewModel.sms.available) {
                var granted by remember {
                    mutableStateOf(
                        viewModel.sms.permissions.all {
                            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
                        },
                    )
                }
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    granted = it[Manifest.permission.READ_SMS] == true
                }
                SmsSection(
                    permissionGranted = granted,
                    onRequestPermission = { launcher.launch(viewModel.sms.permissions.toTypedArray()) },
                    importStatus = form.smsImport,
                    onImport = viewModel::importSms,
                )
            }

            val connectedEmail = current.imapEmail
            GmailSetupSection(
                email = form.gmailEmail ?: connectedEmail.orEmpty(),
                onEmailChange = viewModel::setGmailEmail,
                status = form.gmail,
                onConnect = { viewModel.connectGmail(connectedEmail, it) },
            ) {
                if (connectedEmail != null) {
                    val zone = ZoneId.systemDefault()
                    current.imapLastSyncMs?.let { ms ->
                        val offset = zone.rules.getOffset(java.time.Instant.ofEpochMilli(ms)).totalSeconds
                        StatusLine(true, "Connected to $connectedEmail. Last checked ${Format.dateTime(ms, offset)}.")
                    }
                    current.imapLastError?.let { StatusLine(false, it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = viewModel::syncGmailNow) { Text("Check now") }
                        TextButton(onClick = viewModel::disconnectGmail) { Text("Disconnect") }
                    }
                }
            }

            SectionCard("Security") {
                OutlinedButton(onClick = { changingPin = true }) { Text("Change PIN") }
                if (SystemSettings.biometricAvailable(context)) {
                    SwitchRow("Unlock with fingerprint", null, current.biometricEnabled, viewModel::setBiometric)
                }
                OutlinedButton(onClick = viewModel::lockNow) { Text("Lock now") }
            }

            SectionCard("Alerts to review") {
                Text(
                    if (reviewCount == 0) "Nothing to review." else "$reviewCount alert(s) in a layout the app doesn't know yet.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (reviewCount > 0) OutlinedButton(onClick = onOpenReview) { Text("Review") }
            }

            SectionCard("About") {
                Text(
                    "My Finance ${BuildConfig.VERSION_NAME}. Your data stays on this phone in an encrypted database. " +
                        "It is not backed up, so it is lost if you uninstall the app.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Text is set in Inter, by The Inter Project Authors, under the SIL Open Font License 1.1. " +
                        "Icons are Material Symbols by Google, under the Apache License 2.0.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (changingPin) {
        ChangePinDialog(
            message = form.pinMessage,
            onDismiss = {
                changingPin = false
                viewModel.clearPinMessage()
            },
            onSave = { old, new, confirm -> viewModel.changePin(old, new, confirm) { changingPin = false } },
        )
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChangePinDialog(message: String?, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    val old = rememberTextFieldState()
    val new = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PinField(old, "Current PIN")
                PinField(new, "New PIN")
                PinField(confirm, "New PIN again", error = message)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(old.text.toString(), new.text.toString(), confirm.text.toString()) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
