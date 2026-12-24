package app.myfinance.ui.binance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.myfinance.data.BinanceState
import app.myfinance.insights.Hue
import app.myfinance.parser.Template
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.icons.AppIcons
import java.time.LocalDate

/** Whether Binance's emails about card payments are read, and how that goes. */
@Immutable
data class CardEmailsUi(
    val on: Boolean = false,
    /** A Gmail is connected to read them in. */
    val gmail: Boolean = false,
    /** "Last read today 22:10. 9 card payments so far." */
    val status: String? = null,
    val error: String? = null,
) {
    companion object {
        fun of(state: BinanceState, today: LocalDate): CardEmailsUi {
            val cards = state.cards
            val payments = state.entries.count { it.entity.template == Template.BINANCE_CARD_PAYMENT }
            val soFar = when (payments) {
                0 -> "No card payments in them so far."
                1 -> "1 card payment so far."
                else -> "$payments card payments so far."
            }
            return CardEmailsUi(
                on = cards.on,
                gmail = cards.gmail,
                status = when {
                    !cards.on || !cards.gmail -> null
                    cards.lastReadAt != null -> "Last read ${HomeStateBuilder.asOfLocal(cards.lastReadAt, today)}. $soFar"
                    cards.error == null -> "Reading Binance's emails…"
                    else -> null
                },
                error = cards.error.takeIf { cards.on && cards.gmail },
            )
        }
    }
}

/** Offers to count card payments from Binance's emails about them, and says how that goes once it is on. */
@Composable
internal fun CardEmailsCard(state: CardEmailsUi, onChange: (Boolean) -> Unit, onConnectGmail: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier) {
        val counted = state.on && state.gmail
        Row(
            Modifier.toggleable(value = counted, enabled = state.gmail, role = Role.Switch, onValueChange = onChange),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HueAvatar(AppIcons.CreditCard, Hue.ORANGE, size = 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Count my card payments", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Binance emails you about each payment with its card. The app reads those emails and adds what you paid to your spending.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = counted, onCheckedChange = null, enabled = state.gmail)
        }
        if (!state.gmail) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = onConnectGmail) { Text("Connect your Gmail first") }
            }
            return@AppCard
        }
        if (!state.on) return@AppCard
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.status?.let { StatusLine(true, it) }
            state.error?.let { StatusLine(false, it) }
            Text(
                "Payments in dollars count one for one in USDT, others at that day's price. Binance can charge a fee on top, " +
                    "which its emails don't mention, so it isn't counted.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
