package app.myfinance.ui.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.parser.Wallet
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.ByAi
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.GmailSetupSection
import app.myfinance.ui.components.GmailStatus
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.MomoSections
import app.myfinance.ui.components.NoteShape
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.Pattern
import app.myfinance.ui.components.PinField
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.components.SwitchRow
import app.myfinance.ui.components.WalletMark
import app.myfinance.ui.components.WalletSwitchRow
import app.myfinance.ui.components.note
import app.myfinance.ui.components.printed
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.grownTo
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.theme.AppTheme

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

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(vertical = 12.dp)) {
        Steps(index, steps.size, Modifier.padding(horizontal = PageEdge))
        Spacer(Modifier.height(20.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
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
        Row(
            Modifier.padding(horizontal = ScreenPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (index > 0) CircleIconButton(AppIcons.ArrowLeft, "Back", viewModel::back)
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

/** How far the setup is: a bar for each of its [count] pages, in ink up to the one that is open. */
@Composable
private fun Steps(open: Int, count: Int, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Page ${open + 1} of $count" },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(count) { step ->
            val done by animateColorAsState(if (step <= open) AppTheme.colors.ink else AppTheme.colors.boxDeep, label = "step")
            Spacer(Modifier.weight(1f).height(5.dp).clip(CircleShape).drawBehind { drawRect(done) })
        }
    }
}

/** What the app is, for whoever sees it for the first time: your accounts as a handful of banknotes. */
@Composable
internal fun WelcomeStep() {
    WalletOfNotes(Modifier.fillMaxWidth().height(232.dp))
    Spacer(Modifier.height(22.dp))
    Column(Modifier.padding(horizontal = PageEdge)) {
        Text("My Finance", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Your MoMo, I&M Bank and Binance money in one place, filled in from the alerts you already get.",
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            "Everything stays on this phone, in an encrypted database, behind a PIN. There is no account, " +
                "no server and no ads. The app reads only SMS from MoMo and MoKash, I&M's alert emails and, if you " +
                "want it to, your Binance account and its emails about card payments.",
            style = MaterialTheme.typography.bodyLarge,
            color = AppTheme.colors.muted,
        )
        ByAi(Modifier.padding(vertical = 18.dp))
    }
}

/** A note of each account, in a wallet of the app's own. They fan out of it as the page comes in. */
@Composable
private fun WalletOfNotes(modifier: Modifier) {
    val fanned by grownTo(1f)
    val colors = AppTheme.colors
    Box(modifier.clipToBounds(), contentAlignment = Alignment.BottomCenter) {
        listOf(Wallet.BINANCE, Wallet.MOKASH, Wallet.IM_BANK, Wallet.MOMO).forEachIndexed { i, account ->
            Box(
                Modifier.padding(horizontal = 64.dp).widthIn(max = 272.dp).fillMaxWidth().height(168.dp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1.25f)
                        rotationZ = (i * 9f - 15f) * fanned
                        translationY = (i * 12f - 30f).dp.toPx() + (1f - fanned) * 60.dp.toPx()
                    }
                    .clip(NoteShape)
                    .printed(colors.note(account), Pattern.of(account), whole = true)
                    .padding(14.dp),
            ) { WalletMark(account, size = 40.dp) }
        }
        Spacer(
            Modifier.padding(horizontal = 28.dp).widthIn(max = 340.dp).fillMaxWidth().height(96.dp)
                .clip(Pocket).printed(colors.app, Pattern.ZIGZAG, whole = true),
        )
    }
}

/** The front of a wallet: round corners, and a dip at the top to take a note out by. */
private val Pocket = GenericShape { size, _ ->
    val corner = size.height * 0.28f
    val dip = size.height * 0.3f
    val middle = size.width / 2
    moveTo(0f, corner)
    quadraticTo(0f, 0f, corner, 0f)
    lineTo(middle - 2.1f * dip, 0f)
    cubicTo(middle - 1.1f * dip, 0f, middle - 1.1f * dip, dip, middle, dip)
    cubicTo(middle + 1.1f * dip, dip, middle + 1.1f * dip, 0f, middle + 2.1f * dip, 0f)
    lineTo(size.width - corner, 0f)
    quadraticTo(size.width, 0f, size.width, corner)
    lineTo(size.width, size.height - corner)
    quadraticTo(size.width, size.height, size.width - corner, size.height)
    lineTo(corner, size.height)
    quadraticTo(0f, size.height, 0f, size.height - corner)
    close()
}

/** What a page of the setup asks, and why. */
@Composable
private fun Asked(title: String, text: String? = null) {
    Column(Modifier.padding(horizontal = PageEdge).padding(bottom = 16.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge)
        if (text != null) {
            Spacer(Modifier.height(6.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.muted)
        }
    }
}

@Composable
private fun NameStep(name: String, onChange: (String) -> Unit) {
    Asked(
        "Your name",
        "Type it as your bank writes it, for example on a transfer. The app uses it to recognise money you " +
            "move between your own accounts, such as from MoMo to your I&M account, so it isn't counted as " +
            "spending or income.",
    )
    AppTextField(
        value = name,
        onValueChange = onChange,
        label = { Text("Full name") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding),
    )
}

@Composable
private fun WalletsStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    Asked("Your accounts", "Choose what to track. You can change this later in Settings.")
    WalletSwitchRow(Wallet.MOMO, "MTN MoMo", "From MoMo's SMS", state.momo, viewModel::setMomo)
    WalletSwitchRow(Wallet.IM_BANK, "I&M Bank", "From I&M's alert emails", state.imBank, viewModel::setImBank)
    WalletSwitchRow(Wallet.BINANCE, "Binance", "Read with a key you make, or typed in", state.binance, viewModel::setBinance)
}

@Composable
private fun MomoStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    MomoSections(viewModel.sms, state.smsImport, viewModel::importSms)
}

@Composable
private fun GmailStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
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
        style = MaterialTheme.typography.bodyMedium,
        color = AppTheme.colors.muted,
        modifier = Modifier.padding(horizontal = PageEdge, vertical = 12.dp),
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
    Asked("Lock the app", "Choose a PIN of 4 to 8 digits. The app asks for it when you open it, and again after a minute away.")
    Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PinField(pin, "PIN", Modifier.fillMaxWidth())
        PinField(pinConfirm, "PIN again", Modifier.fillMaxWidth(), error = state.pinError)
    }
    if (biometricAvailable) {
        SwitchRow("Unlock with fingerprint", "Your PIN still works too", state.biometric, viewModel::setBiometric, icon = AppIcons.Fingerprint)
    }
}
