package app.myfinance.ui.pay

import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.READ_PHONE_STATE
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.data.Money
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.insights.Hue
import app.myfinance.insights.SafeToSpend
import app.myfinance.parser.Direction
import app.myfinance.pay.AfterPayment
import app.myfinance.pay.BankAccounts
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.MomoSim
import app.myfinance.pay.Network
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PhoneNumbers
import app.myfinance.pay.Sim
import app.myfinance.pay.SimCard
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.CategoryPickerSheet
import app.myfinance.ui.components.ChoicePill
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.Initials
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.ThousandsSeparators
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.sourceText
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.system.findFragmentActivity
import app.myfinance.ui.theme.AppTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.absoluteValue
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
    val onAddAccount: (Boolean) -> Unit = {},
    val onBank: (String) -> Unit = {},
    val onSaveAccount: () -> Unit = {},
    val onAmount: (String) -> Unit = {},
    val onCategory: (Category) -> Unit = {},
    val onNote: (String) -> Unit = {},
    val onPay: () -> Unit = {},
)

@Composable
fun PayScreen(onBack: () -> Unit, onOpenTransaction: (Long) -> Unit, onOpenSettings: () -> Unit, viewModel: PayViewModel = hiltViewModel()) {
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

    val page = started?.let { PayPage.Started(it) } ?: viewModel.ready?.let { PayPage.Ready(it) } ?: PayPage.Form
    BackHandler(enabled = page is PayPage.Ready, onBack = viewModel::notYet)
    AnimatedContent(
        targetState = page,
        contentKey = { it.step },
        transitionSpec = { (fadeIn(tween(240, delayMillis = 60)) + slideInVertically(tween(300)) { it / 20 }) togetherWith fadeOut(tween(90)) },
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
                    onBack = onBack,
                    onSim = viewModel::chooseSim,
                    onRoute = viewModel::setRoute,
                    onQuery = viewModel::setQuery,
                    onContacts = {
                        try {
                            contacts.launch(Unit)
                        } catch (e: ActivityNotFoundException) {
                            viewModel.noContactsApp()
                        }
                    },
                    onPick = viewModel::pick,
                    onShowMore = viewModel::showMore,
                    onChangePayee = viewModel::clearPayee,
                    onForget = viewModel::forget,
                    onDigits = viewModel::setDigits,
                    onAddAccount = viewModel::addAccount,
                    onBank = viewModel::setBank,
                    onSaveAccount = viewModel::saveAccount,
                    onAmount = viewModel::setAmount,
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
            )
        }
    }
}

/** The pages of a payment, one after the other. */
private sealed class PayPage(val step: Int) {
    data object Form : PayPage(1)

    data class Ready(val ready: ReadyUi) : PayPage(2)

    data class Started(val payment: StartedUi) : PayPage(3)
}

