package app.myfinance.ui.pay

import android.Manifest.permission.CALL_PHONE
import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.TestLedger
import app.myfinance.data.db.PaymentStatus
import app.myfinance.ingest.IngestSummary
import app.myfinance.insights.Categories
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.pay.CodeOpener
import app.myfinance.pay.CodeWay
import app.myfinance.pay.FilledIn
import app.myfinance.pay.Opened
import app.myfinance.pay.PayRoute
import app.myfinance.pay.Sim
import app.myfinance.pay.SimCard
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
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

    private val app = TestLedger(RuntimeEnvironment.getApplication().filesDir)
    private val db = app.db
    private val settings = app.settings
    private val analytics = app.analytics

    /** A phone that opens codes in its dialer until calls are allowed. It has one SIM card, unless there are [cards]. */
    private class Phone : CodeOpener {
        var callsAllowed = false
        val codes = mutableListOf<String>()

        /** The slot of the SIM card that each of [codes] went out on; null where the phone was left to choose. */
        val slots = mutableListOf<Int?>()
        val copied = mutableListOf<String>()
        override val missingPermissions: List<String> get() = if (callsAllowed) emptyList() else listOf(CALL_PHONE)
        override val sim = Sim.FINE
        override var cards = emptyList<SimCard>()
        override val severalSims: Boolean get() = cards.size > 1

        override fun open(code: String, card: SimCard?): Opened {
            codes += code
            slots += card?.slot
            return if (callsAllowed) Opened.DIALLED else Opened.IN_DIALER
        }

        override fun copy(digits: String, hidden: Boolean) {
            copied += if (hidden) "$digits, hidden" else digits
        }
    }

    private val phone = Phone()

    /** The SIM card MoMo's messages come in on, when the app can see that. */
    private var messagesOn: SimCard? = null
    private val sms = object : SmsFeature {
        override val available = true
        override val permissions = emptyList<String>()

        override val allowed = true

        override suspend fun importInbox(): IngestSummary = error("Nothing is imported here")

        override suspend fun readLatest(): Boolean = error("Nothing is imported here")

        override suspend fun catchUp() = Unit

        override suspend fun momoSim(cards: List<Int>): Int? = messagesOn?.id?.takeIf { it in cards }
    }
    private var closed = 0
    private var transaction: Long? = null

    private var viewModel by mutableStateOf<PayViewModel?>(null)

    /** What each opened page still reads. */
    private val reading = mutableListOf<Job>()

    /** As when the page is closed for good: it reads nothing any more by the time the database goes. */
    @After
    fun close() {
        reading.forEach { it.cancel() }
        compose.waitUntil(WAIT_MS) {
            compose.waitForIdle()
            reading.all { it.isCompleted }
        }
        app.close()
    }

    /** Opens the pay screen, once more if it was open before. */
    private fun show(vararg arguments: Pair<String, Any?>) {
        val first = viewModel == null
        viewModel = PayViewModel(
            SavedStateHandle(mapOf(*arguments)), app.payBook, analytics, app.payments, settings, phone, sms,
        ).also { reading += it.viewModelScope.coroutineContext.job }
        if (first) {
            compose.setContent {
                key(viewModel) {
                    MyFinanceTheme { PayScreen(onBack = { closed++ }, onOpenTransaction = { transaction = it }, onOpenSettings = {}, viewModel = viewModel!!) }
                }
            }
        }
        val bill = Bills.ALL.firstOrNull { it.route.name == arguments.toMap()["kind"] }
        compose.waitUntil(WAIT_MS) { if (bill != null) isThere(hasText(bill.title)) else onTheFirstPage() || isThere(hasContentDescription("Choose someone else")) }
    }

    private fun onTheFirstPage() = isThere(hasText("My bank")) || isThere(ONE_FIELD)

    /** As someone who allowed calls and paid by MTN's menu before: nothing is left to explain. */
    private fun knowsTheWay() {
        phone.callsAllowed = true
        runBlocking { settings.setMenuExplained() }
    }

    /** As after MTN refused more than [works] and took that: numbers are paid that way until you want to type less. */
    private fun works(works: FilledIn, route: PayRoute = PayRoute.MOMO_NUMBER) =
        runBlocking { settings.changeCodeWay(route) { CodeWay(works, FilledIn.ALL) } }

    private fun waitForCodes(count: Int) = compose.waitUntil(WAIT_MS) {
        compose.waitForIdle()
        phone.codes.size == count
    }

    private fun fillIn(route: PayRoute, digits: String, amount: String) {
        show("kind" to route.name)
        type(if (route == PayRoute.MOMO_PAY) "Code or name" else "Number or name", digits)
        goOn()
        typeAmount(amount)
    }

    /** The network or kind of payee chosen along the top. */
    private fun waitForTab(name: String) = compose.waitUntil(WAIT_MS) { isThere(hasText(name) and isSelected()) }

    /** From who gets it to how much. */
    private fun goOn() {
        tap("Next: how much")
        compose.waitUntil(WAIT_MS) { !onTheFirstPage() && isThere(hasContentDescription("How much", substring = true)) }
    }

    private fun sent(amount: Int) = receive {
        "*165*S*$amount RWF transferred to Aline Uwase (250780000001) at $it .Fee: 20RWF. Balance: 7400RWF.Dial *182*1*3# and send money abroad *EN#"
    }

    private fun way(route: PayRoute) = runBlocking { settings.current() }.codeWay(route)

    private fun isThere(what: SemanticsMatcher) = compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String) = compose.waitUntil(WAIT_MS) { isThere(hasText(text)) }

    private fun type(field: String, text: String) = compose.onNode(hasText(field)).performTextInput(text)

    /** On the app's own number keys. */
    private fun typeAmount(digits: String) = digits.forEach { compose.onNodeWithText("$it").performClick() }

    /** Taps the button at the bottom once the screen has caught up with what was typed. */
    private fun tap(button: String) {
        compose.waitUntil(WAIT_MS) { isThere(hasText(button) and isEnabled()) }
        compose.onNodeWithText(button).performClick()
    }

    /** MoMo's message, a moment from now. */
    private fun receive(text: (time: String) -> String) {
        val at = OffsetDateTime.now(ZoneOffset.ofHours(2)).plusSeconds(5)
        val outcome = runBlocking {
            app.ingestor.ingest(RawMessage(SourceChannel.SMS, text(at.format(TIME)), sender = "M-Money", receivedAt = at), checkBudgets = false)
        }
        assertTrue("$outcome", outcome.toString().isNotEmpty())
    }

    @Test
    fun `a first payment to a new number, from what to do in MTN's window to MoMo's message`() {
        show("kind" to "MOMO_NUMBER")
        waitFor("Pick someone, or type a number")
        compose.onNodeWithText("Pick someone, or type a number").assertIsDisplayed().assertIsNotEnabled()

        type("Number or name", "0780000001")
        goOn()
        waitFor("First time: check the name MTN shows before you type your PIN.")
        compose.onNodeWithText("Type how much").assertIsDisplayed().assertIsNotEnabled()
        typeAmount("5000")
        compose.onNodeWithText("Next, MTN asks for your PIN. This app never sees it.").assertIsDisplayed()
        tap("Pay 5,000 RWF")

        waitFor("What to do in MTN's window")
        compose.onNodeWithText("Type your MoMo PIN there").assertIsDisplayed()
        compose.onNodeWithText("Type the amount").assertDoesNotExist()
        compose.onNodeWithText("Android asks something first").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("Pay 5,000 RWF")
        assertEquals("nothing opens before you say so", emptyList<String>(), phone.codes)
        assertEquals("and nothing is waited for", null, runBlocking { db.startedPayments().byId(1) })

        tap("Pay 5,000 RWF")
        waitFor("What to do in MTN's window")
        compose.onNodeWithText("Open MTN's window").performClick()
        val asked = shadowOf(compose.activity).lastRequestedPermission
        assertEquals(listOf(CALL_PHONE), asked.requestedPermissions.toList())
        assertEquals(emptyList<String>(), phone.codes)
        compose.runOnUiThread {
            compose.activity.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED))
        }
        waitFor("Tap call in your dialer")
        assertEquals("all of it, whatever you answer", listOf("*182*1*1*0780000001*5000#"), phone.codes)
        assertEquals("nothing to paste", emptyList<String>(), phone.copied)
        assertTrue("explained once", runBlocking { settings.current() }.phoneExplained)

        receive { "*165*S*5000 RWF transferred to Aline U. (2507XXXXXXXX) at $it .Fee: 100RWF. Balance: 7400RWF.Dial *182*1*3# and send money abroad *EN#" }
        waitFor("Paid")
        compose.onNodeWithText("7,400\u00A0RWF").assertIsDisplayed()
        compose.onNodeWithText("to Aline U.").assertIsDisplayed()
        compose.onNodeWithText("Type less next time?").assertDoesNotExist()
        compose.onNodeWithText("Open the payment").performClick()
        assertEquals(runBlocking { analytics.snapshot() }.rows.single().id, transaction)
        compose.onNodeWithText("Done").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `goes straight to MTN's window when there is nothing to read first`() {
        phone.callsAllowed = true
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "1000")
        repeat(2) {
            tap("Pay 1,000 RWF")
            waitFor("Finish in MTN's window")
            compose.onNodeWithText("I didn't pay").performClick()
        }
        tap("Pay 1,000 RWF")
        waitFor("Open the code again")
        compose.onNodeWithText("Open the code again").performClick()
        waitForCodes(4)
        assertEquals(List(4) { "*182*1*1*0780000001*1000#" }, phone.codes)
        assertEquals("one SIM card, nothing to choose", List(4) { null }, phone.slots)
    }

    @Test
    fun `an amount can be tapped and then typed on`() {
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "")
        compose.onNodeWithText("5,000").performClick()
        waitFor("Pay 5,000 RWF")
        typeAmount("0")
        waitFor("Pay 50,000 RWF")
        compose.onNodeWithContentDescription("Three noughts").performClick()
        waitFor("At most 10,000,000 RWF at a time")
        compose.onNodeWithContentDescription("How much: 50,000,000 RWF").assertExists()

        repeat(4) { compose.onNodeWithContentDescription("Delete last digit").performClick() }
        waitFor("Pay 5,000 RWF")
        compose.onNodeWithContentDescription("Delete last digit").performTouchInput { longClick() }
        waitFor("Type how much")
        compose.onNodeWithContentDescription("How much, in RWF").assertExists()
    }

    /** What a mistake costs: one step back, and the amount is still there. */
    @Test
    fun `back from how much is back to who, and the amount waits for whoever it is`() {
        knowsTheWay()
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "5000")
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("Next: how much")
        compose.onNodeWithContentDescription("Number or name").assertTextContains("0780000001")
        assertEquals("still open", 0, closed)
        compose.onNodeWithContentDescription("Number or name").performTextReplacement("0780000002")
        waitFor("0780 000 002")
        goOn()
        waitFor("Pay 5,000 RWF")

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("Next: how much")
        assertEquals("the phone's own back does the same", 0, closed)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals("from the first page it closes", 1, closed)
    }

    @Test
    fun `not paying goes back to what you filled in`() {
        knowsTheWay()
        show("kind" to "MOMO_NUMBER")
        type("Number or name", "0730000001")
        waitFor("This number starts like an Airtel number, so it goes by eKash.")
        waitForTab("Airtel")
        goOn()
        typeAmount("20000")
        tap("Pay 20,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals("to Airtel by eKash", listOf("*182*1*2*0730000001*20000#"), phone.codes)

        compose.onNodeWithText("I didn't pay").performClick()
        waitFor("Pay 20,000 RWF")
        compose.onNodeWithText("0730 000 001").assertExists()
        compose.onNodeWithText("Pay 20,000 RWF").assertIsEnabled()
        assertEquals(PaymentStatus.DROPPED, runBlocking { db.startedPayments().byId(1) }!!.status)
    }

    @Test
    fun `an Airtel number has its own page, and whoever got the money is on it the next time`() {
        knowsTheWay()
        show("kind" to "EKASH_NUMBER")
        waitFor("By eKash, from your MoMo to their Airtel Money.")
        waitFor("Pick someone, or type a number")
        fillIn(PayRoute.EKASH_NUMBER, "0730000001", "2000")
        waitFor("Fee")
        compose.onNodeWithText("About 20 RWF").assertExists()
        tap("Pay 2,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals(listOf("*182*1*2*0730000001*2000#"), phone.codes)
        receive {
            "TransactionId: 32602282631 Your payment of 2000 RWF to SANDRINE UWERA at Airtel with token and ET Id: SUCCESSFUL at " +
                "${it.replace(' ', 'T')}.415+02:00.Fee: 20 RWF. Balance 10585 RWF."
        }
        waitFor("Paid")
        compose.onNodeWithText("to Sandrine Uwera").assertIsDisplayed()

        show("kind" to "MOMO_NUMBER")
        waitFor("Type a number, or pick someone from your contacts. People you paid before show up here.")
        compose.onNodeWithText("Airtel").performClick()
        waitFor("Sandrine Uwera")
        compose.onNodeWithText("Sandrine Uwera").performClick()
        waitFor("MTN should show the name Sandrine Uwera.")
        typeAmount("3000")
        tap("Pay 3,000 RWF")
        waitForCodes(2)
        assertEquals("*182*1*2*0730000001*3000#", phone.codes.last())
    }

    @Test
    fun `a number on the other network than it starts like is paid where you say`() {
        knowsTheWay()
        show("kind" to "EKASH_NUMBER")
        type("Number or name", "0780000001")
        waitFor("This number starts like an MTN number, so it goes by MoMo.")
        compose.onNodeWithText("It's on Airtel Money").performClick()
        waitFor("This number starts like an MTN number. Is it really on Airtel Money?")
        compose.onNodeWithText("0780000001").assertExists()
        goOn()
        compose.onNodeWithText("This number starts like an MTN number. Is it really on Airtel Money?").assertIsDisplayed()
        typeAmount("2000")
        tap("Pay 2,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals(listOf("*182*1*2*0780000001*2000#"), phone.codes)
    }

    @Test
    fun `a page that an older version left open still opens on its kind of payee`() {
        show("kind" to "SHOP")
        compose.onNodeWithText("Code or name").assertExists()
        show("kind" to "BANK")
        waitFor("Account number")
        show("kind" to "NUMBER")
        waitForTab("MTN")
    }

    @Test
    fun `a payment that failed can be tried again`() {
        phone.callsAllowed = true
        fillIn(PayRoute.MOMO_PAY, "052341", "1200")
        tap("Pay 1,200 RWF")
        waitFor("Finish in MTN's window")
        receive {
            "*143*R*Y'ello, the transaction with amount 1200 RWF for KAMALIZA TRADING with message: failed at $it ." +
                "Please Contact MobileMoney HelpLine for Assistance.Thank you for using MTN MobileMoney.*EN#"
        }
        waitFor("It didn't go through")
        compose.onNodeWithText("Try again").performClick()
        waitFor("Finish in MTN's window")
        assertEquals(List(2) { "*182*8*1*052341*1200#" }, phone.codes)
        assertEquals("the same payment, not a second one", PaymentStatus.WAITING, runBlocking { db.startedPayments().byId(1) }!!.status)
        assertEquals(null, runBlocking { db.startedPayments().byId(2) })
    }

    /** Whatever the reason: this app never learns it, so that is for you to say. */
    @Test
    fun `lets MTN ask how much when it refuses the whole code of a shop, and then offers less to type again`() {
        phone.callsAllowed = true
        fillIn(PayRoute.MOMO_PAY, "052341", "1200")
        tap("Pay 1,200 RWF")
        waitFor("Did MTN refuse it?")
        compose.onNodeWithText("Open it without the amount").performScrollTo().performClick()
        waitFor("Type the amount")
        shopPaid(1_200)
        waitFor("Type less next time?")
        compose.onNodeWithText("Try it next time").performScrollTo().performClick()
        waitFor("The next time, MTN only asks for your PIN.")

        for (amount in listOf(1_300, 1_400)) {
            fillIn(PayRoute.MOMO_PAY, "052341", "$amount")
            waitFor("Next, MTN asks for your PIN. This app never sees it.")
            tap("Pay ${"%,d".format(amount)} RWF")
            waitFor("Finish in MTN's window")
            shopPaid(amount)
            waitFor("Paid")
            compose.onNodeWithText("Type less next time?").assertDoesNotExist()
        }
        assertEquals(
            listOf("*182*8*1*052341*1200#", "*182*8*1*052341#", "*182*8*1*052341*1300#", "*182*8*1*052341*1400#"),
            phone.codes,
        )
        assertEquals(CodeWay(FilledIn.ALL, FilledIn.ALL), way(PayRoute.MOMO_PAY))
    }

    @Test
    fun `stays with the way it works when you say so`() {
        knowsTheWay()
        works(FilledIn.KIND)
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "1000")
        tap("Pay 1,000 RWF")
        waitFor("Finish in MTN's window")
        sent(1_000)
        waitFor("Type less next time?")
        compose.onNodeWithText("Keep it like this").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { compose.onAllNodesWithText("Type less next time?").fetchSemanticsNodes().isEmpty() }

        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "2000")
        tap("Pay 2,000 RWF")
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
    fun `goes down to MTN's whole menu when MTN refuses more than that`() {
        knowsTheWay()
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "1000")
        tap("Pay 1,000 RWF")
        waitFor("Did MTN refuse it?")
        assertEquals("only what is needed is copied", emptyList<String>(), phone.copied)

        compose.onNodeWithText("Open MTN's menu").performScrollTo().performClick()
        waitFor("Paste the number")
        compose.onNodeWithText("The code: *182*1*1#").assertExists()
        compose.onNodeWithText("Choose Send money").assertDoesNotExist()
        compose.onNodeWithText("Open MTN's whole menu").performScrollTo().performClick()
        waitFor("Choose Send money")
        compose.onNodeWithText("Then to another MTN number.").assertExists()
        compose.onNodeWithText("Open the menu again").assertExists()
        compose.onNodeWithText("MTN may have trouble right now, or can't pay this number. Try later, or call MTN on 100.").assertExists()
        assertEquals(listOf("*182*1*1*0780000001*1000#", "*182*1*1#", "*182#"), phone.codes)
        assertEquals("something else may have been copied since", List(2) { "0780000001" }, phone.copied)

        sent(1_000)
        waitFor("Type less next time?")
        assertEquals("one payment, however often it was opened", null, runBlocking { db.startedPayments().byId(2) })
        assertEquals(PaymentStatus.PAID, runBlocking { db.startedPayments().byId(1) }!!.status)
        assertEquals("the next one goes that way too", FilledIn.NOTHING, way(PayRoute.MOMO_NUMBER).filledIn)
        assertEquals("the others don't", CodeWay.start(PayRoute.EKASH_NUMBER), way(PayRoute.EKASH_NUMBER))
    }

    /** You see MTN refuse it and just start over, which tells the app nothing. */
    @Test
    fun `never lets MTN refuse the same try twice`() {
        knowsTheWay()
        works(FilledIn.KIND)
        fun trying() = runBlocking { settings.changeCodeWay(PayRoute.MOMO_NUMBER) { it.trying() } }
        val byMenu = "Next, MTN asks for the number, how much and your PIN. The number gets copied for you to paste."
        trying()
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "1000")
        waitFor("Next, MTN asks for your PIN. This app never sees it.")
        tap("Pay 1,000 RWF")
        waitFor("Did MTN refuse it?")
        compose.onNodeWithText("I didn't pay").performClick()
        waitFor(byMenu)
        tap("Pay 1,000 RWF")
        waitFor("Paste the number")
        assertEquals(listOf("*182*1*1*0780000001*1000#", "*182*1*1#"), phone.codes)

        trying()
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "2000")
        tap("Pay 2,000 RWF")
        waitFor("Did MTN refuse it?")
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "3000")
        waitFor(byMenu)
    }

    @Test
    fun `asks which SIM card MoMo is on when only you know, and remembers it`() {
        phone.callsAllowed = true
        phone.cards = listOf(work, private)
        show("kind" to "MOMO_NUMBER")
        type("Number or name", "0780000001")
        waitFor("Which SIM is your MoMo on?")
        compose.onNodeWithText("Choose the SIM your MoMo is on").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("SIM 2, MTN Rwandacell").performClick()
        goOn()
        waitFor("SIM 2, MTN Rwandacell")
        typeAmount("1000")
        tap("Pay 1,000 RWF")
        waitFor("The code: *182*1*1*0780000001*1000#\nDialled on SIM 2, MTN Rwandacell")

        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "2000")
        waitFor("SIM 2, MTN Rwandacell")
        compose.onNodeWithText("Which SIM is your MoMo on?").assertDoesNotExist()
        tap("Pay 2,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals(listOf(2, 2), phone.slots)
    }

    @Test
    fun `pays from the SIM card that MoMo's messages come in on, unless you say otherwise`() {
        phone.callsAllowed = true
        phone.cards = listOf(work, private)
        messagesOn = private
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "1000")
        waitFor("SIM 2, MTN Rwandacell")
        tap("Pay 1,000 RWF")
        waitFor("Did MTN refuse it?")
        compose.onNodeWithText("Open MTN's menu").assertExists()
        compose.onNodeWithText("Use SIM 1 instead").assertDoesNotExist()
        compose.onNodeWithText("I didn't pay").performClick()

        waitFor("SIM 2, MTN Rwandacell")
        compose.onNodeWithText("SIM 2, MTN Rwandacell").performClick()
        compose.onNodeWithText("MoMo's messages come in here").assertIsDisplayed()
        compose.onNodeWithText("SIM 1, Work").performClick()
        waitFor("SIM 1, Work")
        tap("Pay 1,000 RWF")
        waitFor("Use SIM 2 instead")
        assertEquals(listOf(2, 1), phone.slots)
    }

    /** What happened on the first phone with two of MTN's SIM cards: a payment from the one without MoMo is refused. */
    @Test
    fun `goes on with the other SIM card after a refusal, and stays with it`() {
        phone.callsAllowed = true
        phone.cards = listOf(work, private)
        runBlocking { settings.setMomoSim(work.id) }
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "1000")
        waitFor("SIM 1, Work")
        tap("Pay 1,000 RWF")
        waitFor("MTN says no at once when a SIM has no MoMo. This went out on SIM 1, Work.")
        compose.onNodeWithText("Use SIM 2 instead").performScrollTo().performClick()
        waitFor("The code: *182*1*1*0780000001*1000#\nDialled on SIM 2, MTN Rwandacell")
        compose.onNodeWithText("Use SIM 1 instead").assertDoesNotExist()
        compose.onNodeWithText("Open MTN's menu").assertExists()
        sent(1_000)
        waitFor("Paid")

        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "2000")
        waitFor("SIM 2, MTN Rwandacell")
        tap("Pay 2,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals(listOf(1, 2, 2), phone.slots)
        assertEquals("one payment, on whichever card", 2_000L, runBlocking { db.startedPayments().byId(2) }?.amountMinor)
    }

    @Test
    fun `what MTN refused on one SIM card says nothing about the other`() {
        knowsTheWay()
        phone.cards = listOf(work, private)
        messagesOn = work
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "1000")
        tap("Pay 1,000 RWF")
        waitFor("Did MTN refuse it?")
        compose.onNodeWithText("Open MTN's menu").performScrollTo().performClick()
        waitForCodes(2)
        compose.onNodeWithText("I didn't pay").performClick()
        waitFor("Next, MTN asks for the number, how much and your PIN. The number gets copied for you to paste.")

        messagesOn = private
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "2000")
        waitFor("SIM 2, MTN Rwandacell")
        tap("Pay 2,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals("*182*1*1*0780000001*2000#", phone.codes.last())
        assertEquals(listOf(1, 1, 2), phone.slots)
    }

    private val work = SimCard(id = 3, slot = 1, name = "Work", mtn = true)
    private val private = SimCard(id = 7, slot = 2, name = "MTN Rwandacell", mtn = true)

    @Test
    fun `another amount typed in MTN's window is the one that counts`() {
        knowsTheWay()
        works(FilledIn.KIND)
        fillIn(PayRoute.MOMO_NUMBER, "0780000001", "1000")
        tap("Pay 1,000 RWF")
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
        show("kind" to "EKASH_ACCOUNT")
        waitFor("Account number")
        compose.onNodeWithText("Save account").assertIsNotEnabled()
        type("Account number", "2000 0000 123")
        compose.onNodeWithText("Save account").performClick()
        waitFor("•••• 123")
        typeAmount("50000")
        compose.onNodeWithText("Fee").assertExists()
        tap("Move 50,000 RWF")
        waitFor("Open MTN's menu")
        assertEquals(listOf("*182*1*2*20000000123*50000#"), phone.codes)
        compose.onNodeWithText("Open MTN's menu").performScrollTo().performClick()
        waitFor("Paste your account number")
        assertEquals("*182*1*2#", phone.codes.last())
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
        show("kind" to "MOMO_NUMBER", "tx" to runBlocking { analytics.snapshot() }.rows.single().id)
        waitFor("Pay 7,500 RWF")
        compose.onNodeWithText("Aline Uwase").assertIsDisplayed()
        waitFor("MTN should show the name Aline Uwase.")
        compose.onNode(hasText("You already paid Aline Uwase this amount", substring = true)).assertIsDisplayed()
        tap("Pay 7,500 RWF")
        waitFor("Finish in MTN's window")
        assertEquals("*182*1*1*0780000001*7500#", phone.codes.single())
    }

    @Test
    fun `opens for someone tapped on the Pay tab with only the amount left to type`() {
        knowsTheWay()
        receive { "*165*S*7500 RWF transferred to ALINE UWASE (250780000001) at $it .Fee: 100RWF. Balance: 90000RWF.Dial *182*1*3# and send money abroad *EN#" }
        show("kind" to "MOMO_NUMBER", "to" to "0780000001")
        waitFor("How much?")
        compose.onNodeWithText("Aline Uwase").assertIsDisplayed()
        typeAmount("5000")
        tap("Pay 5,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals("*182*1*1*0780000001*5000#", phone.codes.single())
    }

    /** The page behind the field on the Pay tab. */
    private fun showAnyone() = show("kind" to PayViewModel.ANYONE)

    private fun typeAnyone(text: String) = compose.onNode(ONE_FIELD).performTextReplacement(text)

    private fun paidAline() = receive {
        "*165*S*7500 RWF transferred to ALINE UWASE (250780000001) at $it .Fee: 100RWF. Balance: 90000RWF.Dial *182*1*3# and send money abroad *EN#"
    }

    private fun paidMarket() = receive {
        "TxId:29081636299*S*Your payment of 9,400 RWF to HILLVIEW MARKET 052341 was completed at $it. Balance: 80,600 RWF. Fee 0 RWF.*EN#"
    }

    @Test
    fun `one field takes a name, a number and a shop's code`() {
        knowsTheWay()
        paidAline()
        paidMarket()
        showAnyone()
        waitFor("Choose who gets it")
        waitFor("MTN, 0780 000 001")
        waitFor("Shop, code 052341")

        typeAnyone("0730 000 214")
        waitFor("A new number, on Airtel")
        compose.onNodeWithText("It's on MTN MoMo").assertIsDisplayed()

        typeAnyone("052 346")
        waitFor("A MoMoPay code")
        compose.onNodeWithText("Shop 052346").assertIsDisplayed()

        typeAnyone("ali")
        waitFor("Aline Uwase")
        compose.waitUntil(WAIT_MS) { !isThere(hasText("Hillview Market")) }
        compose.onNodeWithText("Aline Uwase").performClick()
        waitFor("How much?")
        typeAmount("5000")
        tap("Pay 5,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals("*182*1*1*0780000001*5000#", phone.codes.single())
    }

    @Test
    fun `a shop's code typed into the one field is paid by MoMoPay`() {
        knowsTheWay()
        showAnyone()
        typeAnyone("052346")
        goOn()
        typeAmount("3000")
        tap("Pay 3,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals("*182*8*1*052346*3000#", phone.codes.single())
    }

    @Test
    fun `asks which network a number is on only when nothing tells`() {
        knowsTheWay()
        showAnyone()
        typeAnyone("0750000001")
        waitFor("Is this number on MTN or on Airtel?")
        compose.onNodeWithText("Choose MTN or Airtel").assertIsNotEnabled()
        compose.onNodeWithText("Airtel Money").performClick()
        goOn()
        typeAmount("2000")
        tap("Pay 2,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals("*182*1*2*0750000001*2000#", phone.codes.single())
    }

    @Test
    fun `a bill found in the one field opens its page, and back is where it was found`() {
        knowsTheWay()
        showAnyone()
        typeAnyone("cash power")
        waitFor("Electricity")
        compose.onNodeWithText("Bills and top-ups").assertIsDisplayed()
        compose.onNodeWithText("Electricity").performClick()
        waitFor("Meter number")
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("Choose who gets it")
        compose.onNode(ONE_FIELD).assertTextContains("cash power")
        assertEquals("still open", 0, closed)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals("and from there it closes", 1, closed)
    }

    @Test
    fun `someone tapped on the Pay tab gets as much as the last time, unless you type another amount`() {
        knowsTheWay()
        paidAline()
        show("kind" to "MOMO_NUMBER", "to" to "0780000001")
        waitFor("Pay 7,500 RWF")
        typeAmount("6")
        waitFor("Pay 6 RWF")
        typeAmount("000")
        tap("Pay 6,000 RWF")
        waitFor("Finish in MTN's window")
        assertEquals("*182*1*1*0780000001*6000#", phone.codes.single())
    }

    @Test
    fun `back from someone tapped on the Pay tab is back to the tab`() {
        knowsTheWay()
        paidAline()
        show("kind" to "MOMO_NUMBER", "to" to "0780000001")
        waitFor("How much?")
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, closed)
        // Someone else after all: the page to choose them is between the two then.
        compose.onNodeWithText("Aline Uwase").performClick()
        waitFor("Next: how much")
        compose.onNode(ONE_FIELD).assertIsDisplayed()
    }

    @Test
    fun `your contacts open by themselves once when that is what you tapped`() {
        show("kind" to PayViewModel.ANYONE, "contacts" to true)
        val asked = shadowOf(compose.activity).nextStartedActivityForResult?.intent
        assertEquals(Intent.ACTION_PICK, asked?.action)
        assertEquals(false, viewModel!!.opensContacts)
        assertEquals("the keyboard doesn't come up behind them", false, viewModel!!.typesAtOnce)
        compose.waitForIdle()
        assertEquals("and not a second time", null, shadowOf(compose.activity).nextStartedActivityForResult)
    }

    @Test
    fun `fills in no number that is new to the app, whoever asks for it`() {
        receive { "*165*S*7500 RWF transferred to ALINE UWASE (250780000001) at $it .Fee: 100RWF. Balance: 90000RWF.Dial *182*1*3# and send money abroad *EN#" }
        show("kind" to "MOMO_NUMBER", "to" to "0790000009")
        waitFor("Aline Uwase")
        assertEquals("nowhere on the page", emptyList<Any>(), compose.onAllNodes(hasText("0790 000 009", substring = true) or hasText("0790000009", substring = true)).fetchSemanticsNodes())
    }

    private fun billPaid(amount: Int, company: String, token: String = "", message: String = "- -. ") = receive {
        "*162*TxId:29081636205*S*Your payment of $amount RWF to $company with token $token and ET Id: 8813 was completed at $it. " +
            "Fee 0 RWF. Balance: 900 RWF . Message: $message*EN#"
    }

    @Test
    fun `electricity for a meter typed once, up to its token`() {
        knowsTheWay()
        show("kind" to "ELECTRICITY")
        waitFor("Type the meter number")
        compose.onNodeWithText("Type the meter number").assertIsNotEnabled()
        type("Meter number", "12345678901")
        type("What you call it, if you like", "Home")
        tap("Next: how much")
        waitFor("Meter 12345678901")
        compose.onNodeWithText("Home").assertIsDisplayed()
        compose.onNodeWithText("Electricity & water", substring = true).assertExists()
        typeAmount("5000")
        tap("Pay 5,000 RWF")
        waitFor("Check what MTN shows")
        assertEquals(listOf("*720*1*12345678901*5000#"), phone.codes)
        assertEquals("nothing to paste", emptyList<String>(), phone.copied)
        billPaid(5_000, "MTN Cash Power", "12345-67890-11111-22222", "- Electricity units: 27.9kwH.")
        waitFor("Electricity token")
        compose.onNodeWithText("12345-67890-11111-22222").assertIsDisplayed()
        compose.onNodeWithText("27.9 units for Home").assertIsDisplayed()
        compose.onNodeWithText("Copy").performClick()
        compose.waitUntil(WAIT_MS) { isThere(hasText("Copied")) }
        val clip = compose.activity.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals("12345-67890-11111-22222", clip?.getItemAt(0)?.text)
        compose.onNodeWithText("Send").performClick()
        val sent = shadowOf(compose.activity).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        assertEquals("Electricity token: 12345-67890-11111-22222\n27.9 units for Home", sent?.getStringExtra(Intent.EXTRA_TEXT))

        show("kind" to "ELECTRICITY")
        waitFor("Type how much")
        compose.onNodeWithText("Home").assertIsDisplayed()
        compose.onNodeWithContentDescription("Choose another").assertExists().performClick()
        waitFor("Your meters")
        compose.onNodeWithText("Add another meter").performClick()
        waitFor("Type the meter number")
        compose.onNodeWithText("Cancel").performClick()
        waitFor("Next: how much")
        compose.onNodeWithContentDescription("Forget Home").performClick()
        waitFor("The meter number goes from this page. What you paid stays in your lists.")
        compose.onNodeWithText("Forget").performClick()
        waitFor("What you call it, if you like")
        assertEquals(0, runBlocking { app.payments.saved.first() }.size)
    }

    @Test
    fun `goes to MTN's menu for a meter when it refuses the whole code`() {
        knowsTheWay()
        show("kind" to "ELECTRICITY")
        waitFor("Type the meter number")
        type("Meter number", "12345678901")
        tap("Next: how much")
        waitFor("Type how much")
        typeAmount("5000")
        tap("Pay 5,000 RWF")
        waitFor("Did MTN refuse it?")
        compose.onNodeWithText("Open MTN's menu").performScrollTo().performClick()
        waitFor("Paste the meter number")
        assertEquals(listOf("*720*1*12345678901*5000#", "*720*1#"), phone.codes)
        assertEquals(listOf("12345678901"), phone.copied)
        billPaid(5_000, "MTN Cash Power", "12345-67890-11111-22222")
        waitFor("Type less next time?")
        assertEquals(FilledIn.KIND, way(PayRoute.ELECTRICITY).filledIn)
        compose.onNodeWithText("For meter 12345678901").assertExists()
    }

    @Test
    fun `airtime for your own line, and for someone else`() {
        knowsTheWay()
        show("kind" to "AIRTIME")
        waitFor("My own line")
        waitFor("The line your MoMo is on")
        typeAmount("1000")
        tap("Pay 1,000 RWF")
        waitFor("Check what MTN shows")
        assertEquals("*182*2*1*1*1*1000#", phone.codes.single())
        billPaid(1_000, "Airtime")
        waitFor("Paid")
        compose.onNodeWithText("Airtime for your own line").assertIsDisplayed()

        show("kind" to "AIRTIME")
        waitFor("My own line")
        compose.onNodeWithContentDescription("Choose someone else").performClick()
        waitFor("Number or name")
        type("Number or name", "0780000001")
        waitFor("New number")
        goOn()
        typeAmount("500")
        tap("Pay 500 RWF")
        waitForCodes(2)
        assertEquals("*182*2*1*1*2*500*0780000001#", phone.codes.last())
        waitFor("Airtime for 0780 000 001")
    }

    @Test
    fun `a bill that only MTN knows the amount of is one page`() {
        knowsTheWay()
        show("kind" to "IREMBO")
        waitFor("Type the bill number")
        compose.onNodeWithText("None").assertExists()
        type("Bill number", "880000000001")
        tap("Pay this bill")
        waitFor("Finish in MTN's window")
        assertEquals("*182*3*7*880000000001#", phone.codes.single())
        compose.onNodeWithText("Irembo").assertIsDisplayed()
        compose.onNodeWithText("Bill 880000000001").assertIsDisplayed()
        receive {
            "*164*S*Y'ello, A transaction of 1500 RWF by IREMBO Ltd was completed at $it. Balance:900 RWF. Fee 0 RWF. FT Id: 29081636207. ET Id: 880000000001.*EN#"
        }
        waitFor("Paid")
        compose.onNodeWithText("1,500 RWF").assertIsDisplayed()
        assertTrue("nothing was filled in to compare with", compose.onAllNodesWithText("You filled in").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a TV card is there to paste, and MTN's menu opens without one too`() {
        knowsTheWay()
        show("kind" to "TV")
        tap("Open MTN's TV menu")
        waitFor("Choose your TV company")
        waitFor("Type your card number")
        assertEquals("*182*3*1#", phone.codes.single())
        assertEquals(emptyList<String>(), phone.copied)
        assertEquals("nothing to remember", 0, runBlocking { app.payments.saved.first() }.size)
        compose.onNodeWithText("I didn't pay").performClick()
        waitFor("Card number")
        type("Card number", "20000000001")
        tap("Open MTN's TV menu")
        waitFor("Paste your card number")
        assertEquals(listOf("20000000001"), phone.copied)
        assertEquals("20000000001", runBlocking { app.payments.saved.first() }.single().digits)
    }

    private companion object {
        const val WAIT_MS = 10_000L
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        val ONE_FIELD = hasContentDescription("Name, number or shop code")
    }
}
