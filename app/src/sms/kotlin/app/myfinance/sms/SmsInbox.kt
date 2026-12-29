package app.myfinance.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import android.util.Log
import androidx.core.content.ContextCompat
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.IngestSummary
import app.myfinance.ingest.MessageIngestor
import app.myfinance.ingest.NotificationText
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.pay.MomoSim
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads messages from MoMo and MoKash in the SMS inbox. Messages from anyone else are skipped without being read. */
@Singleton
class SmsInbox @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ingestor: MessageIngestor,
    private val settings: SettingsRepository,
) : SmsFeature {
    override val available = true
    override val permissions = listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    override val allowed: Boolean
        get() = permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    override suspend fun importInbox(): IngestSummary = import(NotificationText::isReadSender)

    override suspend fun readLatest(): Boolean {
        if (!allowed) return false
        return try {
            val messages = withContext(Dispatchers.IO) { readMessages(NotificationText::isReadSender, sinceMs = System.currentTimeMillis() - LATEST_MS) }
            ingestor.ingestAll(messages, again = true)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            Log.w(TAG, "Can't read the latest messages", e)
            false
        }
    }

    override suspend fun catchUp() {
        if (settings.current().smsUpToDate) return
        if (!allowed) return
        try {
            // Only what is new to the app: a MoMo message you took out of the review list must not come back.
            import(NotificationText::isMokashSender)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Can't read MoKash's messages yet", e)
        }
    }

    private suspend fun import(from: (String?) -> Boolean): IngestSummary {
        val messages = withContext(Dispatchers.IO) { readMessages(from) }
        return ingestor.ingestAll(messages).also { settings.recordSmsRead() }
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

    private fun readMessages(from: (String?) -> Boolean, sinceMs: Long = 0): List<RawMessage> {
        val zone = ZoneId.of("Africa/Kigali")
        val projection = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, projection, "${Telephony.Sms.DATE} > ?", arrayOf(sinceMs.toString()), "${Telephony.Sms.DATE} ASC",
        ) ?: return emptyList()
        return cursor.use {
            val address = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val body = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val date = it.getColumnIndexOrThrow(Telephony.Sms.DATE)
            buildList {
                while (it.moveToNext()) {
                    val sender = it.getString(address)
                    if (!from(sender)) continue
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

        /** Longer than a phone goes without the app being opened, for someone who uses it. */
        const val LATEST_MS = 5 * 24 * 60 * 60 * 1000L
    }
}
