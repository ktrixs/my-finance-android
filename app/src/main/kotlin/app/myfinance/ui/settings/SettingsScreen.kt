package app.myfinance.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import app.myfinance.ui.components.AccountLinkRow
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppLogo
import app.myfinance.ui.components.AppSheet
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.LINE_WORDS
import app.myfinance.ui.components.LinkRow
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PinPad
import app.myfinance.ui.components.SheetTitle
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.SwitchRow
import app.myfinance.ui.components.ThousandsSeparators
import app.myfinance.ui.components.keysWithin
import app.myfinance.ui.components.rememberMomoAccess
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.lock.PinAsk
import app.myfinance.ui.lock.PinAsked
import app.myfinance.ui.lock.PinChoice
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.system.rememberNotifyAccess
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.unbroken
import kotlinx.coroutines.launch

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
    /** Whether it was just now that the PIN was changed. */
    val pinChanged: Boolean = false,
)

@Composable
fun SettingsScreen(actions: SettingsActions, viewModel: SettingsViewModel = hiltViewModel(), data: @Composable () -> Unit = { YourDataSection() }) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val wallets by viewModel.wallets.collectAsStateWithLifecycle()
    val reviewCount by viewModel.reviewCount.collectAsStateWithLifecycle()
    val ruleCount by viewModel.ruleCount.collectAsStateWithLifecycle()
    val gmail by viewModel.gmailState.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val momo = rememberMomoAccess(viewModel.sms)
    val context = LocalContext.current
    // Which switch wants Android to let the app notify: it turns on only if you allow it.
    var askingFor by rememberSaveable { mutableStateOf<Notify?>(null) }
    val notify = rememberNotifyAccess { allowed ->
        askingFor?.let { viewModel.setNotify(it, allowed) }
        askingFor = null
    }
    var changingPin by remember { mutableStateOf(false) }
    var pinChanged by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val current = settings ?: return

    SettingsContent(
        current,
        SettingsFacts(
            accounts = SHOWN_ACCOUNTS.map { type ->
                type to AccountStatus.of(type, wallets.any { it.type == type && it.enabled }, momo, current, gmail)
            },
            rules = ruleCount,
            toReview = reviewCount,
            canNotify = notify.can,
            fingerprint = SystemSettings.biometricAvailable(context),
            pinChanged = pinChanged,
        ),
        actions,
        SettingsChanges(
            onAppearance = viewModel::setAppearance,
            onOpeningScene = viewModel::setOpeningScene,
            onName = viewModel::saveName,
            onFareGuess = viewModel::setFareGuess,
            onFareRange = viewModel::setFareRange,
            onNotify = { kind, on ->
                if (on && !notify.can) {
                    askingFor = kind
                    notify.ask()
                } else {
                    viewModel.setNotify(kind, on)
                }
            },
            onAllowNotifications = { notify.ask() },
            onHideAmounts = viewModel::setHideAmounts,
            onFingerprint = viewModel::setBiometric,
            onChangePin = { changingPin = true },
            onLockNow = viewModel::lockNow,
        ),
        data,
    )

    if (changingPin) {
        ChangePinSheet(
            current.pinLength,
            isPin = viewModel.appPin::isRight,
            onChosen = {
                pinChanged = false
                scope.launch {
                    viewModel.appPin.change(it)
                    changingPin = false
                    pinChanged = true
                }
            },
            onDismiss = { changingPin = false },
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
            Spacer(Modifier.height(8.dp))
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
                        "${facts.toReview} in words the app doesn't know yet, so in no figure",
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
                    "Ask what a payment was for",
                    "As soon as you pay someone the app doesn't know yet, with categories to pick from",
                    settings.askWhatFor,
                    { changes.onNotify(Notify.WHAT_FOR, it) },
                    icon = AppIcons.Tag,
                )
                SwitchRow(
                    "Budget alerts",
                    "At 80%, and when a budget runs out",
                    settings.budgetAlerts,
                    { changes.onNotify(Notify.BUDGETS, it) },
                    icon = AppIcons.ChartPie,
                )
                SwitchRow(
                    "Bills and payments to make",
                    "At 8 in the morning: the day before a regular payment is due, and when a monthly payment to make is still unpaid close to payday",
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
                if (!facts.canNotify && (settings.askWhatFor || settings.budgetAlerts || settings.billReminders || settings.monthReview)) {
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
                LinkRow("Change PIN", if (facts.pinChanged) "Changed. The app asks for the new one from now on." else null, AppIcons.Lock, changes.onChangePin)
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

/** A new PIN, for whoever knows the one there is. After the last digit of the new one the sheet stays until that opens the app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChangePinSheet(length: Int?, isPin: suspend (String) -> Boolean, onChosen: (String) -> Unit, onDismiss: () -> Unit) {
    val pin = remember { PinChoice(PinAsk.NOW, length) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val whole = {
        when (pin.asks) {
            PinAsk.NOW -> {
                checking = true
                scope.launch {
                    if (isPin(pin.typed)) pin.wasRight() else pin.refuse("Wrong PIN")
                    checking = false
                }
                Unit
            }
            PinAsk.NEW -> pin.choose()
            PinAsk.AGAIN -> if (pin.isSame()) {
                checking = true
                onChosen(pin.typed)
            }
        }
    }
    AppSheet(onDismiss) { ChangePinContent(pin, checking, whole) }
}

@Composable
internal fun ChangePinContent(pin: PinChoice, checking: Boolean = false, onWhole: () -> Unit = {}) = BoxWithConstraints {
    val height = keysWithin(maxHeight - 276.dp).coerceIn(42.dp, 60.dp)
    val known = pin.length != null
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PinAsked(pin, checking) { asks ->
            when (asks) {
                PinAsk.NOW -> SheetTitle("Your PIN now", subtitle = "Then you choose a new one.")
                PinAsk.NEW -> SheetTitle("A new PIN", subtitle = "Choose 4 to 8 digits.")
                PinAsk.AGAIN -> SheetTitle("The new PIN again", subtitle = "So that a slip of the finger doesn't lock you out.")
            }
        }
        PinPad(
            onDigit = { if (pin.type(it)) onWhole() },
            onDelete = pin::delete,
            modifier = Modifier.widthIn(max = 360.dp).padding(horizontal = 24.dp),
            enabled = !checking,
            keyHeight = height,
        )
        Spacer(Modifier.height(12.dp))
        // Where it isn't known which digit is the last, a tap says so. The room for it is always there.
        MainButton(
            "Next",
            onWhole,
            Modifier.padding(horizontal = PageEdge).then(if (known) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier),
            enabled = !known && pin.isWhole && !checking,
        )
    }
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
enum class Notify { WHAT_FOR, BUDGETS, BILLS, MONTH }
