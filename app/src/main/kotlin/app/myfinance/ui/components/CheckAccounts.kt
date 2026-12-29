package app.myfinance.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.myfinance.ingest.AccountsNews
import app.myfinance.ingest.binance.inWords
import app.myfinance.ui.land.RISEN_ASIDE
import app.myfinance.ui.land.RISEN_UNDER
import app.myfinance.ui.motion.PullDown

/** What a page says while it is drawn down to ask your accounts for news. */
internal object CheckText {
    const val PULL = "Pull down to check"
    const val LET_GO = "Let go to check"
    const val ACTION = "Check for new payments"

    fun says(news: AccountsNews): String = when (news) {
        is AccountsNews.Asking -> "Checking ${inWords(news.accounts)}…"
        is AccountsNews.Told -> {
            val new = when (news.new) {
                0 -> null
                1 -> "1 new payment"
                else -> "${news.new} new payments"
            }
            val silent = if (news.silent.isEmpty()) null else "Couldn't reach ${inWords(news.silent)}"
            when {
                // They come as notifications, which the app reads as they come.
                news.asked.isEmpty() -> "New payments come in by themselves"
                else -> listOfNotNull(new, silent).ifEmpty { listOf("Nothing new") }.joinToString("\n")
            }
        }
    }
}

/** What letting go would do, whom the app is asking, and what came of it: beside the sun, in the sky that opens over the hills. */
@Composable
internal fun CheckWords(pull: PullDown, news: AccountsNews?) {
    if (news == null && !pull.isDown) return
    val now = when {
        news != null -> CheckText.says(news)
        pull.far -> CheckText.LET_GO
        pull.drawn -> CheckText.PULL
        else -> null
    }
    // While the sky closes the last ones stay.
    var last by remember { mutableStateOf(CheckText.PULL) }
    if (now != null) last = now
    Box(
        Modifier
            .fillMaxWidth()
            .height(RISEN_UNDER * 2)
            .graphicsLayer { alpha = ((pull.open - 0.35f) / 0.5f).coerceIn(0f, 1f) }
            .padding(start = PageEdge, end = RISEN_ASIDE * 2)
            .semantics { liveRegion = LiveRegionMode.Polite },
        Alignment.CenterStart,
    ) { SlidesOn(now ?: last, Alignment.CenterStart) { Shrinking(it, MaterialTheme.typography.titleMedium, lines = 2) } }
}

/** Lets whoever can't draw the page down, as with a screen reader, ask the accounts from here. */
internal fun Modifier.canCheck(onCheck: () -> Unit): Modifier = semantics(mergeDescendants = true) {
    customActions = listOf(
        CustomAccessibilityAction(CheckText.ACTION) {
            onCheck()
            true
        },
    )
}
