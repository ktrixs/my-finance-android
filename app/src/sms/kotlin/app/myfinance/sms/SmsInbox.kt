package app.myfinance.sms

import android.Manifest
import android.content.Context
import android.provider.Telephony
import android.util.Log
import app.myfinance.ingest.IngestSummary
import app.myfinance.ingest.MessageIngestor
import app.myfinance.ingest.NotificationText
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.pay.MomoSim
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Reads MoMo's messages from the SMS inbox. Messages from anyone else are skipped without being read. */
@Singleton
class SmsInbox @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ingestor: MessageIngestor,
) : SmsFeature {
    override val available = true
    override val permissions = listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    override suspend fun importInbox(): IngestSummary {
        val messages = withContext(Dispatchers.IO) { readMomoMessages() }
        return ingestor.ingestAll(messages)
    }

    override suspend fun momoSim(cards: List<Int>): Int? = withContext(Dispatchers.IO) {
        try {
            MomoSim.ofMessages(cardsOfLastMessages(cards))
        } catch (e: RuntimeException) {
            // You haven't let the app read SMS, or the phone doesn't keep the card with a message. Each phone's own SMS
            // app answers this, in its own way, and paying must go on without it.
            Log.w(TAG, "Can't see which SIM card MoMo's messages come in on", e)
            null
        }
    }

    /** Which of [cards] each of MoMo's last messages came in on, the newest first. */
    private fun cardsOfLastMessages(cards: List<Int>): List<Int> {
        val projection = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.SUBSCRIPTION_ID)
        val onThem = "${Telephony.Sms.SUBSCRIPTION_ID} IN (${cards.joinToString()})"
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, projection, onThem, null, "${Telephony.Sms.DATE} DESC",
        ) ?: return emptyList()
        return cursor.use {
            generateSequence { if (it.moveToNext()) it else null }
                .filter { row -> NotificationText.isMomoSender(row.getString(0)) }
                .map { row -> row.getInt(1) }
                .take(LAST)
                .toList()
        }
    }

    private fun readMomoMessages(): List<RawMessage> {
        val zone = ZoneId.of("Africa/Kigali")
        val projection = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, projection, null, null, "${Telephony.Sms.DATE} ASC",
        ) ?: return emptyList()
        return cursor.use {
            val address = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val body = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val date = it.getColumnIndexOrThrow(Telephony.Sms.DATE)
            buildList {
                while (it.moveToNext()) {
                    val sender = it.getString(address)
                    if (!NotificationText.isMomoSender(sender)) continue
                    val text = it.getString(body) ?: continue
                    add(
                        RawMessage(
                            channel = SourceChannel.SMS,
                            body = text,
                            sender = sender,
                            receivedAt = Instant.ofEpochMilli(it.getLong(date)).atZone(zone).toOffsetDateTime(),
                        ),
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "SmsInbox"

        /** Enough messages to tell by, whatever a stray one says. */
        const val LAST = 20
    }
}
