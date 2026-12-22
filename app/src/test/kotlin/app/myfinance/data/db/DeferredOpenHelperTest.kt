package app.myfinance.data.db

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DeferredOpenHelperTest {
    private var made = 0

    private fun helper(): DeferredOpenHelper {
        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) = db.execSQL("CREATE TABLE wallet (name TEXT)")

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(RuntimeEnvironment.getApplication())
            .name("deferred.db").callback(callback).build()
        return DeferredOpenHelper(configuration) {
            made++
            FrameworkSQLiteOpenHelperFactory()
        }
    }

    @Test
    fun `nothing is set up until the database is used, and then once`() {
        val helper = helper()
        assertEquals("deferred.db", helper.databaseName)
        helper.setWriteAheadLoggingEnabled(true)
        assertEquals(0, made)

        helper.writableDatabase.execSQL("INSERT INTO wallet VALUES ('MoMo')")
        helper.readableDatabase.query("SELECT name FROM wallet").use {
            assertTrue(it.moveToFirst())
            assertEquals("MoMo", it.getString(0))
        }
        assertEquals(1, made)
        helper.close()
    }

    @Test
    fun `Room's choice about write-ahead logging is passed on`() {
        val on = helper()
        on.setWriteAheadLoggingEnabled(true)
        assertTrue(on.writableDatabase.isWriteAheadLoggingEnabled)
        on.close()

        val off = helper()
        off.setWriteAheadLoggingEnabled(false)
        assertFalse(off.writableDatabase.isWriteAheadLoggingEnabled)
        off.close()
    }

    @Test
    fun `closing one that was never used sets nothing up`() {
        helper().close()
        assertEquals(0, made)
    }
}
