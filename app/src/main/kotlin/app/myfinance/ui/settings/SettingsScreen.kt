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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.BuildConfig
import app.myfinance.data.Money
import app.myfinance.data.settings.AppSettings
import app.myfinance.insights.Names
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
    val missingDetails by viewModel.alertsMissingDetails.collectAsStateWithLifecycle()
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
                if (current.learnedNames.isNotEmpty()) {
                    Text(
                        "I&M's alerts call you " + current.learnedNames.joinToString(" or ") { Names.display(it) } +
                            ", so money between I&M and your MoMo in that name is known too.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            var editingFares by remember { mutableStateOf(false) }
            SectionCard("Guesses") {
                SwitchRow(
                    "Guess transport fares",
                    "MoMo payments to people from ${Money.format(current.fareMinMinor, "RWF")} to " +
                        "${Money.format(current.fareMaxMinor, "RWF")} go under Transport, marked as a guess. " +
                        "Friends who also send you money are left out.",
                    current.fareGuess,
                    viewModel::setFareGuess,
                )
                if (current.fareGuess) {
                    OutlinedButton(onClick = { editingFares = true }) { Text("Change the amounts") }
                }
            }
            if (editingFares) {
                FareRangeDialog(
                    current.fareMinMinor,
                    current.fareMaxMinor,
                    onDismiss = { editingFares = false },
                    onSave = { min, max ->
                        editingFares = false
                        viewModel.setFareRange(min, max)
                    },
                )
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

            YourDataSection()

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
                    } ?: StatusLine(true, "Connected to $connectedEmail. Checking for I&M alerts…")
                    gmailFoundText(current)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (missingDetails > 0) {
                        Text(
                            "$missingDetails I&M ${if (missingDetails == 1) "alert was" else "alerts were"} saved without the payee " +
                                "and balance. Reading Gmail again fills them in and keeps your categories.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    current.imapLastError?.let { StatusLine(false, it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = viewModel::syncGmailNow) { Text("Check now") }
                        TextButton(onClick = viewModel::rereadGmail) { Text("Read all again") }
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
                        "Only the backups you make under Your data keep a copy anywhere else.",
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

/** "The last check read 12 alert emails: 2 new, 197 filled in." Null before a check has counted anything. */
internal fun gmailFoundText(settings: AppSettings): String? {
    val found = settings.imapLastFound ?: return null
    if (found == 0) return "The last check found no new I&M alert emails."
    val parts = listOfNotNull(
        settings.imapLastSaved?.takeIf { it > 0 }?.let { "$it new" },
        settings.imapLastCompleted?.takeIf { it > 0 }?.let { "$it filled in" },
    )
    val emails = if (found == 1) "1 alert email" else "$found alert emails"
    return "The last check read $emails" + (if (parts.isEmpty()) ", all saved before." else ": " + parts.joinToString(", ") + ".")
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

/** The smallest and largest payment the fare guess covers, in RWF. */
@Composable
private fun FareRangeDialog(minMinor: Long, maxMinor: Long, onDismiss: () -> Unit, onSave: (Long, Long) -> Unit) {
    var from by remember { mutableStateOf(minMinor.toString()) }
    var to by remember { mutableStateOf(maxMinor.toString()) }
    val min = from.filter(Char::isDigit).toLongOrNull()
    val max = to.filter(Char::isDigit).toLongOrNull()
    val valid = min != null && max != null && min in 1..max && max <= 100_000
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transport fares") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Payments to people between these amounts are guessed to be fares. You can change any guess.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = from,
                    onValueChange = { from = it.take(7) },
                    label = { Text("From, RWF") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = to,
                    onValueChange = { to = it.take(7) },
                    label = { Text("To, RWF") },
                    singleLine = true,
                    isError = !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { if (min != null && max != null) onSave(min, max) }, enabled = valid) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
