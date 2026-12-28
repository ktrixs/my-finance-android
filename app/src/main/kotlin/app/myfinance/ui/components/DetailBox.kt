package app.myfinance.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme

// Every box has its tile at the same place, and its words start on one line.
val BOX_EDGE = 14.dp
val BOX_MARK = 40.dp
val BOX_MARK_GAP = 14.dp

/** Something about what a page is of that can be changed or opened: what it is filed under, your note, what it paid. */
@Composable
fun DetailBox(
    title: String,
    text: String?,
    onClick: () -> Unit,
    mark: @Composable () -> Unit,
    end: ImageVector = AppIcons.CaretRight,
    endDescription: String? = null,
    below: @Composable ColumnScope.() -> Unit = {},
) {
    AppCard(onClick = onClick, contentPadding = PaddingValues(start = BOX_EDGE, end = 18.dp, top = BOX_EDGE, bottom = BOX_EDGE)) {
        BoxLine(title, text, mark) {
            Icon(end, contentDescription = endDescription, tint = AppTheme.colors.muted, modifier = Modifier.size(20.dp))
        }
        below()
    }
}

@Composable
fun BoxLine(title: String, text: String?, mark: @Composable () -> Unit, end: (@Composable () -> Unit)? = null) {
    Row(Modifier.heightIn(min = BOX_MARK), verticalAlignment = Alignment.CenterVertically) {
        mark()
        Spacer(Modifier.width(BOX_MARK_GAP))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            text?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted) }
        }
        if (end != null) {
            Spacer(Modifier.width(10.dp))
            end()
        }
    }
}
