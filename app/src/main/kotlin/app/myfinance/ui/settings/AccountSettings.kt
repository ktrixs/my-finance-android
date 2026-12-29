package app.myfinance.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.data.settings.AppSettings
import app.myfinance.ingest.imap.GmailState
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.GmailSetupSection
import app.myfinance.ui.components.MomoAccess
import app.myfinance.ui.components.MomoSections
import app.myfinance.ui.components.PageWords
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.components.WalletSwitchRow
import app.myfinance.ui.components.aboveKeyboard
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme
import java.time.Instant
import java.time.ZoneId

/** One account's settings: whether it is shown, and how its messages reach the app. */
@Composable
fun AccountSettingsScreen(type: Wallet, onBack: () -> Unit, onConnectBinance: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val wallets by viewModel.wallets.collectAsStateWithLifecycle()
    val missingDetails by viewModel.alertsMissingDetails.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val gmail by viewModel.gmailState.collectAsStateWithLifecycle()
    val current = settings ?: return
    val scroll = rememberScrollState()
    Scaffold(
        Modifier.aboveKeyboard(),
        topBar = { AppTopBar(type.fullName(), onBack = onBack, over = scroll) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingColumn(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll), ready = wallets.isNotEmpty(), gap = 0.dp) {
            Column(Modifier.arrives().padding(top = 8.dp)) {
                // Not everyone with MoMo saves on MoKash: it comes with its first message.
                val accounts = if (type == Wallet.MOMO) listOf(Wallet.MOMO, Wallet.MOKASH).filter { of -> wallets.any { it.type == of } } else listOf(type)
                accounts.forEach { account ->
                    WalletSwitchRow(
                        account,
                        "Show ${account.fullName()}",
                        if (account == Wallet.MOKASH) "Your savings inside MoMo" else "On Home, and in your total",
                        wallets.any { it.type == account && it.enabled },
                        { viewModel.setWalletShown(account, it) },
                    )
                }
            }
            when (type) {
                Wallet.IM_BANK -> {
                    val connected = current.imapEmail
                    // Once it works, the form is only for another Gmail.
                    var another by rememberSaveable { mutableStateOf(false) }
                    if (connected != null) {
                        PageWords("I&M alerts from Gmail") {
                            GmailConnected(connected, current, gmail, missingDetails, viewModel::syncGmailNow, viewModel::rereadGmail, viewModel::disconnectGmail) {
                                if (!another) SmallButton("Use another Gmail", { another = true })
                            }
                        }
                    }
                    if (connected == null || another) {
                        GmailSetupSection(
                            email = form.gmailEmail ?: connected.orEmpty(),
                            onEmailChange = viewModel::setGmailEmail,
                            status = form.gmail,
                            onConnect = { viewModel.connectGmail(connected, it) },
                            title = if (connected == null) "I&M alerts from Gmail" else "Another Gmail",
                        )
                    }
                }
                Wallet.BINANCE -> BinanceSection(
                    current,
                    onConnect = onConnectBinance,
                    onSyncNow = viewModel::syncBinanceNow,
                    onDisconnect = viewModel::disconnectBinance,
                )
                else -> MomoSections(viewModel.sms, form.smsImport, viewModel::importSms)
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** What an account is called where there is room for all of it. */
internal fun Wallet.fullName(): String = when (this) {
    Wallet.MOMO, Wallet.MOMO_ADVANCE -> "MTN MoMo"
    Wallet.IM_BANK -> "I&M Bank"
    Wallet.MOKASH -> "MoKash"
    Wallet.BINANCE -> "Binance"
}

/** How each account's messages reach the app, in a few words for its line in Settings. */
internal object AccountStatus {
    fun of(type: Wallet, shown: Boolean, momo: MomoAccess, settings: AppSettings, gmail: GmailState, zone: ZoneId = ZoneId.systemDefault()): String = when {
        !shown -> "Not shown in the app"
        type == Wallet.IM_BANK -> when {
            settings.imapEmail == null -> "Not connected"
            settings.imapLastError != null -> "The last check of Gmail didn't work"
            else -> gmailCheckedText(gmail, settings.imapLastSyncMs, zone).removeSuffix(".")
        }
        type == Wallet.BINANCE -> {
            val last = settings.binanceLastSyncMs
            when {
                settings.binanceKeyHint == null -> "Typed in by you"
                settings.binanceLastError != null -> "The last sync didn't work"
                last != null -> "Synced ${Format.dateTime(last, zone.rules.getOffset(Instant.ofEpochMilli(last)).totalSeconds)}"
                else -> "Reading your Binance…"
            }
        }
        momo.sms -> "Reads MoMo's SMS as they arrive"
        momo.notifications -> "Reads MoMo's notifications"
        else -> "Not connected"
    }
}

/** Binance with a read-only key: connect, see how the syncs go, sync now or disconnect. */
@Composable
private fun BinanceSection(settings: AppSettings, onConnect: () -> Unit, onSyncNow: () -> Unit, onDisconnect: () -> Unit) {
    var confirmDisconnect by remember { mutableStateOf(false) }
    PageWords("Your key") {
        val hint = settings.binanceKeyHint
        if (hint == null) {
            Text(
                "Let the app read your Binance balance, P2P orders, transfers and Binance Pay with a read-only key. P2P buys " +
                    "are matched to the MoMo or I&M payment that paid for them. The key can't trade or withdraw.",
                style = MaterialTheme.typography.bodyMedium,
            )
            SmallButton("Connect Binance", onConnect, strong = true)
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton("Sync now", onSyncNow, strong = true)
                SmallButton("Change key", onConnect)
                SmallButton("Disconnect", { confirmDisconnect = true })
            }
        }
    }
    if (confirmDisconnect) {
        AppDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text("Disconnect Binance?") },
            text = {
                Text(
                    "The app forgets the key and stops syncing. What it already read stays, and the balance goes back " +
                        "to what you type in. To be sure the key can't be used, delete it in Binance's API Management too.",
                )
            },
            confirmButton = {
                SmallButton("Disconnect", onClick = {
                    confirmDisconnect = false
                    onDisconnect()
                }, strong = true)
            },
            dismissButton = { SmallButton("Keep it", onClick = { confirmDisconnect = false }) },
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
    more: @Composable () -> Unit = {},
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
        SmallButton("Check now", onCheckNow, strong = true)
        SmallButton("Read all again", onReadAgain)
        SmallButton("Disconnect", onDisconnect)
        more()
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
