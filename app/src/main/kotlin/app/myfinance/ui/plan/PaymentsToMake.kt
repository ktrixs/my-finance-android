package app.myfinance.ui.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.myfinance.data.Ledger
import app.myfinance.insights.Hue
import app.myfinance.insights.PlannedPayment
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.PlannedStatus
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.ThousandsSeparators
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme
import java.time.LocalDate
import java.time.YearMonth

/** "Once" or "Every month", and when it was paid. */
fun paymentCaption(status: PlannedStatus): String =
    (if (status.payment.monthly) "Every month" else "Once") +
        (status.lastPaid?.let { " · paid on ${Format.dayMonth(it)}" } ?: "")

/** Paid, part paid or still to pay: an icon and words, never colour alone. */
@Composable
fun PaymentStateLabel(status: PlannedStatus, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val (icon, text, tint) = when {
        status.paid -> Triple(AppIcons.CheckCircle, "Paid", if (colors.dark) Color(0xFF6FD69A) else Color(0xFF0E7A44))
        status.paidMinor > 0 -> Triple(AppIcons.Schedule, "${moneyText(status.leftMinor, "RWF")} to go", muted)
        else -> Triple(AppIcons.Schedule, "To pay", muted)
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

/** A payment from Binance that looks like one of this month's payments to make: about as much, and not said what for. */
@Immutable
data class MaybePaid(
    val txId: Long,
    val paymentId: Long,
    /** The payment to make: "Tuition". */
    val payment: String,
    /** Where the money went, as lists show it. */
    val paidTo: String,
    val rwfMinor: Long,
    val date: LocalDate,
) {
    companion object {
        fun of(ledger: Ledger, today: LocalDate): List<MaybePaid> {
            val found = PlannedPayments.maybePaid(ledger.planned, ledger.inRwf, YearMonth.from(today))
            return ledger.planned.payments.mapNotNull { payment ->
                val txn = found[payment.id]?.txn ?: return@mapNotNull null
                val row = ledger.rows.first { it.id == txn.id }
                MaybePaid(txn.id, payment.id, payment.name, TxText.title(row), txn.amountMinor, txn.date)
            }
        }
    }
}

/** Asks whether [maybe] was that payment to make. */
@Composable
fun MaybePaidCard(maybe: MaybePaid, onAnswer: (MaybePaid, yes: Boolean) -> Unit, modifier: Modifier = Modifier) {
    NoticeCard(
        title = "Was this for ${maybe.payment}?",
        text = "You paid about ${moneyText(maybe.rwfMinor, "RWF")} from Binance on ${Format.dayMonth(maybe.date)}: ${maybe.paidTo}. " +
            "If that was it, the app stops keeping money for it this month.",
        action = "Yes, it was",
        onAction = { onAnswer(maybe, true) },
        refusal = "No",
        onRefuse = { onAnswer(maybe, false) },
        icon = AppIcons.Payments,
        modifier = modifier,
    )
}

/** School fees, a loan: what the salary must pay before anything is spent. */
@Composable
fun PaymentsCard(payments: List<PlannedStatus>, onAdd: () -> Unit, onEdit: (PlannedPayment) -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(top = 16.dp, bottom = 6.dp)) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Payments to make", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (payments.isNotEmpty()) Text(moneyText(payments.sumOf { it.dueMinor }, "RWF"), style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (payments.isEmpty()) {
                    "Money the salary must pay first, like school fees or a loan. The plan sets it aside and shares out the rest."
                } else {
                    "Set aside before spending. A payment of the same amount is linked by itself, and stays out of your budgets."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        payments.forEachIndexed { i, status ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 74.dp, end = 20.dp), color = AppTheme.colors.grid)
            Row(
                Modifier.fillMaxWidth()
                    .clickable(onClickLabel = "Change ${status.payment.name}") { onEdit(status.payment) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HueAvatar(AppIcons.Payments, Hue.YELLOW, size = 40.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(status.payment.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(paymentCaption(status), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(moneyText(status.dueMinor, "RWF"), style = MaterialTheme.typography.titleSmall)
                    PaymentStateLabel(status)
                }
            }
        }
        TextButton(onClick = onAdd, modifier = Modifier.padding(horizontal = 8.dp)) {
            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (payments.isEmpty()) "Add a payment" else "Add another")
        }
    }
}

/** What the payment dialog holds while you type: digits only for the amount, a short name. */
data class PaymentDraft(val name: String = "", val amountText: String = "", val monthly: Boolean = false) {
    val amountMinor: Long? get() = amountText.toLongOrNull()?.takeIf { it > 0 }

    /** A name and an amount above zero. */
    val ready: Boolean get() = name.isNotBlank() && amountMinor != null

    fun withName(text: String) = copy(name = text.take(MAX_NAME))

    fun withAmount(text: String) = copy(amountText = text.filter(Char::isDigit).trimStart('0').take(10))

    companion object {
        const val MAX_NAME = 40

        fun of(payment: PlannedPayment?) =
            if (payment == null) PaymentDraft() else PaymentDraft(payment.name, payment.amountMinor.toString(), payment.monthly)
    }
}

/** Adds a payment to make, or changes or removes one ([initial] not null). */
@Composable
fun PaymentDialog(
    initial: PlannedPayment?,
    onDismiss: () -> Unit,
    onSave: (name: String, amountMinor: Long, monthly: Boolean) -> Unit,
    onRemove: () -> Unit = {},
) {
    var draft by remember { mutableStateOf(PaymentDraft.of(initial)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add a payment to make" else "Change this payment") },
        text = { PaymentFields(draft, onChange = { draft = it }) },
        confirmButton = {
            TextButton(
                onClick = { draft.amountMinor?.let { onSave(draft.name.trim(), it, draft.monthly) } },
                enabled = draft.ready,
            ) { Text(if (initial == null) "Add" else "Save") }
        },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = onRemove) { Text("Remove") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** The payment's name, amount and how often it is due. */
@Composable
fun PaymentFields(draft: PaymentDraft, onChange: (PaymentDraft) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = draft.name,
            onValueChange = { onChange(draft.withName(it)) },
            label = { Text("What it's for") },
            placeholder = { Text("School fees") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = draft.amountText,
            onValueChange = { onChange(draft.withAmount(it)) },
            label = { Text("Amount") },
            suffix = { Text("RWF") },
            singleLine = true,
            visualTransformation = ThousandsSeparators,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Every month", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (draft.monthly) "Set aside every month, like a loan paid back monthly." else "Once, like this term's school fees.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = draft.monthly, onCheckedChange = { onChange(draft.copy(monthly = it)) })
        }
    }
}
