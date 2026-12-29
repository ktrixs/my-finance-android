package app.myfinance.ui.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.myfinance.data.Ledger
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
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
import app.myfinance.ui.components.categoryIcon
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import app.myfinance.ui.unbroken
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * "Once" or "Every month", the category that pays it, and when it was paid, or the last part of it. Each of these stays
 * on one line, and a line ends after a dot, never before one.
 */
fun paymentCaption(status: PlannedStatus): String = listOfNotNull(
    if (status.payment.monthly) "Every month" else "Once",
    status.payment.category?.let { "${it.name} payments" },
    status.lastPaid?.let { (if (status.paid) "paid on " else "part paid on ") + Format.dayMonth(it) },
).joinToString(CAPTION_DOT) { it.unbroken() }

/** Between the parts of a caption: a line may end after it. */
const val CAPTION_DOT = "\u00A0· "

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

/**
 * A payment to make whose name points to a category that has payments in it: the question whether those are it. School
 * fees are seldom the same amount twice, so the amount alone finds few of them.
 */
@Immutable
data class CategoryAsk(
    val paymentId: Long,
    /** The payment to make: "Tuition". */
    val payment: String,
    val category: Category,
    /** How many payments are filed there, what they come to in RWF, and the month of the first. */
    val count: Int,
    val minor: Long,
    val since: YearMonth,
) {
    /** "3 payments are filed there since July, 1,001,000 RWF in all." [money] is [minor] as the page shows amounts. */
    fun found(money: String): String {
        val month = since.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        return if (count == 1) "One payment is filed there, $money in $month." else "$count payments are filed there since $month, $money in all."
    }

    /** What a yes or a no saves as the payment's category; either way it isn't asked again. */
    fun answer(yes: Boolean): String = if (yes) category.key else PlannedPayments.NO_CATEGORY

    companion object {
        /**
         * What to ask on [today]. Where the one payment filed there is the one from Binance that [maybePaid] asks about
         * already, that question is enough.
         */
        fun of(ledger: Ledger, today: LocalDate, maybePaid: List<MaybePaid> = MaybePaid.of(ledger, today)): List<CategoryAsk> =
            PlannedPayments.categoryQuestions(ledger.planned, ledger.inRwf, today)
                .filterNot { asked -> maybePaid.any { it.paymentId == asked.payment.id && asked.txIds == listOf(it.txId) } }
                .map { CategoryAsk(it.payment.id, it.payment.name, it.category, it.count, it.minor, it.since) }
    }
}

