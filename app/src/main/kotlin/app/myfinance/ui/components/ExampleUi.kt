package app.myfinance.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.theme.AppTheme

/** Says what an example is, over whichever page shows one. */
val LocalExplainExample = staticCompositionLocalOf<() -> Unit> { {} }

/** On every page of an example, so that nobody takes its money for their own. A tap says more about it. */
@Composable
fun ExamplePill(modifier: Modifier = Modifier) {
    val explain = LocalExplainExample.current
    val press = remember { MutableInteractionSource() }
    Text(
        "Example",
        modifier
            .indication(press, Sinks)
            .clip(CircleShape)
            .background(AppTheme.colors.ink)
            .clickable(press, indication = null, onClickLabel = "What is this?", role = Role.Button, onClick = explain)
            .padding(horizontal = 11.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        // The colour of what it stands on: the sky's on the sky.
        color = AppTheme.colors.page,
        maxLines = 1,
        softWrap = false,
    )
}

/** What an example is, when it goes, and how to do [onWithout] it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExampleSheet(onWithout: () -> Unit, onDismiss: () -> Unit) = AppSheet(onDismiss) { AboutTheExample(onWithout, onDismiss) }

@Composable
internal fun AboutTheExample(onWithout: () -> Unit = {}, onGotIt: () -> Unit = {}) {
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
        SheetTitle("This is an example")
        Column(
            Modifier.fillMaxWidth().padding(horizontal = PageEdge),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "None of this money is yours. The payments are made up, to show what the app makes of a few months.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                "Your first MoMo message takes their place. A tap on one of your own payments then opens everything about it.",
                style = MaterialTheme.typography.bodyLarge,
                color = AppTheme.colors.muted,
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = ScreenPadding).padding(top = 22.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MainButton("Got it", onGotIt)
            SmallButton("Start without the example", onWithout)
        }
    }
}
