package app.myfinance.ui.onboarding

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.ui.components.GmailSetupSection
import app.myfinance.ui.components.MomoAccessSection
import app.myfinance.ui.components.PinField
import app.myfinance.ui.components.SectionCard
import app.myfinance.ui.components.SmsSection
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
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (index > 0) TextButton(onClick = viewModel::back) { Text("Back") }
            Spacer(Modifier.weight(1f))
            when (state.step) {
                Step.PIN -> Button(
                    onClick = { viewModel.finish(pin.text.toString(), pinConfirm.text.toString()) },
                    enabled = !state.finishing,
                ) { Text("Finish") }
                Step.NAME -> Button(onClick = viewModel::next, enabled = state.name.isNotBlank()) { Text("Next") }
                Step.WALLETS -> Button(onClick = viewModel::next, enabled = state.momo || state.imBank || state.binance) {
                    Text("Next")
                }
                Step.GMAIL -> {
                    val connected = state.gmail is app.myfinance.ui.components.GmailStatus.Connected
                    Button(onClick = viewModel::next) { Text(if (connected) "Next" else "Skip for now") }
                }
                else -> Button(onClick = viewModel::next) { Text(if (state.step == Step.WELCOME) "Get started" else "Next") }
            }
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
                "no server and no ads. The app reads only MoMo's SMS and I&M's alert emails.",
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
    SwitchRow("MTN MoMo", "From MoMo's SMS", state.momo, viewModel::setMomo)
    SwitchRow("I&M Bank", "From I&M's alert emails", state.imBank, viewModel::setImBank)
    SwitchRow("Binance", "Entries you type in", state.binance, viewModel::setBinance)
}

@Composable
private fun MomoStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    Text("MoMo", style = MaterialTheme.typography.headlineSmall)
    MomoAccessSection()
    if (viewModel.sms.available) {
        val context = LocalContext.current
        var granted by remember {
            mutableStateOf(
                viewModel.sms.permissions.all {
                    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
                },
            )
        }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            granted = result[Manifest.permission.READ_SMS] == true
        }
        SmsSection(
            permissionGranted = granted,
            onRequestPermission = { launcher.launch(viewModel.sms.permissions.toTypedArray()) },
            importStatus = state.smsImport,
            onImport = viewModel::importSms,
        )
    }
}

@Composable
private fun GmailStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    Text("I&M Bank", style = MaterialTheme.typography.headlineSmall)
    GmailSetupSection(
        email = state.gmailEmail,
        onEmailChange = viewModel::setGmailEmail,
        status = state.gmail,
        onConnect = viewModel::connectGmail,
    )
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
