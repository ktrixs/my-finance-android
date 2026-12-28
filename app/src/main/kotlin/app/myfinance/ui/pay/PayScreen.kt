package app.myfinance.ui.pay

import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.READ_PHONE_STATE
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.data.db.PaymentStatus
import app.myfinance.insights.Category
import app.myfinance.parser.Direction
import app.myfinance.pay.BankAccounts
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.MomoSim
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.Sim
import app.myfinance.pay.SimCard
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.CategoryPickerSheet
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Arriving
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.system.findFragmentActivity
import app.myfinance.ui.theme.AppTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the parts of the form do. Every action defaults to doing nothing, for previews and screenshots. */
data class PayActions(
    val onBack: () -> Unit = {},
    val onSim: (SimCard) -> Unit = {},
    val onRoute: (PayRoute) -> Unit = {},
    val onQuery: (String) -> Unit = {},
    val onContacts: () -> Unit = {},
    val onPick: (KnownPayee) -> Unit = {},
    val onShowMore: () -> Unit = {},
    val onChangePayee: () -> Unit = {},
    val onForget: (KnownPayee) -> Unit = {},
    val onDigits: (String) -> Unit = {},
    /** Another account or meter of yours, or not after all. */
    val onAddYours: (Boolean) -> Unit = {},
    /** What the new one is called. */
    val onLabel: (String) -> Unit = {},
    val onSaveAccount: () -> Unit = {},
    /** On to how much. */
    val onNext: () -> Unit = {},
    /** Back to who gets it. */
    val onWho: () -> Unit = {},
    /** Another amount altogether. */
    val onAmount: (String) -> Unit = {},
    /** Digits typed on to the amount, and the last one taken back. */
    val onType: (String) -> Unit = {},
    val onTakeBack: () -> Unit = {},
    val onCategory: (Category) -> Unit = {},
    val onNote: (String) -> Unit = {},
    val onPay: () -> Unit = {},
)