/** Asks whether what is filed under the category of [ask] is that payment to make. */
@Composable
fun CategoryAskCard(ask: CategoryAsk, onAnswer: (CategoryAsk, yes: Boolean) -> Unit, modifier: Modifier = Modifier) {
    NoticeCard(
        title = "Is ${ask.payment} what you file under ${ask.category.name}?",
        text = ask.found(moneyText(ask.minor, "RWF")) + " If that is ${ask.payment}, your plan no longer counts it as usual spending as well, " +
            "and whatever you file there pays it, whatever the amount.",
        action = "Yes, it is",
        onAction = { onAnswer(ask, true) },
        refusal = "No",
        onRefuse = { onAnswer(ask, false) },
        icon = categoryIcon(ask.category),
        hue = ask.category.hue,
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
            "${moneyText(payments.sumOf { it.dueMinor }, "RWF")}, set aside before spending. A payment of the same amount, or one filed under the category " +
                "you name, is linked by itself and stays out of your budgets."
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

/**
 * What the payment dialog holds while you type: digits only for the amount, a short name. [categoryKey] is as for a
 * [PlannedPayment]: null until you choose, empty for none.
 */
data class PaymentDraft(val name: String = "", val amountText: String = "", val monthly: Boolean = false, val categoryKey: String? = null) {
    val amountMinor: Long? get() = amountText.toLongOrNull()?.takeIf { it > 0 }

    /** The category whose payments pay it, if you named one. */
    val category: Category? get() = Categories.byKey(categoryKey)?.takeIf { it in PlannedPayments.payable }

    /** A name and an amount above zero. */
    val ready: Boolean get() = name.isNotBlank() && amountMinor != null

    fun withName(text: String) = copy(name = text.take(MAX_NAME))

    fun withAmount(text: String) = copy(amountText = text.filter(Char::isDigit).trimStart('0').take(10))

    /** Paid by all that is filed under [category], or with none by its amount alone, which is an answer as well. */
    fun paidBy(category: Category?) = copy(categoryKey = category?.key ?: PlannedPayments.NO_CATEGORY)

    companion object {
        const val MAX_NAME = 40

        fun of(payment: PlannedPayment?) =
            if (payment == null) PaymentDraft() else PaymentDraft(payment.name, payment.amountMinor.toString(), payment.monthly, payment.categoryKey)
    }
}

/** Adds a payment to make, or changes or removes one ([initial] not null). */
@Composable
fun PaymentDialog(
    initial: PlannedPayment?,
    onDismiss: () -> Unit,
    onSave: (name: String, amountMinor: Long, monthly: Boolean, categoryKey: String?) -> Unit,
    onRemove: () -> Unit = {},
    /** Opens on the choice of what pays it, for a picture of that. */
    choosing: Boolean = false,
) {
    var draft by remember { mutableStateOf(PaymentDraft.of(initial)) }
    // The same window turns to the choice of a category and back, so nothing that was typed is lost.
    var picking by remember { mutableStateOf(choosing) }
    AppDialog(
        onDismissRequest = { if (picking) picking = false else onDismiss() },
        title = { Text(if (picking) "What pays it?" else if (initial == null) "Add a payment to make" else "Change this payment") },
        text = {
            if (picking) {
                PaidByChoices(draft.category, likely = PlannedPayments.categoryFor(draft.name)) {
                    draft = draft.paidBy(it)
                    picking = false
                }
            } else {
                PaymentFields(draft, onChange = { draft = it }, onPickCategory = { picking = true })
            }
        },
        confirmButton = {
            if (picking) {
                SmallButton("Back", onClick = { picking = false })
            } else {
                SmallButton(
                    if (initial == null) "Add" else "Save",
                    onClick = { draft.amountMinor?.let { onSave(draft.name.trim(), it, draft.monthly, draft.categoryKey) } },
                    strong = true,
                    enabled = draft.ready,
                )
            }
        },
        dismissButton = {
            if (!picking) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (initial != null) SmallButton("Remove", onRemove)
                    SmallButton("Cancel", onDismiss)
                }
            }
        },
    )
}

/**
 * What can pay a payment to make: only what is exactly its amount, or all that is filed under one category. The one it
 * has and the one its name points to ([likely]) come first, so that neither has to be looked for.
 */
@Composable
fun PaidByChoices(current: Category?, modifier: Modifier = Modifier, likely: Category? = null, onPick: (Category?) -> Unit) {
    val categories = remember(current, likely) { (listOfNotNull(current, likely) + PlannedPayments.payable).distinct() }
    Column(modifier.verticalScroll(rememberScrollState())) {
        PaidByChoice("Only its amount", "A payment of exactly this amount, or one you link yourself.", current == null) { onPick(null) }
        Text(
            "Or all that you file under one category, whatever the amount:",
            style = MaterialTheme.typography.bodySmall,
            color = AppTheme.colors.muted,
            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
        )
        categories.forEach { category -> PaidByChoice(category.name, null, current == category) { onPick(category) } }
    }
}

@Composable
private fun PaidByChoice(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick, role = Role.RadioButton).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.ink)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted) }
        }
    }
}

/** The payment's name, amount, how often it is due and what pays it. */
@Composable
fun PaymentFields(draft: PaymentDraft, onChange: (PaymentDraft) -> Unit, modifier: Modifier = Modifier, onPickCategory: () -> Unit = {}) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Choose what pays it", role = Role.Button, onClick = onPickCategory),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Paid by", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.ink)
                Text(
                    draft.category?.let { "All that you file under ${it.name}, whatever the amount." } ?: "A payment of exactly this amount, or one you link.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.muted,
                )
            }
            Spacer(Modifier.width(12.dp))
            Icon(AppIcons.CaretRight, contentDescription = null, tint = AppTheme.colors.muted, modifier = Modifier.size(20.dp))
        }
    }
}
