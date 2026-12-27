package app.myfinance.ui.settings

import android.Manifest
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.BuildConfig
import app.myfinance.data.Money
import app.myfinance.data.settings.AppSettings
import app.myfinance.ingest.imap.GmailState
import app.myfinance.insights.Names
import app.myfinance.parser.Wallet
import app.myfinance.reminders.Reminders
import app.myfinance.ui.Format
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.GmailSetupSection
import app.myfinance.ui.components.MomoSections
import app.myfinance.ui.components.PinField
import app.myfinance.ui.components.SectionCard
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.onboarding.SwitchRow
import app.myfinance.ui.onboarding.WalletSwitchRow
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.system.SystemSettings
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenSort: () -> Unit,
    onOpenLoans: () -> Unit,
    onConnectBinance: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val wallets by viewModel.wallets.collectAsStateWithLifecycle()
    val reviewCount by viewModel.reviewCount.collectAsStateWithLifecycle()
    val ruleCount by viewModel.ruleCount.collectAsStateWithLifecycle()
    val missingDetails by viewModel.alertsMissingDetails.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Which switch asked Android for permission to notify: it turns on only if you allow it.
    var askingFor by rememberSaveable { mutableStateOf<Notify?>(null) }
    var canNotify by remember { mutableStateOf(Reminders.canNotify(context)) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        canNotify = granted
        when (askingFor) {
            Notify.BUDGETS -> viewModel.setBudgetAlerts(granted)
            Notify.BILLS -> viewModel.setBillReminders(granted)
            Notify.MONTH -> viewModel.setMonthReview(granted)
            null -> Unit
        }
        askingFor = null
    }
    // Only Android 13 and later ask; before that the app may always notify.
    val askToNotify = { if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    val switchNotify = { kind: Notify, on: Boolean ->
        if (on && !Reminders.canNotify(context)) {
            askingFor = kind
            askToNotify()
        } else {
            when (kind) {
                Notify.BUDGETS -> viewModel.setBudgetAlerts(on)
                Notify.BILLS -> viewModel.setBillReminders(on)
                Notify.MONTH -> viewModel.setMonthReview(on)
            }
        }
    }
    val form by viewModel.form.collectAsStateWithLifecycle()
    val gmail by viewModel.gmailState.collectAsStateWithLifecycle()
    var changingPin by remember { mutableStateOf(false) }
    val current = settings ?: return

    Scaffold(
        topBar = { AppTopBar("Settings", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingColumn(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), gap = 16.dp) {
            AppearanceCard(current.appearance, viewModel::setAppearance)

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
            }

            SectionCard("Notifications") {
                SwitchRow("Budget alerts", "A notification at 80% and when a budget runs out", current.budgetAlerts) { switchNotify(Notify.BUDGETS, it) }
                SwitchRow(
                    "Bills due tomorrow",
                    "At 8 in the morning, the day before a regular payment is due",
                    current.billReminders,
                ) { switchNotify(Notify.BILLS, it) }
                SwitchRow(
                    "Month in review",
                    "On the 1st: what you spent last month, where most of it went and what you saved",
                    current.monthReview,
                ) { switchNotify(Notify.MONTH, it) }
                if (!canNotify && (current.budgetAlerts || current.billReminders || current.monthReview)) {
                    Text(
                        "Android isn't letting the app notify you yet, so these can't reach you.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(onClick = { askToNotify() }) {
                        Text("Allow notifications")
                    }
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
                WalletSwitchRow(Wallet.MOMO, "MTN MoMo", null, shown(Wallet.MOMO)) { viewModel.setWalletShown(Wallet.MOMO, it) }
                WalletSwitchRow(Wallet.IM_BANK, "I&M Bank", null, shown(Wallet.IM_BANK)) { viewModel.setWalletShown(Wallet.IM_BANK, it) }
                // Not everyone with MoMo saves on MoKash: it comes with its first message.
                if (wallets.any { it.type == Wallet.MOKASH }) {
                    WalletSwitchRow(Wallet.MOKASH, "MoKash", "Your savings inside MoMo", shown(Wallet.MOKASH)) { viewModel.setWalletShown(Wallet.MOKASH, it) }
                }
                WalletSwitchRow(Wallet.BINANCE, "Binance", null, shown(Wallet.BINANCE)) { viewModel.setWalletShown(Wallet.BINANCE, it) }
            }

            MomoSections(viewModel.sms, form.smsImport, viewModel::importSms)

            val connectedEmail = current.imapEmail
            GmailSetupSection(
                email = form.gmailEmail ?: connectedEmail.orEmpty(),
                onEmailChange = viewModel::setGmailEmail,
                status = form.gmail,
                onConnect = { viewModel.connectGmail(connectedEmail, it) },
            ) {
                if (connectedEmail != null) {
                    GmailConnected(connectedEmail, current, gmail, missingDetails, viewModel::syncGmailNow, viewModel::rereadGmail, viewModel::disconnectGmail)
                }
            }

            BinanceSection(
                current,
                onConnect = onConnectBinance,
                onSyncNow = viewModel::syncBinanceNow,
                onDisconnect = viewModel::disconnectBinance,
            )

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
                        "Only the backups you make under Your data keep a copy anywhere else. The app only reads from " +
                        "the accounts you connect (Gmail for I&M's alerts and, if you turn that on, Binance's about card " +
                        "payments; Binance with a read-only key) and sends them nothing.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "MTN MoMo, MoKash, Airtel, I&M Bank and Binance are names of the companies that own them, and so are " +
                        "their logos. They only say which account or number is meant: none of these companies made this " +
                        "app, and it isn't connected with them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
/** Binance with a read-only key: connect, see how the syncs go, sync now or disconnect. */
@Composable
private fun BinanceSection(settings: AppSettings, onConnect: () -> Unit, onSyncNow: () -> Unit, onDisconnect: () -> Unit) {
    var confirmDisconnect by remember { mutableStateOf(false) }
    SectionCard("Binance") {
        val hint = settings.binanceKeyHint
        if (hint == null) {
            Text(
                "Let the app read your Binance balance, P2P orders, transfers and Binance Pay with a read-only key. P2P buys " +
                    "are matched to the MoMo or I&M payment that paid for them. The key can't trade or withdraw.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onConnect) { Text("Connect Binance") }
        } else {
            val last = settings.binanceLastSyncMs
            if (last != null) {
                val offset = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(last)).totalSeconds
                StatusLine(true, "Connected with the key ending $hint. Last synced ${Format.dateTime(last, offset)}.")
            } else if (settings.binanceLastError == null) {
                StatusLine(true, "Connected with the key ending $hint. Reading your Binance…")
            }
            binanceSyncText(settings)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            settings.binanceLastError?.let { StatusLine(false, it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onSyncNow) { Text("Sync now") }
                TextButton(onClick = onConnect) { Text("Change key") }
                TextButton(onClick = { confirmDisconnect = true }) { Text("Disconnect") }
            }
        }
    }
    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text("Disconnect Binance?") },
            text = {
                Text(
                    "The app forgets the key and stops syncing. What it already read stays, and the balance goes back " +
                        "to what you type in. To be sure the key can't be used, delete it in Binance's API Management too.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDisconnect = false
                    onDisconnect()
                }) { Text("Disconnect") }
            },
            dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text("Keep it") } },
        )
    }
}

