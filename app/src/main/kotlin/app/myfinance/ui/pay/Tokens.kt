package app.myfinance.ui.pay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.myfinance.data.db.TransactionEntity
import app.myfinance.insights.Hue
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PowerToken
import app.myfinance.pay.SavedPayee
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.system.Sharing
import app.myfinance.ui.theme.TabularNumbers
import kotlinx.coroutines.delay

/** Electricity you bought: the digits to type into the meter, and what they are good for. */
@Immutable
data class TokenUi(
    /** In the groups that MoMo writes them in, which are easier to type. */
    val digits: String,
    /** "27.9"; null when MoMo's message leaves it out. */
    val units: String? = null,
    /** "Home", or "meter 12345678901" when it has no name. Null when it wasn't bought from this app: MoMo doesn't say. */
    val meter: String? = null,
) {
    /** "27.9 units for Home"; null when MoMo said no more than the digits. */
    val about: String? = listOfNotNull(units?.let { "$it units" }, meter?.let { "for $it" }).joinToString(" ").replaceFirstChar { it.uppercase() }.ifEmpty { null }

    /** For whoever stands at the meter. */
    val message: String get() = "Electricity token: $digits" + about?.let { "\n$it" }.orEmpty()

    companion object {
        /** The electricity that [tx] bought; null for any other payment. [meters] are the names you gave yours. */
        fun of(tx: TransactionEntity, meters: Map<String, String> = emptyMap()): TokenUi? =
            PowerToken.of(tx.token, tx.description)?.let { token -> TokenUi(token.digits, token.units, token.meter?.let { meters[it] ?: "meter $it" }) }

        /** What you call your meters, by their numbers. */
        fun meters(saved: List<SavedPayee>): Map<String, String> =
            saved.filter { it.kind == PayeeKind.METER }.mapNotNull { meter -> meter.name?.let { meter.digits to it } }.toMap()
    }
}

/** An electricity token, large enough to read at the meter, to copy, and to send to whoever stands there. */
@Composable
fun TokenCard(
    token: TokenUi,
    modifier: Modifier = Modifier,
    title: String = "Electricity token",
    about: String? = token.about,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    AppCard(modifier.fillMaxWidth(), onClick, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HueAvatar(AppIcons.Bolt, Hue.YELLOW)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                about?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            trailing()
        }
        Spacer(Modifier.height(12.dp))
        TokenDigits(token)
        Spacer(Modifier.height(12.dp))
        TokenButtons(token)
    }
}

/** The digits as large as they fit, on one line. With large text that would make them small: then they take two, broken between two groups. */
@Composable
internal fun TokenDigits(token: TokenUi, modifier: Modifier = Modifier) = BoxWithConstraints(modifier) {
    val style = MaterialTheme.typography.titleLarge.merge(TabularNumbers)
    val onOne = rememberFitting(listOf(token.digits), style, maxWidth)
    val halves = remember(token.digits) { PowerToken.halves(token.digits) }
    val onTwo = rememberFitting(halves, style, maxWidth)
    val whole = onOne.fontSize.value >= style.fontSize.value * HARDLY_SMALLER
    SelectionContainer { Text(if (whole) token.digits else halves.joinToString("\n"), style = if (whole) onOne else onTwo) }
}

/** The two ways to take a token along. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TokenButtons(token: TokenUi) {
    val context = LocalContext.current
    // Counts, so that a second tap shows its tick as long as the first.
    var copies by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copies) {
        if (copies == 0) return@LaunchedEffect
        copied = true
        delay(COPIED_MS)
        copied = false
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionButton(if (copied) "Copied" else "Copy", if (copied) AppIcons.Check else AppIcons.ContentCopy) {
            Sharing.copy(context, "Electricity token", token.digits)
            copies++
        }
        ActionButton("Send", AppIcons.Share) { Sharing.send(context, token.message) }
    }
}

@Composable
private fun ActionButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 16.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

/** Digits this much smaller than they could be are still as good to read. */
private const val HARDLY_SMALLER = 0.85f

/** How long the button says that it copied. */
private const val COPIED_MS = 2_000L
