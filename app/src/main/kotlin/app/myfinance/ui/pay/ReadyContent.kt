package app.myfinance.ui.pay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.icons.AppIcons

/** A payment that only waits for you to read what comes next. */
@Immutable
data class ReadyUi(
    val payment: StartedUi,
    /** Android will ask to let the app make calls, which needs a reason first. */
    val asksForCalls: Boolean,
)

/** What to do in MTN's window, before it opens and covers this. Shown the first time, not with every payment. */
@Composable
fun ReadyContent(ready: ReadyUi, onOpen: () -> Unit = {}, onBack: () -> Unit = {}) {
    Scaffold(
        topBar = { PaymentTopBar(ready.payment, onBack) },
        bottomBar = {
            Button(
                onClick = onOpen,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding()
                    .padding(horizontal = ScreenPadding).padding(top = 8.dp, bottom = 16.dp).fillMaxWidth().height(54.dp),
            ) { Text("Open MTN's window", style = MaterialTheme.typography.titleMedium) }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 8.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                WaitingMark(waiting = false)
                Text(
                    "What to do in MTN's window",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
            }
            StepsCard(ready.payment, showCode = false)
            if (ready.asksForCalls) {
                Note(
                    "Android asks something first",
                    "Whether My Finance may make phone calls. It only uses that to dial MTN's code, so that MTN's window opens by itself. " +
                        "Without it, the code opens in your dialer and you tap call.",
                    AppIcons.Smartphone,
                )
            }
        }
    }
}