@Composable
fun PayScreen(
    onBack: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    /** MoMo says that it went through, while this page is still open. */
    onPaid: () -> Unit = {},
    viewModel: PayViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val started by viewModel.started.collectAsStateWithLifecycle()
    val simUsed by viewModel.simUsed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    fun momoReadable() = SystemSettings.notificationAccessGranted(context) ||
        (viewModel.sms.available && viewModel.sms.permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED })
    var sim by remember { mutableStateOf(viewModel.sim) }
    var readable by remember { mutableStateOf(momoReadable()) }
    var opensByItself by remember { mutableStateOf(viewModel.missingPermissions.isEmpty()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        sim = viewModel.sim
        viewModel.lookAtSims()
        readable = momoReadable()
        opensByItself = viewModel.missingPermissions.isEmpty()
    }

    val contacts = rememberLauncherForActivityResult(PickContact()) { picked ->
        if (picked != null) scope.launch { viewModel.pickContact(withContext(Dispatchers.IO) { PickContact.read(context, picked) }) }
    }
    // Allowed or not, the payment goes on: without the permission the code opens in the dialer.
    val askThenPay = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { viewModel.pay() }
    val askForSims = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.payOrExplain() }
    val askAgain = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        opensByItself = viewModel.missingPermissions.isEmpty()
        // Android no longer asks once you said no twice: only its own settings can change it then.
        val activity = context.findFragmentActivity()
        if (!opensByItself && activity != null && !activity.shouldShowRequestPermissionRationale(CALL_PHONE)) SystemSettings.openAppInfo(context)
    }

    val paid = started?.status == PaymentStatus.PAID
    LaunchedEffect(paid) { if (paid) onPaid() }

    fun openContacts() = try {
        contacts.launch(Unit)
    } catch (e: ActivityNotFoundException) {
        viewModel.noContactsApp()
    }
    if (viewModel.opensContacts) {
        LaunchedEffect(viewModel) {
            viewModel.contactsOpened()
            openContacts()
        }
    }

    val page = started?.let { PayPage.Started(it) } ?: viewModel.ready?.let { PayPage.Ready(it) } ?: PayPage.Form
    val back: (() -> Unit)? = when {
        page is PayPage.Ready -> viewModel::notYet
        page !is PayPage.Form -> null
        // Back from how much is back to who gets it, if that is where you came from.
        state.step == PayStep.HOW_MUCH && viewModel.form.step == PayStep.HOW_MUCH -> viewModel::backToWho
        // And from a bill's page to where you found it.
        viewModel.form.cameFrom != null -> viewModel::backToAnyone
        else -> null
    }
    BackHandler(enabled = back != null) { back?.invoke() }
    AnimatedContent(
        targetState = page,
        contentKey = { it.step },
        transitionSpec = { nextPage() },
        label = "payment",
    ) { shown ->
        when (shown) {
            is PayPage.Started -> StartedContent(
                shown.payment,
                opened = viewModel.opened,
                sim = simUsed,
                severalSims = viewModel.severalSims,
                momoReadable = readable,
                opensByItself = opensByItself,
                actions = StartedActions(
                    onBack = onBack,
                    onOpenAgain = viewModel::openAgain,
                    onOpenSurer = viewModel::openSurer,
                    onOpenOnOtherSim = viewModel::openOnOtherSim,
                    onNotPaid = viewModel::notPaid,
                    onTypeLess = viewModel::typeLess,
                    onOpenTransaction = onOpenTransaction,
                    onOpenSettings = onOpenSettings,
                    onAllowCalls = { askAgain.launch(viewModel.missingPermissions.toTypedArray()) },
                ),
            )
            is PayPage.Ready -> ReadyContent(
                shown.ready,
                onOpen = {
                    if (shown.ready.asksForCalls) {
                        viewModel.setPhoneExplained()
                        askThenPay.launch(viewModel.missingPermissions.toTypedArray())
                    } else {
                        viewModel.pay()
                    }
                },
                onBack = viewModel::notYet,
            )
            PayPage.Form -> PayContent(
                viewModel.form,
                state,
                PayActions(
                    onBack = back ?: onBack,
                    onSim = viewModel::chooseSim,
                    onRoute = {
                        // A bill has a page of its own, where the keyboard isn't needed yet.
                        if (it.to.isBill) focus.clearFocus()
                        viewModel.setRoute(it)
                    },
                    onQuery = viewModel::setQuery,
                    onContacts = ::openContacts,
                    onPick = {
                        focus.clearFocus()
                        viewModel.pick(it)
                    },
                    onShowMore = viewModel::showMore,
                    onChangePayee = viewModel::clearPayee,
                    onForget = viewModel::forget,
                    onDigits = viewModel::setDigits,
                    onAddYours = viewModel::addYours,
                    onLabel = viewModel::setLabel,
                    onSaveAccount = {
                        focus.clearFocus()
                        viewModel.saveAccount()
                    },
                    onNext = {
                        focus.clearFocus()
                        viewModel.next()
                    },
                    onWho = viewModel::backToWho,
                    onAmount = viewModel::setAmount,
                    onType = viewModel::typeAmount,
                    onTakeBack = viewModel::takeBackDigit,
                    onCategory = { viewModel.setCategory(it.key) },
                    onNote = viewModel::setNote,
                    onPay = {
                        focus.clearFocus()
                        // Calls are allowed, but not yet a look at the SIM cards: a second one came later. To Android both are
                        // one permission, so it says yes without asking you again.
                        if (viewModel.missingPermissions == listOf(READ_PHONE_STATE)) askForSims.launch(READ_PHONE_STATE) else viewModel.payOrExplain()
                    },
                ),
                sim = sim,
                contactProblem = viewModel.contactProblem,
                typesAtOnce = viewModel.typesAtOnce,
            )
        }
    }
}

/** What there is to pay from, as MoMo's last message had it: "MoMo had 602,300 RWF, today 14:20". */
@Composable
internal fun momoHad(minor: Long?, at: Long?, today: LocalDate, zone: ZoneId): String {
    if (minor == null || at == null) return "From your MoMo"
    return "MoMo had ${moneyText(minor, "RWF")}, ${HomeStateBuilder.asOfLocal(Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime(), today)}"
}

