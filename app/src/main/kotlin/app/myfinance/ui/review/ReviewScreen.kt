package app.myfinance.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.db.ReviewItemEntity
import app.myfinance.ingest.CountedByYou
import app.myfinance.ingest.MessageIngestor
import app.myfinance.insights.Hue
import app.myfinance.parser.BinanceCardEmail
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppDialog
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.system.Sharing
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ReviewViewModel @Inject constructor(private val dao: ReviewItemDao, private val ingestor: MessageIngestor) : ViewModel() {
    /** Null until they are read. */
    val items: StateFlow<List<ReviewItemEntity>?> = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun dismiss(id: Long) {
        viewModelScope.launch { dao.delete(id) }
    }

    /** Dismisses [those], and none that came in since you saw them. */
    fun dismissAll(those: List<ReviewItemEntity>) {
        viewModelScope.launch { those.forEach { dao.delete(it.id) } }
    }

    /** Counts [item] the way you said, then goes on to the payment it became. */
    fun count(item: ReviewItemEntity, said: CountedByYou, onCounted: (Long) -> Unit) {
        viewModelScope.launch { onCounted(ingestor.countByHand(item, said)) }
    }
}

@Composable
fun ReviewScreen(onBack: () -> Unit, onOpenTransaction: (Long) -> Unit, viewModel: ReviewViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var counting by remember { mutableStateOf<ReviewItemEntity?>(null) }
    var dismissing by remember { mutableStateOf<List<ReviewItemEntity>?>(null) }
    ReviewContent(
        items,
        onBack,
        onCount = { counting = it },
        onCopy = { Sharing.copy(context, "Message", it.rawText) },
        onDismiss = { viewModel.dismiss(it.id) },
        onDismissAll = { dismissing = items },
    )
    counting?.let { item ->
        CountDialog(
            item,
            onDismiss = { counting = null },
            onCount = { said ->
                counting = null
                viewModel.count(item, said, onOpenTransaction)
            },
        )
    }
    dismissing?.let { those ->
        AppDialog(
            onDismissRequest = { dismissing = null },
            title = { Text("Dismiss all ${those.size}?") },
            text = { Text("They leave this page, and no figure counts them. The messages themselves stay where they came in.") },
            confirmButton = {
                SmallButton("Dismiss them", strong = true, onClick = {
                    dismissing = null
                    viewModel.dismissAll(those)
                })
            },
            dismissButton = { SmallButton("Cancel", onClick = { dismissing = null }) },
        )
    }
}

@Composable
fun ReviewContent(
    /** Null until they are read. */
    items: List<ReviewItemEntity>?,
    onBack: () -> Unit = {},
    onCount: (ReviewItemEntity) -> Unit = {},
    onCopy: (ReviewItemEntity) -> Unit = {},
    onDismiss: (ReviewItemEntity) -> Unit = {},
    onDismissAll: () -> Unit = {},
) {
    val list = rememberLazyListState()
    Scaffold(
        topBar = { AppTopBar("Alerts to review", onBack = onBack, over = list) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = items != null,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        ) {
            if (items.isNullOrEmpty()) {
                if (items != null) item { EmptyState(AppIcons.CheckCircle, "Nothing to review", "The app has understood every alert so far.", hue = Hue.GREEN) }
                return@ArrivingList
            }
            item {
                Text(
                    "These alerts tell of money in words the app doesn't know, so no figure has them in. Count the ones that are " +
                        "payments, and dismiss the rest. Every new version of the app tries them again. They stay on this phone: " +
                        "to have the words added, copy one and send it to the developer.",
                    Modifier.arrives().padding(horizontal = PageEdge).padding(bottom = 6.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppTheme.colors.muted,
                )
            }
            items(items, key = { it.id }) { item ->
                UnreadAlert(item, onCount = { onCount(item) }, onCopy = { onCopy(item) }, onDismiss = { onDismiss(item) }, Modifier.animateItem())
            }
            if (items.size > A_FEW) {
                item("all") { SmallButton("Dismiss all ${items.size}", onDismissAll, Modifier.animateItem().padding(horizontal = ScreenPadding)) }
            }
        }
    }
}

/** An alert as it came, with where it came from and when, what the app makes of it, and what you can do with it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnreadAlert(item: ReviewItemEntity, onCount: () -> Unit, onCopy: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth().padding(horizontal = ScreenPadding)) {
        val offset = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(item.receivedAt)).totalSeconds
        Text(item.sender ?: TxText.source(item.channel), style = MaterialTheme.typography.titleMedium)
        Text(Format.dateTime(item.receivedAt, offset), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted)
        Spacer(Modifier.height(8.dp))
        SelectionContainer { Text(item.rawText, style = MaterialTheme.typography.bodyMedium) }
        // Why a card payment isn't counted is something you can act on; the others name a layout.
        if (item.sender == BinanceCardEmail.SENDER) {
            Spacer(Modifier.height(8.dp))
            Text(item.reason, style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (CountDraft.canCount(item)) SmallButton("Count it", onCount, strong = true)
            SmallButton("Copy", onCopy)
            SmallButton("Dismiss", onDismiss)
        }
    }
}

/** More than this many are tedious to dismiss one by one. */
private const val A_FEW = 3
