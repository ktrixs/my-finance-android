package app.myfinance.lock

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.myfinance.data.settings.SettingsRepository
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The PIN from when it is chosen to when it opens the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AppPinTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings by lazy { SettingsRepository(PreferenceDataStoreFactory.create(scope = app) { folder.root.resolve("settings.preferences_pb") }) }

    @After
    fun close() = app.cancel()

    @Test
    fun `the PIN chosen last is the only one that opens the app`() = runBlocking {
        val pin = AppPin(settings, app)
        assertFalse("there is none yet", pin.isRight("4821"))

        pin.change("4821")
        assertTrue(pin.isRight("4821"))
        assertFalse(pin.isRight("4822"))

        pin.change("573046")
        assertTrue(pin.isRight("573046"))
        assertFalse(pin.isRight("4821"))
        assertEquals(6, settings.current().pinLength)
        assertFalse("only its hash is kept", settings.current().toString().contains("573046"))
    }

    @Test
    fun `what can't be a PIN doesn't become one`() = runBlocking {
        val pin = AppPin(settings, app)
        pin.change("482")
        pin.change("482a")
        pin.change("123456789")
        assertNull(settings.current().pinHash)
    }

    @Test
    fun `a PIN is kept even when the page it was chosen on is gone before that`() = runBlocking {
        val began = CompletableDeferred<Unit>()
        val slowPhone = CountDownLatch(1)
        val hash = { pin: String ->
            began.complete(Unit)
            slowPhone.await(10, TimeUnit.SECONDS)
            "hash of $pin"
        }
        val pin = AppPin(settings, app, hash) { pin, stored -> stored == "hash of $pin" }
        val page = launch(Dispatchers.Default) { pin.change("4821") }
        began.await()
        page.cancelAndJoin()
        assertNull(settings.current().pinHash)

        slowPhone.countDown()
        withTimeout(10.seconds) { settings.settings.first { it.pinHash != null } }
        assertTrue(pin.isRight("4821"))
    }
}
