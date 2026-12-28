package app.myfinance.ui.pay

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Hue
import app.myfinance.pay.BankAccounts
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.MomoSim
import app.myfinance.pay.Network
import app.myfinance.pay.OWN_LINE
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PhoneNumbers
import app.myfinance.pay.Sim
import app.myfinance.pay.SimCard
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.Company
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.Initials
import app.myfinance.ui.components.LogoTile
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.SlidingChoice
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.TileShape
import app.myfinance.ui.components.nameLines
import app.myfinance.ui.components.tightRows
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.LocalOpened
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import kotlin.math.absoluteValue
import kotlinx.coroutines.flow.first

/**
 * Who gets it: anyone, by the one field, or a number on the network, a shop or the bank that was chosen first. Or whose
 * bill it is, which has a page to itself. With [typesAtOnce] the keyboard is there from the start.
 */
@Composable
internal fun WhoStep(
    form: PayForm,
    state: PayUiState,
    actions: PayActions,
    sim: Sim,
    contactProblem: String?,
    scroll: ScrollState,
    onForget: (KnownPayee) -> Unit,
    onChangeSim: () -> Unit,
    typesAtOnce: Boolean = false,
) {
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 4.dp, bottom = 12.dp)) {
        // The number itself can move the choice, which the state knows. For a moment after a tap it is still about the kind before.
        val route = PayRoute.of(form.kind, state.network.takeIf { state.kind == form.kind } ?: form.network ?: Network.MTN)
        val bill = Bills.of(form.kind)
        val boxed = Modifier.padding(horizontal = ScreenPadding).padding(bottom = CardGap)
        if (bill == null && !form.anyone) {
            SlidingChoice(
                PayText.ROUTES.map(PayText::route),
                PayText.ROUTES.indexOf(route),
                onChoose = { actions.onRoute(PayText.ROUTES[it]) },
                boxed.fillMaxWidth().arrives(),
            )
        }
        SimNotices(sim, state.sim, actions.onSim, boxed)
        when {
            form.anyone -> PayeePart(form, state, route, actions, contactProblem, onForget, typesAtOnce)
            form.kind.isYours -> YoursPart(form, state, bill, actions, onForget)
            bill?.number != null -> NumberField(form, bill, bill.number, actions, boxed)
            form.kind == PayeeKind.BUNDLES -> PayeeRow(OWN_BUNDLES)
            else -> PayeePart(form, state, route, actions, contactProblem, onForget)
        }
        if (bill != null && !form.anyone && !route.asksHowMuch) AtMtnPart(state, onChangeSim)
    }
}

/** What has to be settled about the SIM card before anything can be paid; nothing on most phones. */
@Composable
internal fun SimNotices(sim: Sim, momoSim: MomoSim, onSim: (SimCard) -> Unit, modifier: Modifier = Modifier) {
    when (sim) {
        Sim.FINE -> Unit
        Sim.MISSING -> SimNotice("No SIM card is ready", "MTN's codes need your MTN SIM in this phone, and flight mode off.", modifier)
        Sim.OTHER -> SimNotice("This phone has no MTN Rwanda SIM", "These codes only work on an MTN Rwanda line with MoMo.", modifier)
    }
    if (momoSim.unknown) {
        AppCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
            SectionHeader(WHICH_SIM, subtitle = WHY_THAT_SIM)
            Spacer(Modifier.height(6.dp))
            SimRows(momoSim, onSim)
        }
    }
}

internal const val WHICH_SIM = "Which SIM is your MoMo on?"
internal const val WHY_THAT_SIM = "MTN refuses every payment from a SIM without MoMo."

@Composable
private fun SimNotice(title: String, text: String, modifier: Modifier) = NoticeCard(title, text, modifier, AppIcons.SimCard, Hue.ORANGE)

