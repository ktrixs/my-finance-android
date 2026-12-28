package app.myfinance.data.settings

import android.app.Application
import app.myfinance.data.TestLedger
import app.myfinance.data.backup.BackupSettings
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Light, dark or as the phone is, and what the app opens with: what is kept of the choice. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AppearanceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val ledger by lazy { TestLedger(folder.root) }
    private val settings get() = ledger.settings

    @After
    fun close() = ledger.close()

    @Test
    fun `the app goes by the phone until one is chosen`() = runTest {
        assertEquals(Appearance.PHONE, settings.current().appearance)
        for (chosen in Appearance.entries) {
            settings.setAppearance(chosen)
            assertEquals(chosen, settings.current().appearance)
        }
    }

    @Test
    fun `a name it doesn't know means as the phone is`() {
        assertEquals(Appearance.PHONE, Appearance.of(null))
        assertEquals(Appearance.PHONE, Appearance.of("SEPIA"))
        assertEquals(Appearance.DARK, Appearance.of("DARK"))
    }

    @Test
    fun `a backup brings the choice to a phone where none was made`() = runTest {
        settings.restoreFrom(BackupSettings(appearance = "DARK"))
        assertEquals(Appearance.DARK, settings.current().appearance)
    }

    @Test
    fun `what was chosen on this phone stays`() = runTest {
        settings.setAppearance(Appearance.LIGHT)
        settings.restoreFrom(BackupSettings(appearance = "DARK"))
        assertEquals(Appearance.LIGHT, settings.current().appearance)
    }

    @Test
    fun `an older backup says nothing about it`() = runTest {
        settings.restoreFrom(BackupSettings())
        assertEquals(Appearance.PHONE, settings.current().appearance)
    }

    @Test
    fun `the app opens with its scene until that is switched off`() = runTest {
        assertTrue(settings.current().openingScene)
        settings.setOpeningScene(false)
        assertFalse(settings.current().openingScene)
        settings.setOpeningScene(true)
        assertTrue(settings.current().openingScene)
    }
}
