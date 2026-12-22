package app.myfinance.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.View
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
import kotlin.math.roundToInt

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
            bank = BankLink(current.imapEmail, current.imapLastSyncMs, current.imapLastError, detailsReread = current.imapDetailsReread),
            binance = withTimeoutOrNull(BINANCE_WAIT_MS) { binance.state.filterNotNull().first() },
            plan = PlanSettings(current.salaryMinor, current.savePercent),
        )
        val content = WidgetContent.from(home, current.hideAmounts, LocalDateTime.now())
        ids.forEach { id -> manager.updateAppWidget(id, WidgetViews.build(context, content, manager.getAppWidgetOptions(id))) }
    }

    private companion object {
        const val TAG = "WidgetUpdater"
        const val DEBOUNCE_MS = 1_500L
        const val BINANCE_WAIT_MS = 5_000L
    }
}

/**
 * The widget's views: [full] from about 4 × 2 ordinary cells, [medium] without the small notes where the cells
 * are lower, and [small] with the total and today's figure. Each one is only used where all of it fits.
 */
object WidgetViews {
    /** Android 12 and later choose again as the widget is resized; before that, [options] say how big it is now. */
    fun build(context: Context, content: WidgetContent, options: Bundle): RemoteViews {
        val views = Layout.entries.associateWith { layout ->
            when (layout) {
                Layout.SMALL -> small(context, content)
                Layout.MEDIUM -> medium(context, content)
                Layout.FULL -> full(context, content)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return RemoteViews(views.mapKeys { (layout, _) -> layout.size(context) })
        // Held upright, a widget is as narrow and as high as it gets.
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return views.getValue(Layout.fitting(context, width, height))
    }

    fun full(context: Context, content: WidgetContent) = card(context, content, notes = true)

    fun medium(context: Context, content: WidgetContent) = card(context, content, notes = false)

    /** Says all that the two cards differ in for both, because a launcher keeps the views it has when one takes the place of the other. */
    private fun card(context: Context, content: WidgetContent, notes: Boolean) = RemoteViews(context.packageName, R.layout.widget_money).apply {
        setTextViewText(R.id.widget_time, content.time)
        setTextViewText(R.id.widget_total, content.total)
        setTextViewText(R.id.widget_safe_label, if (notes) content.safeLabel else content.safeLabelAlone)
        setTextViewText(R.id.widget_safe_value, content.safeValue)
        setTextViewText(R.id.widget_safe_note, content.safeNote)
        setTextViewText(R.id.widget_spent_label, content.spentLabel)
        setTextViewText(R.id.widget_spent_value, content.spentValue)
        setTextViewText(R.id.widget_spent_note, content.spentNote)
        val shown = if (notes) View.VISIBLE else View.GONE
        setViewVisibility(R.id.widget_safe_note, shown)
        setViewVisibility(R.id.widget_spent_note, shown)
        val density = context.resources.displayMetrics.density
        val side = (SIDE_DP * density).roundToInt()
        val edge = ((if (notes) FULL_EDGE_DP else MEDIUM_EDGE_DP) * density).roundToInt()
        setViewPadding(R.id.widget_root, side, edge, side, edge)
        setOnClickPendingIntent(R.id.widget_root, open(context))
    }

    fun small(context: Context, content: WidgetContent) = RemoteViews(context.packageName, R.layout.widget_money_small).apply {
        setTextViewText(R.id.widget_total, content.total)
        setTextViewText(R.id.widget_small_note, content.smallNote)
        setOnClickPendingIntent(R.id.widget_root, open(context))
    }

    /** The least room each layout needs: [space] for its gaps and the total, and [text], which grows with the phone's font size. */
    enum class Layout(private val space: SizeF, private val text: SizeF) {
        SMALL(space = SizeF(28f, 48f), text = SizeF(72f, 30f)),
        MEDIUM(space = SizeF(82f, 78f), text = SizeF(148f, 53f)),
        FULL(space = SizeF(82f, 88f), text = SizeF(148f, 69f));

        fun size(context: Context): SizeF {
            val fontScale = context.resources.configuration.fontScale
            return SizeF(space.width + text.width * fontScale, space.height + text.height * fontScale)
        }

        companion object {
            /** The largest layout that fits, or the smallest when none does. A launcher that doesn't say how big the widget is says 0. */
            fun fitting(context: Context, widthDp: Int, heightDp: Int): Layout =
                if (widthDp == 0 || heightDp == 0) {
                    FULL
                } else {
                    entries.lastOrNull { it.size(context).let { size -> size.width <= widthDp && size.height <= heightDp } } ?: SMALL
                }
        }
    }

    private fun open(context: Context) = PendingIntent.getActivity(
        context,
        REQUEST_OPEN,
        MainActivity.open(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private const val REQUEST_OPEN = 100
    private const val SIDE_DP = 16
    private const val FULL_EDGE_DP = 14
    private const val MEDIUM_EDGE_DP = 9
}

/** "Your money" on the home screen. */
@AndroidEntryPoint
class MoneyWidget : AppWidgetProvider() {
    @Inject lateinit var updater: WidgetUpdater

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = redraw()

    /** Android 12 and later pick the layout for a new size by themselves. */
    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) redraw()
    }

    private fun redraw() {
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