/** The phone's SIM cards, to say which one pays. */
@Composable
internal fun SimRows(sim: MomoSim, onChoose: (SimCard) -> Unit) {
    sim.cards.forEach { option ->
        val chosen = option == sim.card
        Row(
            Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton) { onChoose(option) }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(PayText.sim(option), style = MaterialTheme.typography.titleMedium)
                if (option == sim.messagesOn) {
                    Text("MoMo's messages come in here", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
                }
            }
            RadioButton(selected = chosen, onClick = null)
        }
    }
}

/**
 * A person or a shop: found by number, code or name, among those you paid before, or in your contacts. Where anyone
 * fits, so are your meters and what else is yours, each says what it is and what it got last, and a bill's name leads to
 * its page.
 */
@Composable
private fun PayeePart(
    form: PayForm,
    state: PayUiState,
    route: PayRoute,
    actions: PayActions,
    contactProblem: String?,
    onForget: (KnownPayee) -> Unit,
    typesAtOnce: Boolean = false,
) {
    val anyone = form.anyone
    val shop = route == PayRoute.MOMO_PAY
    fun about(payee: KnownPayee) = if (anyone) PayText.found(payee) else PayText.about(payee)
    Column(Modifier.fillMaxWidth().arrives().animateContentSize()) {
        if (form.picked != null && form.picked.digits == null) {
            NumberNeeded(form, state, form.picked, shop, actions, contactProblem)
        } else {
            FindField(
                form.query,
                if (anyone) PayText.ANYONE else if (shop) "Code or name" else "Number or name",
                actions.onQuery,
                actions.onContacts.takeIf { anyone || !shop },
                onNext = { if (state.payee?.digits != null) actions.onNext() },
                typesAtOnce,
            )
            contactProblem?.let { Hint(it, color = AppTheme.colors.bad) }
            if (state.payee == null && !anyone) NetworkHint(state, actions.onRoute)
            Spacer(Modifier.height(6.dp))
        }
        state.payee?.takeIf { it.digits != null }?.let { payee ->
            if (form.picked == null || form.picked.digits != null) {
                PayeeRow(payee, about(payee), onClick = actions.onNext) { ChosenMark() }
            }
            if (state.asksNetwork) WhichNetwork(state, actions.onRoute)
            NetworkHint(state, actions.onRoute)
            PayText.check(state)?.let { Hint(it) }
            if (payee.savedId != null) {
                SmallButton("Forget this ${PayText.digitsWord(payee.kind)}", onClick = { onForget(payee) }, Modifier.padding(horizontal = ScreenPadding))
            }
        }
        // What is typed can be someone's whole code and the start of another's, so the others stay.
        val lastTime = anyone && !tightRows()
        if (anyone && state.choices.isNotEmpty()) PaidBefore(lastTime)
        state.choices.forEach { choice ->
            PayeeRow(choice, about(choice), onClick = { actions.onPick(choice) }) { if (lastTime) LastAmount(choice) }
        }
        if (state.moreChoices > 0) {
            SmallButton(
                if (state.moreChoices > PayUi.MORE) "Show more" else "Show ${state.moreChoices} more",
                actions.onShowMore,
                Modifier.padding(horizontal = ScreenPadding, vertical = 4.dp),
            )
        }
        state.bills.forEach { bill -> BillRow(bill, onClick = { actions.onRoute(bill.route) }) }
        state.orShop?.let { code -> PayeeRow(code, PayText.OR_SHOP, onClick = { actions.onPick(code) }) }
        if (!state.loading && state.payee == null && state.choices.isEmpty() && state.bills.isEmpty() && state.orShop == null) {
            Hint(PayText.nobody(form.query.isBlank(), route.takeUnless { anyone }))
        }
    }
}

@Composable
private fun ChosenMark() = Icon(AppIcons.CheckCircle, contentDescription = "Chosen", tint = AppTheme.colors.ink)

