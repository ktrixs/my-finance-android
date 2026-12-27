package app.myfinance.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme

private const val BY_AI = "Programmed by AI"

/** Who made the app, in one quiet line: for the pages it opens with. */
@Composable
fun ByAi(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(AppIcons.Sparkle, contentDescription = null, tint = AppTheme.colors.muted, modifier = Modifier.size(16.dp))
        Text(BY_AI, style = MaterialTheme.typography.labelMedium, color = AppTheme.colors.muted)
    }
}

/** The same on a printed note of its own, for Settings. */
@Composable
fun ByAiNote(modifier: Modifier = Modifier) {
    val note = AppTheme.colors.app
    PrintedNote(note, Pattern.ZIGZAG, modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Sparkle, contentDescription = null, tint = note.ink, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(BY_AI, style = MaterialTheme.typography.titleLarge, color = note.ink)
                Text("An AI designed My Finance and wrote every line of it.", style = MaterialTheme.typography.bodyMedium, color = note.quietInk())
            }
        }
    }
}
