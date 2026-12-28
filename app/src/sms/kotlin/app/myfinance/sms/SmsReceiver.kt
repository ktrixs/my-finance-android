package app.myfinance.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import app.myfinance.di.ApplicationScope
import app.myfinance.ingest.MessageIngestor
import app.myfinance.ingest.NotificationText
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.reminders.PaymentQuestions
import dagger.hilt.android.AndroidEntryPoint
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Saves an SMS from MoMo or MoKash the moment it arrives, and asks what it was for if the app can't tell. SMS from anyone else are ignored. */
@AndroidEntryPoint
class SmsReceiver : BroadcastReceiver() {
    @Inject lateinit var ingestor: MessageIngestor

    @Inject lateinit var questions: PaymentQuestions

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        // A long SMS arrives in parts; join each sender's parts back into one message.
        val messages = parts.groupBy { it.originatingAddress }
            .filterKeys { NotificationText.isReadSender(it) }
            .map { (sender, pieces) ->
                RawMessage(
                    channel = SourceChannel.SMS,
                    body = pieces.joinToString("") { it.messageBody.orEmpty() },
                    sender = sender,
                    receivedAt = Instant.ofEpochMilli(pieces.first().timestampMillis).atZone(KIGALI).toOffsetDateTime(),
                )
            }
        if (messages.isEmpty()) return
        val pending = goAsync()
        scope.launch {
            try {
                val saved = messages.mapNotNull { message ->
                    try {
                        ingestor.ingest(message)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not save a MoMo SMS", e)
                        null
                    }
                }
                questions.askSoon(saved)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "MomoSms"
        val KIGALI: ZoneId = ZoneId.of("Africa/Kigali")
    }
}
