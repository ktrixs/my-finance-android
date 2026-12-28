package app.myfinance.reminders

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import app.myfinance.MainActivity
import app.myfinance.R
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.di.ApplicationScope
import app.myfinance.ingest.IngestOutcome
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.LeftToday
import app.myfinance.ui.InFront
import app.myfinance.ui.components.Ask
import app.myfinance.ui.components.JustFiled
import app.myfinance.ui.components.ask
import app.myfinance.ui.components.shortName
import app.myfinance.ui.home.HomeNow
import app.myfinance.ui.home.LeftText
import app.myfinance.widget.WidgetUpdater
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the notification about a payment says: the question, and what your answer did. */
object QuestionText {
    const val ASKED = "What was it for?"

    /** A locked screen says no more than this. */
    const val PUBLIC = "What was this payment for?"

    /** "12,500 RWF to Kamaliza Trading". */
    fun paid(row: LedgerRow, payee: String?, hideAmounts: Boolean): String {
        val amount = Money.format(row.entity.amountMinor, row.entity.currency)
        return when {
            payee == null -> if (hideAmounts) "You made a payment" else "You paid $amount"
            hideAmounts -> "You paid $payee"
            else -> "$amount to $payee"
        }
    }

    /** The question, and what the payment has left of today: "What was it for? 17,800 RWF left today." */
    fun asked(left: LeftToday?, today: LocalDate, hideAmounts: Boolean): String {
        if (left == null || hideAmounts) return ASKED
        val short = if (left.shortMinor > 0) " " + LeftText.under(left, today, hideAmounts = false) else ""
        return "$ASKED ${Money.format(LeftText.figure(left), LedgerRow.RWF)} ${LeftText.says(left)}$short."
    }

    fun filed(category: Category): String = "Filed under ${category.name}"

    /** What went along with it. */
    fun too(filed: JustFiled, payee: String?): String = when {
        payee == null || !filed.everyTime -> "Only this payment."
        filed.others == 0 -> "What you pay $payee from now on goes there too."
        filed.others == 1 -> "The other payment to $payee too."
        else -> "The ${filed.others} other payments to $payee too."
    }
}

/**
 * Asks what a payment was for as its message comes in, when the app can't tell: a notification with the likeliest
 * categories as buttons, which file it without the app being opened. Another payment to the same payee takes the place of
 * the question before, since one answer goes for both. While the app is on screen the payment asks there.
 */
