package app.myfinance.ui.settings

import android.content.Context
import android.net.Uri
import android.widget.Toast
import app.myfinance.data.backup.BackupData
import app.myfinance.data.backup.BackupRepository
import app.myfinance.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.NumberFormat
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a backup, restore or export is doing, for the Your data card. */
sealed interface DataStatus {
    data object Idle : DataStatus

    data class Working(val text: String) : DataStatus

    data class Done(val text: String) : DataStatus

    data class Failed(val text: String) : DataStatus
}

/**
 * Backing up, restoring and exporting, outside the page that asks for it: each goes on to its end when you leave Settings, and
 * how it went waits there for you. Only one runs at a time.
 */
@Singleton
class DataJobs @Inject constructor(
    private val backups: BackupRepository,
    @ApplicationScope private val scope: CoroutineScope,
    @ApplicationContext private val context: Context,
) {
    private val _status = MutableStateFlow<DataStatus>(DataStatus.Idle)
    val status: StateFlow<DataStatus> = _status.asStateFlow()

    /** Saves a backup locked with [password] at [uri]. The password is wiped once the file is written. */
    fun backUp(uri: Uri, password: CharArray) = start(
        working = "Locking and saving your backup…",
        done = "Backup saved",
        failed = "Your backup wasn't saved",
        because = { it.message ?: "Couldn't save the backup." },
        last = { password.fill(' ') },
    ) {
        val saved = backups.writeBackup(uri, password)
        "Backup saved, with ${count(saved.activeTransactions, "transaction")}, ${count(saved.rules.size, "rule")} " +
            "and ${count(saved.budgets.size, "budget")}. Keep the file and its password somewhere safe."
    }

    fun restore(data: BackupData) = start(
        working = "Restoring your backup…",
        done = "Backup restored",
        failed = "Your backup wasn't restored",
        because = { "Couldn't restore the backup. Nothing was changed." },
    ) {
        val result = backups.restore(data)
        when {
            result.added == 0 && result.updated == 0 -> "Backup restored. This phone already had everything in it."
            result.updated == 0 -> "Backup restored: ${count(result.added, "transaction")} added."
            else -> "Backup restored: ${count(result.added, "transaction")} added and ${result.updated} brought up to date."
        }
    }

    fun export(uri: Uri) = start(
        working = "Writing the spreadsheet…",
        done = "Spreadsheet saved",
        failed = "Your spreadsheet wasn't saved",
        because = { it.message ?: "Couldn't save the spreadsheet." },
    ) { "Spreadsheet saved, with ${count(backups.exportCsv(uri), "transaction")}." }

    /** Something went wrong before there was any work to do. */
    fun fail(text: String) = setUnlessWorking(DataStatus.Failed(text))

    /** You have read how the last one went. */
    fun seen() = setUnlessWorking(DataStatus.Idle)

    private fun setUnlessWorking(to: DataStatus) {
        val now = _status.value
        if (now !is DataStatus.Working) _status.compareAndSet(now, to)
    }

    /** [done] and [failed] are what is said in short when the page isn't there to say it; [last] runs whatever happens. */
    private fun start(
        working: String,
        done: String,
        failed: String,
        because: (Throwable) -> String,
        last: () -> Unit = {},
        work: suspend () -> String,
    ) {
        val now = _status.value
        if (now is DataStatus.Working || !_status.compareAndSet(now, DataStatus.Working(working))) return last()
        scope.launch {
            val end = try {
                DataStatus.Done(work())
            } catch (_: OutOfMemoryError) {
                DataStatus.Failed("$failed: this phone ran out of memory. Open the app afresh, then try again.")
            } catch (e: Exception) {
                DataStatus.Failed(because(e))
            } finally {
                last()
            }
            val watched = _status.subscriptionCount.value > 0
            _status.value = end
            if (!watched) withContext(Dispatchers.Main) {
                val short = if (end is DataStatus.Done) done else "$failed. Settings says why."
                Toast.makeText(context, short, Toast.LENGTH_LONG).show()
            }
        }
    }
}

/** "1 rule", "2,712 transactions". */
internal fun count(n: Int, noun: String) = NumberFormat.getIntegerInstance(Locale.US).format(n) + " " + if (n == 1) noun else noun + "s"
