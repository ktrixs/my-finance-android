package app.myfinance.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.myfinance.ui.motion.LocalOnScreen
import app.myfinance.ui.theme.AppTheme

/**
 * For what comes over the page. In the dark that is a shade lighter than the page, and so is what is soft on it. It is a
 * window of its own, which would lie over the PIN page too: while the app is locked it isn't there.
 */
@Composable
private fun OverPage(content: @Composable () -> Unit) {
    val onScreen by LocalOnScreen.current
    if (onScreen) CompositionLocalProvider(LocalOnBox provides AppTheme.colors.dark, content)
}

/** A sheet that comes up from the bottom, to choose or to fill in something for the page behind it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismiss: () -> Unit,
    state: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) = OverPage {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { Box(Modifier.padding(top = 10.dp, bottom = 14.dp).size(36.dp, 4.dp).background(AppTheme.colors.chartMuted, CircleShape)) },
        content = content,
    )
}

/** What a sheet is for, at its top. */
@Composable
fun SheetTitle(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = PageEdge).padding(bottom = 10.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        subtitle?.let {
            Spacer(Modifier.height(2.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.muted)
        }
    }
}

/** A question over the page, or something short to fill in. Its buttons are [SmallButton]s, the one that does it in ink. */
@Composable
fun AppDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
) = OverPage {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        title = title,
        text = text,
    )
}

/** A calendar to pick a day from. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDateDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = OverPage {
    DatePickerDialog(onDismissRequest, confirmButton, dismissButton = dismissButton, content = content)
}

private val SheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
