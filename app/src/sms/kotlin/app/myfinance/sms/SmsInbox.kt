package app.myfinance.sms

import android.Manifest
import android.content.Context
import android.provider.Telephony
import app.myfinance.ingest.IngestSummary
import app.myfinance.ingest.MessageIngestor
import app.myfinance.ingest.NotificationText
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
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
}
