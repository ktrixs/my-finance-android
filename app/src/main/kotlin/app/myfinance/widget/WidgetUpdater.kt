package app.myfinance.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import app.myfinance.MainActivity
import app.myfinance.R
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.di.ApplicationScope
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.PlanSettings
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the home screen widget current. New MoMo or I&M alerts, a Binance sync, leaving the app and the
 * morning run each ask for a refresh; nothing is worked out while no widget is on the home screen.
 */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ledger: LedgerRepository,
    private val analytics: AnalyticsRepository,
    private val binance: BinanceRepository,
    private val settings: SettingsRepository,
    @ApplicationScope scope: CoroutineScope,
) {
    /** Remembers the last ask, for one that comes before the collector below has started. */
    private val requests = MutableSharedFlow<Unit>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val lock = Mutex()

    init {
        @OptIn(FlowPreview::class)
        scope.launch {
            requests.debounce(DEBOUNCE_MS).collect {
                try {
                    update()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RuntimeException) {
                    Log.w(TAG, "Widget update failed", e)
                }
            }
        }
    }

    /** Asks for a refresh in a moment; a burst of asks makes one refresh. */
    fun refresh() {
        requests.tryEmit(Unit)
    }

    /** Redraws every widget now, from the same numbers Home shows. */
    suspend fun update() = lock.withLock {
        val manager = AppWidgetManager.getInstance(context) ?: return@withLock
        val ids = manager.getAppWidgetIds(ComponentName(context, MoneyWidget::class.java))
        if (ids.isEmpty()) return@withLock
        val current = settings.current()
        val home = HomeStateBuilder.build(
            summaries = ledger.walletSummaries.first(),
            ledger = analytics.snapshot(),
            budgets = analytics.budgetsNow(),
            reviewCount = 0,
            today = LocalDate.now(),
            hideAmounts = current.hideAmounts,
            bank = BankLink(current.imapEmail, current.imapLastSyncMs, current.imapLastError, detailsReread = current.imapDetailsReread),
            binance = withTimeoutOrNull(BINANCE_WAIT_MS) { binance.state.filterNotNull().first() },
            plan = PlanSettings(current.salaryMinor, current.savePercent),
        )
        manager.updateAppWidget(ids, WidgetViews.build(context, WidgetContent.from(home, current.hideAmounts, LocalDateTime.now())))
    }

    private companion object {
        const val TAG = "WidgetUpdater"
        const val DEBOUNCE_MS = 1_500L
        const val BINANCE_WAIT_MS = 5_000L
    }
}

/** The widget's views: the full card from about 4 × 2 cells, the total and today's figure when smaller. */
object WidgetViews {
    fun build(context: Context, content: WidgetContent): RemoteViews {
        val full = full(context, content)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return full
        return RemoteViews(mapOf(SizeF(SMALL_WIDTH_DP, SMALL_HEIGHT_DP) to small(context, content), SizeF(FULL_WIDTH_DP, FULL_HEIGHT_DP) to full))
    }

    fun full(context: Context, content: WidgetContent) = RemoteViews(context.packageName, R.layout.widget_money).apply {
        setTextViewText(R.id.widget_time, content.time)
        setTextViewText(R.id.widget_total, content.total)
        setTextViewText(R.id.widget_safe_label, content.safeLabel)
        setTextViewText(R.id.widget_safe_value, content.safeValue)
        setTextViewText(R.id.widget_safe_note, content.safeNote)
        setTextViewText(R.id.widget_spent_label, content.spentLabel)
        setTextViewText(R.id.widget_spent_value, content.spentValue)
        setTextViewText(R.id.widget_spent_note, content.spentNote)
        setOnClickPendingIntent(R.id.widget_root, open(context))
    }

    fun small(context: Context, content: WidgetContent) = RemoteViews(context.packageName, R.layout.widget_money_small).apply {
        setTextViewText(R.id.widget_total, content.total)
        setTextViewText(R.id.widget_small_note, content.smallNote)
        setOnClickPendingIntent(R.id.widget_root, open(context))
    }

    private fun open(context: Context) = PendingIntent.getActivity(
        context,
        REQUEST_OPEN,
        MainActivity.open(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private const val REQUEST_OPEN = 100
    private const val SMALL_WIDTH_DP = 100f
    private const val SMALL_HEIGHT_DP = 40f
    private const val FULL_WIDTH_DP = 230f
    private const val FULL_HEIGHT_DP = 130f
}

/** "Your money" on the home screen. */
@AndroidEntryPoint
class MoneyWidget : AppWidgetProvider() {
    @Inject lateinit var updater: WidgetUpdater

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                updater.update()
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                Log.w("MoneyWidget", "Widget update failed", e)
            } finally {
                pending.finish()
            }
        }
    }
}
