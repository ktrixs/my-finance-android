package app.myfinance.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Hue
import app.myfinance.parser.Wallet
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppColors
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.NoteColors
import app.myfinance.ui.theme.OnNote

/** The note of an account's own colour. */
fun AppColors.note(account: Wallet): NoteColors = when (account) {
    Wallet.MOMO, Wallet.MOMO_ADVANCE -> momo
    Wallet.IM_BANK -> bank
    Wallet.MOKASH -> mokash
    Wallet.BINANCE -> binance
}

/** A note of one of the colours, for a category and what is filed under it. */
fun AppColors.note(hue: Hue): NoteColors = hue(hue).let { NoteColors(it.field, it.printed, it.ink) }

/** How round a note's corners are. */
val NOTE_CORNER = 26.dp
val NoteShape = RoundedCornerShape(NOTE_CORNER)

/** How far what is written on a note stays from its sides. */
val NOTE_EDGE = 20.dp

/** A note by itself, printed all over: for the one thing a page is about. With [onClick] it opens something, and what opens grows out of it. */
@Composable
fun PrintedNote(
    note: NoteColors,
    pattern: Pattern,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(NOTE_EDGE),
    content: @Composable ColumnScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier
            .fillMaxWidth()
            .arrives()
            .then(if (onClick != null) Modifier.indication(press, Sinks).opensNext(NOTE_CORNER) else Modifier)
            .clip(NoteShape)
            .printed(note, pattern, whole = true)
            .then(if (onClick != null) Modifier.clickable(press, indication = null, onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * What a page about one thing opens with, one payment or one category: a note of its colour with its [icon], what it is, its
 * [figure] as large as there is room for, and what to know [about] that.
 */
@Composable
fun PageLead(
    icon: ImageVector,
    hue: Hue,
    title: String,
    figure: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    about: @Composable ColumnScope.() -> Unit = {},
) {
    val note = AppTheme.colors.note(hue)
    PrintedNote(note, Pattern.of(hue), modifier.padding(horizontal = ScreenPadding).padding(bottom = 10.dp)) {
        OnNote(note) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(TileShape).background(note.ink), contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = note.paper, modifier = Modifier.size(23.dp))
                    }
                    Spacer(Modifier.width(13.dp))
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(12.dp))
                figure()
                Spacer(Modifier.height(4.dp))
                about()
            }
        }
    }
}

/** A button on a [note]: in its ink, with words in the colour of its paper. */
@Composable
fun NoteButton(
    text: String,
    onClick: () -> Unit,
    note: NoteColors,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) = SmallButton(text, onClick, modifier, icon, enabled = enabled, fill = note.ink, ink = note.paper)

/**
 * The logo and name of the [account] a note is of, and [under] them what there is to say about its figure. In a row of
 * notes the [figure] stands beside the name and its [share] beside what is under it, so that each line has all the room.
 */
@Composable
fun NoteHead(
    name: String,
    under: String,
    account: Wallet,
    note: NoteColors,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    figure: (@Composable () -> Unit)? = null,
    share: (@Composable () -> Unit)? = null,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        WalletMark(account, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            HeadLine(figure) { Text(name, it, style = style, color = note.ink, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            // A few words more than fit ("checking…") make the line a little smaller for as long as they are there.
            HeadLine(share) { Shrinking(moneyWords(under), MaterialTheme.typography.bodySmall, it, note.quietInk()) }
        }
    }
}

/** [words] in all the room that [end] leaves on the line. */
@Composable
private fun HeadLine(end: (@Composable () -> Unit)?, words: @Composable (Modifier) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        words(Modifier.weight(1f))
        end?.let {
            Spacer(Modifier.width(12.dp))
            it()
        }
    }
