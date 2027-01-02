package app.myfinance.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.myfinance.data.db.ReviewItemEntity
import app.myfinance.ingest.CountedByYou
import app.myfinance.ingest.NotificationText
import app.myfinance.parser.Direction
import app.myfinance.parser.RoughReading
import app.myfinance.parser.SourceChannel
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.SlidingChoice
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.ThousandsSeparators
import app.myfinance.ui.theme.AppTheme
import java.math.BigDecimal
import java.math.RoundingMode

/** What a message you count yourself tells, while you check it. It starts with what the app makes of its words. */
data class CountDraft(
    val cameIn: Boolean = false,
    val amountText: String = "",
    val feeText: String = "",
    val who: String = "",
    /** The number the message names with [read], which goes with that name only. */
    private val phone: String? = null,
    private val read: String = "",
) {
    val ready: Boolean get() = amountText.isNotEmpty()

    fun withAmount(text: String) = copy(amountText = digits(text))

    fun withFee(text: String) = copy(feeText = digits(text))

    fun withWho(text: String) = copy(who = text.take(MAX_NAME))

    /** What to count, or null without an amount. */
    fun said(): CountedByYou? = amountText.toBigDecimalOrNull()?.let { amount ->
        CountedByYou(
            direction = if (cameIn) Direction.CREDIT else Direction.DEBIT,
            amount = amount,
            // Who pays you pays the fee as well.
            fee = feeText.toBigDecimalOrNull()?.takeIf { !cameIn } ?: BigDecimal.ZERO,
            counterparty = who.trim().ifEmpty { null },
            counterpartyPhone = phone.takeIf { who.trim() == read },
        )
    }

    companion object {
        const val MAX_NAME = 60

        /** Only MoMo's and MoKash's. What I&M doesn't tell shows in its balances, and Binance's card page takes what is missing there. */
        fun canCount(item: ReviewItemEntity): Boolean =
            (item.channel == SourceChannel.SMS || item.channel == SourceChannel.NOTIFICATION) && NotificationText.isReadSender(item.sender)

        fun of(text: String): CountDraft {
            val rough = RoughReading.of(text) ?: return CountDraft()
            val who = rough.counterparty.orEmpty().take(MAX_NAME)
            return CountDraft(
                cameIn = rough.direction == Direction.CREDIT,
                amountText = whole(rough.amount),
                feeText = rough.fee?.let(::whole).orEmpty(),
                who = who,
                phone = rough.counterpartyPhone,
                read = who,
            )
        }

        private fun whole(amount: BigDecimal) = digits(amount.setScale(0, RoundingMode.HALF_UP).toPlainString())

        private fun digits(text: String) = text.filter(Char::isDigit).trimStart('0').take(10)
    }
}

/** Counts a message the app can't read: you check how much moved, which way and with whom. */
@Composable
fun CountDialog(item: ReviewItemEntity, onDismiss: () -> Unit, onCount: (CountedByYou) -> Unit) {
    var draft by remember { mutableStateOf(CountDraft.of(item.rawText)) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Count this message") },
        text = { CountFields(draft, onChange = { draft = it }) },
        confirmButton = { SmallButton("Count it", onClick = { draft.said()?.let(onCount) }, strong = true, enabled = draft.ready) },
        dismissButton = { SmallButton("Cancel", onDismiss) },
    )
}

@Composable
fun CountFields(draft: CountDraft, onChange: (CountDraft) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "This is what the app makes of it. Put right what isn't.",
            style = MaterialTheme.typography.bodyMedium,
            color = AppTheme.colors.muted,
        )
        SlidingChoice(listOf("Money out", "Money in"), if (draft.cameIn) 1 else 0, { onChange(draft.copy(cameIn = it == 1)) }, Modifier.fillMaxWidth())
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
        if (!draft.cameIn) {
            AppTextField(
                value = draft.feeText,
                onValueChange = { onChange(draft.withFee(it)) },
                label = { Text("Fee, if there was one") },
                suffix = { Text("RWF") },
                singleLine = true,
                visualTransformation = ThousandsSeparators,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        AppTextField(
            value = draft.who,
            onValueChange = { onChange(draft.withWho(it)) },
            label = { Text(if (draft.cameIn) "Who it came from" else "Who it went to") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
