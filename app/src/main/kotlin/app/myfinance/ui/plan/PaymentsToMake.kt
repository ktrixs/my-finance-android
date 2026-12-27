package app.myfinance.ui.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.myfinance.data.Ledger
import app.myfinance.insights.Hue
import app.myfinance.insights.PlannedPayment
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.PlannedStatus
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppSwitch
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.StateLabel
import app.myfinance.ui.components.ThousandsSeparators
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import java.time.LocalDate
import java.time.YearMonth

/** "Once" or "Every month", and when it was paid. */
fun paymentCaption(status: PlannedStatus): String =
    (if (status.payment.monthly) "Every month" else "Once") +
        (status.lastPaid?.let { " · paid on ${Format.dayMonth(it)}" } ?: "")

/** Paid, part paid or still to pay. */
@Composable
fun PaymentStateLabel(status: PlannedStatus, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    when {
        status.paid -> StateLabel(AppIcons.CheckCircle, "Paid", colors.moneyIn, modifier)
        status.paidMinor > 0 -> StateLabel(AppIcons.Clock, "${moneyText(status.leftMinor, "RWF")} to go", colors.muted, modifier)
        else -> StateLabel(AppIcons.Clock, "To pay", colors.muted, modifier)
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
        icon = AppIcons.Banknote,
        modifier = modifier,
    )
}

/** School fees, a loan: what the salary must pay before anything is spent. */
@Composable
fun PaymentsPart(payments: List<PlannedStatus>, onAdd: () -> Unit, onEdit: (PlannedPayment) -> Unit, modifier: Modifier = Modifier) {
    PagePart(
        "Payments to make",
        modifier,
        subtitle = if (payments.isEmpty()) {
            "Money the salary must pay first, like school fees or a loan. The plan sets it aside and shares out the rest."
        } else {
            "${moneyText(payments.sumOf { it.dueMinor }, "RWF")}, set aside before spending. A payment of the same amount is linked by itself, and stays out of your budgets."
        },
    ) {
        payments.forEach { status ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable(onClickLabel = "Change ${status.payment.name}") { onEdit(status.payment) }
                    .padding(horizontal = PageEdge, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HueAvatar(AppIcons.Banknote, Hue.YELLOW)
                Spacer(Modifier.width(14.dp))
                WordsAndEnd(
                    end = {
                        AmountText(status.dueMinor, "RWF", style = Figures.row, showCurrency = false)
                        PaymentStateLabel(status)
                    },
                ) {
                    RowName(status.payment.name)
                    Text(paymentCaption(status), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
                }
            }
        }
        SmallButton(
            if (payments.isEmpty()) "Add a payment" else "Add another",
            onAdd,
            Modifier.padding(horizontal = ScreenPadding, vertical = 4.dp),
            icon = AppIcons.Plus,
        )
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
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add a payment to make" else "Change this payment") },
        text = { PaymentFields(draft, onChange = { draft = it }) },
        confirmButton = {
            SmallButton(
                if (initial == null) "Add" else "Save",
                onClick = { draft.amountMinor?.let { onSave(draft.name.trim(), it, draft.monthly) } },
                strong = true,
                enabled = draft.ready,
            )
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (initial != null) SmallButton("Remove", onRemove)
                SmallButton("Cancel", onDismiss)
            }
        },
    )
}

/** The payment's name, amount and how often it is due. */
@Composable
fun PaymentFields(draft: PaymentDraft, onChange: (PaymentDraft) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppTextField(
            value = draft.name,
            onValueChange = { onChange(draft.withName(it)) },
            label = { Text("What it's for") },
            hint = "School fees",
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        AppTextField(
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
                Text("Every month", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.ink)
                Text(
                    if (draft.monthly) "Set aside every month, like a loan paid back monthly." else "Once, like this term's school fees.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.muted,
                )
            }
            Spacer(Modifier.width(12.dp))
            AppSwitch(draft.monthly, onCheckedChange = { onChange(draft.copy(monthly = it)) })
        }
    }
}
