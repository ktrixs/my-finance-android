package app.myfinance.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.parser.Wallet
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.GmailSetupSection
import app.myfinance.ui.components.GmailStatus
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.MomoSections
import app.myfinance.ui.components.NoteShape
import app.myfinance.ui.components.PageAsks
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.Pattern
import app.myfinance.ui.components.PinField
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.components.SwitchRow
import app.myfinance.ui.components.WalletMark
import app.myfinance.ui.components.WalletSwitchRow
import app.myfinance.ui.components.drawLogo
import app.myfinance.ui.components.note
import app.myfinance.ui.components.printed
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.motion.LocalOnScreen
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.START_LOGO
import app.myfinance.ui.motion.comesAroundLogo
import app.myfinance.ui.motion.grownTo
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.theme.AppTheme

/** What can be done on the setup's pages. Every action defaults to doing nothing, for previews and screenshots. */
@Immutable
data class OnboardingActions(
    val onNext: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onName: (String) -> Unit = {},
    val onMomo: (Boolean) -> Unit = {},
    val onImBank: (Boolean) -> Unit = {},
    val onBinance: (Boolean) -> Unit = {},
    val onImportSms: () -> Unit = {},
    val onGmailEmail: (String) -> Unit = {},
    val onConnectGmail: (appPassword: String) -> Unit = {},
    val onBiometric: (Boolean) -> Unit = {},
    val onFinish: (pin: String, again: String) -> Unit = { _, _ -> },
)

@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pin = rememberTextFieldState()
    val pinConfirm = rememberTextFieldState()
    LaunchedEffect(pin, pinConfirm) {
        snapshotFlow { pin.text.toString() to pinConfirm.text.toString() }.collect { viewModel.clearPinError() }
    }
    val actions = remember(viewModel) {
        OnboardingActions(
            onNext = viewModel::next,
            onBack = viewModel::back,
            onName = viewModel::setName,
            onMomo = viewModel::setMomo,
            onImBank = viewModel::setImBank,
            onBinance = viewModel::setBinance,
            onImportSms = viewModel::importSms,
            onGmailEmail = viewModel::setGmailEmail,
            onConnectGmail = viewModel::connectGmail,
            onBiometric = viewModel::setBiometric,
            onFinish = viewModel::finish,
        )
    }
    OnboardingContent(state, viewModel.sms, actions, pin, pinConfirm)
}

