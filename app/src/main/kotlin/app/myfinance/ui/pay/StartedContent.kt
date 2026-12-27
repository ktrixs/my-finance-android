package app.myfinance.ui.pay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.myfinance.data.db.PaymentStatus
import app.myfinance.insights.Hue
import app.myfinance.pay.FilledIn
import app.myfinance.pay.OWN_LINE
import app.myfinance.pay.Opened
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.SimCard
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.LabelValueRow
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.Pattern
import app.myfinance.ui.components.PrintedNote
import app.myfinance.ui.components.RowLine
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.quietInk
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What you can do about a payment whose code was opened. */
data class StartedActions(
    val onBack: () -> Unit = {},
    val onOpenAgain: () -> Unit = {},
    val onOpenSurer: () -> Unit = {},
    val onOpenOnOtherSim: () -> Unit = {},
    val onNotPaid: () -> Unit = {},
    val onTypeLess: (yes: Boolean) -> Unit = {},
    val onOpenTransaction: (Long) -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onAllowCalls: () -> Unit = {},
)

/** A payment on its way: what to do in MTN's window, and then what MoMo's message says about it. */
@Composable
fun StartedContent(
    payment: StartedUi,
    opened: Opened? = null,
    sim: SimUsed? = null,
    severalSims: Boolean = false,
    momoReadable: Boolean = true,
    opensByItself: Boolean = true,
    actions: StartedActions = StartedActions(),
) {
    val haptics = LocalHapticFeedback.current
    var felt by rememberSaveable { mutableStateOf(payment.status) }
    LaunchedEffect(payment.status) {
        if (payment.status == felt) return@LaunchedEffect
        felt = payment.status
        when (payment.status) {
            PaymentStatus.PAID -> haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            PaymentStatus.FAILED -> haptics.performHapticFeedback(HapticFeedbackType.Reject)
            else -> Unit
        }
    }
    // By then the steps are behind you, one way or the other, and what to do next has to be in sight. A code to dial
    // on another phone stays: MoMo's message comes there too.
    val late = isLate(payment) && momoReadable && opened != Opened.NOWHERE
    val scrolls = PaymentStatus.entries.associateWith { rememberScrollState() }
    Scaffold(
        topBar = {
            val scroll = scrolls.getValue(payment.status)
            if (payment.status == PaymentStatus.WAITING) PaymentTopBar(payment, actions.onBack, scroll) else AppTopBar("Pay", onBack = actions.onBack, over = scroll)
        },
        bottomBar = { StartedBar(payment, opened, expecting = momoReadable && !late, actions) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        AnimatedContent(
            targetState = payment,
            contentKey = { it.status },
            transitionSpec = { fadeIn(tween(260, delayMillis = 80)) togetherWith fadeOut(tween(100)) },
            label = "status",
            modifier = Modifier.fillMaxSize().padding(padding),
        ) { shown ->
            Column(
                Modifier.fillMaxSize().verticalScroll(scrolls.getValue(shown.status)).padding(top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(CardGap),
            ) {
                val boxed = Modifier.padding(horizontal = ScreenPadding)
                when (shown.status) {
                    PaymentStatus.PAID -> {
                        PaidNote(shown, boxed)
                        shown.paid?.token?.let { TokenCard(it, boxed) }
                        Receipt(shown)
                        shown.paid?.less?.let { less ->
                            if (less.chosen) {
                                NoticeCard("Less to type now", PayText.lessNextTime(shown.kind, less.filledIn), boxed, AppIcons.CheckCircle, Hue.GREEN)
                            } else {
                                NoticeCard(
                                    "Type less next time?",
                                    PayText.typeLess(shown.kind, shown.filledIn, less.filledIn),
                                    action = "Try it next time",
                                    onAction = { actions.onTypeLess(true) },
                                    modifier = boxed,
                                    icon = AppIcons.Lightning,
                                    refusal = "Keep it like this",
                                    onRefuse = { actions.onTypeLess(false) },
                                )
                            }
                        }
                    }
                    PaymentStatus.FAILED -> FailedCard(shown, boxed)
                    else -> {
                        Waiting(opened)
                        if (!momoReadable) {
                            NoticeCard(
                                title = "The app can't read MoMo's messages yet",
                                text = "So it won't know that you paid, and the payment won't be in your lists.",
                                action = "Open settings",
                                onAction = actions.onOpenSettings,
                                modifier = boxed,
                                icon = AppIcons.Bell,
                                hue = Hue.ORANGE,
                            )
                        }
                        if (late) {
                            NoticeCard(
                                "Nothing from MoMo yet",
                                "If you paid, its message can take a while. You can leave this page: the payment is recorded when the message comes.",
                                boxed,
                                AppIcons.Clock,
                                Hue.ORANGE,
                            )
                        } else {
                            Steps(shown, opened, sim?.card, severalSims)
                        }
                        if (opened != Opened.NOWHERE) RefusedCard(shown, sim, actions, boxed)
                        if (opened == Opened.IN_DIALER && !opensByItself) SmallButton("Skip the dialer next time", actions.onAllowCalls, boxed)
                    }
                }
            }
        }
    }
}

/**
 * What to do when MTN refuses the code, which this app can't see happen. The other SIM card comes first when MoMo may
 * be on it, and last when its messages say it isn't.
 */
@Composable
private fun RefusedCard(payment: StartedUi, sim: SimUsed?, actions: StartedActions, modifier: Modifier) {
    val title = "Did MTN refuse it?"
    val surer = payment.surer
    val other = sim?.other
    when {
        other != null && (surer == null || !sim.sure) ->
            NoticeCard(title, PayText.refusedOnSim(sim.card), action = PayText.openOnSim(other), onAction = actions.onOpenOnOtherSim, modifier, AppIcons.SimCard)
        surer != null -> NoticeCard(title, PayText.refused(payment, surer), action = PayText.openSurer(surer), onAction = actions.onOpenSurer, modifier)
        else -> NoticeCard(title, PayText.refusedAnyway(payment.kind), modifier)
    }
}

/** Who and how much, where MTN's window leaves it readable while you type them there. */
@Composable
internal fun PaymentTopBar(payment: StartedUi, onBack: () -> Unit, scroll: ScrollState) =
    if (payment.route.asksHowMuch) {
        AppTopBar(PayText.money(payment.amountMinor), subtitle = PayText.toWhom(payment), onBack = onBack, over = scroll)
    } else {
        AppTopBar(PayText.name(payment), subtitle = payment.to ?: "From your MoMo", onBack = onBack, over = scroll)
    }

/** What a page of a payment says it is about, read out as soon as that changes. */
private fun Modifier.saysStatus() = semantics {
    heading()
    liveRegion = LiveRegionMode.Polite
}

/** That it is up to you and MTN now. */
@Composable
private fun Waiting(opened: Opened?) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        WaitingMark()
        Text(
            when (opened) {
                Opened.IN_DIALER -> "Tap call in your dialer"
                Opened.NOWHERE -> "Dial this code"
                else -> "Finish in MTN's window"
            },
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.saysStatus(),
        )
        Spacer(Modifier.height(10.dp))
    }
}

