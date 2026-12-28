package app.myfinance.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.myfinance.ui.components.NOTE_CORNER
import app.myfinance.ui.components.NOTE_EDGE
import app.myfinance.ui.components.NoteHead
import app.myfinance.ui.components.NoteShape
import app.myfinance.ui.components.Pattern
import app.myfinance.ui.components.PrintedNote
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.TrendLine
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.largeText
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.note
import app.myfinance.ui.components.printed
import app.myfinance.ui.components.quietInk
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.grownTo
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import app.myfinance.ui.theme.NoteColors
import java.time.LocalDate
import kotlin.math.abs

/**
 * Your accounts as banknotes held in one hand: each covers the foot of the one before it, and all their heads show. The
 * first time they are there, they fan out. What a tap opens grows out of the note.
 */
@Composable
internal fun NoteStack(cards: List<WalletCardUi>, onOpen: (WalletCardUi) -> Unit, modifier: Modifier = Modifier) {
    val fanned by grownTo(1f)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(-COVERED)) {
        cards.forEachIndexed { i, card ->
            StackedNote(
                card,
                last = i == cards.lastIndex,
                onClick = { onOpen(card) },
                Modifier.graphicsLayer { translationY = -(1f - fanned) * i * CLOSED.toPx() }.arrives(),
            )
        }
    }
}

@Composable
private fun StackedNote(card: WalletCardUi, last: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val note = AppTheme.colors.note(card.type)
    val press = remember { MutableInteractionSource() }
    // Side by side there is no room for large letters: the figure goes under the name then.
    val beside = !largeText()
    Box(
        modifier
            .fillMaxWidth()
            .indication(press, Sinks)
            .opensNext(NOTE_CORNER)
            .clip(NoteShape)
            .printed(note, Pattern.of(card.type))
            .clickable(press, indication = null, role = Role.Button, onClick = onClick)
            .padding(bottom = if (last) 0.dp else COVERED)
            .heightIn(min = if (last) 78.dp else 72.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (beside) {
            NoteHead(
                card.name,
                card.brief,
                card.type,
                note,
                figure = { NoteFigure(card, note, atEnd = true) },
                share = card.sharePercent?.let { { Share(shareText(it), note) } },
            )
        } else {
            Column {
                NoteHead(card.name, card.brief, card.type, note)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { NoteFigure(card, note, atEnd = false) }
                    card.sharePercent?.let { Share(shareText(it), note) }
                }
            }
        }
    }
}

/** What the account holds, or what it says instead ("Not connected"). Nothing until a message has stated it: the line under the name says so. */
@Composable
private fun NoteFigure(card: WalletCardUi, note: NoteColors, atEnd: Boolean) {
    if (card.headline != null) {
        Text(card.headline, style = MaterialTheme.typography.titleMedium, color = note.ink, maxLines = 1)
    } else if (card.amountMinor != null) {
        RollingAmount(card.amountMinor, card.currency, style = Figures.note, color = note.ink, currencyScale = 0.5f, atEnd = atEnd, counts = false)
    }
}

@Composable
private fun Share(text: String, note: NoteColors) =
    Text(text, style = MaterialTheme.typography.labelMedium, color = note.quietInk(), textAlign = TextAlign.End, maxLines = 1)

/**
 * One account's note by itself, for the top of its page: what it holds, how fresh that is and its last 30 days. A finger
 * drawn along the line reads what it held on each of them.
 */
@Composable
internal fun WholeNote(account: AccountUi, today: LocalDate, modifier: Modifier = Modifier) {
    val card = account.card
    val note = AppTheme.colors.note(card.type)
    var read by remember(account.trend) { mutableStateOf<Int?>(null) }
    PrintedNote(note, Pattern.of(card.type), modifier, contentPadding = PaddingValues(vertical = 18.dp)) {
        NoteHead(card.name, card.freshness ?: card.note, card.type, note, Modifier.padding(horizontal = NOTE_EDGE), MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(14.dp))
        if (card.headline != null) {
            Text(card.headline, Modifier.padding(horizontal = NOTE_EDGE), style = MaterialTheme.typography.headlineMedium, color = note.ink)
        } else {
            ReadFigure(card.amountMinor, account.trend, read, card.currency, MaterialTheme.typography.displayLarge, Modifier.padding(horizontal = NOTE_EDGE), note, counts = false)
        }
        Text(
            read?.let { dayRead(it, account.trend, today) } ?: card.sharePercent?.let { "${shareText(it)} of your money" }.orEmpty(),
            Modifier.padding(horizontal = NOTE_EDGE),
            style = MaterialTheme.typography.bodySmall,
            color = note.quietInk(),
        )
        if (account.trend.count { it != null } >= 2) {
            TrendLine(
                account.trend,
                note.ink,
                note.paper,
                height = 72.dp,
                description = "What ${card.name} held on each of the last ${account.trend.size} days",
                onRead = { read = it },
            )
        }
        account.overdraft?.let { overdraft ->
            Row(Modifier.fillMaxWidth().padding(horizontal = NOTE_EDGE).padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                val small = MaterialTheme.typography.titleSmall
                WordsAndEnd(end = { Text(overdraftText(overdraft), style = small, color = note.ink) }) { Text("Overdraft", style = small, color = note.ink) }
            }
        }
    }
}

/** "Nothing owed", or "5,000 RWF owed". */
@Composable
private fun overdraftText(card: WalletCardUi): String =
    card.headline ?: card.amountMinor?.let { moneyText(abs(it), card.currency) + " owed" } ?: ""

/**
 * The figure over a line of the last days: [now], or while a finger reads the line what it was on that day. Words stand for
 * one that isn't known: a dash as large as the figure looks like something blacked out.
 */
@Composable
internal fun ReadFigure(
    now: Long?,
    trend: List<Long?>,
    read: Int?,
    currency: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    note: NoteColors? = null,
    waiting: Boolean = false,
    counts: Boolean = true,
) {
    val then = read?.let { trend.getOrNull(it) }
    val ink = note?.ink ?: AppTheme.colors.ink
    if (now == null && !waiting) {
        Text("No balance yet", modifier, style = MaterialTheme.typography.headlineLarge, color = ink)
    } else {
        // Under a finger every day is there at once; only what really changes turns.
        RollingAmount(then ?: now, currency, modifier, style = style, color = ink, counts = counts, quick = read != null)
    }
}

/** "Sunday 6 December", for the day at [place] of a trend that ends [today]. */
internal fun dayRead(place: Int, trend: List<Long?>, today: LocalDate): String = today.minusDays((trend.lastIndex - place).toLong()).format(LONG_DAY)

internal fun shareText(percent: Int) = if (percent < 1) "under 1%" else "$percent%"

/** How much of a note the next one lies on, and how much more while they aren't fanned out yet. */
private val COVERED = 26.dp
private val CLOSED = 48.dp
