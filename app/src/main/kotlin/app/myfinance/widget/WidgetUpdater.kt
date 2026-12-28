package app.myfinance.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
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

/**
 * Keeps the home screen widget current. New MoMo or I&M alerts, a Binance sync, leaving the app and the
 * morning run each ask for a refresh, and so does midnight; nothing is worked out while no widget is on the home screen.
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
            bank = BankLink(current.imapEmail, current.imapLastSyncMs, current.imapLastError, detailsReread = current.alertsUpToDate),
            binance = withTimeoutOrNull(BINANCE_WAIT_MS) { binance.state.filterNotNull().first() },
            plan = PlanSettings.of(current),
        )
        val content = WidgetContent.from(home, current.hideAmounts, LocalDateTime.now())
        ids.forEach { id -> manager.updateAppWidget(id, WidgetViews.build(context, content, manager.getAppWidgetOptions(id))) }
        askAtMidnight()
    }

    /** A new day has all of its money again. The widget says so once the phone is awake after midnight, and doesn't wake it. */
    private fun askAtMidnight() {
        val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val ask = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, MoneyWidget::class.java).setAction(MoneyWidget.NEW_DAY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        context.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, midnight, ask)
    }

    private companion object {
        const val TAG = "WidgetUpdater"
        const val DEBOUNCE_MS = 1_500L
        const val BINANCE_WAIT_MS = 5_000L
    }
}

/** The widget's views, one for each [Layout]. What is left to spend today is in all of them. */
object WidgetViews {
    /** Android 12 and later choose again as the widget is resized; before that, [options] say how big it is now. */
    fun build(context: Context, content: WidgetContent, options: Bundle): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val points = widgetPoints(context, content.sunLit)
            return RemoteViews(Layout.entries.associate { it.size(context) to views(context, content, it, points) })
        }
        // Held upright, a widget is as narrow and as high as it gets.
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return views(context, content, Layout.fitting(context, width, height))
    }

    /**
     * The [layout] with the [content]. It says all that two layouts of the same file differ in for both, because a launcher
     * keeps the views it has when one takes the place of the other.
     */
    fun views(context: Context, content: WidgetContent, layout: Layout, points: Bitmap = widgetPoints(context, content.sunLit)) =
        RemoteViews(context.packageName, layout.file).apply {
            setTextViewText(R.id.widget_today, content.today)
            setTextViewText(R.id.widget_today_says, content.todaySays)
            setViewVisibility(R.id.widget_gauge, if (layout == Layout.WORDS) View.GONE else View.VISIBLE)
            setImageViewBitmap(R.id.widget_points, points)
            // Before Android 12 nothing keeps the rays inside the round corners.
            setViewVisibility(R.id.widget_rays, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) View.VISIBLE else View.GONE)
            setOnClickPendingIntent(R.id.widget_root, open(context))
            if (layout.file != R.layout.widget_money) return@apply
            setTextViewText(R.id.widget_time, content.time)
            setTextViewText(R.id.widget_total_value, content.total)
            setTextViewText(R.id.widget_total_note, content.totalNote)
            setTextViewText(R.id.widget_spent_label, content.spentLabel)
            setTextViewText(R.id.widget_spent_value, content.spentValue)
            setTextViewText(R.id.widget_spent_note, content.spentNote)
            val notes = if (layout == Layout.FULL) View.VISIBLE else View.GONE
            setViewVisibility(R.id.widget_total_note, notes)
            setViewVisibility(R.id.widget_spent_note, notes)
        }

    /**
     * The [file] of each layout and the least room it needs: [space] for its gaps, the sun and the figure, and [text], which
     * grows with the phone's font size. Each one is only used where all of it fits.
     */
    enum class Layout(val file: Int, private val space: SizeF, private val text: SizeF) {
        /** Only what is left today. */
        WORDS(R.layout.widget_money_small, space = SizeF(48f, 60f), text = SizeF(80f, 16f)),

        /** The sun beside it, */
        WIDE(R.layout.widget_money_small, space = SizeF(122f, 67f), text = SizeF(80f, 16f)),

        /** or over it. */
        SQUARE(R.layout.widget_money_square, space = SizeF(48f, 128f), text = SizeF(80f, 16f)),

        /** With the total and what the month has cost, */
        MEDIUM(R.layout.widget_money, space = SizeF(90f, 101f), text = SizeF(204f, 47f)),

        /** and a note on each: from about 4 × 2 ordinary cells on. */
        FULL(R.layout.widget_money, space = SizeF(90f, 101f), text = SizeF(204f, 62f));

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
                    entries.lastOrNull { it.size(context).let { size -> size.width <= widthDp && size.height <= heightDp } } ?: WORDS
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
}

/** "Left today" on the home screen. */
@AndroidEntryPoint
class MoneyWidget : AppWidgetProvider() {
    @Inject lateinit var updater: WidgetUpdater

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == NEW_DAY) redraw()
    }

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

    companion object {
        /** Asks for the figures of the day that has begun. Only the app itself can: the receiver isn't exported. */
        const val NEW_DAY = "app.myfinance.widget.NEW_DAY"
    }
}