/** What was paid and to whom, as a note of its own, with a tick that draws itself. */
@Composable
private fun PaidNote(payment: StartedUi, modifier: Modifier) {
    val note = AppTheme.colors.paid
    PrintedNote(note, Pattern.ZIGZAG, modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DoneMark(note.ink, note.paper)
            Spacer(Modifier.width(14.dp))
            Text(
                if (payment.kind == PayeeKind.BANK) "Moved" else "Paid",
                style = MaterialTheme.typography.headlineSmall,
                color = note.ink,
                modifier = Modifier.saysStatus(),
            )
        }
        Spacer(Modifier.height(18.dp))
        (payment.paid?.amountMinor ?: payment.amountMinor.takeIf { payment.route.asksHowMuch })?.let {
            // The amount is no secret from whoever just paid it, so it shows even where amounts are hidden.
            AmountText(it, "RWF", style = MaterialTheme.typography.displayLarge, color = note.ink, currencyScale = 0.36f, hidden = false)
            Spacer(Modifier.height(4.dp))
        }
        Text(PayText.name(payment), style = MaterialTheme.typography.titleLarge, color = note.ink)
        payment.to?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = note.quietInk()) }
    }
}

/** What to do in MTN's window, one thing after the other. [sim] is the card the code went out on, if there are two. */
@Composable
internal fun Steps(payment: StartedUi, opened: Opened? = null, sim: SimCard? = null, severalSims: Boolean = false, showCode: Boolean = true) {
    Column(Modifier.fillMaxWidth().padding(horizontal = PageEdge, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (opened == Opened.NOWHERE) {
            SelectionContainer { Text(payment.code, style = MaterialTheme.typography.headlineMedium) }
            Text(
                "This device can't open it. Dial it on the phone with your MTN SIM.",
                style = MaterialTheme.typography.bodyLarge,
                color = AppTheme.colors.muted,
            )
        }
        PayText.steps(payment, opened, severalSims).forEachIndexed { i, step -> Step(i + 1, step) }
        if (showCode && opened != Opened.NOWHERE) {
            SelectionContainer {
                Text(PayText.code(payment, sim), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
            }
        }
    }
}

@Composable
private fun Step(number: Int, step: PayText.Step) {
    val colors = AppTheme.colors
    Row {
        Box(Modifier.size(32.dp).clip(CircleShape).background(colors.ink), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.titleMedium, color = colors.onInk)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(top = 3.dp)) {
            Text(step.title, style = MaterialTheme.typography.titleLarge)
            Text(step.text, style = MaterialTheme.typography.bodyLarge, color = colors.muted)
        }
    }
}

/** MoMo's message in short. */
@Composable
private fun Receipt(payment: StartedUi) {
    val paid = payment.paid ?: return
    val left = paid.balanceMinor?.let { moneyText(it, "RWF") }
    val lines = buildList {
        if (paid.amountMinor != payment.amountMinor && payment.route.asksHowMuch) add(FILLED_IN to PayText.money(payment.amountMinor))
        // Who really got it, when the app calls them something else.
        paid.name?.takeIf { !it.equals(payment.name, ignoreCase = true) }?.let { add("Name on MoMo" to it) }
        add("Fee" to if (paid.feeMinor == 0L) "None" else PayText.money(paid.feeMinor))
        left?.let { add("Left on MoMo" to it) }
        if (payment.kind == PayeeKind.BANK) {
            add("Spending" to "Not counted, it's your own money")
        } else {
            paid.category?.let { add("Filed under" to it.name) }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        lines.forEachIndexed { i, (label, value) ->
            if (i > 0) RowLine()
            LabelValueRow(label, value, valueColor = if (label == FILLED_IN) AppTheme.colors.warning else AppTheme.colors.ink)
        }
    }
}

private const val FILLED_IN = "You filled in"

/** What MoMo refused. Nothing moved, so there is no note of it. */
@Composable
private fun FailedCard(payment: StartedUi, modifier: Modifier) {
    val colors = AppTheme.colors
    AppCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
        HueAvatar(AppIcons.Close, Hue.RED, size = 56.dp)
        Spacer(Modifier.height(18.dp))
        Text("It didn't go through", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.saysStatus())
        payment.amountMinor.takeIf { payment.route.asksHowMuch }?.let {
            Spacer(Modifier.height(8.dp))
            AmountText(it, "RWF", style = MaterialTheme.typography.displaySmall, hidden = false)
        }
        Spacer(Modifier.height(2.dp))
        Text(listOfNotNull(PayText.name(payment), payment.to).joinToString(", "), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(16.dp))
        Text("MoMo says this payment failed", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(2.dp))
        Text(
            "Nothing should have left your MoMo. Before you try again, check ${if (payment.digits == OWN_LINE) "" else "the ${PayText.digitsWord(payment.kind)} and "}that you have enough for the amount and its fee.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )
    }
}

/** What to do next, in reach of a thumb. While MoMo's message is [expecting] there is nothing to do but wait for it. */
@Composable
private fun StartedBar(payment: StartedUi, opened: Opened?, expecting: Boolean, actions: StartedActions) {
    val waiting = payment.status == PaymentStatus.WAITING
    Column(
        Modifier.fillMaxWidth().background(AppTheme.colors.page).navigationBarsPadding()
            .padding(horizontal = ScreenPadding).padding(top = 8.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!waiting || opened != Opened.NOWHERE) {
            MainButton(
                when {
                    payment.status == PaymentStatus.PAID -> "Done"
                    payment.status == PaymentStatus.FAILED -> "Try again"
                    expecting -> "Waiting for MoMo's message…"
                    else -> "Leave this page"
                },
                onClick = if (payment.status == PaymentStatus.FAILED) actions.onOpenAgain else actions.onBack,
                enabled = !waiting || !expecting,
            )
        }
        when (payment.status) {
            PaymentStatus.PAID -> payment.paid?.let { paid -> QuietButton("Open the payment") { actions.onOpenTransaction(paid.txId) } }
            PaymentStatus.FAILED -> QuietButton("Change something", actions.onNotPaid)
            else -> {
                if (opened != Opened.NOWHERE) {
                    Text(
                        "Did MTN's window close before you typed your PIN?",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    if (opened != Opened.NOWHERE) {
                        QuietButton(if (payment.filledIn <= FilledIn.KIND) "Open the menu again" else "Open the code again", actions.onOpenAgain)
                    }
                    QuietButton("I didn't pay", actions.onNotPaid)
                }
            }
        }
    }
}

/** Under the main button, for whoever wants something else than what comes next. */
@Composable
private fun QuietButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(text, color = AppTheme.colors.ink) }
}

/** Whether MoMo's message is taking longer than it usually does. Starts over when the code is opened again. */
@Composable
private fun isLate(payment: StartedUi): Boolean {
    val late by produceState(false, payment.startedAt) {
        value = false
        delay((payment.startedAt + LATE_MS - System.currentTimeMillis()).coerceAtLeast(0))
        value = true
    }
    return late
}

/**
 * Rings that go out from the phone for as long as the app waits; without them it has yet to open anything. They stand
 * still in screenshots.
 */
@Composable
internal fun WaitingMark(waiting: Boolean = true) {
    val color = AppTheme.colors.ink
    val going: State<Float>? = if (LocalInspectionMode.current || !waiting) {
        null
    } else {
        rememberInfiniteTransition(label = "waiting").animateFloat(0f, 1f, infiniteRepeatable(tween(2_600, easing = LinearEasing)), label = "ring")
    }
    Box(
        Modifier.size(WAITING_ROOM).drawBehind {
            if (!waiting) return@drawBehind
            repeat(RINGS) { i ->
                val out = ((going?.value ?: 0.35f) + i / RINGS.toFloat()) % 1f
                val radius = lerp(WAITING.toPx() / 2, size.minDimension / 2 - 2.dp.toPx(), out)
                drawCircle(color, radius, alpha = 0.35f * (1f - out), style = Stroke(2.dp.toPx()))
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(WAITING).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Icon(AppIcons.Phone, contentDescription = null, tint = AppTheme.colors.onInk, modifier = Modifier.size(26.dp))
        }
    }
}

/** A tick that draws itself, on a round [ground], with a ring that runs out from it once. */
@Composable
private fun DoneMark(ground: Color, line: Color) {
    val still = LocalInspectionMode.current
    val circle = remember { Animatable(if (still) 1f else 0.6f) }
    val tick = remember { Animatable(if (still) 1f else 0f) }
    val ring = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        launch { circle.animateTo(1f, Motion.lively()) }
        delay(TICK_AFTER_MS)
        launch { ring.animateTo(1f, tween(700, easing = Motion.Landing)) }
        tick.animateTo(1f, tween(380, easing = Motion.Landing))
    }
    Canvas(
        Modifier.size(MARK).graphicsLayer {
            scaleX = circle.value
            scaleY = circle.value
        },
    ) {
        if (ring.value > 0f && ring.value < 1f) {
            drawCircle(ground, size.minDimension * (0.5f + 0.45f * ring.value), alpha = 0.5f * (1 - ring.value), style = Stroke(3.dp.toPx()))
        }
        drawCircle(ground)
        val start = Offset(size.width * 0.29f, size.height * 0.52f)
        val low = Offset(size.width * 0.44f, size.height * 0.66f)
        val end = Offset(size.width * 0.72f, size.height * 0.37f)
        val width = size.width * 0.085f
        // The short stroke takes the first third of the way.
        val down = (tick.value * 3).coerceAtMost(1f)
        val up = ((tick.value - 1 / 3f) * 1.5f).coerceIn(0f, 1f)
        if (down > 0f) drawLine(line, start, along(start, low, down), width, StrokeCap.Round)
        if (up > 0f) drawLine(line, low, along(low, end, up), width, StrokeCap.Round)
    }
}

private fun along(from: Offset, to: Offset, t: Float) = Offset(lerp(from.x, to.x, t), lerp(from.y, to.y, t))

private val MARK = 56.dp

/** Smaller while there are steps to read below it. */
private val WAITING = 52.dp
private val WAITING_ROOM = 104.dp
private const val RINGS = 3
private const val TICK_AFTER_MS = 140L

/** MoMo's message usually comes within seconds. */
private const val LATE_MS = 2 * 60_000L
