package app.myfinance.ui.pay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myfinance.data.Money
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.Sim
import app.myfinance.pay.SimCard
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.ChoicePill
import app.myfinance.ui.components.KeyPad
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.PadKey
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.RollingNumber
import app.myfinance.ui.motion.TypedNumber
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme

/**
 * How much, typed on the app's own keys: they are there from the start, in the same place, and leave in sight what the
 * amount does to your money. In a window that is wide and low, such as a phone on its side, they stand beside it.
 */
@Composable
internal fun HowMuchStep(form: PayForm, state: PayUiState, actions: PayActions, sim: Sim, onChangeSim: () -> Unit, onCategory: () -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    val width = with(LocalDensity.current) { window.width.toDp() }
    val height = with(LocalDensity.current) { window.height.toDp() }
    val keyHeight = (height * 0.06f).coerceIn(40.dp, 60.dp)
    // A small phone has more use for the figures: MTN's page, which comes next, says the same.
    val asks = height >= SHORT
    val scroll = rememberScrollState()
    // What you type stays in sight, wherever you had gone on this page.
    LaunchedEffect(form.amountText) { if (scroll.value > 0) scroll.animateScrollTo(0) }

    val details: @Composable (Modifier) -> Unit = { modifier ->
        Column(
            modifier.fadesOut(scroll).verticalScroll(scroll).padding(horizontal = ScreenPadding).padding(top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            SimNotices(sim, state.sim, actions.onSim)
            state.payee?.let { PayeeCard(it, state, actions) }
            AmountCard(form, state, actions, onChangeSim, onCategory)
        }
    }
    if (height < LOW && width > height) {
        Row(Modifier.fillMaxSize()) {
            details(Modifier.weight(1f))
            Keys(state, actions, keyHeight, asks, Modifier.width(width * 0.42f))
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            details(Modifier.weight(1f))
            Keys(state, actions, keyHeight, asks, Modifier.fillMaxWidth())
        }
    }
}

/** Goes softly into the background at the bottom, as long as there is more below. */
@Composable
private fun Modifier.fadesOut(scroll: ScrollState): Modifier {
    val page = MaterialTheme.colorScheme.background
    return drawWithContent {
        drawContent()
        val edge = 28.dp.toPx()
        val more = ((scroll.maxValue - scroll.value) / edge).coerceIn(0f, 1f)
        if (more > 0f) {
            val top = size.height - edge
            drawRect(Brush.verticalGradient(listOf(page.copy(alpha = 0f), page), top, size.height), Offset(0f, top), alpha = more)
        }
    }
}

/** Who gets it, and what to look at in MTN's window. A tap goes back to choose someone else. */
@Composable
private fun PayeeCard(payee: KnownPayee, state: PayUiState, actions: PayActions) {
    AppCard(Modifier.fillMaxWidth(), onClick = actions.onWho, contentPadding = PaddingValues(vertical = 12.dp)) {
        Row(Modifier.padding(start = 20.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            PayeeName(payee, PayText.goesTo(state, payee), Modifier.weight(1f))
            Icon(
                AppIcons.KeyboardArrowDown,
                contentDescription = if (payee.kind.isYours) "Choose another" else "Choose someone else",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.startsLike != null) NetworkHint(state, actions.onRoute)
        PayText.check(state)?.let { Hint(it) }
    }
}

/** The amount as it is typed, a few to tap, what each does to your money, and what it is for. */
@Composable
private fun AmountCard(form: PayForm, state: PayUiState, actions: PayActions, onChangeSim: () -> Unit, onCategory: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(top = 14.dp, bottom = 8.dp)) {
        val amount = form.amountMinor
        val style = MaterialTheme.typography.displayLarge.copy(fontSize = 48.sp, lineHeight = 56.sp, letterSpacing = (-1.4).sp)
        TypedNumber(
            number = if (amount == null) "" else Money.number(amount, "RWF"),
            suffix = " RWF",
            style = style,
            suffixStyle = SpanStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
            color = MaterialTheme.colorScheme.onSurface,
            faint = MaterialTheme.colorScheme.outline,
            description = if (amount == null) "How much, in RWF" else "How much: ${PayText.money(amount)}",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.quickAmounts.forEach { quick -> ChoicePill(Money.number(quick, "RWF"), amount == quick, onClick = { actions.onAmount("$quick") }) }
        }
        val line = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
        HorizontalDivider(line, color = AppTheme.colors.grid)
        CostLines(state, onChangeSim)
        state.filed?.let { filed ->
            HorizontalDivider(line, color = AppTheme.colors.grid)
            FiledRow(filed, form.note, onCategory, actions.onNote)
        }
    }
}

/** The SIM card that pays, the fee, and what is left. Each figure turns with the amount while you type it. */
@Composable
private fun ColumnScope.CostLines(state: PayUiState, onChangeSim: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val cost = state.cost
    state.sim.card?.takeIf { state.sim.cards.size > 1 }?.let { SimLine(it, onChangeSim) }
    CostLine("Fee", if (cost == null) "–" else if (cost.feeMinor == 0L) "None" else "About ${PayText.money(cost.feeMinor)}")
    // Until there is an amount, what you have is what is left.
    val left = if (cost == null) state.momoMinor else cost.leftMinor
    when {
        left == null -> Unit
        cost != null && cost.tooMuch -> TurningLine("Not enough on MoMo", cost.missingMinor, scheme.error, " RWF short")
        cost != null && cost.usesOverdraft -> TurningLine("From your overdraft", cost.missingMinor, scheme.tertiary)
        else -> TurningLine("Left on MoMo", left)
    }
    state.planned?.let { CostLine("Pays", "$it, already set aside") }
    // Your own money that moves stays yours to spend.
    val safe = (if (cost == null) state.safeNow else state.safeAfter).takeUnless { state.kind == PayeeKind.BANK } ?: return
    if (safe.shortMinor > 0) {
        CostLine("Safe to spend after", "Nothing until payday", color = scheme.tertiary)
    } else {
        TurningLine("Safe to spend after", safe.perDayMinor, suffix = " RWF a day")
    }
}

/** Which of the phone's SIM cards it goes out on. */
@Composable
internal fun SimLine(card: SimCard, onChange: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Change the SIM", onClick = onChange).padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("From", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(
            PayText.sim(card),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** A figure at the right that turns when it changes, quickly enough to keep up with typing. */
@Composable
private fun TurningLine(label: String, minor: Long, color: Color = MaterialTheme.colorScheme.onSurface, suffix: String = " RWF") {
    val hidden = LocalHideAmounts.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        RollingNumber(
            number = if (hidden) "•••" else Money.number(minor, "RWF"),
            suffix = if (hidden) "" else suffix,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            suffixStyle = SpanStyle(),
            color = color,
            description = if (hidden) "Hidden amount" else Money.number(minor, "RWF") + suffix,
            modifier = Modifier.weight(1f),
            atEnd = true,
            counts = false,
            quick = true,
        )
    }
}

@Composable
internal fun CostLine(label: String, value: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/** What it will be filed under, and a note to remember it by. The phone's keyboard only comes for that, and the number keys make way for it. */
@Composable
private fun FiledRow(filed: Filed, note: String, onCategory: () -> Unit, onNote: (String) -> Unit) {
    var writing by remember { mutableStateOf(note.isNotEmpty()) }
    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable(onClickLabel = "Change the category", onClick = onCategory).padding(start = 20.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryAvatar(filed.category, size = 28.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                PayText.filed(filed),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            Icon(AppIcons.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        }
        if (!writing) TextButton(onClick = { writing = true }) { Text("Add a note") }
    }
    if (writing) NoteField(note, onNote)
}

@Composable
private fun NoteField(note: String, onNote: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    val asked = remember { note.isEmpty() }
    if (asked) LaunchedEffect(focus) { focus.requestFocus() }
    OutlinedTextField(
        value = note,
        onValueChange = onNote,
        label = { Text("Note") },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 2.dp, bottom = 10.dp).focusRequester(focus),
    )
}

/** The number keys, what may be wrong with the payment above them, and what MTN will ask for below. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Keys(state: PayUiState, actions: PayActions, keyHeight: Dp, asks: Boolean, modifier: Modifier) {
    val writing = WindowInsets.isImeVisible
    Column(modifier.rises().arrives().padding(horizontal = ScreenPadding), horizontalAlignment = Alignment.CenterHorizontally) {
        val same = state.same?.let { same -> state.payee?.let { PayText.same(same, it) } }
        // Kept while it goes, so that the words don't vanish before their place does.
        var warning by remember { mutableStateOf(same.orEmpty()) }
        if (same != null) warning = same
        AnimatedVisibility(same != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 10.dp)) {
                Icon(AppIcons.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(warning, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (!writing) {
            KeyPad(
                onDigit = { actions.onType("$it") },
                left = PadKey("Three noughts", label = "000", onPress = { actions.onType("000") }),
                right = PadKey("Delete last digit", icon = AppIcons.Backspace, onHold = { actions.onAmount("") }, onPress = actions.onTakeBack),
                keyHeight = keyHeight,
            )
        }
        if (asks) {
            Spacer(Modifier.height(10.dp))
            Text(
                PayText.next(state),
                style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** A window lower than this has no room for the keys below everything else. */
private val LOW = 480.dp

/** In a window lower than this every line counts. */
private val SHORT = 640.dp
