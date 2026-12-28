package app.myfinance.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import app.myfinance.data.settings.Appearance
import app.myfinance.insights.Names
import app.myfinance.parser.Wallet
import app.myfinance.reminders.Reminders
import app.myfinance.ui.components.AccountLinkRow
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppLogo
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.LINE_WORDS
import app.myfinance.ui.components.LinkRow
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PinField
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.SwitchRow
import app.myfinance.ui.components.ThousandsSeparators
import app.myfinance.ui.components.rememberMomoAccess
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.unbroken

/** Where the lines of Settings lead. */
data class SettingsActions(
    val onBack: () -> Unit = {},
    /** How one account's messages reach the app. */
    val onOpenAccount: (Wallet) -> Unit = {},
    val onOpenReview: () -> Unit = {},
    val onOpenRules: () -> Unit = {},
    val onOpenSort: () -> Unit = {},
    val onOpenLoans: () -> Unit = {},
)

/** What can be changed on the page itself. */
data class SettingsChanges(
    val onAppearance: (Appearance) -> Unit = {},
    val onOpeningScene: (Boolean) -> Unit = {},
    val onName: (String) -> Unit = {},
    val onFareGuess: (Boolean) -> Unit = {},
    val onFareRange: (Long, Long) -> Unit = { _, _ -> },
    val onNotify: (Notify, Boolean) -> Unit = { _, _ -> },
    val onAllowNotifications: () -> Unit = {},
    val onHideAmounts: (Boolean) -> Unit = {},
    val onFingerprint: (Boolean) -> Unit = {},
    val onChangePin: () -> Unit = {},
    val onLockNow: () -> Unit = {},
)

/** What Settings shows besides the settings themselves. */
@Immutable
data class SettingsFacts(
    /** Each account with how its messages reach the app, in a few words. */
    val accounts: List<Pair<Wallet, String>> = emptyList(),
    val rules: Int = 0,
    val toReview: Int = 0,
    val canNotify: Boolean = true,
    /** Whether this phone knows a fingerprint. */
    val fingerprint: Boolean = false,
)

