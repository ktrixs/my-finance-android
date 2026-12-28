package app.myfinance.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.myfinance.ui.Format
import app.myfinance.ui.budgets.BudgetEditorSheet
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.tightRows
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.theme.AppTheme
import java.time.LocalDate

/** The two things to say before the first message comes in. */
private enum class Asking { PAYDAY, BUDGET }

/** What makes the example a month of your own: MoMo's messages, and what you say about your salary and your spending. */
@Composable
internal fun FirstStepsCard(steps: FirstSteps, momoAlertsOff: Boolean, today: LocalDate, actions: HomeActions, modifier: Modifier = Modifier) {
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    AppCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 10.dp)) {
        Column(Modifier.padding(end = 6.dp, bottom = 6.dp)) {
            Text("Make it yours", style = MaterialTheme.typography.titleLarge)
            Text(
                "This month is an example. It makes way for your own with your first MoMo message.",
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.muted,
            )
        }
        if (momoAlertsOff) Step("MoMo alerts are off", done = false, "Turn on", actions.onTurnOnMomo) else Step("MoMo is connected", done = true)
        val payday = steps.payday
        val askPayday = { asking = Asking.PAYDAY }
        if (payday == null) Step("When is your payday?", done = false, "Set", askPayday) else Step("Payday is ${Format.dayMonth(payday)}", done = true, "Change", askPayday)
        val budget = steps.budgetMinor
        val askBudget = { asking = Asking.BUDGET }
        if (budget == null) Step("Your budget for a month", done = false, "Set", askBudget) else Step("${moneyText(budget, "RWF")} for a month", done = true, "Change", askBudget)
    }
    val done = { asking = null }
    when (asking) {
        Asking.PAYDAY -> {
            val set = { date: LocalDate? ->
                actions.onSetPayday(date)
                done()
            }
            PaydayPicker(steps.payday, setByYou = steps.payday != null, today, onPick = set, onForget = { set(null) }, onDismiss = done)
        }
        Asking.BUDGET -> {
            val set = { limit: Long? ->
                actions.onSetBudget(limit)
                done()
            }
            BudgetEditorSheet(
                category = null,
                currentMinor = steps.budgetMinor,
                suggestedMinor = null,
                averageMinor = null,
                onSave = set,
                onRemove = if (steps.budgetMinor == null) null else ({ set(null) }),
                onDismiss = done,
            )
        }
        null -> Unit
    }
}

/** One of them, with a tick once it is [done], and what does it or changes it. With large text that goes under the words. */
@Composable
private fun Step(text: String, done: Boolean, action: String? = null, onAction: () -> Unit = {}) {
    val colors = AppTheme.colors
    val tight = tightRows()
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = if (tight) 6.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        val ticked by animateFloatAsState(if (done) 1f else 0f, Motion.lively(), label = "ticked")
        Box(Modifier.size(26.dp).border(2.dp, colors.faint, CircleShape), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(26.dp).graphicsLayer {
                    scaleX = ticked
                    scaleY = ticked
                }.background(colors.ink, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIcons.Check, contentDescription = "Done".takeIf { done }, tint = colors.onInk, modifier = Modifier.size(15.dp))
            }
        }
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Text(text, style = MaterialTheme.typography.titleMedium, color = if (done) colors.muted else colors.ink)
            if (action != null && tight) SmallButton(action, onAction)
        }
        if (action != null && !tight) SmallButton(action, onAction)
    }
}
