package app.myfinance.lock

import android.app.Application
import android.os.Looper
import androidx.lifecycle.viewModelScope
import app.myfinance.data.TestLedger
import app.myfinance.ui.lock.LockUiState
import app.myfinance.ui.lock.LockViewModel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** When a PIN is checked, and what it takes to open the app. The hash itself is for [PinHasherTest]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class LockViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }
    private val lock = AppLock()

    /** The PINs that were checked, in that order. */
    private val checked = CopyOnWriteArrayList<String>()

    /** Checks of these PINs take until their latch is opened. */
    private val slow = ConcurrentHashMap<String, CountDownLatch>()
    private val page by lazy {
        val appPin = AppPin(app.settings, app.scope, hash = { it }) { pin, stored ->
            checked += pin
            slow[pin]?.await(10, TimeUnit.SECONDS)
            pin == stored
        }
        LockViewModel(app.settings, lock, appPin)
    }

    @After
    fun close() {
        slow.values.forEach(CountDownLatch::countDown)
        // It may be keeping how long the PIN is, which takes the thread that closing blocks.
        page.viewModelScope.cancel()
        settle()
        app.close()
    }

    /** The page goes on meanwhile: it may be keeping something itself, which takes the main thread. */
    private fun setPin(pin: String, length: Int? = null) {
        val kept = CoroutineScope(Dispatchers.IO).launch { app.settings.setPinHash(pin, length) }
        until { kept.isCompleted && page.state.value.length == length }
    }

    private fun type(pin: String) = pin.forEach(page::onDigit)

    private fun until(what: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!what()) {
            check(System.nanoTime() < end) { "checked $checked, ${page.state.value}" }
            settle()
        }
    }

    private fun settle() {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(5)
    }

    @Test
    fun `a PIN is checked while you reach for the button, and only the button opens the app`() {
        setPin("4821")
        type("482")
        repeat(20) { settle() }
        assertTrue("three digits are no PIN", checked.isEmpty())
        type("1")
        until { checked == listOf("4821") }
        repeat(20) { settle() }
        assertTrue(lock.locked.value)

        page.submit()
        until { !lock.locked.value }
        assertEquals("it was right already", listOf("4821"), checked)
    }

    @Test
    fun `a wrong PIN is told, and counted, only after the button`() {
        setPin("4821")
        type("4822")
        until { checked == listOf("4822") }
        repeat(20) { settle() }
        assertNull(page.state.value.error)
        assertEquals(0, page.state.value.wrong)

        page.submit()
        until { page.state.value.error == "Wrong PIN" }
        assertEquals("" to 1, page.state.value.run { pin to wrong })
        assertTrue(lock.locked.value)

        type("4821")
        page.submit()
        until { !lock.locked.value }
    }

    @Test
    fun `a longer PIN counts with all its digits, and one put right with what is left`() {
        setPin("48213")
        type("48213")
        page.submit()
        until { !lock.locked.value }

        lock.lock()
        setPin("4821")
        type("48215")
        page.onDelete()
        page.submit()
        until { !lock.locked.value }
        assertEquals("4821", checked.last())
    }

    @Test
    fun `a longer PIN doesn't wait for the check of its first digits`() {
        setPin("48213")
        slow["4821"] = CountDownLatch(1)
        type("48213")
        page.submit()
        until { !lock.locked.value }
        assertEquals(1L, slow.getValue("4821").count)
    }

    @Test
    fun `what was typed when you tapped Unlock is what counts`() {
        setPin("4821")
        slow["4821"] = CountDownLatch(1)
        type("4821")
        page.submit()
        assertTrue(page.state.value.checking)
        type("99")
        page.onDelete()
        page.submit()
        assertEquals("4821", page.state.value.pin)
        assertTrue(lock.locked.value)

        slow.getValue("4821").countDown()
        until { !lock.locked.value }
        assertEquals(listOf("4821"), checked)
        until { page.state.value == LockUiState(length = 4) }
    }

    @Test
    fun `the PIN from before you changed it opens nothing`() {
        setPin("4821")
        type("4821")
        page.submit()
        until { !lock.locked.value }

        lock.lock()
        setPin("5555")
        type("4821")
        page.submit()
        until { page.state.value.error == "Wrong PIN" }
        assertTrue(lock.locked.value)
    }


    @Test
    fun `the last digit opens the app once it is known how long the PIN is`() {
        setPin("4821", length = 4)
        type("482")
        repeat(20) { settle() }
        assertTrue("nothing to check yet", checked.isEmpty())
        type("1")
        until { !lock.locked.value }
        assertEquals(listOf("4821"), checked)
    }

    @Test
    fun `the app learns how long a PIN from before is`() {
        setPin("48213")
        type("48213")
        page.submit()
        until { page.state.value.length == 5 }

        lock.lock()
        type("48213")
        until { !lock.locked.value }
    }

    @Test
    fun `a wrong PIN is told with its last digit and no more digits count than it has`() {
        setPin("4821", length = 4)
        slow["4822"] = CountDownLatch(1)
        type("48229")
        assertEquals("4822", page.state.value.pin)
        slow.getValue("4822").countDown()
        until { page.state.value.error == "Wrong PIN" }
        assertEquals("" to 1, page.state.value.run { pin to wrong })
        assertTrue(lock.locked.value)
        type("4821")
        until { !lock.locked.value }
    }

    @Test
    fun `after five wrong ones no digit counts for half a minute`() {
        setPin("4821", length = 4)
        repeat(5) { i ->
            type("1111")
            until { page.state.value.wrong == i + 1 }
        }
        until { page.state.value.pausedSeconds > 0 }
        type("4821")
        assertEquals("", page.state.value.pin)
        shadowOf(Looper.getMainLooper()).idleFor(31, TimeUnit.SECONDS)
        until { page.state.value.pausedSeconds == 0 }
        type("4821")
        until { !lock.locked.value }
    }
}
