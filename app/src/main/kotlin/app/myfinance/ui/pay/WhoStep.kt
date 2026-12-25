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
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Hue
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
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.Initials
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.SlidingChoice
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import kotlin.math.absoluteValue

/** Who gets it: a number on MTN or Airtel, a shop or your own bank. */
@Composable
internal fun WhoStep(form: PayForm, state: PayUiState, actions: PayActions, sim: Sim, contactProblem: String?, onForget: (KnownPayee) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(CardGap),
    ) {
        // The number itself can move the choice, which the state knows. For a moment after a tap it is still about the kind before.
        val route = PayRoute.of(form.kind, state.network.takeIf { state.kind == form.kind } ?: form.network ?: Network.MTN)
        SlidingChoice(
            PayText.ROUTES.map(PayText::route),
            PayText.ROUTES.indexOf(route),
            onChoose = { actions.onRoute(PayText.ROUTES[it]) },
            Modifier.fillMaxWidth().arrives(),
        )
        SimNotices(sim, state.sim, actions.onSim)
        if (form.kind == PayeeKind.BANK) {
            AccountsCard(form, state, actions, onForget)
        } else {
            PayeeCard(form, state, route, actions, contactProblem, onForget)
        }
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
            .then(if (onClick != null) Modifier.clickable(onClickLabel = "Pay ${payee.name}", onClick = onClick) else Modifier)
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
            PayeeRow(account, onClick = { actions.onPick(account) }) {
                if (state.payee?.digits == account.digits) {
                    Icon(AppIcons.CheckCircle, contentDescription = "Chosen", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { onForget(account) }) {
                    Icon(AppIcons.Delete, contentDescription = "Forget ${account.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
        if (addsAccount(form, state)) {
            AccountFields(form, state, actions)
        } else if (!state.loading) {
            TextButton(onClick = { actions.onAddAccount(true) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add another account")
            }
        }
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
            value = form.bank,
            onValueChange = actions.onBank,
            label = { Text("Bank") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        if (form.adding) TextButton(onClick = { actions.onAddAccount(false) }, modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
    }
}

@Composable
internal fun Hint(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))

private val AVATAR_HUES = listOf(Hue.AQUA, Hue.ORANGE, Hue.VIOLET, Hue.GREEN, Hue.MAGENTA, Hue.YELLOW)
