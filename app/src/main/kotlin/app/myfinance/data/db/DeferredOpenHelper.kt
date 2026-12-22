package app.myfinance.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper

/**
 * Leaves setting up the encrypted database (its native library, its key from the Android Keystore) until the
 * first read or write, which Room never does on the main thread. Room itself asks for a helper as soon as it is
 * built, while the app is starting and nothing is on screen yet.
 */
class DeferredOpenHelper(
    private val configuration: SupportSQLiteOpenHelper.Configuration,
    private val factory: () -> SupportSQLiteOpenHelper.Factory,
) : SupportSQLiteOpenHelper {
    private var helper: SupportSQLiteOpenHelper? = null
    private var writeAheadLogging = false

    override val databaseName: String? get() = configuration.name

    override val writableDatabase: SupportSQLiteDatabase get() = ready().writableDatabase

    override val readableDatabase: SupportSQLiteDatabase get() = ready().readableDatabase

    @Synchronized
    override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        writeAheadLogging = enabled
        helper?.setWriteAheadLoggingEnabled(enabled)
    }

    @Synchronized
    override fun close() {
        helper?.close()
    }

    @Synchronized
    private fun ready(): SupportSQLiteOpenHelper = helper ?: factory().create(configuration).also {
        it.setWriteAheadLoggingEnabled(writeAheadLogging)
        helper = it
    }
}
