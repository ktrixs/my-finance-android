package app.myfinance.ui.settings

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import app.myfinance.data.backup.BackupCipher
import app.myfinance.data.backup.BackupJson
import app.myfinance.data.backup.BackupRepository
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.settings.SettingsRepository
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** Backing up and restoring go on when the page that began them is gone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DataJobsTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val settings = SettingsRepository(context)
    private val backups = BackupRepository(context, db, settings)
    private val app = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = DataJobs(backups, app, context)
    private val uri: Uri = Uri.parse("content://files/backup")
    private val password = "correct horse battery"

    /** Settings, opened and left: leaving it clears its view model. */
    private inner class Page {
        private val store = ViewModelStore()
        val model: DataViewModel = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = DataViewModel(backups, jobs, settings) as T
            },
        )[DataViewModel::class.java]

        fun leave() = store.clear()
    }

    /** A file on a slow disk: it takes the first byte only when [go] says so. */
    private class Slow(private val to: ByteArrayOutputStream = ByteArrayOutputStream()) : OutputStream() {
        val reached = CountDownLatch(1)
        val go = CountDownLatch(1)
        val bytes: ByteArray get() = to.toByteArray()

        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            reached.countDown()
            check(go.await(20, TimeUnit.SECONDS))
            to.write(b, off, len)
        }
    }

    private fun end(): DataStatus = runBlocking { withTimeout(20_000) { jobs.status.first { it !is DataStatus.Working } } }

    /** What was said over other pages. */
    private fun told(): String? {
        // It is said on the main thread, a moment after the work has ended.
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowToast.getTextOfLatestToast()?.let { return it }
            Thread.sleep(10)
        }
        return null
    }

    private fun rule(n: Int) = CategoryRuleEntity("n:SHOP $n", "groceries", "Shop $n", 1)

    @After
    fun close() {
        app.cancel()
        db.close()
    }

    @Test
    fun `a backup ends though Settings was left, says so, and is read there later`() = runBlocking {
        db.categoryRules().upsert(rule(1))
        val file = Slow()
        shadowOf(context.contentResolver).registerOutputStream(uri, file)
        val page = Page()
        page.model.setBackupPassword(password.toCharArray())
        page.model.backUpTo(uri)
        assertTrue(file.reached.await(20, TimeUnit.SECONDS))
        page.leave()
        assertTrue("it goes on", jobs.status.value is DataStatus.Working)

        file.go.countDown()
        assertEquals("Backup saved", told())
        val again = Page()
        assertEquals("Backup saved, with 0 transactions, 1 rule and 0 budgets. Keep the file and its password somewhere safe.", (again.model.status.value as DataStatus.Done).text)
        assertTrue(settings.current().lastBackupMs != null)

        // The file is whole.
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(file.bytes))
        assertEquals(listOf(rule(1)), backups.readBackup(uri, password.toCharArray()).rules)

        // Read once is enough.
        again.leave()
        assertEquals(DataStatus.Idle, jobs.status.value)
    }

    @Test
    fun `nothing is said over the page that shows it`() {
        val file = Slow()
        shadowOf(context.contentResolver).registerOutputStream(uri, file)
        val watching = app.launch { jobs.status.collect {} }
        val page = Page()
        page.model.setBackupPassword(password.toCharArray())
        page.model.backUpTo(uri)
        assertTrue(file.reached.await(20, TimeUnit.SECONDS))
        file.go.countDown()
        assertTrue(end() is DataStatus.Done)
        Thread.sleep(100)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(ShadowToast.getTextOfLatestToast())
        watching.cancel()
    }

    @Test
    fun `a failure is said too, in words, also when the memory ran out`() {
        val full = object : OutputStream() {
            override fun write(b: Int) = throw OutOfMemoryError("Failed to allocate a 50331660 byte allocation")
            override fun write(b: ByteArray, off: Int, len: Int) = write(0)
        }
        val before = runBlocking { settings.current().lastBackupMs }
        shadowOf(context.contentResolver).registerOutputStream(uri, full)
        val page = Page()
        page.model.setBackupPassword(password.toCharArray())
        page.model.backUpTo(uri)
        page.leave()
        assertEquals("Your backup wasn't saved. Settings says why.", told())
        assertEquals("Your backup wasn't saved: this phone ran out of memory. Open the app afresh, then try again.", (jobs.status.value as DataStatus.Failed).text)
        assertEquals("no backup to speak of", before, runBlocking { settings.current().lastBackupMs })
    }

    @Test
    fun `a second one waits for the first to end`() {
        val file = Slow()
        shadowOf(context.contentResolver).registerOutputStream(uri, file)
        jobs.backUp(uri, password.toCharArray())
        assertTrue(file.reached.await(20, TimeUnit.SECONDS))
        val second = password.toCharArray()
        jobs.backUp(Uri.parse("content://files/other"), second)
        assertTrue("its password is wiped all the same", second.all { it == ' ' })
        jobs.fail("This phone has no app to choose files with.")
        jobs.seen()
        assertTrue(jobs.status.value is DataStatus.Working)
        file.go.countDown()
        assertTrue(end() is DataStatus.Done)
    }

    @Test
    fun `a restore ends though Settings was left`() = runBlocking {
        val data = backups.collect().copy(rules = (1..300).map(::rule))
        val sealed = BackupCipher.seal(BackupJson.encode(data), password.toCharArray(), iterations = 1_000)
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(sealed))
        val page = Page()
        page.model.pickedBackup(uri)
        page.model.openBackup(password.toCharArray())
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (page.model.restore.value !is RestoreStep.Confirm) Thread.sleep(10)
        }
        page.model.confirmRestore()
        page.leave()
        assertEquals("Backup restored", told())
        assertEquals(300, db.categoryRules().all().size)
    }

    @Test
    fun `closing the question while the file is being opened means no`() {
        val reached = CountDownLatch(1)
        val go = CountDownLatch(1)
        shadowOf(context.contentResolver).registerInputStream(
            uri,
            object : InputStream() {
                override fun read(): Int {
                    reached.countDown()
                    go.await(20, TimeUnit.SECONDS)
                    return -1
                }

                override fun read(b: ByteArray, off: Int, len: Int): Int = read()
            },
        )
        val page = Page()
        page.model.pickedBackup(uri)
        page.model.openBackup(password.toCharArray())
        repeat(100) {
            shadowOf(Looper.getMainLooper()).idle()
            if (reached.count > 0) Thread.sleep(10)
        }
        assertEquals(0, reached.count)
        page.model.cancelRestore()
        go.countDown()
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(RestoreStep.None, page.model.restore.value)
        assertEquals("nothing to say about a file you didn't want opened", DataStatus.Idle, page.model.status.value)
    }

    @Test
    fun `a backup saved over a longer file leaves nothing of it`() = runBlocking {
        val file = File.createTempFile("backup", ".mfbackup", context.cacheDir).apply { writeBytes(ByteArray(200_000) { 7 }) }
        val over = Uri.fromFile(file)
        backups.writeBackup(over, password.toCharArray())
        assertTrue("${file.length()} bytes", file.length() < 2_000)
        assertEquals(0, backups.readBackup(over, password.toCharArray()).transactions.size)
        file.writeBytes(ByteArray(200_000) { 7 })
        backups.exportCsv(over)
        assertEquals(1, file.readLines().size)
    }
}