/** "The last sync read 12 P2P orders; 11 went with a MoMo or I&M payment." */
internal fun binanceSyncText(settings: AppSettings): String? {
    val orders = settings.binanceLastOrders ?: return null
    if (orders == 0) return "The last sync found no P2P orders in USDT."
    val matched = settings.binanceLastMatched ?: 0
    return "The last sync read $orders P2P ${if (orders == 1) "order" else "orders"}; $matched went with a MoMo or I&M payment."
}

/** The Gmail that is connected: how reading I&M's alerts in it is going, and what you can do about it. */
@Composable
internal fun GmailConnected(
    email: String,
    settings: AppSettings,
    state: GmailState,
    missingDetails: Int,
    onCheckNow: () -> Unit,
    onReadAgain: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val small: @Composable (String) -> Unit = {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    StatusLine(true, "Connected to $email. ${gmailCheckedText(state, settings.imapLastSyncMs)}")
    settings.imapLastError?.let { StatusLine(false, it) }
    gmailFoundText(settings)?.let { small(it) }
    small("While the app is open, a new alert shows within seconds of its email. I&M takes a minute or two to send that, sometimes longer.")
    if (missingDetails > 0) {
        small(
            "$missingDetails I&M ${if (missingDetails == 1) "alert was" else "alerts were"} saved without the payee " +
                "and balance. Reading Gmail again fills them in and keeps your categories.",
        )
    }
    if (settings.cardEmails) small("Binance's emails about card payments are read here too. You can turn that off on the Binance page.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onCheckNow) { Text("Check now") }
        TextButton(onClick = onReadAgain) { Text("Read all again") }
        TextButton(onClick = onDisconnect) { Text("Disconnect") }
    }
}

internal fun gmailCheckedText(state: GmailState, lastSyncMs: Long?, zone: ZoneId = ZoneId.systemDefault()): String = when {
    state == GmailState.WATCHING -> "Checked just now."
    state == GmailState.LOOKING || lastSyncMs == null -> "Checking for I&M alerts…"
    else -> "Last checked ${Format.dateTime(lastSyncMs, zone.rules.getOffset(Instant.ofEpochMilli(lastSyncMs)).totalSeconds)}."
}

internal fun gmailFoundText(settings: AppSettings): String? {
    val found = settings.imapLastFound ?: return null
    if (found == 0) return "The last check found no new I&M alert emails."
    val parts = listOfNotNull(
        settings.imapLastSaved?.takeIf { it > 0 }?.let { "$it new" },
        settings.imapLastCompleted?.takeIf { it > 0 }?.let { "$it filled in" },
        settings.imapLastMerged?.takeIf { it > 0 }?.let { "$it counted twice until now, put right" },
    )
    val emails = if (found == 1) "1 alert email" else "$found alert emails"
    return "The last check read $emails" + (if (parts.isEmpty()) ", all saved before." else ": " + parts.joinToString(", ") + ".")
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().opensNext(12.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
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

/** The notifications Settings can switch on, each of which needs Android's permission first. */
private enum class Notify { BUDGETS, BILLS, MONTH }
