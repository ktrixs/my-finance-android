package app.myfinance.ui.pay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme

/** A payment that only waits for you to read what comes next. */
@Immutable
data class ReadyUi(
    val payment: StartedUi,
    /** Android will ask to let the app make calls, which needs a reason first. */
    val asksForCalls: Boolean,
    val severalSims: Boolean = false,
)

/** What to do in MTN's window, before it opens and covers this. Shown the first time, not with every payment. */
@Composable
fun ReadyContent(ready: ReadyUi, onOpen: () -> Unit = {}, onBack: () -> Unit = {}) {
    val scroll = rememberScrollState()
    Scaffold(
        topBar = { PaymentTopBar(ready.payment, onBack, scroll) },
        bottomBar = {
            MainButton(
                "Open MTN's window",
                onOpen,
                Modifier.background(AppTheme.colors.page).navigationBarsPadding()
                    .padding(horizontal = ScreenPadding).padding(top = 8.dp, bottom = 12.dp),
            )
        },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                WaitingMark(waiting = false)
                Text(
                    "What to do in MTN's window",
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(10.dp))
            }
            Steps(ready.payment, showCode = false)
            if (ready.asksForCalls) {
                NoticeCard("Android asks something first", PayText.asksForCalls(ready.severalSims), Modifier.padding(horizontal = ScreenPadding), AppIcons.Phone)
            }
        }
    }
}
