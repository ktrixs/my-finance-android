package app.myfinance.lock

import android.app.Application
import android.os.Looper
import app.myfinance.data.TestLedger
import app.myfinance.ui.lock.LockUiState
import app.myfinance.ui.lock.LockViewModel
import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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
        LockViewModel(app.settings, lock) { pin, stored ->
            checked += pin
            slow[pin]?.await(10, TimeUnit.SECONDS)
            pin == stored
        }
    }

    @After
    fun close() {
        slow.values.forEach(CountDownLatch::countDown)
        app.close()
    }

    private fun setPin(pin: String) = runBlocking { app.settings.setPinHash(pin) }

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
        assertEquals(LockUiState(), page.state.value)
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
}
