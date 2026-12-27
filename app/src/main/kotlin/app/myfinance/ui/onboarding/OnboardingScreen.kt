package app.myfinance.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.parser.Wallet
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.GmailSetupSection
import app.myfinance.ui.components.GmailStatus
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.MomoSections
import app.myfinance.ui.components.PinField
import app.myfinance.ui.components.SectionCard
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.components.WalletMark
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.system.SystemSettings

@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val steps = state.steps
    val index = steps.indexOf(state.step)
    val pin = rememberTextFieldState()
    val pinConfirm = rememberTextFieldState()
    LaunchedEffect(pin, pinConfirm) {
        snapshotFlow { pin.text.toString() to pinConfirm.text.toString() }.collect { viewModel.clearPinError() }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        LinearProgressIndicator(progress = { (index + 1f) / steps.size }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (state.step) {
                Step.WELCOME -> WelcomeStep()
                Step.NAME -> NameStep(state.name, viewModel::setName)
                Step.WALLETS -> WalletsStep(state, viewModel)
                Step.MOMO -> MomoStep(state, viewModel)
                Step.GMAIL -> GmailStep(state, viewModel)
                Step.PIN -> PinStep(state, viewModel, pin, pinConfirm)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (index > 0) CircleIconButton(AppIcons.ArrowBack, "Back", viewModel::back)
            MainButton(
                when (state.step) {
                    Step.WELCOME -> "Get started"
                    Step.GMAIL -> if (state.gmail is GmailStatus.Connected) "Next" else "Skip for now"
                    Step.PIN -> "Finish"
                    else -> "Next"
                },
                onClick = { if (state.step == Step.PIN) viewModel.finish(pin.text.toString(), pinConfirm.text.toString()) else viewModel.next() },
                modifier = Modifier.weight(1f),
                enabled = when (state.step) {
                    Step.NAME -> state.name.isNotBlank()
                    Step.WALLETS -> state.momo || state.imBank || state.binance
                    Step.PIN -> !state.finishing
                    else -> true
                },
            )
        }
    }
}

@Composable
private fun WelcomeStep() {
    Text("My Finance", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
    Text(
        "Your MoMo, I&M Bank and Binance money in one place, filled in from the alerts you already get.",
        style = MaterialTheme.typography.titleMedium,
    )
    SectionCard("Private by design") {
        Text(
            "Everything stays on this phone, in an encrypted database, behind a PIN. There is no account, " +
                "no server and no ads. The app reads only SMS from MoMo and MoKash, I&M's alert emails and, if you " +
                "want it to, your Binance account and its emails about card payments.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun NameStep(name: String, onChange: (String) -> Unit) {
    Text("Your name", style = MaterialTheme.typography.headlineSmall)
    Text(
        "Type it as your bank writes it, for example on a transfer. The app uses it to recognise money you " +
            "move between your own accounts, such as from MoMo to your I&M account, so it isn't counted as " +
            "spending or income.",
        style = MaterialTheme.typography.bodyMedium,
    )
    OutlinedTextField(
        value = name,
        onValueChange = onChange,
        label = { Text("Full name") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun WalletsStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    Text("Your accounts", style = MaterialTheme.typography.headlineSmall)
    Text("Choose what to track. You can change this later in Settings.", style = MaterialTheme.typography.bodyMedium)
    WalletSwitchRow(Wallet.MOMO, "MTN MoMo", "From MoMo's SMS", state.momo, viewModel::setMomo)
    WalletSwitchRow(Wallet.IM_BANK, "I&M Bank", "From I&M's alert emails", state.imBank, viewModel::setImBank)
    WalletSwitchRow(Wallet.BINANCE, "Binance", "Read with a key you make, or typed in", state.binance, viewModel::setBinance)
}

@Composable
private fun MomoStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    Text("MoMo", style = MaterialTheme.typography.headlineSmall)
    MomoSections(viewModel.sms, state.smsImport, viewModel::importSms)
}

@Composable
private fun GmailStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    Text("I&M Bank", style = MaterialTheme.typography.headlineSmall)
    GmailSetupSection(
        email = state.gmailEmail,
        onEmailChange = viewModel::setGmailEmail,
        status = state.gmail,
        onConnect = viewModel::connectGmail,
    ) {
        (state.gmail as? GmailStatus.Connected)?.let { StatusLine(true, "Connected to ${it.email}. Alerts are being fetched.") }
    }
    Text(
        "You can skip this and connect Gmail later in Settings.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PinStep(
    state: OnboardingUiState,
    viewModel: OnboardingViewModel,
    pin: TextFieldState,
    pinConfirm: TextFieldState,
) {
    val context = LocalContext.current
    val biometricAvailable = remember { SystemSettings.biometricAvailable(context) }
    Text("Lock the app", style = MaterialTheme.typography.headlineSmall)
    Text(
        "Choose a PIN of 4 to 8 digits. The app asks for it when you open it, and again after a minute away.",
        style = MaterialTheme.typography.bodyMedium,
    )
    PinField(pin, "PIN", Modifier.fillMaxWidth())
    PinField(pinConfirm, "PIN again", Modifier.fillMaxWidth(), error = state.pinError)
    if (biometricAvailable) {
        SwitchRow("Unlock with fingerprint", "Your PIN still works too", state.biometric, viewModel::setBiometric)
    }
}

/** Whether an account is kept track of, with its logo in front. */
@Composable
fun WalletSwitchRow(type: Wallet, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        WalletMark(type, size = 36.dp)
        Spacer(Modifier.width(14.dp))
        SwitchRow(title, subtitle, checked, onChange)
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