/** How one page of a payment makes way for the next. */
internal fun nextPage(): ContentTransform =
    (fadeIn(tween(240, delayMillis = 60)) + slideInVertically(tween(300)) { it / 20 }) togetherWith fadeOut(tween(90))

/** The pages of a payment, one after the other. */
private sealed class PayPage(val step: Int) {
    data object Form : PayPage(1)

    data class Ready(val ready: ReadyUi) : PayPage(2)

    data class Started(val payment: StartedUi) : PayPage(3)
}

/** Filling in a payment: first who gets it, then how much. The button at the bottom always says what comes next. */
@Composable
fun PayContent(
    form: PayForm,
    state: PayUiState,
    actions: PayActions = PayActions(),
    sim: Sim = Sim.FINE,
    contactProblem: String? = null,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    typesAtOnce: Boolean = false,
) {
    var forgetting by remember { mutableStateOf<KnownPayee?>(null) }
    var choosingCategory by remember { mutableStateOf(false) }
    var changingSim by rememberSaveable { mutableStateOf(false) }
    val scrolls = PayStep.entries.associateWith { rememberScrollState() }
    Scaffold(
        topBar = {
            AppTopBar(
                when {
                    state.step == PayStep.WHO && state.anyone -> "Pay"
                    else -> Bills.of(state.kind)?.title ?: if (state.step == PayStep.WHO) "Pay" else "How much?"
                },
                subtitle = momoHad(state.momoMinor, state.momoAt, today, zone),
                onBack = actions.onBack,
                over = scrolls[state.step],
            )
        },
        bottomBar = { NextBar(form, state, actions) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        Arriving(ready = !state.loading) {
            Steps(form, state, Modifier.fillMaxSize().padding(padding)) { shownForm, shown ->
                val scroll = scrolls.getValue(shown.step)
                when (shown.step) {
                    PayStep.WHO -> WhoStep(
                        shownForm, shown, actions, sim, contactProblem, scroll,
                        onForget = { forgetting = it },
                        onChangeSim = { changingSim = true },
                        typesAtOnce = typesAtOnce,
                    )
                    PayStep.HOW_MUCH ->
                        HowMuchStep(shownForm, shown, actions, sim, scroll, onChangeSim = { changingSim = true }, onCategory = { choosingCategory = true })
                }
            }
        }
    }

    if (choosingCategory) {
        CategoryPickerSheet(
            current = state.filed?.category,
            direction = Direction.DEBIT,
            payee = null,
            onPick = { category, _ ->
                choosingCategory = false
                actions.onCategory(category)
            },
            onDismiss = { choosingCategory = false },
            title = "What is it for?",
            likely = state.likely,
        )
    }
    if (changingSim) {
        SimDialog(
            state.sim,
            onChoose = {
                changingSim = false
                actions.onSim(it)
            },
            onDismiss = { changingSim = false },
        )
    }
    forgetting?.let { payee ->
        ForgetDialog(
            payee,
            onForget = {
                forgetting = null
                actions.onForget(payee)
            },
            onDismiss = { forgetting = null },
        )
    }
}

/**
 * The two pages, one in the place of the other. The payee flies from their row in the list to the top of the next page
 * and back, and the rest makes way.
 */
@Composable
private fun Steps(form: PayForm, state: PayUiState, modifier: Modifier, page: @Composable (PayForm, PayUiState) -> Unit) {
    SharedTransitionLayout(modifier) {
        val around = this
        AnimatedContent(
            state.step,
            transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(110)) using null },
            label = "step",
        ) { step ->
            // A page on its way out stays as it was, and no longer listens: what is chosen by now is on the next one.
            val leaving = transition.targetState == EnterExitState.PostExit
            val last = remember { mutableStateOf(form to state) }
            if (!leaving && state.step == step) last.value = form to state
            CompositionLocalProvider(LocalPayeeFlight provides remember(around) { PayeeFlight(around, this) }) {
                Box(Modifier.fillMaxSize().then(if (leaving) IgnoresTouches else Modifier)) { page(last.value.first, last.value.second) }
            }
        }
    }
}