@Composable
fun SettingsScreen(actions: SettingsActions, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val wallets by viewModel.wallets.collectAsStateWithLifecycle()
    val reviewCount by viewModel.reviewCount.collectAsStateWithLifecycle()
    val ruleCount by viewModel.ruleCount.collectAsStateWithLifecycle()
    val gmail by viewModel.gmailState.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val momo = rememberMomoAccess(viewModel.sms)
    val context = LocalContext.current
    // Which switch asked Android for permission to notify: it turns on only if you allow it.
    var askingFor by rememberSaveable { mutableStateOf<Notify?>(null) }
    var canNotify by remember { mutableStateOf(Reminders.canNotify(context)) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        canNotify = granted
        askingFor?.let { viewModel.setNotify(it, granted) }
        askingFor = null
    }
    // Only Android 13 and later ask; before that the app may always notify.
    val askToNotify = { if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    var changingPin by remember { mutableStateOf(false) }
    val current = settings ?: return

    SettingsContent(
        current,
        SettingsFacts(
            accounts = SHOWN_ACCOUNTS.map { type ->
                type to AccountStatus.of(type, wallets.any { it.type == type && it.enabled }, momo, current, gmail)
            },
            rules = ruleCount,
            toReview = reviewCount,
            canNotify = canNotify,
            fingerprint = SystemSettings.biometricAvailable(context),
        ),
        actions,
        SettingsChanges(
            onAppearance = viewModel::setAppearance,
            onOpeningScene = viewModel::setOpeningScene,
            onName = viewModel::saveName,
            onFareGuess = viewModel::setFareGuess,
            onFareRange = viewModel::setFareRange,
            onNotify = { kind, on ->
                if (on && !Reminders.canNotify(context)) {
                    askingFor = kind
                    askToNotify()
                } else {
                    viewModel.setNotify(kind, on)
                }
            },
            onAllowNotifications = { askToNotify() },
            onHideAmounts = viewModel::setHideAmounts,
            onFingerprint = viewModel::setBiometric,
            onChangePin = { changingPin = true },
            onLockNow = viewModel::lockNow,
        ),
    ) { YourDataSection() }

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

private val SHOWN_ACCOUNTS = listOf(Wallet.MOMO, Wallet.IM_BANK, Wallet.BINANCE)

/** Every setting in one line each, by what it is about. What takes more than a switch opens. [data] is the backups' part. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    settings: AppSettings,
    facts: SettingsFacts,
    actions: SettingsActions = SettingsActions(),
    changes: SettingsChanges = SettingsChanges(),
    data: @Composable () -> Unit = {},
) {
    var editingFares by remember { mutableStateOf(false) }
    var editingName by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    Scaffold(
        topBar = { AppTopBar("Settings", onBack = actions.onBack, over = scroll) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingColumn(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll), gap = 0.dp) {
            AppearancePart(settings.appearance, changes.onAppearance)
            SwitchRow(
                "Opening scene",
                "The land and the app's name when the app starts. A tap skips it.",
                settings.openingScene,
                changes.onOpeningScene,
                icon = AppIcons.SunHorizon,
            )

            PagePart("Accounts") {
                facts.accounts.forEach { (type, status) ->
                    AccountLinkRow(type, type.fullName(), status, { actions.onOpenAccount(type) })
                }
            }

            PagePart("Sorting your money") {
                LinkRow("Category rules", if (facts.rules == 1) "1 rule" else "${facts.rules} rules", AppIcons.Tag, actions.onOpenRules)
                LinkRow("Sort unsorted spending", "Payees the app doesn't know yet", AppIcons.Shapes, actions.onOpenSort)
                LinkRow("Loans", "Who owes you, and who you owe", AppIcons.Handshake, actions.onOpenLoans)
                LinkRow("Your name", settings.ownerName.ifBlank { "Tells money moved between your own accounts" }, AppIcons.Person, { editingName = true })
                if (facts.toReview > 0) {
                    LinkRow(
                        "Alerts to review",
                        if (facts.toReview == 1) "1 in a layout the app doesn't know yet" else "${facts.toReview} in a layout the app doesn't know yet",
                        AppIcons.Note,
                        actions.onOpenReview,
                    )
                }
                SwitchRow(
                    "Guess transport fares",
                    "MoMo payments to people from ${Money.format(settings.fareMinMinor, "RWF").unbroken()} to " +
                        "${Money.format(settings.fareMaxMinor, "RWF").unbroken()} go under Transport, marked as a guess. " +
                        "Friends who also send you money are left out.",
                    settings.fareGuess,
                    changes.onFareGuess,
                    icon = AppIcons.Motorcycle,
                )
                if (settings.fareGuess) SmallButton("Change the amounts", { editingFares = true }, UnderWords)
            }

            PagePart("Notifications") {
                SwitchRow(
                    "Budget alerts",
                    "At 80%, and when a budget runs out",
                    settings.budgetAlerts,
                    { changes.onNotify(Notify.BUDGETS, it) },
                    icon = AppIcons.ChartPie,
                )
                SwitchRow(
                    "Bills due tomorrow",
                    "At 8 in the morning, the day before a regular payment is due",
                    settings.billReminders,
                    { changes.onNotify(Notify.BILLS, it) },
                    icon = AppIcons.CalendarCheck,
                )
                SwitchRow(
                    "Month in review",
                    "On the 1st: what you spent last month, where most of it went and what you saved",
                    settings.monthReview,
                    { changes.onNotify(Notify.MONTH, it) },
                    icon = AppIcons.ChartBar,
                )
                if (!facts.canNotify && (settings.budgetAlerts || settings.billReminders || settings.monthReview)) {
                    Text(
                        "Android isn't letting the app notify you yet, so these can't reach you.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTheme.colors.bad,
                        modifier = UnderWords.padding(end = PageEdge),
                    )
                    SmallButton("Allow notifications", changes.onAllowNotifications, UnderWords)
                }
            }

            PagePart("Privacy") {
                SwitchRow(
                    "Hide amounts",
                    "Dots instead of figures, until you tap the eye on Home",
                    settings.hideAmounts,
                    changes.onHideAmounts,
                    icon = AppIcons.EyeSlash,
                )
                if (facts.fingerprint) {
                    SwitchRow("Unlock with fingerprint", null, settings.biometricEnabled, changes.onFingerprint, icon = AppIcons.Fingerprint)
                }
                LinkRow("Change PIN", null, AppIcons.Lock, changes.onChangePin)
                SmallButton("Lock now", changes.onLockNow, UnderWords)
            }

            data()

            PagePart("About My Finance") {
                Row(Modifier.padding(horizontal = PageEdge), verticalAlignment = Alignment.CenterVertically) {
                    AppLogo(56.dp)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text("My Finance", style = MaterialTheme.typography.titleLarge)
                        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted)
                    }
                }
                Column(Modifier.padding(horizontal = PageEdge).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Your data stays on this phone in an encrypted database. " +
                            "Only the backups you make under Your data keep a copy anywhere else. The app only reads from " +
                            "the accounts you connect (Gmail for I&M's alerts and, if you turn that on, Binance's about card " +
                            "payments; Binance with a read-only key) and sends them nothing.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val small = MaterialTheme.typography.bodySmall
                    Text(
                        "MTN MoMo, MoKash, Airtel, I&M Bank and Binance are names of the companies that own them, and so are " +
                            "their logos. They only say which account or number is meant: none of these companies made this " +
                            "app, and it isn't connected with them.",
                        style = small,
                        color = AppTheme.colors.muted,
                    )
                    Text(
                        "Text is set in Google Sans Flex, by Google, under the SIL Open Font License 1.1. " +
                            "Icons are Phosphor Icons, under the MIT License. The patterns are drawn after imigongo.",
                        style = small,
                        color = AppTheme.colors.muted,
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    if (editingFares) {
        FareRangeDialog(
            settings.fareMinMinor,
            settings.fareMaxMinor,
            onDismiss = { editingFares = false },
            onSave = { min, max ->
                editingFares = false
                changes.onFareRange(min, max)
            },
        )
    }
    if (editingName) {
        NameDialog(
            settings.ownerName,
            settings.learnedNames,
            onDismiss = { editingName = false },
            onSave = {
                editingName = false
                changes.onName(it)
            },
        )
    }
}

/** For what belongs to the line above it: it starts where that one's words do. */
private val UnderWords = Modifier.padding(start = PageEdge + LINE_WORDS)

@Composable
private fun NameDialog(name: String, learned: Set<String>, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var typed by remember { mutableStateOf(name) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Your name") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("As your bank writes it. It tells the app which money only moved between your own accounts.", style = MaterialTheme.typography.bodyMedium)
                AppTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (learned.isNotEmpty()) {
                    Text(
                        "I&M's alerts call you " + learned.joinToString(" or ") { Names.display(it) } +
                            ", so money between I&M and your MoMo in that name is known too.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.muted,
                    )
                }
            }
        },
        confirmButton = { SmallButton("Save", onClick = { onSave(typed.trim()) }, enabled = typed.isNotBlank(), strong = true) },
        dismissButton = { SmallButton("Cancel", onDismiss) },
    )
}

