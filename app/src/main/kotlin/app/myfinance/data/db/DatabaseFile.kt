package app.myfinance.data.db

import android.content.Context
import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.sqlite.db.SupportSQLiteOpenHelper
import app.myfinance.data.security.DatabaseKey
import app.myfinance.data.security.SecretStore
import dagger.hilt.android.qualifiers.ApplicationContext
import net.zetetic.database.DatabaseErrorHandler
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The database on disk: encrypted with SQLCipher, its random key wrapped by the Android Keystore. */
@Singleton
class DatabaseFile @Inject constructor(@ApplicationContext context: Context, private val secrets: SecretStore) {
    private val file: File = context.getDatabasePath(NAME)

    /** Opens it. Loads the native library and reads the key, so not for the main thread. */
    fun opener(): SupportSQLiteOpenHelper.Factory {
        System.loadLibrary("sqlcipher")
        return SupportOpenHelperFactory(DatabaseKey.forOpening(file, secrets))
    }

    /**
     * Makes the next start faster for a database made before v0.4.0; see [DatabaseKey.finish]. If it fails, the
     * passphrase goes on opening the database and the next start tries again.
     */
    fun finishKey() {
        try {
            DatabaseKey.finish(file, secrets, ::opens)
        } catch (e: Exception) {
            Log.w(TAG, "The finished key wasn't saved; keeping the passphrase", e)
        }
    }

    /** Whether [key] opens the database: whether its list of tables can be read. Nothing is written. */
    private fun opens(key: ByteArray): Boolean = try {
        System.loadLibrary("sqlcipher")
        // The handler does nothing, because the default one deletes a database that looks damaged.
        val leaveAlone = DatabaseErrorHandler { _, _ -> }
        SQLiteDatabase.openDatabase(file.path, key, null, SQLiteDatabase.OPEN_READONLY, leaveAlone, null).use { db ->
            db.rawQuery("SELECT count(*) FROM sqlite_master").use { it.moveToFirst() }
        }
    } catch (e: SQLiteException) {
        Log.w(TAG, "The worked-out key doesn't open the database; keeping the passphrase", e)
        false
    }

    companion object {
        const val NAME = "myfinance.db"
        private const val TAG = "DatabaseFile"
    }
}