@Composable
internal fun OnboardingContent(
    state: OnboardingUiState,
    sms: SmsFeature,
    actions: OnboardingActions = OnboardingActions(),
    pin: TextFieldState = rememberTextFieldState(),
    pinConfirm: TextFieldState = rememberTextFieldState(),
) {
    val steps = state.steps
    val index = steps.indexOf(state.step)
    // To the page before, not out of the app.
    BackHandler(enabled = index > 0, onBack = actions.onBack)
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(vertical = 12.dp)) {
        Steps(index, steps.size, Modifier.comesAroundLogo().padding(horizontal = PageEdge))
        Spacer(Modifier.height(20.dp))
        AnimatedContent(
            state.step,
            Modifier.weight(1f),
            transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                val comes = fadeIn(tween(200, delayMillis = 60)) + slideInHorizontally(tween(320, easing = Motion.Landing)) { way * it / 6 }
                comes togetherWith fadeOut(tween(90)) using null
            },
            label = "page",
        ) { step ->
            // Each page scrolls by itself: one that was left at its end doesn't have the next begin there.
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                when (step) {
                    Step.WELCOME -> WelcomeStep()
                    Step.NAME -> NameStep(state.name, actions.onName)
                    Step.WALLETS -> WalletsStep(state, actions)
                    Step.MOMO -> MomoSections(sms, state.smsImport, actions.onImportSms, alone = true)
                    Step.GMAIL -> GmailStep(state, actions)
                    Step.PIN -> PinStep(state, actions, pin, pinConfirm)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.comesAroundLogo().padding(horizontal = ScreenPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (index > 0) CircleIconButton(AppIcons.ArrowLeft, "Back", actions.onBack)
            MainButton(
                when (state.step) {
                    Step.WELCOME -> "Get started"
                    Step.GMAIL -> if (state.gmail is GmailStatus.Connected) "Next" else "Skip for now"
                    Step.PIN -> "Finish"
                    else -> "Next"
                },
                onClick = { if (state.step == Step.PIN) actions.onFinish(pin.text.toString(), pinConfirm.text.toString()) else actions.onNext() },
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
private fun WelcomeStep() {
    WalletOfNotes(Modifier.fillMaxWidth().height(232.dp))
    Spacer(Modifier.height(22.dp))
    Column(Modifier.comesAroundLogo(away = 0.8f).padding(horizontal = PageEdge)) {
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
    }
}

/** A note of each account, in a wallet with the app's logo on it. They fan out of it as the page comes in. */
@Composable
private fun WalletOfNotes(modifier: Modifier) {
    val start = LocalAppStart.current
    val walletIsHere = remember(start) { derivedStateOf { start == null || start.gone > 0.7f } }
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        CompositionLocalProvider(LocalOnScreen provides walletIsHere) { Notes(Modifier.matchParentSize()) }
        WalletFront(Modifier.padding(horizontal = 28.dp).widthIn(max = 340.dp).fillMaxWidth().height(96.dp))
    }
}

@Composable
private fun Notes(modifier: Modifier) {
    val fanned by grownTo(1f)
    Box(modifier.comesAroundLogo(away = 0.7f).clipToBounds(), contentAlignment = Alignment.BottomCenter) {
        listOf(Wallet.BINANCE, Wallet.MOKASH, Wallet.IM_BANK, Wallet.MOMO).forEachIndexed { i, account ->
            Box(
                Modifier.padding(horizontal = 64.dp).widthIn(max = 272.dp).fillMaxWidth().height(168.dp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1.25f)
                        rotationZ = (i * 9f - 15f) * fanned
                        translationY = (i * 12f - 30f).dp.toPx() + (1f - fanned) * 60.dp.toPx()
                    }
                    .clip(NoteShape)
                    .printed(AppTheme.colors.note(account), Pattern.of(account), whole = true)
                    .padding(14.dp),
            ) { WalletMark(account, size = 40.dp) }
        }
    }
}

/** The front of the wallet. When this is what the app opens with, the tile of its logo grows into it from the middle of the screen. */
@Composable
private fun WalletFront(modifier: Modifier) {
    val start = LocalAppStart.current
    val note = AppTheme.colors.app
    var tile by remember { mutableStateOf(Rect.Zero) }
    val half = with(LocalDensity.current) { START_LOGO.toPx() / 2 }
    Spacer(
        modifier
            .onPlaced { tile = Rect(it.findRootCoordinates().size.toSize().center - it.positionInRoot(), half) }
            .drawWithContent {
                val here = start?.gone ?: 1f
                val front = Path().apply { pocket(lerp(tile, size.toRect(), here), corner = lerp(tile.height * 0.32f, size.height * 0.28f, here), dip = size.height * 0.3f * here) }
                drawPath(front, note.paper)
                clipPath(front) { this@drawWithContent.drawContent() }
                val mark = Rect(Offset(size.width / 2, size.height * 0.64f), size.height * 0.31f)
                drawLogo(lerp(tile, mark, here)) { band -> start?.behind(band) ?: 0f }
            }
            .printed(note, Pattern.ZIGZAG, whole = true),
    )
}

/** The outline of a wallet's front: round corners, and a [dip] in the middle of its top to take a note out by. */
private fun Path.pocket(front: Rect, corner: Float, dip: Float) {
    val round = CornerRadius(corner)
    addRoundRect(RoundRect(front, round))
    if (dip <= 0f) return
    val middle = front.center.x
    val hollow = Path().apply {
        moveTo(middle - 2.1f * dip, front.top)
        cubicTo(middle - 1.1f * dip, front.top, middle - 1.1f * dip, front.top + dip, middle, front.top + dip)
        cubicTo(middle + 1.1f * dip, front.top + dip, middle + 1.1f * dip, front.top, middle + 2.1f * dip, front.top)
        close()
    }
    op(this, hollow, PathOperation.Difference)
}

@Composable
private fun NameStep(name: String, onChange: (String) -> Unit) {
    PageAsks(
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
private fun WalletsStep(state: OnboardingUiState, actions: OnboardingActions) {
    PageAsks("Your accounts", "Choose what to track. You can change this later in Settings.")
    WalletSwitchRow(Wallet.MOMO, "MTN MoMo", "From MoMo's SMS", state.momo, actions.onMomo)
    WalletSwitchRow(Wallet.IM_BANK, "I&M Bank", "From I&M's alert emails", state.imBank, actions.onImBank)
    WalletSwitchRow(Wallet.BINANCE, "Binance", "Read with a key you make, or typed in", state.binance, actions.onBinance)
}

@Composable
private fun GmailStep(state: OnboardingUiState, actions: OnboardingActions) {
    GmailSetupSection(
        email = state.gmailEmail,
        onEmailChange = actions.onGmailEmail,
        status = state.gmail,
        onConnect = actions.onConnectGmail,
        alone = true,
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
    actions: OnboardingActions,
    pin: TextFieldState,
    pinConfirm: TextFieldState,
) {
    val context = LocalContext.current
    val biometricAvailable = remember { SystemSettings.biometricAvailable(context) }
    PageAsks("Lock the app", "Choose a PIN of 4 to 8 digits. The app asks for it when you open it, and again after a minute away.")
    Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PinField(pin, "PIN", Modifier.fillMaxWidth())
        PinField(pinConfirm, "PIN again", Modifier.fillMaxWidth(), error = state.pinError)
    }
    if (biometricAvailable) {
        SwitchRow("Unlock with fingerprint", "Your PIN still works too", state.biometric, actions.onBiometric, icon = AppIcons.Fingerprint)
    }
}
