package app.myfinance.sms

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.Telephony
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import app.myfinance.data.TestLedger
import app.myfinance.data.db.TxStatus
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import java.io.File
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Reading a whole inbox of MoMo's messages, to the end, whatever comes in between. All of them are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SmsInboxTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }
    private val inbox = Robolectric.buildContentProvider(StandInInbox::class.java).create("sms").get()

    @Before
    fun allow() {
        inbox.texts = (0 until MANY).map { shop(it) }
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.READ_SMS, android.Manifest.permission.RECEIVE_SMS)
    }

    @After
    fun close() = app.close()

    private fun sms(scope: CoroutineScope = app.scope) = SmsInbox(RuntimeEnvironment.getApplication(), app.ingestor, app.settings, scope)

    /** Saves the messages of [range] when they came, months ago. */
    private suspend fun readThen(range: Iterable<Int>) = range.forEach { i ->
        val message = RawMessage(SourceChannel.SMS, inbox.texts[i], sender = "M-Money", receivedAt = at(i))
        app.ingestor.ingest(message, nowMs = at(i).toInstant().toEpochMilli(), checkBudgets = false)
    }

    /** The inbox was read to the end by an earlier version, and counted as done. */
    private suspend fun markAsEarlierVersionsDid(reading: Int = 1) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "settings.preferences_pb") }
        store.edit { it[intPreferencesKey("sms_reading")] = reading }
        scope.coroutineContext.job.cancelAndJoin()
        assertEquals(reading, app.settings.current().smsReading)
    }

    /** Closes the app while it reads the inbox: once some of it is saved, and before all of it is. */
    private suspend fun readAndClose() {
        val running = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        running.launch { sms(running).importInbox() }
        withTimeout(60_000) { app.settings.settings.first { it.smsReachedMs != null } }
        running.coroutineContext.job.cancelAndJoin()
    }

    @Test
    fun `a first reading that was cut short is done the next time`() = runBlocking {
        readAndClose()
        val saved = app.db.transactions().count()
        assertTrue("$saved of $MANY are saved", saved in 1 until MANY)
        assertFalse(app.settings.current().smsUpToDate)

        val reached = app.settings.current().smsReachedMs!!
        sms().catchUp()

        assertEquals(MANY, app.db.transactions().count())
        assertTrue(app.settings.current().smsUpToDate)
        assertNull(app.settings.current().smsReachedMs)
        assertEquals("it goes on from where it was", reached - 1, inbox.askedSince.last())
    }

    @Test
    fun `payments that an earlier version left out come in, and nothing comes twice`() = runBlocking {
        val strange = listOf(10, 150, 210, 279, 290)
        inbox.texts = inbox.texts.mapIndexed { i, text -> if (i in strange) strange(i) else text }
        markAsEarlierVersionsDid()
        readThen(0..149)
        readThen(280 until MANY)
        // Messages you dismissed, long enough ago for the app not to know that any more, and a payment you removed.
        assertEquals(listOf(strange(10), strange(290)), app.db.reviewItems().all().map { it.rawText }.sorted())
        app.db.reviewItems().all().forEach { app.db.reviewItems().delete(it.id) }
        val removed = app.db.transactions().allActive().last()
        app.db.transactions().markVoid(removed.id)

        sms().catchUp()

        assertEquals("all but those it can't read", MANY - strange.size, app.db.transactions().count())
        assertEquals(TxStatus.VOID, app.db.transactions().byId(removed.id)?.status)
        assertEquals("only those it had never seen", listOf(150, 210, 279).map(::strange), app.db.reviewItems().all().map { it.rawText }.sorted())
        assertTrue("Binance's orders of back then are looked for", app.settings.current().binanceAllOrders)
        app.settings.recordBinanceSync(atMs = 1, balanceMinor = 0, wallets = emptyMap(), orders = 0, matched = 0, allOrders = true)
        assertFalse("once", app.settings.current().binanceAllOrders)
    }

    @Test
    fun `messages an earlier version took for adverts come to review, and those you dismissed don't`() = runBlocking {
        inbox.texts = inbox.texts.mapIndexed { i, text -> if (i == 30) strange(i) else if (i == 40) reworded(i) else if (i == 50) ADVERT else text }
        markAsEarlierVersionsDid(reading = 2)
        // Version 0.18.0 asked about the first, which you dismissed months ago, and said nothing about the second.
        readThen((0 until MANY) - setOf(30, 40, 50))

        sms().catchUp()

        assertEquals(listOf(reworded(40)), app.db.reviewItems().all().map { it.rawText })
        assertEquals(MANY - 3, app.db.transactions().count())
        app.db.reviewItems().all().forEach { app.db.reviewItems().delete(it.id) }

        // The whole inbox once more, as after a backup with messages you counted.
        app.settings.recordSmsToReadAgain()
        sms().catchUp()
        assertEquals("not a second time", 0, app.db.reviewItems().all().size)
        assertTrue(app.settings.current().smsUpToDate)
    }

    @Test
    fun `a reading you ask for later is finished as well`() = runBlocking {
        val all = inbox.texts
        inbox.texts = all.take(100)
        sms().importInbox()
        assertTrue(app.settings.current().smsUpToDate)

        // Months in which the app wasn't allowed to read SMS.
        inbox.texts = all
        readAndClose()
        assertFalse(app.settings.current().smsUpToDate)
        sms().catchUp()

        assertEquals(MANY, app.db.transactions().count())
        assertTrue(app.settings.current().smsUpToDate)
    }

    @Test
    fun `what the rest of a first reading can't read is kept, whatever is known beside it`() = runBlocking {
        inbox.texts = inbox.texts.mapIndexed { i, text -> if (i == 110) strange(i) else text }
        app.settings.recordSmsReached(at(99).toInstant().toEpochMilli(), saved = true)
        readThen(0..109)
        readThen(111 until MANY)

        sms().catchUp()

        assertEquals(listOf(strange(110)), app.db.reviewItems().all().map { it.rawText })
    }

    @Test
    fun `where nothing is missing nothing changes, and the inbox is read once`() = runBlocking {
        markAsEarlierVersionsDid()
        readThen(0 until MANY)
        val before = app.db.transactions().allActive()
        val sms = sms()

        sms.catchUp()
        sms.catchUp()

        assertEquals(before, app.db.transactions().allActive())
        assertEquals(1, inbox.askedSince.size)
        assertFalse(app.settings.current().binanceAllOrders)
    }

    @Test
    fun `it goes on when the page that asked for it is left`() = runBlocking {
        val page = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        page.launch { sms().importInbox() }
        withTimeout(60_000) { app.settings.settings.first { it.smsReachedMs != null } }
        page.cancel()

        withTimeout(60_000) { app.settings.settings.first { it.smsUpToDate } }
        assertEquals(MANY, app.db.transactions().count())
    }

    @Test
    fun `an inbox that doesn't open is tried again`() = runBlocking {
        inbox.opens = false
        val sms = sms()
        sms.catchUp()
        assertFalse(app.settings.current().smsUpToDate)
        assertFalse(sms.readLatest())
        assertEquals("Your phone didn't open its SMS inbox. Try again.", runCatching { sms.importInbox() }.exceptionOrNull()?.message)

        inbox.opens = true
        sms.catchUp()
        assertTrue(app.settings.current().smsUpToDate)
        assertEquals(MANY, app.db.transactions().count())
    }

    /** The phone's SMS inbox, with one message an hour, all of them from MoMo. */
    class StandInInbox : ContentProvider() {
        var texts = emptyList<String>()
        var opens = true

        /** From when on each reading asked for messages. */
        val askedSince = mutableListOf<Long>()

        override fun onCreate() = true

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
            if (!opens) return null
            val since = selectionArgs!!.single().toLong().also { askedSince += it }
            return MatrixCursor(arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)).apply {
                texts.forEachIndexed { i, text -> at(i).toInstant().toEpochMilli().let { if (it > since) addRow(arrayOf<Any>("M-Money", text, it)) } }
            }
        }

        override fun getType(uri: Uri): String? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    private companion object {
        const val MANY = 420

        fun at(i: Int): OffsetDateTime = OffsetDateTime.parse("2026-06-01T08:00:00+02:00").plusHours(i.toLong())

        fun shop(i: Int) = "TxId:${32600000000 + i}*S*Your payment of ${1000 + i} RWF to HILLVIEW MARKET 012345 was completed at " +
            "${at(i).toString().take(16).replace('T', ' ')}:00. Balance: 50000 RWF. Fee: 0 RWF.*EN#"

        /** In words that the app doesn't know, and with no number. */
        fun reworded(i: Int) = "You sent RWF ${1000 + i} to Silas S. Charge RWF 100. New balance RWF 4,865."

        const val ADVERT = "Y'ello! Get 2GB for 1,000 RWF. Dial *345# now *EN#"

        /** With a number as a payment has it, in words that the app doesn't know. */
        fun strange(i: Int) = "TxId:${32600000000 + i} Wishyuye 2000 RWF HILLVIEW MARKET 012345. Asigaye: 4865 RWF."
    }
}
