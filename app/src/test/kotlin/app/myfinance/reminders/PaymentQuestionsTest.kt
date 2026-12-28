package app.myfinance.reminders

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.data.TestLedger
import app.myfinance.ingest.IngestOutcome
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The notification that asks what a payment was for, from MoMo's message to the answer. Shops and amounts are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PaymentQuestionsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }
    private val questions get() = app.questions
    private val manager = RuntimeEnvironment.getApplication().getSystemService(NotificationManager::class.java)
    private val now = OffsetDateTime.now(ZoneOffset.ofHours(2)).withNano(0)
    private var messages = 0

    @Before
    fun start() = runBlocking {
        app.settings.setOnboarded()
        app.ledger.setUpWallets(momo = true, imBank = false, binance = false)
    }

    @After
    fun close() = app.close()

    /** MoMo says that [shop] was paid, and the app does what it does then. */
    private fun paid(shop: String, amount: String, at: OffsetDateTime = now): IngestOutcome = runBlocking {
        val text = "TxId:3271484${100 + messages++}*S*Your payment of $amount RWF to $shop was completed at ${at.format(TIME)}. Balance: 50,000 RWF. Fee: 0 RWF.*EN#"
        app.ingestor.ingest(RawMessage(SourceChannel.SMS, text, sender = "M-Money", receivedAt = at), checkBudgets = false).also { questions.askSoon(listOf(it)) }
    }

    private fun notes(): List<Notification> = manager.activeNotifications.filter { it.id == PaymentQuestions.NOTIFICATION }.map { it.notification }

    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    private fun Notification.buttons() = actions.orEmpty().map { it.title.toString() }

    /** What a button sends, opened as the app's receiver opens it. */
    private fun PendingIntent.answers(): Triple<String?, Long, String?> = shadowOf(this).savedIntent.let {
        assertEquals("only to the app itself", PaymentAnswer::class.java.name, it.component?.className)
        assertTrue(isImmutable)
        Triple(it.action, it.getLongExtra(PaymentQuestions.PAYMENT, -1), it.getStringExtra(PaymentQuestions.CATEGORY))
    }

    private fun ledger(): Ledger = runBlocking { app.analytics.snapshot() }

    private fun rows(shop: String): List<LedgerRow> = ledger().rows.filter { it.entity.counterparty!!.startsWith(shop) }

    private fun categories(shop: String): List<Category> = rows(shop).map { it.categorized.category }

    private fun tap(note: Notification, button: String) = runBlocking {
        val (action, id, key) = note.actions.first { it.title == button }.actionIntent.answers()
        when (action) {
            PaymentQuestions.FILE -> questions.file(id, Categories.byKey(key!!)!!)
            PaymentQuestions.UNDO -> questions.undo(id, Categories.byKey(key!!)!!)
        }
    }

    @Test
    fun `a payment the app can't place asks what it was for, with the likeliest categories as buttons`() {
        paid("KAMALIZA TRADING", "12,500")
        val note = notes().single()
        assertEquals("12,500 RWF to Kamaliza Trading", note.title())
        assertTrue(note.text(), note.text().startsWith("What was it for?"))
        assertEquals(listOf("Groceries", "Shopping", "Eating out"), note.buttons())
        val row = rows("KAMALIZA").single()
        assertEquals(
            listOf("groceries", "shopping", "eating_out").map { Triple(PaymentQuestions.FILE, row.id, it) },
            note.actions.map { it.actionIntent.answers() },
        )
        assertEquals("each button is one of its own", 3, note.actions.map { it.actionIntent }.toSet().size)
    }

    @Test
    fun `one tap files it and those before, and Undo asks again`() {
        paid("KAMALIZA TRADING", "9,000", at = now.minusDays(3))
        paid("KAMALIZA TRADING", "12,500")
        tap(notes().single(), "Groceries")
        assertEquals(listOf(Categories.GROCERIES, Categories.GROCERIES), categories("KAMALIZA"))
        val filed = notes().single()
        assertEquals("Filed under Groceries", filed.title())
        assertEquals("The other payment to Kamaliza Trading too.", filed.text())
        assertEquals(listOf("Undo"), filed.buttons())
        assertTrue("it goes by itself", filed.timeoutAfter in 1..30_000)

        tap(filed, "Undo")
        assertTrue(rows("KAMALIZA").all { it.unsorted })
        assertTrue(runBlocking { app.db.categoryRules().all() }.isEmpty())
        val again = notes().single()
        assertEquals("12,500 RWF to Kamaliza Trading", again.title())
        assertEquals(3, again.buttons().size)
        // The next one goes where it was filed the second time.
        tap(again, "Shopping")
        paid("KAMALIZA TRADING", "4,000")
        assertEquals("nothing to ask any more", "Filed under Shopping", notes().single().title())
        assertEquals(List(3) { Categories.SHOPPING }, categories("KAMALIZA"))
    }

    @Test
    fun `another payment to the same shop takes the place of the question, one to another shop doesn't`() {
        paid("KAMALIZA TRADING", "9,000", at = now.minusHours(2))
        paid("KAMALIZA TRADING", "12,500")
        assertEquals(listOf("12,500 RWF to Kamaliza Trading"), notes().map { it.title() })
        paid("INZOZI LTD", "8,000")
        assertEquals(setOf("12,500 RWF to Kamaliza Trading", "8,000 RWF to Inzozi Ltd"), notes().map { it.title() }.toSet())
    }

    @Test
    fun `nothing is asked when the app can tell, or it was long ago`() {
        paid("SIMBA SUPERMARKET", "7,300")
        paid("KAMALIZA TRADING", "9,000", at = now.minusHours(13))
        assertEquals(emptyList<String>(), notes().map { it.title() })
        assertTrue("it waits in the app", rows("KAMALIZA").single().unsorted)
    }

    @Test
    fun `nothing is asked while the app is on screen, nor once you said not to`() {
        app.inFront.now.value = true
        paid("KAMALIZA TRADING", "9,000")
        assertTrue(notes().isEmpty())
        app.inFront.now.value = false
        runBlocking { app.settings.setAskWhatFor(false) }
        paid("INZOZI LTD", "8,000")
        assertTrue(notes().isEmpty())
    }

    @Test
    fun `nothing is asked when Android doesn't let the app`() {
        shadowOf(manager).setNotificationsEnabled(false)
        paid("KAMALIZA TRADING", "9,000")
        assertTrue(notes().isEmpty())
    }

    @Test
    fun `hidden amounts stay hidden, and a locked screen shows neither shop nor amount`() {
        runBlocking { app.settings.setHideAmounts(true) }
        paid("KAMALIZA TRADING", "12,500")
        val note = notes().single()
        assertEquals("You paid Kamaliza Trading", note.title())
        assertEquals("What was it for?", note.text())
        assertEquals(Notification.VISIBILITY_PRIVATE, note.visibility)
        assertEquals("What was this payment for?", note.publicVersion.title())
        assertNull(note.publicVersion.actions)
    }

    @Test
    fun `what was sorted in the app meanwhile isn't asked any more`() {
        paid("KAMALIZA TRADING", "12,500")
        paid("INZOZI LTD", "8,000")
        val stale = notes().first { it.title().endsWith("Kamaliza Trading") }
        runBlocking {
            app.analytics.setCategory(rows("KAMALIZA").single(), Categories.HEALTH.key, everyTime = true)
            questions.tidy()
        }
        assertEquals(listOf("8,000 RWF to Inzozi Ltd"), notes().map { it.title() })
        // A tap that was on its way changes nothing.
        tap(stale, "Groceries")
        assertEquals(listOf(Categories.HEALTH), categories("KAMALIZA"))
    }

    @Test
    fun `Undo leaves what was filed anew in the app`() {
        paid("KAMALIZA TRADING", "12,500")
        tap(notes().single(), "Groceries")
        val filed = notes().single()
        runBlocking { app.analytics.setCategory(rows("KAMALIZA").single(), Categories.HEALTH.key, everyTime = true) }
        tap(filed, "Undo")
        assertEquals(listOf(Categories.HEALTH), categories("KAMALIZA"))
    }

    @Test
    fun `its channel makes no sound and still shows the buttons`() {
        PaymentQuestions.ensureChannel(RuntimeEnvironment.getApplication())
        val channel = manager.getNotificationChannel(PaymentQuestions.CHANNEL_ID)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, channel.importance)
        assertNull(channel.sound)
        assertFalse(channel.shouldVibrate())
    }

    @Test
    fun `it opens the payments to sort`() {
        paid("KAMALIZA TRADING", "12,500")
        val open = shadowOf(notes().single().contentIntent).savedIntent
        assertEquals("app.myfinance.MainActivity", open.component?.className)
        assertEquals("TO_SORT", open.getStringExtra("app.myfinance.OPEN"))
        assertNotEquals("no more than which page", true, open.hasExtra(PaymentQuestions.PAYMENT))
    }

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }
}
