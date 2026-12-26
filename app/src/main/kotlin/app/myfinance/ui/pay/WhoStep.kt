package app.myfinance.ui.pay

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.Initials
import app.myfinance.ui.components.LogoTile
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.SlidingChoice
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import kotlin.math.absoluteValue

/** Who gets it: a number on MTN or Airtel, a shop or your own bank. Or whose bill it is, which has a page to itself. */
@Composable
internal fun WhoStep(
    form: PayForm,
    state: PayUiState,
    actions: PayActions,
    sim: Sim,
    contactProblem: String?,
    onForget: (KnownPayee) -> Unit,
    onChangeSim: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(CardGap),
    ) {
        // The number itself can move the choice, which the state knows. For a moment after a tap it is still about the kind before.
        val route = PayRoute.of(form.kind, state.network.takeIf { state.kind == form.kind } ?: form.network ?: Network.MTN)
        val bill = Bills.of(form.kind)
        if (bill == null) {
            SlidingChoice(
                PayText.ROUTES.map(PayText::route),
                PayText.ROUTES.indexOf(route),
                onChoose = { actions.onRoute(PayText.ROUTES[it]) },
                Modifier.fillMaxWidth().arrives(),
            )
        }
        SimNotices(sim, state.sim, actions.onSim)
        when {
            form.kind.isYours -> YoursCard(form, state, bill, actions, onForget)
            bill?.number != null -> AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)) {
                NumberField(form, bill, bill.number, actions)
            }
            form.kind == PayeeKind.BUNDLES -> AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 6.dp)) { PayeeRow(OWN_BUNDLES) }
            else -> PayeeCard(form, state, route, actions, contactProblem, onForget)
        }
        if (bill != null && !route.asksHowMuch) AtMtnCard(state, onChangeSim)
    }
}

/** What has to be settled about the SIM card before anything can be paid; nothing on most phones. */
@Composable
internal fun SimNotices(sim: Sim, momoSim: MomoSim, onSim: (SimCard) -> Unit) {
    when (sim) {
        Sim.FINE -> Unit
        Sim.MISSING -> SimNotice("No SIM card is ready", "MTN's codes need your MTN SIM in this phone, and flight mode off.")
        Sim.OTHER -> SimNotice("This phone has no MTN Rwanda SIM", "These codes only work on an MTN Rwanda line with MoMo.")
    }
    if (momoSim.unknown) {
        AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)) {
            SectionHeader(WHICH_SIM, subtitle = WHY_THAT_SIM)
            Spacer(Modifier.height(6.dp))
            SimRows(momoSim, onSim)
        }
    }
}

internal const val WHICH_SIM = "Which SIM is your MoMo on?"
internal const val WHY_THAT_SIM = "MTN refuses every payment from a SIM without MoMo."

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
                Text(PayText.sim(option), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                if (option == sim.messagesOn) {
                    Text("MoMo's messages come in here", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            RadioButton(selected = chosen, onClick = null)
        }
    }
}