@Singleton
class PaymentQuestions @Inject constructor(
    @ApplicationContext private val context: Context,
    private val analytics: AnalyticsRepository,
    private val settings: SettingsRepository,
    private val home: HomeNow,
    private val widgets: WidgetUpdater,
    private val inFront: InFront,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    /**
     * Asks about what was just [saved]. Comes back within a few seconds, since a message only has so long; what isn't done
     * by then goes on.
     */
    suspend fun askSoon(saved: List<IngestOutcome>) {
        val ids = saved.filterIsInstance<IngestOutcome.Saved>().map { it.transactionId }.ifEmpty { return }
        val asking = scope.launch {
            try {
                ids.forEach { ask(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not ask about a payment", e)
            }
        }
        withTimeoutOrNull(ASKS_WITHIN_MS) { asking.join() }
    }

    /** Asks what the payment of [id] was for, unless the app can tell, or it was too long ago to be worth a notification. */
    suspend fun ask(id: Long, nowMs: Long = System.currentTimeMillis()) {
        val current = settings.current()
        if (!current.onboarded || !current.askWhatFor || inFront.now.value || !Reminders.canNotify(context)) return
        ask(id, current.hideAmounts, since = nowMs - WORTH_ASKING_MS)
    }

    private suspend fun ask(id: Long, hideAmounts: Boolean, since: Long) {
        val today = LocalDate.now()
        val ledger = analytics.snapshot()
        val row = ledger.rows.firstOrNull { it.id == id && it.entity.occurredAt >= since } ?: return
        val ask = ledger.ask(row, today) ?: return
        val left = if (hideAmounts) null else home.read(today, ledger).left
        show(row, question(row, ask, QuestionText.paid(row, ask.payee, hideAmounts), QuestionText.asked(left, today, hideAmounts)))
    }

    /** Files the payment of [id] and all others to its payee under [category], and says so where it asked. */
    suspend fun file(id: Long, category: Category) {
        val ledger = analytics.snapshot()
        val row = ledger.rows.firstOrNull { it.id == id }
        // It was sorted or deleted in the app since.
        if (row == null || !row.unsorted) return forget(id)
        val payee = ledger.ask(row, LocalDate.now())?.payee
        val filed = JustFiled.of(ledger, row, category, everyTime = true)
        analytics.setCategory(row, category.key, everyTime = true)
        val said = build(QuestionText.filed(category), QuestionText.too(filed, payee))
            .addAction(0, "Undo", answer(UNDO, id, category))
            .setTimeoutAfter(SAID_FOR_MS)
            .build()
        show(row, said)
        widgets.refresh()
    }

    /** Takes [file] back, and asks again. */
    suspend fun undo(id: Long, category: Category) {
        val row = analytics.snapshot().rows.firstOrNull { it.id == id }
        // It was filed anew in the app since.
        if (row == null || row.categorized.category != category) return forget(id)
        // It had no category before, or it wouldn't have been asked about.
        analytics.takeBack(AnalyticsRepository.Before(id, pick = null, ruleFor = row.categorized.matchKey, rules = emptyList()))
        ask(id, settings.current().hideAmounts, since = 0)
        widgets.refresh()
    }

    /** Takes back the questions that were answered in the app meanwhile. */
    suspend fun tidy() {
        val asked = asked().ifEmpty { return }
        val open = analytics.snapshot().rows.filter { it.unsorted }.map { it.id }.toSet()
        asked.forEach { (id, tag) -> if (id !in open) manager?.cancel(tag, NOTIFICATION) }
    }

    private fun forget(id: Long) = asked().forEach { (asked, tag) -> if (asked == id) manager?.cancel(tag, NOTIFICATION) }

    /** The payments that are asked about at this moment, and what their notifications go by. */
    private fun asked(): List<Pair<Long, String?>> = manager?.activeNotifications.orEmpty()
        .filter { it.id == NOTIFICATION }
        .map { it.notification.extras.getLong(PAYMENT, -1) to it.tag }

    private fun question(row: LedgerRow, ask: Ask, paid: String, text: String): Notification {
        val open = PendingIntent.getActivity(
            context,
            Opens.TO_SORT.ordinal,
            MainActivity.open(context, Opens.TO_SORT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val note = build(paid, text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setWhen(row.entity.occurredAt)
            .setTimeoutAfter(WORTH_ASKING_MS)
        ask.likely.forEach { note.addAction(0, shortName(it), answer(FILE, row.id, it)) }
        return note.addExtras(bundleOf(PAYMENT to row.id)).build()
    }

    /** MoMo's message has made the phone ring already, so this comes without a sound. */
    private fun build(title: String, text: String): NotificationCompat.Builder {
        ensureChannel(context)
        val public = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_app)
            .setContentTitle(QuestionText.PUBLIC)
            .setColor(context.getColor(R.color.notification))
            .build()
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_app)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(context.getColor(R.color.notification))
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            // The three buttons are the app's own: Android may add some that it thinks fit.
            .setAllowSystemGeneratedContextualActions(false)
    }

    private fun show(row: LedgerRow, note: Notification) {
        try {
            NotificationManagerCompat.from(context).notify(row.categorized.matchKey ?: "#${row.id}", NOTIFICATION, note)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifications not allowed", e)
        }
    }

    /** One for each payment and category: Android takes two that differ only in their extras for the same. */
    private fun answer(action: String, id: Long, category: Category): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, PaymentAnswer::class.java)
            .setAction(action)
            .setData("payment:$id/${category.key}".toUri())
            .putExtra(PAYMENT, id)
            .putExtra(CATEGORY, category.key)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val TAG = "PaymentQuestions"
        const val CHANNEL_ID = "what_for"
        const val NOTIFICATION = 3_000
        const val FILE = "app.myfinance.FILE"
        const val UNDO = "app.myfinance.UNDO"
        const val PAYMENT = "app.myfinance.PAYMENT"
        const val CATEGORY = "app.myfinance.CATEGORY"

        /** After half a day you may no longer know. The payment still waits under "To sort". */
        const val WORTH_ASKING_MS = 12 * 60 * 60_000L
        private const val SAID_FOR_MS = 8_000L

        /** Android gives a receiver ten seconds. */
        private const val ASKS_WITHIN_MS = 6_000L

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            manager.createNotificationChannel(
                // Any lower and it would be among the silent ones, folded up and without its buttons.
                NotificationChannel(CHANNEL_ID, "What a payment was for", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Asks when you paid someone the app doesn't know yet, with categories to pick from"
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        }
    }
}

/** A button of such a notification was tapped. Only the app's own notifications can send this. */
@AndroidEntryPoint
class PaymentAnswer : BroadcastReceiver() {
    @Inject lateinit var questions: PaymentQuestions

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(PaymentQuestions.PAYMENT, -1)
        val category = intent.getStringExtra(PaymentQuestions.CATEGORY)?.let(Categories::byKey) ?: return
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    PaymentQuestions.FILE -> questions.file(id, category)
                    PaymentQuestions.UNDO -> questions.undo(id, category)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                Log.w("PaymentAnswer", "Could not file a payment", e)
            } finally {
                pending.finish()
            }
        }
    }
}