@Composable
private fun ChangePinDialog(message: String?, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    val old = rememberTextFieldState()
    val new = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    AppDialog(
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
            SmallButton("Save", onClick = { onSave(old.text.toString(), new.text.toString(), confirm.text.toString()) }, strong = true)
        },
        dismissButton = { SmallButton("Cancel", onDismiss) },
    )
}

/** The smallest and largest payment the fare guess covers, in RWF. */
@Composable
private fun FareRangeDialog(minMinor: Long, maxMinor: Long, onDismiss: () -> Unit, onSave: (Long, Long) -> Unit) {
    var from by remember { mutableStateOf(minMinor.toString()) }
    var to by remember { mutableStateOf(maxMinor.toString()) }
    val min = from.toLongOrNull()
    val max = to.toLongOrNull()
    val valid = min != null && max != null && min in 1..max && max <= 100_000
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transport fares") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Payments to people between these amounts are guessed to be fares. You can change any guess.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AppTextField(
                    value = from,
                    onValueChange = { from = it.filter(Char::isDigit).take(7) },
                    label = { Text("From, RWF") },
                    singleLine = true,
                    visualTransformation = ThousandsSeparators,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                AppTextField(
                    value = to,
                    onValueChange = { to = it.filter(Char::isDigit).take(7) },
                    label = { Text("To, RWF") },
                    singleLine = true,
                    isError = !valid,
                    visualTransformation = ThousandsSeparators,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { SmallButton("Save", onClick = { if (min != null && max != null) onSave(min, max) }, enabled = valid, strong = true) },
        dismissButton = { SmallButton("Cancel", onDismiss) },
    )
}

/** The notifications Settings can switch on, each of which needs Android's permission first. */
enum class Notify { BUDGETS, BILLS, MONTH }
