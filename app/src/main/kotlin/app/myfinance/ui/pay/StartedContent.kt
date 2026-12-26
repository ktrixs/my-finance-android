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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.myfinance.data.db.PaymentStatus
import app.myfinance.pay.FilledIn
import app.myfinance.pay.OWN_LINE
import app.myfinance.pay.Opened
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.SimCard
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.moneyText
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
    Scaffold(
        topBar = { if (payment.status == PaymentStatus.WAITING) PaymentTopBar(payment, actions.onBack) else AppTopBar("Pay", onBack = actions.onBack) },
        bottomBar = { StartedBar(payment, opened, expecting = momoReadable && !late, actions) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        AnimatedContent(
            targetState = payment,
            contentKey = { it.status },
            transitionSpec = { fadeIn(tween(260, delayMillis = 80)) togetherWith fadeOut(tween(100)) },
            label = "status",
            modifier = Modifier.fillMaxSize().padding(padding),
        ) { shown ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 8.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(CardGap),
            ) {
                Headline(shown, opened)
                when (shown.status) {
                    PaymentStatus.PAID -> {
                        shown.paid?.token?.let { TokenCard(it) }
                        PaidCard(shown)
                        shown.paid?.less?.let { less ->
                            if (less.chosen) {
                                Note("Less to type now", PayText.lessNextTime(shown.kind, less.filledIn), AppIcons.CheckCircle)
                            } else {
                                NoticeCard(
                                    "Type less next time?",
                                    PayText.typeLess(shown.kind, shown.filledIn, less.filledIn),
                                    action = "Try it next time",
                                    onAction = { actions.onTypeLess(true) },
                                    icon = AppIcons.Bolt,
                                    refusal = "Keep it like this",
                                    onRefuse = { actions.onTypeLess(false) },
                                )
                            }
                        }
                    }
                    PaymentStatus.FAILED -> FailedCard(shown)
                    else -> {
                        if (!momoReadable) {
                            NoticeCard(
                                title = "The app can't read MoMo's messages yet",
                                text = "So it won't know that you paid, and the payment won't be in your lists.",
                                action = "Open settings",
                                onAction = actions.onOpenSettings,
                                icon = AppIcons.Notifications,
                            )
                        }
                        if (late) {
                            Note(
                                "Nothing from MoMo yet",
                                "If you paid, its message can take a while. You can leave this page: the payment is recorded when the message comes.",
                                AppIcons.Schedule,
                                MaterialTheme.colorScheme.tertiary,
                            )
                        } else {
                            StepsCard(shown, opened, sim?.card, severalSims)
                        }
                        if (opened != Opened.NOWHERE) RefusedCard(shown, sim, actions)
                        if (opened == Opened.IN_DIALER && !opensByItself) {
                            TextButton(onClick = actions.onAllowCalls) { Text("Skip the dialer next time") }
                        }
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
private fun RefusedCard(payment: StartedUi, sim: SimUsed?, actions: StartedActions) {
    val title = "Did MTN refuse it?"
    val surer = payment.surer
    val other = sim?.other
    when {
        other != null && (surer == null || !sim.sure) ->
            NoticeCard(title, PayText.refusedOnSim(sim.card), action = PayText.openOnSim(other), onAction = actions.onOpenOnOtherSim, icon = AppIcons.SimCard)
        surer != null -> NoticeCard(title, PayText.refused(payment, surer), action = PayText.openSurer(surer), onAction = actions.onOpenSurer)
        else -> Note(title, PayText.refusedAnyway(payment.kind), AppIcons.Info)
    }
}

/** Who and how much, where MTN's window leaves it readable while you type them there. */
@Composable
internal fun PaymentTopBar(payment: StartedUi, onBack: () -> Unit) =
    if (payment.route.asksHowMuch) {
        AppTopBar(PayText.money(payment.amountMinor), subtitle = PayText.toWhom(payment), onBack = onBack)
    } else {
        AppTopBar(PayText.name(payment), subtitle = payment.to ?: "From your MoMo", onBack = onBack)
    }

/** How it stands. Once MTN's window is out of the way, also how much and to whom. */
@Composable
private fun Headline(payment: StartedUi, opened: Opened?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        when (payment.status) {
            PaymentStatus.PAID -> DoneMark()
            PaymentStatus.FAILED -> StillMark { Icon(AppIcons.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp)) }
            else -> WaitingMark()
        }
        Text(
            when (payment.status) {
                PaymentStatus.PAID -> if (payment.kind == PayeeKind.BANK) "Moved" else "Paid"
                PaymentStatus.FAILED -> "It didn't go through"
                else -> when (opened) {
                    Opened.IN_DIALER -> "Tap call in your dialer"
                    Opened.NOWHERE -> "Dial this code"
                    else -> "Finish in MTN's window"
                }
            },
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        )
        if (payment.status == PaymentStatus.WAITING) return@Column
        Spacer(Modifier.height(10.dp))
        (payment.paid?.amountMinor ?: payment.amountMinor.takeIf { payment.route.asksHowMuch })?.let {
            Text(PayText.money(it), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(2.dp))
        }
        Text(PayText.name(payment), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        payment.to?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = muted) }
        Spacer(Modifier.height(8.dp))
    }
}

/** What to do in MTN's window, one thing after the other. [sim] is the card the code went out on, if there are two. */
@Composable
internal fun StepsCard(payment: StartedUi, opened: Opened? = null, sim: SimCard? = null, severalSims: Boolean = false, showCode: Boolean = true) {
    AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (opened == Opened.NOWHERE) {
                SelectionContainer { Text(payment.code, style = MaterialTheme.typography.titleLarge) }
                Text(
                    "This device can't open it. Dial it on the phone with your MTN SIM.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PayText.steps(payment, opened, severalSims).forEachIndexed { i, step -> Step(i + 1, step) }
            if (showCode && opened != Opened.NOWHERE) {
                SelectionContainer {
                    Text(PayText.code(payment, sim), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Step(number: Int, step: PayText.Step) {
    Row {
        Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(step.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(step.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Something to know, with nothing to tap. */
@Composable
internal fun Note(title: String, text: String, icon: ImageVector, color: Color = MaterialTheme.colorScheme.primary) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(color.copy(alpha = 0.09f)).padding(16.dp)) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** MoMo's message in short, as a receipt. */
@Composable
private fun PaidCard(payment: StartedUi) {
    val paid = payment.paid ?: return
    val left = paid.balanceMinor?.let { moneyText(it, "RWF") }
    val lines = buildList {
        if (paid.amountMinor != payment.amountMinor && payment.route.asksHowMuch) add("You filled in" to PayText.money(payment.amountMinor))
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
    AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp)) {
        lines.forEachIndexed { i, (label, value) ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = AppTheme.colors.grid)
            CostLine(label, value, Modifier.padding(vertical = 6.dp), if (label == "You filled in") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun FailedCard(payment: StartedUi) {
    AppCard(Modifier.fillMaxWidth()) {
        Text("MoMo says this payment failed", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            "Nothing should have left your MoMo. Before you try again, check ${if (payment.digits == OWN_LINE) "" else "the ${PayText.digitsWord(payment.kind)} and "}that you have enough for the amount and its fee.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** What to do next, in reach of a thumb. While MoMo's message is [expecting] there is nothing to do but wait for it. */
@Composable
private fun StartedBar(payment: StartedUi, opened: Opened?, expecting: Boolean, actions: StartedActions) {
    val waiting = payment.status == PaymentStatus.WAITING
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding()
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
            PaymentStatus.PAID -> payment.paid?.let { paid -> TextButton(onClick = { actions.onOpenTransaction(paid.txId) }) { Text("Open the payment") } }
            PaymentStatus.FAILED -> TextButton(onClick = actions.onNotPaid) { Text("Change something") }
            else -> {
                if (opened != Opened.NOWHERE) {
                    Text(
                        "Did MTN's window close before you typed your PIN?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (opened != Opened.NOWHERE) {
                        TextButton(onClick = actions.onOpenAgain) { Text(if (payment.filledIn <= FilledIn.KIND) "Open the menu again" else "Open the code again") }
                    }
                    TextButton(onClick = actions.onNotPaid) { Text("I didn't pay") }
                }
            }
        }
    }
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
    val color = MaterialTheme.colorScheme.primary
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
            Icon(AppIcons.Smartphone, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(26.dp))
        }
    }
}

/** A tick that draws itself, in a pale ring that goes out from it and stays. */
@Composable
private fun DoneMark() {
    val still = LocalInspectionMode.current
    val circle = remember { Animatable(if (still) 1f else 0.6f) }
    val tick = remember { Animatable(if (still) 1f else 0f) }
    val ring = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        launch { circle.animateTo(1f, Motion.lively()) }
        delay(TICK_AFTER_MS)
        launch { ring.animateTo(1f, Motion.lively(stiffness = 200f)) }
        tick.animateTo(1f, tween(380, easing = Motion.Landing))
    }
    val color = AppTheme.colors.good
    Box(
        Modifier.size(MARK_ROOM).drawBehind {
            if (ring.value > 0f) drawCircle(color, lerp(MARK.toPx() * 0.4f, RING.toPx() / 2, ring.value), alpha = 0.16f)
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier.size(MARK).graphicsLayer {
                scaleX = circle.value
                scaleY = circle.value
            },
        ) {
            drawCircle(color)
            val start = Offset(size.width * 0.29f, size.height * 0.52f)
            val low = Offset(size.width * 0.44f, size.height * 0.66f)
            val end = Offset(size.width * 0.72f, size.height * 0.37f)
            val width = size.width * 0.075f
            // The short stroke takes the first third of the way.
            val down = (tick.value * 3).coerceAtMost(1f)
            val up = ((tick.value - 1 / 3f) * 1.5f).coerceIn(0f, 1f)
            if (down > 0f) drawLine(Color.White, start, along(start, low, down), width, StrokeCap.Round)
            if (up > 0f) drawLine(Color.White, low, along(low, end, up), width, StrokeCap.Round)
        }
    }
}

private fun along(from: Offset, to: Offset, t: Float) = Offset(lerp(from.x, to.x, t), lerp(from.y, to.y, t))

@Composable
private fun StillMark(content: @Composable () -> Unit) {
    Box(Modifier.size(MARK_ROOM), contentAlignment = Alignment.Center) {
        Box(Modifier.size(MARK).clip(CircleShape).background(AppTheme.colors.critical), contentAlignment = Alignment.Center) { content() }
    }
}

private val MARK = 72.dp
private val MARK_ROOM = 148.dp
private val RING = 112.dp

/** Smaller while there are steps to read below it. */
private val WAITING = 52.dp
private val WAITING_ROOM = 104.dp
private const val RINGS = 3
private const val TICK_AFTER_MS = 140L

/** MoMo's message usually comes within seconds. */
private const val LATE_MS = 2 * 60_000L
