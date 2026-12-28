package app.myfinance.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
import app.myfinance.ui.components.PageAsks
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PinField
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.components.SwitchRow
import app.myfinance.ui.components.WalletSwitchRow
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.AppNameComes
import app.myfinance.ui.land.LandScape
import app.myfinance.ui.land.SUN_AND_NAME
import app.myfinance.ui.land.SUN_REACH
import app.myfinance.ui.land.Season
import app.myfinance.ui.land.Stand
import app.myfinance.ui.land.hurries
import app.myfinance.ui.land.lerp
import app.myfinance.ui.land.rememberComing
import app.myfinance.ui.land.rememberSeason
import app.myfinance.ui.land.standsWithName
import app.myfinance.ui.land.topOfSky
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.motion.Motion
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

/**
 * The setup, on the hills under the sky that the app opens with. The first page leaves the app's name standing there. After
 * it a strip of the sky stays over the pages, and the sun goes up in it with every page that is done.
 */
@Composable
internal fun OnboardingContent(
    state: OnboardingUiState,
    sms: SmsFeature,
    actions: OnboardingActions = OnboardingActions(),
    pin: TextFieldState = rememberTextFieldState(),
    pinConfirm: TextFieldState = rememberTextFieldState(),
    season: Season = rememberSeason(),
) {
    val steps = state.steps
    val index = steps.indexOf(state.step)
    // To the page before, not out of the app.
    BackHandler(enabled = index > 0, onBack = actions.onBack)
    val coming = rememberComing()
    val asks by animateFloatAsState(if (index > 0) 1f else 0f, Motion.settle(), label = "asks")
    val along by animateFloatAsState(index.toFloat() / (steps.size - 1), Motion.settle(), label = "along")
    // Where the words of the first page begin. The hills reach down to there.
    var wordsFrom by remember { mutableFloatStateOf(0f) }
    val under = Modifier.graphicsLayer { translationY = (1f - coming.there()) * (size.height + 240.dp.toPx()) }
    Box(Modifier.fillMaxSize().hurries(LocalAppStart.current)) {
        val top = topOfSky()
        val clock = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
        val stands: Density.(Size) -> Stand = { size ->
            val first = lerp(standsWithName(size, season), standsOverWords(size, wordsFrom, clock), coming.there())
            if (asks == 0f) first else lerp(first, standsOverPages(size, clock, along), asks)
        }
        LandScape(season, coming::came, stands, there = coming::there, bare = { asks }, returns = !coming.opens, top = top)
        if (index == 0 || asks < 0.4f) {
            AppNameComes(season, coming::came, stands, name = { 1f - 2.6f * asks }, line = { 1f - 2.6f * coming.there() })
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = 12.dp)) {
            Spacer(Modifier.fillMaxWidth().height(STRIP).clearAndSetSemantics { contentDescription = "Page ${index + 1} of ${steps.size}" })
            AnimatedContent(
                state.step,
                Modifier.weight(1f).then(under),
                transitionSpec = {
                    val way = if (targetState > initialState) 1 else -1
                    val comes = fadeIn(tween(200, delayMillis = 60)) + slideInHorizontally(tween(320, easing = Motion.Landing)) { way * it / 6 }
                    comes togetherWith fadeOut(tween(90)) using null
                },
                label = "page",
            ) { step ->
                if (step == Step.WELCOME) {
                    WelcomeStep { wordsFrom = it }
                    return@AnimatedContent
                }
                // Each page scrolls by itself: one that was left at its end doesn't have the next begin there.
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    when (step) {
                        Step.NAME -> NameStep(state.name, actions.onName)
                        Step.WALLETS -> WalletsStep(state, actions)
                        Step.MOMO -> MomoSections(sms, state.smsImport, actions.onImportSms, alone = true)
                        Step.GMAIL -> GmailStep(state, actions)
                        else -> PinStep(state, actions, pin, pinConfirm)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                under.padding(horizontal = ScreenPadding),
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
}

/** On the first page: the sun and the app's name have what is left of the screen above its words. */
private fun Density.standsOverWords(size: Size, from: Float, clock: Float): Stand {
    val steep = 0.72f
    val apart = 38.dp.toPx()
    val hills = from - 26.dp.toPx() - 70.dp.toPx() * steep
    val room = hills - 2 * apart - clock
    val radius = (room / SUN_AND_NAME).coerceIn(20.dp.toPx(), 100.dp.toPx())
    val sun = clock + (room - radius * SUN_AND_NAME) / 2 + radius * SUN_REACH
    return Stand(Offset(size.width / 2, sun), radius, radius * 1.22f, hills, apart, steep)
}

/** On the pages after it: a small sun, further up on its way over the strip of sky the further [along] the setup is. */
private fun Density.standsOverPages(size: Size, clock: Float, along: Float): Stand {
    val apart = 13.dp.toPx()
    val steep = 0.3f
    val hills = clock + STRIP.toPx() - 18.dp.toPx() - 70.dp.toPx() * steep
    val radius = 15.dp.toPx()
    val sun = Offset(lerp(0.1f, 0.88f, along) * size.width, lerp(hills - apart * 2, clock + radius * SUN_REACH + 2.dp.toPx(), along))
    return Stand(sun, radius, 0f, hills, apart, steep)
}

/** What the app is, for whoever sees it for the first time. It tells from where on the screen its words [begin]. */
@Composable
private fun WelcomeStep(begin: (Float) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = maxHeight), verticalArrangement = Arrangement.Bottom) {
        // On a small screen the words may want all of it.
        Spacer(Modifier.height(LAND_AT_LEAST))
        Column(Modifier.onGloballyPositioned { begin(it.positionInWindow().y) }.padding(horizontal = PageEdge)) {
            Text(
                "Your MoMo, I&M Bank and Binance money in one place, filled in from the alerts you already get.",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "Everything stays on this phone, in an encrypted database, behind a PIN. There is no account, " +
                    "no server and no ads. The app reads only SMS from MoMo and MoKash, I&M's alert emails and, if you " +
                    "want it to, your Binance account and its emails about card payments.",
                style = MaterialTheme.typography.bodyLarge,
                color = AppTheme.colors.muted,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** How high the sky is over the pages, under the clock. */
private val STRIP = 88.dp
private val LAND_AT_LEAST = 150.dp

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