/** What the list is of, and with [lastTime] what the figures at the end of its rows are. */
@Composable
private fun PaidBefore(lastTime: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = PageEdge).padding(top = 6.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(PayText.BEFORE, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (lastTime) Text(PayText.LAST_TIME, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
    }
}

@Composable
private fun LastAmount(payee: KnownPayee) {
    val last = payee.lastAmounts.firstOrNull() ?: return
    Spacer(Modifier.width(10.dp))
    AmountText(last, "RWF", style = Figures.small, color = AppTheme.colors.muted, showCurrency = false)
}

/** A bill found by its name. It has a page of its own. */
@Composable
private fun BillRow(bill: Bill, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = PageEdge, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HueAvatar(bill.icon, bill.hue, size = PAYEE)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            RowName(bill.title)
            Text(PayText.BILLS, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
        }
        Icon(AppIcons.CaretRight, contentDescription = null, tint = AppTheme.colors.muted, modifier = Modifier.size(20.dp))
    }
}

/** Neither a payment nor how it starts says whose number this is, so that is for you to say. */
@Composable
private fun WhichNetwork(state: PayUiState, onRoute: (PayRoute) -> Unit) {
    val wallets = PayText.WALLETS
    Hint(PayText.WHICH_NETWORK)
    SlidingChoice(
        wallets.map { it.first },
        chosen = wallets.indexOfFirst { (_, route) -> route.network == state.network },
        onChoose = { onRoute(wallets[it].second) },
        Modifier.fillMaxWidth().padding(horizontal = ScreenPadding).padding(top = 2.dp, bottom = 8.dp),
    )
}

/** Someone whose messages leave out the number, or a shop's its code: that is typed once. */
@Composable
private fun NumberNeeded(form: PayForm, state: PayUiState, picked: KnownPayee, shop: Boolean, actions: PayActions, contactProblem: String?) {
    val whole = picked.copy(digits = state.payee?.digits)
    PayeeRow(whole, about = PayText.number(whole)) { SmallButton("Change", actions.onChangePayee) }
    DigitsField(form, shop, state.shouldEndWith, actions.onDigits, actions.onContacts, onNext = { if (whole.digits != null) actions.onNext() })
    contactProblem?.let { Hint(it, color = AppTheme.colors.bad) }
    state.maybeSame?.let { other -> Offered("${other.name}, ${PhoneNumbers.spaced(other.digits!!)}, may be the same person.", onUse = { actions.onDigits(other.digits!!) }) }
    if (whole.digits == null) NetworkHint(state, actions.onRoute)
}

/** Something the app found out by itself, to use or to leave. */
@Composable
private fun Offered(text: String, onUse: () -> Unit) {
    Row(Modifier.padding(start = PageEdge, end = ScreenPadding, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        SmallButton("Use it", onUse)
    }
}

/** How the money gets to their number, where that needs saying, and a way to correct it. */
@Composable
internal fun NetworkHint(state: PayUiState, onRoute: (PayRoute) -> Unit, modifier: Modifier = Modifier) {
    PayText.network(state)?.let { Hint(it, modifier) }
    PayText.otherNetwork(state)?.let { (words, route) -> SmallButton(words, onClick = { onRoute(route) }, modifier.padding(horizontal = ScreenPadding)) }
}

/**
 * One field for a number, a code or a name. It starts with the number keys, which most payments need, and [atOnce] with them
 * there, unless they would leave no room for whom you paid before.
 */
@Composable
private fun FindField(query: String, hint: String, onQuery: (String) -> Unit, onContacts: (() -> Unit)?, onNext: () -> Unit, atOnce: Boolean = false) {
    var letters by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val roomForKeys = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } >= HIGH_ENOUGH
    if (atOnce && roomForKeys && !LocalInspectionMode.current) {
        val opened = LocalOpened.current
        LaunchedEffect(focus) {
            snapshotFlow { opened.value }.first { it }
            focus.requestFocus()
        }
    }
    AppTextField(
        value = query,
        onValueChange = onQuery,
        hint = hint,
        leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
        singleLine = true,
        shape = CircleShape,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            keyboardType = if (letters) KeyboardType.Text else KeyboardType.Phone,
            imeAction = ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onNext = { onNext() }),
        trailingIcon = {
            Row(Modifier.padding(end = 6.dp)) {
                TextButton(
                    onClick = { letters = !letters },
                    modifier = Modifier.semantics { contentDescription = if (letters) "Show number keys" else "Show letter keys" },
                ) { Text(if (letters) "123" else "ABC", color = AppTheme.colors.ink) }
                onContacts?.let { ContactsButton(it) }
            }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding).focusRequester(focus),
    )
}

