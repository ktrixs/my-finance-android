package app.myfinance.ui.pay

import android.Manifest.permission.CALL_PHONE
import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.IngestSummary
import app.myfinance.ingest.MessageIngestor
import app.myfinance.insights.Categories
import app.myfinance.parser.ParserEngine
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.pay.CodeOpener
import app.myfinance.pay.CodeWay
import app.myfinance.pay.FilledIn
import app.myfinance.pay.Opened
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PaymentsRepository
import app.myfinance.pay.Sim
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.theme.MyFinanceTheme
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Paying from the first tap to MoMo's message, on a real screen, database and parser: only the phone's dialer is a
 * stand-in. People, numbers, codes and accounts are made up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h900dp-xhdpi", application = Application::class)
class PayScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

    /** One of its own: the app's is made once for all tests, in a folder that goes with the first of them. */
    private val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { File(context.filesDir, "test.preferences_pb") })
    private val payments = PaymentsRepository(db, db.payees(), db.startedPayments(), db.transactions())
    private val analytics = AnalyticsRepository(
        db.transactions(), db.wallets(), db.categoryRules(), db.budgets(), db.loanSettlements(), db.plannedPayments(), settings, scope,
    )
    private val budgets = BudgetWatcher(context, analytics, settings, scope)
    private val ingestor = MessageIngestor(
        db, ParserEngine.default(), settings, db.wallets(), db.transactions(), db.reviewItems(), budgets, payments,
    ) { error("The widget has no part in this") }

    /** A phone that opens codes in its dialer until calls are allowed. */
    private class Phone : CodeOpener {
        var callsAllowed = false
        val codes = mutableListOf<String>()
        val copied = mutableListOf<String>()
        override val missingPermissions: List<String> get() = if (callsAllowed) emptyList() else listOf(CALL_PHONE)
        override val sim = Sim.FINE

        override fun open(code: String): Opened {
            codes += code
            return if (callsAllowed) Opened.DIALLED else Opened.IN_DIALER
        }

        override fun copy(digits: String, hidden: Boolean) {
            copied += if (hidden) "$digits, hidden" else digits
        }
    }

    private val phone = Phone()
    private val sms = object : SmsFeature {
        override val available = true
        override val permissions = emptyList<String>()

        override suspend fun importInbox(): IngestSummary = error("Nothing is imported here")
    }
    private var closed = 0
    private var transaction: Long? = null

    @After
    fun close() {
        scope.cancel()
        db.close()
    }

    private var viewModel by mutableStateOf<PayViewModel?>(null)

    /** Opens the pay screen, once more if it was open before. */
    private fun show(vararg arguments: Pair<String, Any?>) {
        val first = viewModel == null
        viewModel = PayViewModel(
            SavedStateHandle(mapOf(*arguments)), analytics, LedgerRepository(db.wallets(), db.transactions(), ingestor, budgets), payments, settings, phone, sms,
        )
        if (first) {
            compose.setContent {
                key(viewModel) {
                    MyFinanceTheme { PayScreen(onBack = { closed++ }, onOpenTransaction = { transaction = it }, onOpenSettings = {}, viewModel = viewModel!!) }
                }
            }
        }
        waitFor("How much, in RWF", description = true)
    }

    /** As someone who allowed calls and paid by MTN's menu before: MTN's window opens straight away. */
    private fun knowsTheWay() {
        phone.callsAllowed = true
        runBlocking { settings.setMenuExplained() }
    }

    private fun fillIn(kind: String, digits: String, amount: String) {
        show("kind" to kind)
        type(if (kind == "SHOP") "MoMoPay code or name" else "Number or name", digits)
        typeAmount(amount)
    }

    private fun sent(amount: Int) = receive {
        "*165*S*$amount RWF transferred to Aline Uwase (250780000001) at $it .Fee: 20RWF. Balance: 7400RWF.Dial *182*1*3# and send money abroad *EN#"
    }

    private fun way(route: PayRoute) = runBlocking { settings.current() }.codeWay(route)

    private fun waitFor(text: String, description: Boolean = false) = compose.waitUntil(WAIT_MS) {
        if (description) {
            runCatching { compose.onNodeWithContentDescription(text).assertExists() }.isSuccess
        } else {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun type(field: String, text: String) = compose.onNode(hasText(field)).performTextInput(text)

    private fun typeAmount(text: String) = compose.onNodeWithContentDescription("How much, in RWF").performScrollTo().performTextInput(text)

    /** Taps the button once the screen has caught up with what was typed. */
    private fun tapPay(button: String) {
        compose.waitUntil(WAIT_MS) { runCatching { compose.onNodeWithText(button).assertIsEnabled() }.isSuccess }
        compose.onNodeWithText(button).performClick()
    }

    /** MoMo's message, a moment from now. */
    private fun receive(text: (time: String) -> String) {
        val at = OffsetDateTime.now(ZoneOffset.ofHours(2)).plusSeconds(5)
        val outcome = runBlocking {
            ingestor.ingest(RawMessage(SourceChannel.SMS, text(at.format(TIME)), sender = "M-Money", receivedAt = at), checkBudgets = false)
        }
        assertTrue("$outcome", outcome.toString().isNotEmpty())
    }

    @Test
    fun `a first payment to a new number, from what to do in MTN's window to MoMo's message`() {
        show("kind" to "NUMBER")
        compose.onNodeWithText("Pick someone, or type their number").assertIsDisplayed()

        type("Number or name", "0780000001")
        typeAmount("5000")
        waitFor("First time: check the name MTN shows before you type your PIN.")
        compose.onNodeWithText("Next, MTN asks for the number, how much and your PIN. The number gets copied for you to paste.").assertIsDisplayed()
        tapPay("Pay 5,000 RWF")

        waitFor("What to do in MTN's window")
        compose.onNodeWithText("Paste the number").assertIsDisplayed()
        compose.onNodeWithText("Android asks something first").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("Pay 5,000 RWF")
        assertEquals("nothing opens before you say so", emptyList<String>(), phone.codes)
        assertEquals("and nothing is waited for", null, runBlocking { db.startedPayments().byId(1) })

        tapPay("Pay 5,000 RWF")
        waitFor("What to do in MTN's window")
        compose.onNodeWithText("Open MTN's window").performClick()
        val asked = shadowOf(compose.activity).lastRequestedPermission
        assertEquals(listOf(CALL_PHONE), asked.requestedPermissions.toList())
        assertEquals(emptyList<String>(), phone.codes)
        compose.runOnUiThread {
            compose.activity.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED))
        }
        waitFor("Tap call in your dialer")
        assertEquals("MTN's own menu, whatever you answer", listOf("*182*1*1#"), phone.codes)
        assertEquals(listOf("0780000001"), phone.copied)
        assertTrue("explained once", runBlocking { settings.current() }.let { it.phoneExplained && it.menuExplained })

        receive { "*165*S*5000 RWF transferred to Aline U. (2507XXXXXXXX) at $it .Fee: 100RWF. Balance: 7400RWF.Dial *182*1*3# and send money abroad *EN#" }
        waitFor("Paid")
        compose.onNodeWithText("7,400 RWF").assertIsDisplayed()
        compose.onNodeWithText("to Aline U.").assertIsDisplayed()
        compose.onNodeWithText("Open the payment").performClick()
        assertEquals(runBlocking { analytics.snapshot() }.rows.single().id, transaction)
        compose.onNodeWithText("Done").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `goes straight to MTN's window once there is nothing new to read`() {
        phone.callsAllowed = true
        fillIn("NUMBER", "0780000001", "1000")
        tapPay("Pay 1,000 RWF")
        waitFor("What to do in MTN's window")
        compose.onNodeWithText("Android asks something first").assertDoesNotExist()
        compose.onNodeWithText("Open MTN's window").performClick()
        waitFor("Finish in MTN's window")

        compose.onNodeWithText("I didn't pay").performClick()
        tapPay("Pay 1,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals(List(2) { "*182*1*1#" }, phone.codes)

        compose.onNodeWithText("Open the menu again").performClick()
        compose.waitUntil(WAIT_MS) {
            compose.waitForIdle()
            phone.codes.size == 3
        }
        assertEquals("something else may have been copied since", List(3) { "0780000001" }, phone.copied)
    }

    @Test
    fun `an amount can be tapped and then typed on`() {
        show("kind" to "NUMBER")
        type("Number or name", "0780000001")
        waitFor("5,000")
        compose.onNodeWithText("5,000").performScrollTo().performClick()
        waitFor("Pay 5,000 RWF")
        typeAmount("0")
        waitFor("Pay 50,000 RWF")
    }

    @Test
    fun `not paying goes back to what you filled in`() {
        knowsTheWay()
        fillIn("NUMBER", "0730000001", "20000")
        tapPay("Pay 20,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals("to Airtel by eKash", listOf("*182*1*2#"), phone.codes)

        compose.onNodeWithText("I didn't pay").performClick()
        waitFor("Pay 20,000 RWF")
        compose.onNodeWithText("0730000001").assertExists()
        compose.onNodeWithText("Pay 20,000 RWF").assertIsEnabled()
        assertEquals(PaymentStatus.DROPPED, runBlocking { db.startedPayments().byId(1) }!!.status)
    }

    @Test
    fun `a payment that failed can be tried again`() {
        phone.callsAllowed = true
        fillIn("SHOP", "052341", "1200")
        compose.onNodeWithText("Next, MTN asks how much and for your PIN. This app never sees it.").assertIsDisplayed()
        tapPay("Pay 1,200 RWF")
        waitFor("Finish in MTN's window")
        receive {
            "*143*R*Y'ello, the transaction with amount 1200 RWF for KAMALIZA TRADING with message: failed at $it ." +
                "Please Contact MobileMoney HelpLine for Assistance.Thank you for using MTN MobileMoney.*EN#"
        }
        waitFor("It didn't go through")
        compose.onNodeWithText("Try again").performClick()
        waitFor("Finish in MTN's window")
        assertEquals(List(2) { "*182*8*1*052341#" }, phone.codes)
        assertEquals("nothing to paste", emptyList<String>(), phone.copied)
        assertEquals("the same payment, not a second one", PaymentStatus.WAITING, runBlocking { db.startedPayments().byId(1) }!!.status)
        assertEquals(null, runBlocking { db.startedPayments().byId(2) })
    }

    @Test
    fun `takes less typing once you ask for that, and stays so when it works`() {
        phone.callsAllowed = true
        fillIn("SHOP", "052341", "1200")
        tapPay("Pay 1,200 RWF")
        waitFor("Finish in MTN's window")
        shopPaid(1_200)
        waitFor("Type less next time?")
        compose.onNodeWithText("Try it next time").performScrollTo().performClick()
        waitFor("The next time, MTN only asks for your PIN.")

        for (amount in listOf(1_300, 1_400)) {
            fillIn("SHOP", "052341", "$amount")
            waitFor("Next, MTN asks for your PIN. This app never sees it.")
            tapPay("Pay ${"%,d".format(amount)} RWF")
            waitFor("Finish in MTN's window")
            shopPaid(amount)
            waitFor("Paid")
            compose.onNodeWithText("Type less next time?").assertDoesNotExist()
        }
        assertEquals(listOf("*182*8*1*052341#", "*182*8*1*052341*1300#", "*182*8*1*052341*1400#"), phone.codes)
        assertEquals(CodeWay(FilledIn.ALL, FilledIn.ALL), way(PayRoute.MOMO_PAY).tried(wentThrough = true))
    }

    @Test
    fun `stays with the way it works when you say so`() {
        knowsTheWay()
        fillIn("NUMBER", "0780000001", "1000")
        tapPay("Pay 1,000 RWF")
        waitFor("Finish in MTN's window")
        sent(1_000)
        waitFor("Type less next time?")
        compose.onNodeWithText("Keep it like this").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { compose.onAllNodesWithText("Type less next time?").fetchSemanticsNodes().isEmpty() }

        fillIn("NUMBER", "0780000001", "2000")
        tapPay("Pay 2,000 RWF")
        waitFor("Finish in MTN's window")
        sent(2_000)
        waitFor("Paid")
        compose.onNodeWithText("Type less next time?").assertDoesNotExist()
        assertEquals(List(2) { "*182*1*1#" }, phone.codes)
    }

    private fun shopPaid(amount: Int) = receive {
        "TxId:3260228${amount}*S*Your payment of $amount RWF to KAMALIZA TRADING 052341 was completed at $it. Balance: 6200 RWF. Fee 0 RWF.*EN#"
    }

    @Test
    fun `goes back to MTN's menu for good when MTN refuses more than that`() {
        knowsTheWay()
        runBlocking { settings.changeCodeWay(PayRoute.MOMO_NUMBER) { it.trying(FilledIn.PAYEE) } }
        fillIn("NUMBER", "0780000001", "1000")
        waitFor("Next, MTN asks how much and for your PIN. This app never sees it.")
        tapPay("Pay 1,000 RWF")
        waitFor("Did MTN refuse it?")
        assertEquals("only what is needed is copied", emptyList<String>(), phone.copied)

        compose.onNodeWithText("Open MTN's menu").performScrollTo().performClick()
        waitFor("Paste the number")
        compose.onNodeWithText("The code: *182*1*1#").assertExists()
        compose.onNodeWithText("Open MTN's menu").assertDoesNotExist()
        assertEquals(listOf("*182*1*1*0780000001#", "*182*1*1#"), phone.codes)
        assertEquals(listOf("0780000001"), phone.copied)

        sent(1_000)
        waitFor("Paid")
        compose.onNodeWithText("Type less next time?").assertDoesNotExist()
        assertEquals("one payment, however often it was opened", null, runBlocking { db.startedPayments().byId(2) })
        assertEquals(PaymentStatus.PAID, runBlocking { db.startedPayments().byId(1) }!!.status)
        assertEquals("not offered again", CodeWay(FilledIn.NOTHING, FilledIn.NOTHING), way(PayRoute.MOMO_NUMBER))
    }

    /** You see MTN refuse it and just start over, which tells the app nothing. */
    @Test
    fun `never lets MTN refuse the same thing twice`() {
        knowsTheWay()
        runBlocking { settings.changeCodeWay(PayRoute.MOMO_NUMBER) { it.trying(FilledIn.PAYEE) } }
        fillIn("NUMBER", "0780000001", "1000")
        tapPay("Pay 1,000 RWF")
        waitFor("Did MTN refuse it?")
        compose.onNodeWithText("I didn't pay").performClick()
        waitFor("Next, MTN asks for the number, how much and your PIN. The number gets copied for you to paste.")
        tapPay("Pay 1,000 RWF")
        waitFor("Paste the number")
        assertEquals(listOf("*182*1*1*0780000001#", "*182*1*1#"), phone.codes)

        runBlocking { settings.changeCodeWay(PayRoute.MOMO_NUMBER) { it.trying(FilledIn.PAYEE) } }
        fillIn("NUMBER", "0780000001", "2000")
        tapPay("Pay 2,000 RWF")
        waitFor("Did MTN refuse it?")
        fillIn("NUMBER", "0780000001", "3000")
        waitFor("Next, MTN asks for the number, how much and your PIN. The number gets copied for you to paste.")
    }

    @Test
    fun `another amount typed in MTN's window is the one that counts`() {
        knowsTheWay()
        fillIn("NUMBER", "0780000001", "1000")
        tapPay("Pay 1,000 RWF")
        waitFor("Finish in MTN's window")
        sent(10_000)
        waitFor("Paid")
        waitFor("10,000 RWF")
        compose.onNodeWithText("You filled in").assertIsDisplayed()
        compose.onNodeWithText("1,000 RWF").assertIsDisplayed()
    }

    @Test
    fun `money to your own account is moved, not spent`() {
        knowsTheWay()
        show("kind" to "BANK")
        waitFor("Account number")
        compose.onNodeWithText("Save account").assertIsNotEnabled()
        type("Account number", "2000 0000 123")
        compose.onNodeWithText("Save account").performClick()
        waitFor("•••• 123")
        typeAmount("50000")
        compose.onNodeWithText("Fee").assertExists()
        tapPay("Move 50,000 RWF")
        waitFor("Paste your account number")
        assertEquals(listOf("*182*1*2#"), phone.codes)
        assertEquals(listOf("20000000123, hidden"), phone.copied)

        receive {
            "TransactionId: 32602282631 Your payment of 50000 RWF to JEAN MUGISHA at IMBANK with token and ET Id: SUCCESSFUL at " +
                "${it.replace(' ', 'T')}.415+02:00.Fee: 20 RWF. Balance 10585 RWF."
        }
        waitFor("Moved")
        compose.onNodeWithText("Not counted, it's your own money").assertIsDisplayed()
        assertEquals(Categories.TRANSFERS, runBlocking { analytics.snapshot() }.rows.single().categorized.category)
    }

    @Test
    fun `pays someone again with their number and the amount filled in`() {
        knowsTheWay()
        receive { "*165*S*7500 RWF transferred to ALINE UWASE (250780000001) at $it .Fee: 100RWF. Balance: 90000RWF.Dial *182*1*3# and send money abroad *EN#" }
        show("kind" to "NUMBER", "tx" to runBlocking { analytics.snapshot() }.rows.single().id)
        waitFor("Pay 7,500 RWF")
        compose.onNodeWithText("Aline Uwase").assertIsDisplayed()
        waitFor("MTN should show the name Aline Uwase.")
        compose.onNode(hasText("You already paid Aline Uwase this amount", substring = true)).assertIsDisplayed()
        tapPay("Pay 7,500 RWF")
        waitFor("Finish in MTN's window")
        assertEquals("*182*1*1#" to "0780000001", phone.codes.single() to phone.copied.single())
    }

    private companion object {
        const val WAIT_MS = 10_000L
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }
}