private val IgnoresTouches = Modifier.pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/** What the page around knows about someone's way from one page to the other. */
internal class PayeeFlight(val around: SharedTransitionScope, val page: AnimatedVisibilityScope)

internal val LocalPayeeFlight = staticCompositionLocalOf<PayeeFlight?> { null }

/** Marks [payee] on both pages, to fly between them. */
@Composable
internal fun Modifier.flies(payee: KnownPayee): Modifier {
    val flight = LocalPayeeFlight.current ?: return this
    return with(flight.around) {
        this@flies.sharedElement(
            rememberSharedContentState(payee.key),
            flight.page,
            boundsTransform = { _, _ -> spring(dampingRatio = 0.86f, stiffness = 420f, visibilityThreshold = Rect.VisibilityThreshold) },
        )
    }
}

/** Comes up from the bottom with its page, as a keyboard would. */
@Composable
internal fun Modifier.rises(): Modifier {
    val flight = LocalPayeeFlight.current ?: return this
    return with(flight.page) {
        this@rises.animateEnterExit(enter = slideInVertically(tween(320)) { it / 2 }, exit = slideOutVertically(tween(200)) { it / 2 })
    }
}

/** What the button at the bottom does, in its own words. */
private class Next(val text: String, val enabled: Boolean = true, val icon: ImageVector? = null, val step: Any = text, val go: () -> Unit = {})

/** The one thing to do next. It stays in its place from page to page, in reach of a thumb, above the phone's keyboard too. */
@Composable
private fun NextBar(form: PayForm, state: PayUiState, actions: PayActions) {
    val missing = PayText.missing(state)
    val next = when {
        state.loading -> Next("", enabled = false)
        form.kind == PayeeKind.BANK && addsYours(form, state) -> Next("Save account", enabled = BankAccounts.clean(form.digits) != null, go = actions.onSaveAccount)
        state.step == PayStep.WHO && PayRoute.of(state.kind).asksHowMuch && (state.missing == null || state.missing == Missing.AMOUNT) ->
            Next("Next: how much", icon = AppIcons.ArrowRight, go = actions.onNext)
        missing != null -> Next(missing, enabled = false)
        else -> Next(PayText.button(state, form.amountMinor), step = "pay", go = actions.onPay)
    }
    MainButton(
        next.text,
        next.go,
        Modifier.background(AppTheme.colors.page).imePadding().navigationBarsPadding()
            .padding(horizontal = ScreenPadding).padding(top = 8.dp, bottom = 12.dp),
        next.enabled,
        next.icon,
        next.step,
    )
}

/** Whether the page asks for an account, a meter or the like of yours: another one, or the first. */
internal fun addsYours(form: PayForm, state: PayUiState): Boolean =
    form.kind.isYours && !form.anyone && state.kind == form.kind && !state.loading && (form.adding || state.choices.isEmpty())

@Composable
private fun SimDialog(sim: MomoSim, onChoose: (SimCard) -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(WHICH_SIM) },
        text = { SimsToPickFrom(sim, onChoose) },
        confirmButton = { SmallButton("Close", onDismiss) },
    )
}

@Composable
internal fun SimsToPickFrom(sim: MomoSim, onChoose: (SimCard) -> Unit) = Column {
    Text(WHY_THAT_SIM, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(8.dp))
    SimRows(sim, onChoose)
}

@Composable
private fun ForgetDialog(payee: KnownPayee, onForget: () -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Forget ${payee.name}?") },
        text = {
            Text(
                when {
                    payee.kind == PayeeKind.BANK -> "The account number goes from this page. What you moved there stays in your lists."
                    payee.kind.isYours -> "The ${PayText.digitsWord(payee.kind)} goes from this page. What you paid stays in your lists."
                    else -> "The number the app remembers for them goes. What you paid them stays in your lists."
                },
            )
        },
        confirmButton = { SmallButton("Forget", onForget, strong = true) },
        dismissButton = { SmallButton("Keep", onDismiss) },
    )
}
