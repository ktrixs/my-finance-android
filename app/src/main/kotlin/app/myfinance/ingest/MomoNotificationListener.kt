package app.myfinance.ingest

import android.app.Notification
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import app.myfinance.di.ApplicationScope
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/**
 * Reads alerts from MoMo and MoKash from the SMS app's notifications, so the app works without the SMS
 * permission. Only notifications from SMS apps, and within them only messages from those two senders, are read.
 * Nothing else is looked at or kept.
 */
@AndroidEntryPoint
class MomoNotificationListener : NotificationListenerService() {
    @Inject lateinit var ingestor: MessageIngestor

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onListenerConnected() {
        // Catch up on alerts that arrived while the listener was off.
        runCatching { activeNotifications }.getOrNull()?.forEach { handle(it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        handle(sbn)
    }

    private fun handle(sbn: StatusBarNotification) {
        val defaultSms = runCatching { Telephony.Sms.getDefaultSmsPackage(this) }.getOrNull()
        if (!NotificationText.isSmsApp(sbn.packageName, defaultSms)) return
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = notification.extras
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        val lines = style?.messages.orEmpty().mapNotNull { message ->
            val text = message.text?.toString() ?: return@mapNotNull null
            NotificationText.Line(message.person?.name?.toString(), text, message.timestamp.takeIf { it > 0 })
        }
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        if (lines.isEmpty() && NotificationText.isSummaryText(text)) return
        val messages = NotificationText.momoMessages(
            title = title,
            conversationTitle = style?.conversationTitle?.toString(),
            lines = lines,
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            text = text,
        )
        if (messages.isEmpty()) return

        scope.launch {
            for (message in messages) {
                val receivedAt = Instant.ofEpochMilli(message.timeMs ?: sbn.postTime).atZone(KIGALI).toOffsetDateTime()
                try {
                    ingestor.ingest(
                        RawMessage(
                            channel = SourceChannel.NOTIFICATION,
                            body = message.text,
                            sender = message.sender,
                            receivedAt = receivedAt,
                        ),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Could not save a MoMo alert", e)
                }
            }
        }
    }

    private companion object {
        const val TAG = "MomoNotifications"
        val KIGALI: ZoneId = ZoneId.of("Africa/Kigali")
    }
}
