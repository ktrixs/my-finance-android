package app.myfinance.ui.sort

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Ledger
import app.myfinance.di.ApplicationScope
import app.myfinance.insights.Category
import app.myfinance.parser.Direction
import app.myfinance.ui.components.CategoryPickerSheet
import app.myfinance.ui.components.JustFiled
import app.myfinance.ui.components.LocalSorting
import app.myfinance.ui.components.Sorting
import app.myfinance.ui.components.TxItem
import app.myfinance.ui.components.moneyText
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Files payments wherever they are listed, and knows how they were filed before, so that it can be taken back. There is one
 * for the whole app: what was filed on Home can be taken back on the payment's own page. For the main thread.
 */
@Singleton
class Sorter @Inject constructor(
    private val analytics: AnalyticsRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _filed = MutableStateFlow<Map<Long, JustFiled>>(emptyMap())

    /**
     * What was just filed, by the payment's id. It is there with the tap, before it is saved, and says so until you go to
     * another page: nothing moves under your finger while you sort one after the other.
     */
    val filed: StateFlow<Map<Long, JustFiled>> = _filed.asStateFlow()

    /** Which of them [wereHere], for a list that keeps them where they were for as long. */
    fun filed(wereHere: (JustFiled) -> Boolean): Flow<Set<Long>> =
        _filed.map { all -> all.filterValues(wereHere).keys.toSet() }.distinctUntilChanged()

    /** How to take one back. With [payee], everything to and from them went along. */
    private class Way(val payee: String?, val before: Deferred<AnalyticsRepository.Before>, val filedAt: Long)

    private val ways = HashMap<Long, Way>()

    /** One after the other, in the order of the taps. */
    private val writing = Mutex()

    fun file(id: Long, category: Category, everyTime: Boolean = true) {
        val ledger = analytics.ledger.value ?: return
        val row = ledger.rows.firstOrNull { it.id == id } ?: return
        val filed = JustFiled.of(ledger, row, category, everyTime)
        val payee = row.categorized.matchKey.takeIf { filed.everyTime }?.let(ledger.people::of)
        // What was said about other payments to the same payee is no longer so.
        val outdated = ways.filter { (other, way) -> payee != null && way.payee == payee && other != id }.keys
        ways -= outdated
        _filed.update { it - outdated + (id to filed) }
        val before = scope.async(start = CoroutineStart.UNDISPATCHED) { writing.withLock { analytics.setCategory(row, category.key, everyTime) } }
        ways[id] = Way(payee, before, SystemClock.elapsedRealtime())
    }

    /** Files the payment of [id], and what went along with it, as they were before. */
    fun undo(id: Long) {
        val way = ways.remove(id) ?: return
        val filed = _filed.value[id]
        _filed.update { all -> all[id]?.let { all + (id to it.copy(takenBack = true)) } ?: all }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            writing.withLock { analytics.takeBack(way.before.await()) }
            // It stays until the lists know it, however long that takes: what is still to be sorted would lose it for a moment.
            if (filed != null) withTimeoutOrNull(KNOWN_WITHIN_MS) { analytics.ledger.first { it != null && filed.isBack(it) } }
            delay(TAKEN_BACK_MS)
            _filed.update { if (it[id]?.takenBack == true) it - id else it }
        }
    }

    /** Whether [ledger] has the payment where it was before it was filed. */
    private fun JustFiled.isBack(ledger: Ledger): Boolean =
        ledger.rows.any { it.id == id && it.categorized.category == from && it.unsorted == unsorted }

    /** You went to another page, where all but the last few seconds' needn't be taken back any more. */
    fun turnPage() {
        val now = SystemClock.elapsedRealtime()
        val old = ways.filterValues { now - it.filedAt > SAID_FOR_MS }.keys.toSet()
        ways -= old
        _filed.update { it - old }
    }

    private companion object {
        const val SAID_FOR_MS = 10_000L
        const val TAKEN_BACK_MS = 1_500L
        const val KNOWN_WITHIN_MS = 30_000L
    }
}

/** Lets every list in [content] file its payments with [sorter], and shows all categories when none of the likely ones fits. */
@Composable
fun SortsPayments(sorter: Sorter, content: @Composable () -> Unit) {
    val filed = sorter.filed.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf<TxItem?>(null) }
    val haptics = LocalHapticFeedback.current
    val sorting = remember(sorter, haptics) {
        Sorting(
            filed,
            onFile = { item, category ->
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                sorter.file(item.id, category)
            },
            onMore = { picking = it },
            onUndo = sorter::undo,
        )
    }
    CompositionLocalProvider(LocalSorting provides sorting, content = content)
    picking?.let { item ->
        CategoryPickerSheet(
            current = null,
            direction = Direction.DEBIT,
            payee = item.ask?.payee,
            onPick = { category, everyTime ->
                picking = null
                sorter.file(item.id, category, everyTime)
            },
            onDismiss = { picking = null },
            title = "What was it for?",
            subtitle = listOfNotNull(item.title, moneyText(abs(item.signedMinor), item.currency), item.ask?.paidAt?.ifEmpty { null }).joinToString(" · "),
            likely = item.ask?.likely.orEmpty(),
        )
    }
}