/** A person or a shop: found by number, code or name, among those you paid before, or in your contacts. */
@Composable
private fun PayeeCard(form: PayForm, state: PayUiState, route: PayRoute, actions: PayActions, contactProblem: String?, onForget: (KnownPayee) -> Unit) {
    val shop = route == PayRoute.MOMO_PAY
    AppCard(Modifier.fillMaxWidth().animateContentSize(), contentPadding = PaddingValues(vertical = 14.dp)) {
        if (form.picked != null && form.picked.digits == null) {
            NumberNeeded(form, state, form.picked, shop, actions, contactProblem)
        } else {
            FindField(form.query, if (shop) "Code or name" else "Number or name", actions.onQuery, actions.onContacts.takeUnless { shop }, onNext = { if (state.payee?.digits != null) actions.onNext() })
            contactProblem?.let { Hint(it, MaterialTheme.colorScheme.error) }
            if (state.payee == null) NetworkHint(state, actions.onRoute)
            Spacer(Modifier.height(6.dp))
        }
        state.payee?.takeIf { it.digits != null }?.let { payee ->
            if (form.picked == null || form.picked.digits != null) {
                PayeeRow(payee, onClick = actions.onNext) { Icon(AppIcons.CheckCircle, contentDescription = "Chosen", tint = MaterialTheme.colorScheme.primary) }
            }
            NetworkHint(state, actions.onRoute)
            PayText.check(state)?.let { Hint(it) }
            if (payee.savedId != null) {
                TextButton(onClick = { onForget(payee) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(if (shop) "Forget this code" else "Forget this number", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        // What is typed can be someone's whole code and the start of another's, so the others stay.
        state.choices.forEach { choice -> PayeeRow(choice, onClick = { actions.onPick(choice) }) }
        if (state.moreChoices > 0) {
            TextButton(onClick = actions.onShowMore, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(if (state.moreChoices > PayUi.MORE) "Show more" else "Show ${state.moreChoices} more")
            }
        }
        if (!state.loading && state.payee == null && state.choices.isEmpty()) Hint(PayText.nobody(form.query.isBlank(), route))
    }
}

/** Someone whose messages leave out the number, or a shop's its code: that is typed once. */
@Composable
private fun NumberNeeded(form: PayForm, state: PayUiState, picked: KnownPayee, shop: Boolean, actions: PayActions, contactProblem: String?) {
    val whole = picked.copy(digits = state.payee?.digits)
    PayeeRow(whole, about = PayText.number(whole)) {
        TextButton(onClick = actions.onChangePayee) { Text("Change") }
    }
    DigitsField(form, shop, state.shouldEndWith, actions.onDigits, actions.onContacts, onNext = { if (whole.digits != null) actions.onNext() })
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
    if (whole.digits == null) NetworkHint(state, actions.onRoute)
}

/** How the money gets to their number, where that needs saying, and a way to correct it. */
@Composable
internal fun NetworkHint(state: PayUiState, onRoute: (PayRoute) -> Unit) {
    val text = PayText.network(state) ?: return
    Hint(text)
    PayText.otherNetwork(state)?.let { (words, route) ->
        TextButton(onClick = { onRoute(route) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(words) }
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

@Composable
private fun DigitsField(form: PayForm, shop: Boolean, shouldEndWith: String?, onDigits: (String) -> Unit, onContacts: () -> Unit, onNext: () -> Unit) {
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
            .then(if (onClick != null) Modifier.clickable(onClickLabel = "Choose ${payee.name}", onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 8.dp),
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
    }
}

/** Always the same colour for the same payee, to find them faster. It says nothing else. */
@Composable
internal fun PayeeAvatar(payee: KnownPayee, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val hue = AVATAR_HUES[(payee.key.hashCode() % AVATAR_HUES.size).absoluteValue]
    // Someone else's line is a person; everything else a bill is for looks like that bill.
    val bill = Bills.of(payee.kind)?.takeIf { payee.kind != PayeeKind.LINE || payee.digits == OWN_LINE }
    val bank = logoOf(payee)
    when {
        bill != null -> HueAvatar(bill.icon, bill.hue, modifier, size)
        bank != null -> LogoTile(bank, modifier, size)
        payee.kind == PayeeKind.BANK -> HueAvatar(AppIcons.AccountBalance, Hue.BLUE, modifier, size)
        payee.kind == PayeeKind.SHOP -> HueAvatar(AppIcons.Storefront, hue, modifier, size)
        payee.given == null && payee.momoName == null -> HueAvatar(AppIcons.Person, Hue.GRAY, modifier, size)
        else -> Initials(payee.name, hue, modifier, size)
    }
}

/** What is your own, your accounts at banks or the numbers of a [bill], and a place to add one. */
@Composable
private fun YoursCard(form: PayForm, state: PayUiState, bill: Bill?, actions: PayActions, onForget: (KnownPayee) -> Unit) {
    val number = bill?.number
    AppCard(Modifier.fillMaxWidth().animateContentSize(), contentPadding = PaddingValues(vertical = 14.dp)) {
        if (number == null) {
            SectionHeader(
                "To your own account",
                Modifier.padding(horizontal = 20.dp),
                subtitle = "By eKash. It's your own money moving, so it won't count as spending.",
            )
            Spacer(Modifier.height(6.dp))
        } else if (number.saved != null && state.choices.isNotEmpty()) {
            SectionHeader(number.saved, Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(6.dp))
        }
        state.choices.forEach { mine ->
            PayeeRow(mine, onClick = { actions.onPick(mine) }) {
                if (state.payee?.digits == mine.digits) {
                    Icon(AppIcons.CheckCircle, contentDescription = "Chosen", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { onForget(mine) }) {
                    Icon(AppIcons.Delete, contentDescription = "Forget ${mine.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
        if (addsYours(form, state)) {
            if (number == null) AccountFields(form, state, actions) else BillFields(form, bill, number, actions)
        } else if (!state.loading) {
            TextButton(onClick = { actions.onAddYours(true) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(number?.addAnother ?: "Add another account")
            }
        }
    }
}

/** A meter or the like of yours to add: its number, and what you call it. It is kept once you pay for it. */
@Composable
private fun BillFields(form: PayForm, bill: Bill, number: BillNumber, actions: PayActions) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        NumberField(form, bill, number, actions, last = false)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = form.label,
            onValueChange = actions.onLabel,
            label = { Text("What you call it, if you like") },
            placeholder = { Text("Home") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        if (form.adding) TextButton(onClick = { actions.onAddYours(false) }, modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
    }
}

/** The number a [bill] goes by, and where to find it. */
@Composable
private fun NumberField(form: PayForm, bill: Bill, number: BillNumber, actions: PayActions, last: Boolean = true) {
    OutlinedTextField(
        value = form.digits,
        onValueChange = actions.onDigits,
        label = { Text(number.name) },
        supportingText = { Text(if (bill.needsNumber) number.where else "${number.where} Type it here, and you can paste it in MTN's window.") },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = if (bill.kind == PayeeKind.CANALBOX) KeyboardType.Text else KeyboardType.Number,
            imeAction = if (last) ImeAction.Done else ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Where only MTN can say what there is to pay: what its window does next, what MoMo charges, and the SIM card it goes out on. */
@Composable
private fun AtMtnCard(state: PayUiState, onChangeSim: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 14.dp)) {
        SectionHeader("In MTN's window", Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            PayText.next(state),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        val fee = PayText.billFee(state)
        val card = state.sim.card?.takeIf { state.sim.cards.size > 1 }
        if (fee != null || card != null) Spacer(Modifier.height(10.dp))
        card?.let { SimLine(it, onChangeSim) }
        fee?.let { CostLine("MoMo's fee", it) }
    }
}

/** An account of yours to add. The button at the bottom of the page saves it. */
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
            value = form.label,
            onValueChange = actions.onLabel,
            label = { Text("Bank") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        if (form.adding) TextButton(onClick = { actions.onAddYours(false) }, modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
    }
}

@Composable
internal fun Hint(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))

/** Bundles go to the line they are paid from. */
private val OWN_BUNDLES = KnownPayee(PayeeKind.BUNDLES, OWN_LINE)

private val AVATAR_HUES = listOf(Hue.AQUA, Hue.ORANGE, Hue.VIOLET, Hue.GREEN, Hue.MAGENTA, Hue.YELLOW)
