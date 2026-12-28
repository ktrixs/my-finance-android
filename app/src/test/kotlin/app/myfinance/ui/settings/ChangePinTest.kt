package app.myfinance.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.viewModelScope
import app.myfinance.data.TestLedger
import app.myfinance.data.security.SecretStore
import app.myfinance.ingest.binance.BinanceConnection
import app.myfinance.ingest.binance.BinanceScheduler
import app.myfinance.ingest.imap.GmailConnection
import app.myfinance.ingest.imap.GmailSync
import app.myfinance.ingest.imap.GmailWatch
import app.myfinance.ingest.imap.ImapAlertClient
import app.myfinance.ingest.imap.SyncScheduler
import app.myfinance.lock.AppLock
import app.myfinance.lock.AppPin
import app.myfinance.sms.StandInSms
import app.myfinance.ui.theme.MyFinanceTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Another PIN, on the real page of Settings and on a phone as slow as the test wants it: what is said about it has to be so. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h900dp-mdpi", application = Application::class)
class ChangePinTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = RuntimeEnvironment.getApplication()
    private val app = TestLedger(context.filesDir)

    /** Until it is opened, the phone is still working on the new PIN. */
    private val worked = CountDownLatch(1)
    private var working by mutableStateOf(false)
    private val appPin = AppPin(
        app.settings, app.scope,
        hash = {
            working = true
            worked.await(10, TimeUnit.SECONDS)
            it
        },
        verify = String::equals,
    )
    private val viewModel by lazy {
        val secrets = SecretStore(context)
        val gmail = ImapAlertClient()
        val scheduler = SyncScheduler(context)
        val watch = GmailWatch(app.settings, { null }, GmailSync(app.settings, gmail, app.ingestor), app.cardEmails, flowOf(null), {}, GmailWatch.Pace())
        SettingsViewModel(
            app.settings, app.ledger,
            GmailConnection(gmail, app.settings, secrets, scheduler, watch),
            BinanceConnection({ _, _ -> error("Binance isn't asked here") }, app.settings, secrets, BinanceScheduler(context), app.ledger),
            AppLock(), app.db.reviewItems(), app.db.transactions(), app.analytics, StandInSms(available = false), appPin,
        )
    }
    private var open by mutableStateOf(true)

    @Before
    fun show() {
        runBlocking { app.settings.setPinHash(OLD, OLD.length) }
        compose.setContent { MyFinanceTheme { if (open) SettingsScreen(SettingsActions(), viewModel) {} } }
        waitFor("Change PIN")
    }

    @After
    fun close() {
        worked.countDown()
        leave()
        app.close()
    }

    /** As when the page is closed for good: whatever it was doing itself ends with it. */
    private fun leave() {
        open = false
        val page = viewModel.viewModelScope.coroutineContext.job
        page.cancel()
        compose.waitUntil(WAIT_MS) {
            compose.waitForIdle()
            page.isCompleted
        }
    }

    private fun waitFor(text: String) = compose.waitUntil(WAIT_MS) { isThere(text) }

    private fun isThere(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun key(digit: Char) = compose.onNode(hasText(digit.toString()) and hasClickAction())

    /** The PIN there is and then [new], twice, up to its last digit. */
    private fun choose(new: String) {
        compose.onNodeWithText("Change PIN").performScrollTo().performClick()
        waitFor("Your PIN now")
        OLD.forEach { key(it).performClick() }
        waitFor("A new PIN")
        new.forEach { key(it).performClick() }
        compose.onNodeWithText("Next").performClick()
        waitFor("The new PIN again")
        new.forEach { key(it).performClick() }
        compose.waitUntil(WAIT_MS) { working }
        assertEquals(OLD, app.settings.now().pinHash)
    }

    private fun app.myfinance.data.settings.SettingsRepository.now() = runBlocking { current() }

    @Test
    fun `it is changed once the new one opens the app, and only then the page says so`() {
        choose("573046")
        compose.waitForIdle()
        compose.onNodeWithText("The new PIN again").assertIsDisplayed()
        compose.onNodeWithText(CHANGED).assertDoesNotExist()
        key('7').assertIsNotEnabled()

        worked.countDown()
        waitFor(CHANGED)
        assertEquals("573046" to 6, app.settings.now().run { pinHash to pinLength })
        compose.waitUntil(WAIT_MS) { !isThere("The new PIN again") }
    }

    @Test
    fun `whoever leaves Settings with the last digit has the new one all the same`() {
        choose("5730")
        leave()
        worked.countDown()
        compose.waitUntil(WAIT_MS) { app.settings.now().pinHash == "5730" }
    }

    private companion object {
        const val OLD = "4821"
        const val CHANGED = "Changed. The app asks for the new one from now on."
        const val WAIT_MS = 10_000L
    }
}