@Composable
internal fun ContactsButton(onContacts: () -> Unit) {
    IconButton(onClick = onContacts) {
        Icon(AppIcons.PeopleThree, contentDescription = "Pick from your contacts", tint = AppTheme.colors.ink)
    }
}

@Composable
private fun DigitsField(form: PayForm, shop: Boolean, shouldEndWith: String?, onDigits: (String) -> Unit, onContacts: () -> Unit, onNext: () -> Unit) {
    AppTextField(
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
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { onNext() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 6.dp),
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
            .then(if (onClick != null) Modifier.clickable(onClickLabel = "Choose ${payee.name}", onClick = onClick) else Modifier)
            .padding(horizontal = PageEdge, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PayeeName(payee, about, Modifier.weight(1f))
        trailing()
    }
}

/** Who gets it, the same on both pages. */
@Composable
internal fun PayeeName(payee: KnownPayee, about: String, modifier: Modifier = Modifier) {
    Row(modifier.flies(payee), verticalAlignment = Alignment.CenterVertically) {
        // Without a name, the network it is on is the most that is known of a number.
        val network = payee.network?.takeIf { payee.kind == PayeeKind.NUMBER && payee.given == null && payee.momoName == null }?.let(Company::of)
        if (network != null) LogoTile(network, size = PAYEE) else PayeeAvatar(payee)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            RowName(payee.name)
            Text(
                about,
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.muted,
                maxLines = nameLines(),
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Always the same colour for the same payee, to find them faster. It says nothing else. */
@Composable
internal fun PayeeAvatar(payee: KnownPayee, modifier: Modifier = Modifier, size: Dp = PAYEE, shape: Shape = TileShape) {
    val hue = AVATAR_HUES[(payee.key.hashCode() % AVATAR_HUES.size).absoluteValue]
    // Someone else's line is a person; everything else a bill is for looks like that bill.
    val bill = Bills.of(payee.kind)?.takeIf { payee.kind != PayeeKind.LINE || payee.digits == OWN_LINE }
    val bank = logoOf(payee)
    when {
        bill != null -> HueAvatar(bill.icon, bill.hue, modifier, size, shape)
        bank != null -> LogoTile(bank, modifier, size)
        payee.kind == PayeeKind.BANK -> HueAvatar(AppIcons.Bank, Hue.BLUE, modifier, size, shape)
        payee.kind == PayeeKind.SHOP -> HueAvatar(AppIcons.Storefront, hue, modifier, size, shape)
        payee.given == null && payee.momoName == null -> HueAvatar(AppIcons.Person, Hue.GRAY, modifier, size, CircleShape)
        else -> Initials(payee.name, hue, modifier, size)
    }
}

/** What is your own, your accounts at banks or the numbers of a [bill], and a place to add one. */
@Composable
private fun YoursPart(form: PayForm, state: PayUiState, bill: Bill?, actions: PayActions, onForget: (KnownPayee) -> Unit) {
    val number = bill?.number
    Column(Modifier.fillMaxWidth().arrives().animateContentSize()) {
        if (number == null) {
            SectionHeader(
                "To your own account",
                Modifier.padding(horizontal = PageEdge).padding(top = 12.dp, bottom = 8.dp),
                subtitle = "By eKash. It's your own money moving, so it won't count as spending.",
            )
        } else if (number.saved != null && state.choices.isNotEmpty()) {
            SectionHeader(number.saved, Modifier.padding(horizontal = PageEdge).padding(top = 8.dp, bottom = 6.dp))
        }
        state.choices.forEach { mine ->
            PayeeRow(mine, onClick = { actions.onPick(mine) }) {
                if (state.payee?.digits == mine.digits) ChosenMark()
                IconButton(onClick = { onForget(mine) }) {
                    Icon(AppIcons.Trash, contentDescription = "Forget ${mine.name}", tint = AppTheme.colors.muted, modifier = Modifier.size(20.dp))
                }
            }
        }
        if (addsYours(form, state)) {
            if (number == null) AccountFields(form, state, actions) else BillFields(form, bill, number, actions)
        } else if (!state.loading) {
            SmallButton(
                number?.addAnother ?: "Add another account",
                onClick = { actions.onAddYours(true) },
                Modifier.padding(horizontal = ScreenPadding, vertical = 4.dp),
                icon = AppIcons.Plus,
            )
        }
    }
}

/** A meter or the like of yours to add: its number, and what you call it. It is kept once you pay for it. */
@Composable
private fun BillFields(form: PayForm, bill: Bill, number: BillNumber, actions: PayActions) {
    Column(Modifier.padding(horizontal = ScreenPadding)) {
        NumberField(form, bill, number, actions, last = false)
        Spacer(Modifier.height(10.dp))
        AppTextField(
            value = form.label,
            onValueChange = actions.onLabel,
            label = { Text("What you call it, if you like") },
            hint = "Home",
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        if (form.adding) SmallButton("Cancel", onClick = { actions.onAddYours(false) }, Modifier.align(Alignment.End))
    }
}

/** The number a [bill] goes by, and where to find it. */
@Composable
private fun NumberField(form: PayForm, bill: Bill, number: BillNumber, actions: PayActions, modifier: Modifier = Modifier, last: Boolean = true) {
    AppTextField(
        value = form.digits,
        onValueChange = actions.onDigits,
        label = { Text(number.name) },
        supportingText = { Text(if (bill.needsNumber) number.where else "${number.where} Type it here, and you can paste it in MTN's window.") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = if (bill.kind == PayeeKind.CANALBOX) KeyboardType.Text else KeyboardType.Number,
            imeAction = if (last) ImeAction.Done else ImeAction.Next,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Where only MTN can say what there is to pay: what its window does next, what MoMo charges, and the SIM card it goes out on. */
@Composable
private fun AtMtnPart(state: PayUiState, onChangeSim: () -> Unit) {
    PagePart("In MTN's window") {
        Text(
            PayText.next(state),
            style = MaterialTheme.typography.bodyLarge,
            color = AppTheme.colors.muted,
            modifier = Modifier.padding(horizontal = PageEdge),
        )
        Spacer(Modifier.height(10.dp))
        state.sim.card?.takeIf { state.sim.cards.size > 1 }?.let { SimLine(it, onChangeSim) }
        PayText.billFee(state)?.let { CostLine("MoMo's fee", it) }
    }
}

/** An account of yours to add. The button at the bottom of the page saves it. */
@Composable
private fun AccountFields(form: PayForm, state: PayUiState, actions: PayActions) {
    state.accountOffered?.let { account ->
        Offered("Your MoMo messages name your account ${BankAccounts.masked(account)}", onUse = { actions.onDigits(account) })
    }
    Column(Modifier.padding(horizontal = ScreenPadding)) {
        AppTextField(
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
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        AppTextField(
            value = form.label,
            onValueChange = actions.onLabel,
            label = { Text("Bank") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        if (form.adding) SmallButton("Cancel", onClick = { actions.onAddYours(false) }, Modifier.align(Alignment.End))
    }
}

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier, color: Color = AppTheme.colors.muted) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier.fillMaxWidth().padding(horizontal = PageEdge, vertical = 6.dp))

/** Lower than this, as a phone on its side is, the keyboard leaves room for the field and nothing else. */
private val HIGH_ENOUGH = 480.dp

/** How large the picture of a payee is in a list. */
private val PAYEE = 44.dp

/** Bundles go to the line they are paid from. */
private val OWN_BUNDLES = KnownPayee(PayeeKind.BUNDLES, OWN_LINE)

private val AVATAR_HUES = listOf(Hue.AQUA, Hue.ORANGE, Hue.VIOLET, Hue.GREEN, Hue.MAGENTA, Hue.YELLOW)