/** The form: who gets it, how much, and what it is for. */
@Composable
fun PayContent(
    form: PayForm,
    state: PayUiState,
    actions: PayActions = PayActions(),
    sim: Sim = Sim.FINE,
    contactProblem: String? = null,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val amount = remember { FocusRequester() }
    var forgetting by remember { mutableStateOf<KnownPayee?>(null) }
    var choosingCategory by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            val at = state.momoAt?.let { HomeStateBuilder.asOfLocal(Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime(), today) }
            AppTopBar(
                "Pay",
                subtitle = if (state.momoMinor != null && at != null) "MoMo had ${moneyText(state.momoMinor, "RWF")}, $at" else "From your MoMo",
                onBack = actions.onBack,
            )
        },
        bottomBar = { PayBar(form, state, actions.onPay) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingColumn(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 4.dp, bottom = 12.dp),
            ready = !state.loading,
        ) {
            // The number itself can move the choice, which the state knows. For a moment after a tap it is still about the kind before.
            val route = PayRoute.of(form.kind, state.network.takeIf { state.kind == form.kind } ?: form.network ?: Network.MTN)
            RoutePills(route, actions.onRoute)
            when (sim) {
                Sim.FINE -> Unit
                Sim.MISSING -> SimNotice("No SIM card is ready", "MTN's codes need your MTN SIM in this phone, and flight mode off.")
                Sim.OTHER -> SimNotice("This phone has no MTN Rwanda SIM", "These codes only work on an MTN Rwanda line with MoMo.")
            }
            if (state.sim.cards.size > 1) SimChoice(state.sim, actions.onSim)
            if (form.kind == PayeeKind.BANK) {
                AccountsCard(form, state, actions, onForget = { forgetting = it })
            } else {
                PayeeCard(
                    form, state, route, actions, contactProblem,
                    onPick = {
                        actions.onPick(it)
                        // With the number known, how much is all that is left to say.
                        if (it.digits != null) amount.requestFocus()
                    },
                    onNext = { amount.requestFocus() },
                    onForget = { forgetting = it },
                )
            }
            AmountCard(form, state, actions.onAmount, amount)
            state.filed?.let { FiledCard(it, form.note, onCategory = { choosingCategory = true }, onNote = actions.onNote) }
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
        )
    }
    forgetting?.let { payee ->
        AlertDialog(
            onDismissRequest = { forgetting = null },
            title = { Text("Forget ${payee.name}?") },
            text = {
                Text(
                    if (payee.kind == PayeeKind.BANK) {
                        "The account number goes from this page. What you moved there stays in your lists."
                    } else {
                        "The number the app remembers for them goes. What you paid them stays in your lists."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    forgetting = null
                    actions.onForget(payee)
                }) { Text("Forget") }
            },
            dismissButton = { TextButton(onClick = { forgetting = null }) { Text("Keep") } },
        )
    }
}

/** Where the money goes: an MTN number, an Airtel number, a shop or your own bank. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutePills(chosen: PayRoute, onRoute: (PayRoute) -> Unit) {
    FlowRow(Modifier.arrives(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PayText.ROUTES.forEach { route -> ChoicePill(PayText.route(route), route == chosen, onClick = { onRoute(route) }) }
    }
}

@Composable
private fun SimNotice(title: String, text: String) {
    Row(
        Modifier.fillMaxWidth().arrives().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.10f)).padding(16.dp),
    ) {
        Icon(AppIcons.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Which of the phone's SIM cards pays: one line with a way to change it, or a question when only you can tell. */
