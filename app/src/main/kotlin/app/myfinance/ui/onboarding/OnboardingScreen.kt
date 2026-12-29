package app.myfinance.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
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
import app.myfinance.ui.components.PinPad
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.components.SwitchRow
import app.myfinance.ui.components.WalletSwitchRow
import app.myfinance.ui.components.keysWithin
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.AppNameComes
import app.myfinance.ui.land.LOGO_FACE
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
import app.myfinance.ui.lock.PinAsk
import app.myfinance.ui.lock.PinAsked
import app.myfinance.ui.lock.PinChoice
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.nextPage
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
    val onFinish: (pin: String) -> Unit = {},
)

@Composable
fun OnboardingScreen(leaves: () -> Float = { 0f }, viewModel: OnboardingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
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
    OnboardingContent(state, viewModel.sms, actions, viewModel.pin, leaves = leaves)
}

/**
 * The setup, on the hills under the sky that the app opens with. The first page leaves the app's name standing there. After
 * it a strip of the sky stays over the pages, and the sun goes up in it with every page that is done. With the last one all
 * of it [leaves] for the app.
 */
@Composable
internal fun OnboardingContent(
    state: OnboardingUiState,
    sms: SmsFeature,
    actions: OnboardingActions = OnboardingActions(),
    pin: PinChoice = remember { PinChoice() },
    season: Season = rememberSeason(),
    leaves: () -> Float = { 0f },
) {
    val steps = state.steps
    val index = steps.indexOf(state.step)
    // To the page before, not out of the app.
    val back = { if (state.step != Step.PIN || !pin.chooseAnother()) actions.onBack() }
    BackHandler(enabled = index > 0, onBack = back)
    val coming = rememberComing()
    val asks by animateFloatAsState(if (index > 0) 1f else 0f, Motion.settle(), label = "asks")
    val along by animateFloatAsState(index.toFloat() / (steps.size - 1), Motion.settle(), label = "along")
    // Where the words of the first page begin. The hills reach down to there. With little left above them, the sky has only
    // the sun and the name: what hangs there would hang over the name.
    var wordsFrom by remember { mutableFloatStateOf(0f) }
    var cramped by remember { mutableStateOf(false) }
    val under = Modifier.graphicsLayer {
        translationY = (1f - coming.there()) * (size.height + 240.dp.toPx())
        alpha = (1f - 2.5f * leaves()).coerceAtLeast(0f)
    }
    Box(Modifier.fillMaxSize().hurries(LocalAppStart.current)) {
        val top = topOfSky()
        val clock = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
        val stands: Density.(Size) -> Stand = { size ->
            val first = lerp(standsWithName(size, season), standsOverWords(size, wordsFrom, clock), coming.there())
            if (asks == 0f) first else lerp(first, standsOverPages(size, clock, along), asks)
        }
        LandScape(season, coming::came, stands, there = coming::there, bare = { if (cramped) maxOf(asks, coming.there()) else asks }, leaves = leaves, returns = !coming.opens, top = top)
        if (index == 0 || asks < 0.4f) {
            AppNameComes(season, coming::came, stands, name = { 1f - 2.6f * asks }, line = { 1f - 2.6f * coming.there() })
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = 12.dp)) {
            Spacer(Modifier.fillMaxWidth().height(STRIP).clearAndSetSemantics { contentDescription = "Page ${index + 1} of ${steps.size}" })
            AnimatedContent(
                state.step,
                Modifier.weight(1f).then(under),
                transitionSpec = { nextPage() },
                label = "page",
            ) { step ->
                when (step) {
                    Step.WELCOME -> WelcomeStep(begin = { wordsFrom = it }, above = { cramped = it < HANGING_ROOM })
                    Step.NAME -> ScrollingPage { NameStep(state.name, actions.onName) }
                    Step.WALLETS -> ScrollingPage { WalletsStep(state, actions) }
                    Step.MOMO -> ScrollingPage { MomoSections(sms, state.smsImport, actions.onImportSms, alone = true) }
                    Step.GMAIL -> ScrollingPage { GmailStep(state, actions) }
                    Step.PIN -> PinStep(state, actions, pin)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                under.padding(horizontal = ScreenPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (index > 0) CircleIconButton(AppIcons.ArrowLeft, "Back", back, enabled = !state.finishing)
                // Typed once more, the PIN's last digit is the end of the setup. The button leaves its place empty for that:
                // the keys above it are not to move.
                val again = state.step == Step.PIN && pin.asks == PinAsk.AGAIN
                val needed by animateFloatAsState(if (again) 0f else 1f, tween(90), label = "button")
                MainButton(
                    when (state.step) {
                        Step.WELCOME -> "Get started"
                        Step.GMAIL -> if (state.gmail is GmailStatus.Connected) "Next" else "Skip for now"
                        else -> "Next"
                    },
                    onClick = { if (state.step == Step.PIN) pin.choose() else actions.onNext() },
                    modifier = Modifier.weight(1f).graphicsLayer { alpha = needed }.then(if (again) Modifier.clearAndSetSemantics {} else Modifier),
                    enabled = when (state.step) {
                        Step.NAME -> state.name.isNotBlank()
                        Step.WALLETS -> state.momo || state.imBank || state.binance
                        Step.PIN -> !again && pin.isWhole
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
    return Stand(Offset(size.width / 2, sun), radius, LOGO_FACE, hills, apart, steep)
}

/** On the pages after it: a small sun, further up on its way over the strip of sky the further [along] the setup is. */
private fun Density.standsOverPages(size: Size, clock: Float, along: Float): Stand {
    val apart = 13.dp.toPx()
    val steep = 0.3f
    val hills = clock + STRIP.toPx() - 18.dp.toPx() - 70.dp.toPx() * steep
    val radius = 15.dp.toPx()
    val sun = Offset(lerp(0.1f, 0.88f, along) * size.width, lerp(hills - apart * 2, clock + radius * SUN_REACH + 2.dp.toPx(), along))
    return Stand(sun, radius, face = 0f, hills, apart, steep)
}

/** What the app is, for whoever sees it for the first time. It tells from where on the screen its words [begin], and how much of the page there is [above] them. */
@Composable
private fun WelcomeStep(begin: (Float) -> Unit, above: (Dp) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val high = maxHeight
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = high), verticalArrangement = Arrangement.Bottom) {
        // On a small screen the words may want all of it.
        Spacer(Modifier.height(LAND_AT_LEAST))
        Column(
            Modifier
                .onSizeChanged { above(high - with(density) { it.height.toDp() }) }
                .onGloballyPositioned { begin(it.positionInWindow().y) }
                .padding(horizontal = PageEdge),
        ) {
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

/** How much of the first page has to be free above its words for the app's name to be clear of what hangs in the sky. */
private val HANGING_ROOM = 350.dp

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

/** A page of the setup that may be longer than the screen. One that was left at its end doesn't have the next begin there. */
@Composable
private fun ScrollingPage(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), content = content)

/** The PIN is chosen on the keys that ask for it from then on. On a phone on its side they stand beside the words. */
@Composable
private fun PinStep(state: OnboardingUiState, actions: OnboardingActions, pin: PinChoice) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val context = LocalContext.current
    val fingerprint = remember { SystemSettings.biometricAvailable(context) }
    val high = maxHeight
    val onItsSide = maxWidth > high * 1.5f
    val text = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val brief = high < 480.dp * text
    val asked: @Composable () -> Unit = {
        PinAsked(pin, checked = state.finishing) { asks ->
            if (asks == PinAsk.AGAIN) {
                PageAsks("Type it again", "Once more, so that a slip of the finger doesn't lock you out.")
            } else {
                val later = if (brief) "" else " The app asks for it when you open it, and again after a minute away."
                PageAsks("Lock the app", "Choose a PIN of 4 to 8 digits.$later")
            }
        }
    }
    val withFinger: @Composable () -> Unit = {
        if (fingerprint) SwitchRow("Unlock with fingerprint", "Your PIN still works too", state.biometric, actions.onBiometric, icon = AppIcons.Fingerprint)
    }
    val keys: @Composable (Dp) -> Unit = { height ->
        PinPad(
            onDigit = { if (pin.type(it) && pin.isSame()) actions.onFinish(pin.typed) },
            onDelete = pin::delete,
            modifier = Modifier.widthIn(max = 360.dp).padding(horizontal = 24.dp),
            enabled = !state.finishing,
            keyHeight = height.coerceIn(42.dp, 66.dp),
        )
    }
    if (onItsSide) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                asked()
                withFinger()
            }
            Box(Modifier.weight(1f).verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) { keys(keysWithin(high)) }
        }
    } else {
        // The words, the dots and the switch need this much, and the keys have the rest. They are where the thumb is.
        val words = ((if (brief) 160.dp else 204.dp) + if (fingerprint) 62.dp else 0.dp) * text
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = high),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            asked()
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                keys(keysWithin(high - words))
                withFinger()
            }
        }
    }
}