@Composable
private fun SimChoice(sim: MomoSim, onChoose: (SimCard) -> Unit) {
    var changing by rememberSaveable { mutableStateOf(false) }
    val card = sim.card
    if (card != null && !changing) {
        Row(Modifier.fillMaxWidth().arrives().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.SimCard, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "From ${PayText.sim(card)}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { changing = true }) { Text("Change", Modifier.semantics { contentDescription = "Change the SIM" }) }
        }
        return
    }
    AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 14.dp)) {
        SectionHeader("Which SIM is your MoMo on?", Modifier.padding(horizontal = 20.dp), subtitle = "MTN refuses every payment from a SIM without MoMo.")
        Spacer(Modifier.height(6.dp))
        sim.cards.forEach { option ->
            Row(
                Modifier.fillMaxWidth().selectable(option == card, role = Role.RadioButton) {
                    changing = false
                    onChoose(option)
                }.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(PayText.sim(option), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    if (option == sim.messagesOn) {
                        Text("MoMo's messages come in here", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                RadioButton(selected = option == card, onClick = null)
            }
        }
    }
}

/** Who gets it: found by number, code or name, among those you paid before, or in your contacts. */
@Composable
private fun PayeeCard(
    form: PayForm,
    state: PayUiState,
    route: PayRoute,
    actions: PayActions,
    contactProblem: String?,
    onPick: (KnownPayee) -> Unit,
    onNext: () -> Unit,
    onForget: (KnownPayee) -> Unit,
) {
    val shop = route == PayRoute.MOMO_PAY
    val airtel = route == PayRoute.EKASH_NUMBER
    val payee = state.payee
    AppCard(Modifier.fillMaxWidth().animateContentSize(), contentPadding = PaddingValues(vertical = 14.dp)) {
        if (form.picked == null) {
            val label = if (shop) "MoMoPay code or name" else if (airtel) "Airtel number or name" else "MTN number or name"
            FindField(form.query, label, actions.onQuery, actions.onContacts.takeUnless { shop }, onNext)
            contactProblem?.let { Hint(it, MaterialTheme.colorScheme.error) }
            PayText.network(state)?.let { Hint(it) }
            if (payee != null || state.choices.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                // What is typed can be someone's whole code and the start of another's.
                if (payee != null) {
                    PayeeRow(payee) { Icon(AppIcons.CheckCircle, contentDescription = "Chosen", tint = MaterialTheme.colorScheme.primary) }
                }
                state.choices.forEach { choice -> PayeeRow(choice, onClick = { onPick(choice) }) }
                if (state.moreChoices > 0) {
                    TextButton(onClick = actions.onShowMore, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(if (state.moreChoices > PayUi.MORE) "Show more" else "Show ${state.moreChoices} more")
                    }
                }
            } else if (!state.loading) {
                Hint(
                    when {
                        form.query.isBlank() && shop -> "Type the code a shop shows for MoMoPay. Shops you paid before show up here."
                        form.query.isBlank() && airtel -> "Type a number that starts with 072 or 073, or pick someone from your contacts. People you paid on Airtel show up here."
                        form.query.isBlank() -> "Type a number, or pick someone from your contacts. People you paid before show up here."
                        else -> "No one like that yet. Type the whole ${if (shop) "code" else "number"}."
                    },
                )
            }
        } else {
            val picked = form.picked.copy(digits = payee?.digits)
            PayeeRow(picked, about = PayText.number(picked)) {
                TextButton(onClick = actions.onChangePayee) { Text("Change") }
            }
            if (form.picked.digits == null) {
                DigitsField(form, shop, state.shouldEndWith, actions.onDigits, actions.onContacts, onNext)
                contactProblem?.let { Hint(it, MaterialTheme.colorScheme.error) }
                state.maybeSame?.let { other ->
                    Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${other.name}, ${PhoneNumbers.spaced(other.digits!!)}, may be the same person.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { actions.onDigits(other.digits!!) }) { Text("Use it") }
                    }
                }
            }
            PayText.network(state)?.let { Hint(it) }
        }
        if (payee?.digits != null) {
            PayText.check(state)?.let { Hint(it) }
            if (payee.savedId != null) {
                TextButton(onClick = { onForget(payee) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(if (shop) "Forget this code" else "Forget this number", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** One field for a number, a code or a name. It starts with the number keys, which most payments need. */
@Composable
private fun FindField(query: String, label: String, onQuery: (String) -> Unit, onContacts: (() -> Unit)?, onNext: () -> Unit) {
    var letters by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            keyboardType = if (letters) KeyboardType.Text else KeyboardType.Phone,
            imeAction = ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onNext = { onNext() }),
        trailingIcon = {
            Row {
                TextButton(
                    onClick = { letters = !letters },
                    modifier = Modifier.semantics { contentDescription = if (letters) "Show number keys" else "Show letter keys" },
                ) { Text(if (letters) "123" else "ABC") }
                onContacts?.let { ContactsButton(it) }
            }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
    )
}

@Composable
private fun ContactsButton(onContacts: () -> Unit) {
    IconButton(onClick = onContacts) {
        Icon(AppIcons.PeopleAlt, contentDescription = "Pick from your contacts", tint = MaterialTheme.colorScheme.primary)
    }
}

/** The number or code of someone whose messages leave it out, typed once. */
@Composable
private fun DigitsField(
    form: PayForm,
    shop: Boolean,
    shouldEndWith: String?,
    onDigits: (String) -> Unit,
    onContacts: () -> Unit,
    onNext: () -> Unit,
) {
    OutlinedTextField(
        value = form.digits,
        onValueChange = onDigits,
        label = { Text(if (shop) "Its MoMoPay code" else "Their number") },
        supportingText = {
            Text(
                when {
                    shouldEndWith != null -> "MoMo's messages show a number ending in $shouldEndWith for them. Check this one."
                    shop -> "MoMo's messages leave it out. The app remembers it once you've paid."
                    else -> "MoMo's messages hide it. The app remembers it once you've paid."
                },
            )
        },
        isError = shouldEndWith != null,
        trailingIcon = if (shop) null else ({ ContactsButton(onContacts) }),
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { onNext() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
    )
}

@Composable
private fun PayeeRow(
    payee: KnownPayee,
    about: String = PayText.about(payee),
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClickLabel = "Pay ${payee.name}", onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PayeeAvatar(payee)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(payee.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                about,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

/** Always the same colour for the same payee, to find them faster. It says nothing else. */
@Composable
internal fun PayeeAvatar(payee: KnownPayee, modifier: Modifier = Modifier) {
    val hue = AVATAR_HUES[(payee.key.hashCode() % AVATAR_HUES.size).absoluteValue]
    when {
        payee.kind == PayeeKind.BANK -> HueAvatar(AppIcons.AccountBalance, Hue.BLUE, modifier)
        payee.kind == PayeeKind.SHOP -> HueAvatar(AppIcons.Storefront, hue, modifier)
        payee.given == null && payee.momoName == null -> HueAvatar(AppIcons.Person, Hue.GRAY, modifier)
        else -> Initials(payee.name, hue, modifier)
    }
}

/** Your own accounts at banks, and a place to add one. */
@Composable
private fun AccountsCard(form: PayForm, state: PayUiState, actions: PayActions, onForget: (KnownPayee) -> Unit) {
    AppCard(Modifier.fillMaxWidth().animateContentSize(), contentPadding = PaddingValues(vertical = 14.dp)) {
        SectionHeader(
            "To your own account",
            Modifier.padding(horizontal = 20.dp),
            subtitle = "By eKash. It's your own money moving, so it won't count as spending.",
        )
        Spacer(Modifier.height(6.dp))
        state.choices.forEach { account ->
            val chosen = state.payee?.digits == account.digits
            Row(
                Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton) { actions.onPick(account) }.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PayeeAvatar(account)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(account.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(PayText.about(account), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                RadioButton(selected = chosen, onClick = null)
                IconButton(onClick = { onForget(account) }) {
                    Icon(AppIcons.Delete, contentDescription = "Forget ${account.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
        if (form.adding || (state.choices.isEmpty() && !state.loading)) {
            AccountFields(form, state, actions)
        } else if (!state.loading) {
            PayText.check(state)?.let { Hint(it) }
            TextButton(onClick = { actions.onAddAccount(true) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add another account")
            }
        }
    }
}

@Composable
private fun AccountFields(form: PayForm, state: PayUiState, actions: PayActions) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        state.accountOffered?.let { account ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Your MoMo messages name your account ${BankAccounts.masked(account)}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { actions.onDigits(account) }) { Text("Use it") }
            }
        }
        OutlinedTextField(
            value = form.digits,
            onValueChange = actions.onDigits,
            label = { Text("Account number") },
            supportingText = {
                Text(
                    if (state.shouldEndWith != null) {
                        "MoMo's messages show your account ending in ${state.shouldEndWith}. Check this one."
                    } else {
                        "Typed once. It stays on this phone, and in the backups you make."
                    },
                )
            },
            isError = state.shouldEndWith != null,
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = form.bank,
            onValueChange = actions.onBank,
            label = { Text("Bank") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
            if (form.adding) TextButton(onClick = { actions.onAddAccount(false) }) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = actions.onSaveAccount, enabled = BankAccounts.clean(form.digits) != null) { Text("Save account") }
        }
    }
}

/** How much, and what it does to your money. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AmountCard(form: PayForm, state: PayUiState, onAmount: (String) -> Unit, focus: FocusRequester) {
    AppCard(Modifier.fillMaxWidth().animateContentSize(), contentPadding = PaddingValues(vertical = 14.dp)) {
        AmountField(form.amountText, onAmount, focus)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.quickAmounts.forEach { quick ->
                ChoicePill(Money.number(quick, "RWF"), form.amountMinor == quick, onClick = { onAmount(quick.toString()) })
            }
        }
        state.cost?.let { cost ->
            HorizontalDivider(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp), color = AppTheme.colors.grid)
            CostLine("Fee", if (cost.feeMinor == 0L) "None" else "About ${PayText.money(cost.feeMinor)}")
            AfterLine(cost)
            state.planned?.let { CostLine("Pays", "$it, already set aside") }
            SafeLine(state.safeNow, state.safeAfter)
        }
    }
}

@Composable
private fun AmountField(text: String, onAmount: (String) -> Unit, focus: FocusRequester) {
    val style = MaterialTheme.typography.displayMedium
    var typed by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    // An amount that was tapped instead of typed: what you type next goes after it.
    val shown = if (typed.text == text) typed else TextFieldValue(text, TextRange(text.length))
    Row(
        Modifier.fillMaxWidth()
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = { focus.requestFocus() })
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        BasicTextField(
            value = shown,
            onValueChange = {
                typed = it
                if (it.text != text) onAmount(it.text)
            },
            textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
            singleLine = true,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            visualTransformation = ThousandsSeparators,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            decorationBox = { field ->
                Box {
                    if (text.isEmpty()) Text("0", style = style, color = MaterialTheme.colorScheme.outline)
                    field()
                }
            },
            modifier = Modifier.alignByBaseline().width(IntrinsicSize.Min).focusRequester(focus).semantics { contentDescription = "How much, in RWF" },
        )
        Text(
            "RWF",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alignByBaseline().padding(start = 8.dp),
        )
    }
}

@Composable
internal fun CostLine(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/** What stays on MoMo, or where the rest would have to come from. */
@Composable
private fun AfterLine(cost: AfterPayment) {
    val left = cost.leftMinor ?: return
    when {
        cost.tooMuch -> CostLine("Not enough on MoMo", "${moneyText(cost.missingMinor, "RWF")} short", MaterialTheme.colorScheme.error)
        cost.usesOverdraft -> CostLine("From your overdraft", moneyText(cost.missingMinor, "RWF"), MaterialTheme.colorScheme.tertiary)
        else -> CostLine("Left on MoMo", moneyText(left, "RWF"))
    }
}

/** Safe to spend a day before and after, when the payment changes it. */
@Composable
private fun SafeLine(now: SafeToSpend?, after: SafeToSpend?) {
    if (now == null || after == null) return
    val short = after.shortMinor > 0
    CostLine(
        "Safe to spend after",
        when {
            short -> "Nothing until payday"
            after.perDayMinor == now.perDayMinor -> "Still ${moneyText(after.perDayMinor, "RWF")} a day"
            else -> "${moneyText(after.perDayMinor, "RWF")} a day"
        },
        if (short) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
    )
}

/** What it will be filed under, and a note to remember it by. */
@Composable
private fun FiledCard(filed: Filed, note: String, onCategory: () -> Unit, onNote: (String) -> Unit) {
    AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Change the category", onClick = onCategory).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryAvatar(filed.category)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(filed.category.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    if (filed.source == CategorySource.UNSORTED) "Tap to say what it's for" else sourceText(filed.source, null),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(AppIcons.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        OutlinedTextField(
            value = note,
            onValueChange = onNote,
            label = { Text("Note, if you want one") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
    }
}

/** The button, always in reach above the keyboard, and what is missing or what comes next. */
@Composable
private fun PayBar(form: PayForm, state: PayUiState, onPay: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).imePadding().navigationBarsPadding()
            .padding(horizontal = ScreenPadding).padding(top = 8.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val payee = state.payee
        if (state.same != null && payee != null) {
            Row(Modifier.padding(bottom = 8.dp)) {
                Icon(AppIcons.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(PayText.same(state.same, payee), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Button(onClick = onPay, enabled = state.payment != null, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Text(PayText.button(state, form.amountMinor), style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            PayText.missing(state) ?: PayText.asks(state.kind, state.filledIn),
            style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Hint(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))

private val AVATAR_HUES = listOf(Hue.AQUA, Hue.ORANGE, Hue.VIOLET, Hue.GREEN, Hue.MAGENTA, Hue.YELLOW)
