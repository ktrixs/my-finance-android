package app.myfinance.ui.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.backup.BackupCipher
import app.myfinance.data.backup.BackupData
import app.myfinance.data.backup.BackupRepository
import app.myfinance.data.backup.NewerBackupException
import app.myfinance.data.backup.NotABackupException
import app.myfinance.data.backup.WrongPasswordException
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ui.Format
import app.myfinance.ui.components.SectionCard
import app.myfinance.ui.components.StatusLine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

/** What a backup, restore or export is doing, for the Your data card. */
sealed interface DataStatus {
    data object Idle : DataStatus

    data class Working(val text: String) : DataStatus

    data class Done(val text: String) : DataStatus

    data class Failed(val text: String) : DataStatus
}

/** A backup that opened with its password, shown before anything on the phone changes. */
data class BackupPreview(
    val createdAt: Long,
    val appVersion: String,
    val transactions: Int,
    val rules: Int,
    val budgets: Int,
    val settlements: Int,
)

/** Where restoring a backup is: asking for its password, or asking you to confirm. */
sealed interface RestoreStep {
    data object None : RestoreStep

    data class Password(val error: String? = null, val checking: Boolean = false) : RestoreStep

    data class Confirm(val preview: BackupPreview) : RestoreStep
}

@HiltViewModel
class DataViewModel @Inject constructor(
    private val backups: BackupRepository,
    settings: SettingsRepository,
) : ViewModel() {
    val lastBackupMs: StateFlow<Long?> =
        settings.settings.map { it.lastBackupMs }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _status = MutableStateFlow<DataStatus>(DataStatus.Idle)
    val status: StateFlow<DataStatus> = _status.asStateFlow()

    private val _restore = MutableStateFlow<RestoreStep>(RestoreStep.None)
    val restore: StateFlow<RestoreStep> = _restore.asStateFlow()

    /** The password for the backup being saved, kept only until the file is written. */
    private var backupPassword: CharArray? = null
    private var restoreUri: Uri? = null
    private var opened: BackupData? = null

    fun setBackupPassword(password: CharArray) {
        forgetPassword()
        backupPassword = password
    }

    /** Saves the backup to the file you picked; null when you backed out of picking one. */
    fun backUpTo(uri: Uri?) {
        val password = backupPassword
        if (uri == null || password == null) {
            if (uri != null) _status.value = DataStatus.Failed("Something interrupted the backup. Try again.")
            forgetPassword()
            return
        }
        _status.value = DataStatus.Working("Locking and saving your backup…")
        viewModelScope.launch {
            _status.value = runCatching { backups.writeBackup(uri, password) }.fold(
                onSuccess = {
                    DataStatus.Done(
                        "Backup saved, with ${count(it.activeTransactions, "transaction")}, ${count(it.rules.size, "rule")} " +
                            "and ${count(it.budgets.size, "budget")}. Keep the file and its password somewhere safe.",
                    )
                },
                onFailure = { DataStatus.Failed(it.message ?: "Couldn't save the backup.") },
            )
            forgetPassword()
        }
    }

    fun pickedBackup(uri: Uri?) {
        uri ?: return
        restoreUri = uri
        _status.value = DataStatus.Idle
        _restore.value = RestoreStep.Password()
    }

    fun openBackup(password: CharArray) {
        val uri = restoreUri ?: return
        _restore.value = RestoreStep.Password(checking = true)
        viewModelScope.launch {
            try {
                val data = backups.readBackup(uri, password)
                opened = data
                _restore.value = RestoreStep.Confirm(
                    BackupPreview(
                        createdAt = data.createdAt,
                        appVersion = data.appVersion,
                        transactions = data.activeTransactions,
                        rules = data.rules.size,
                        budgets = data.budgets.size,
                        settlements = data.settlements.size,
                    ),
                )
            } catch (e: WrongPasswordException) {
                _restore.value = RestoreStep.Password(error = e.message)
            } catch (e: Exception) {
                val known = e is NotABackupException || e is NewerBackupException
                _status.value = DataStatus.Failed(if (known) e.message.orEmpty() else "Couldn't read that file.")
                cancelRestore()
            } finally {
                password.fill(' ')
            }
        }
    }

    fun confirmRestore() {
        val data = opened ?: return
        _restore.value = RestoreStep.None
        _status.value = DataStatus.Working("Restoring your backup…")
        viewModelScope.launch {
            _status.value = runCatching { backups.restore(data) }.fold(
                onSuccess = {
                    DataStatus.Done(
                        when {
                            it.added == 0 && it.updated == 0 -> "Backup restored. This phone already had everything in it."
                            it.updated == 0 -> "Backup restored: ${count(it.added, "transaction")} added."
                            else -> "Backup restored: ${count(it.added, "transaction")} added and ${it.updated} brought up to date."
                        },
                    )
                },
                onFailure = { DataStatus.Failed("Couldn't restore the backup. Nothing was changed.") },
            )
            opened = null
            restoreUri = null
        }
    }

    fun cancelRestore() {
        opened = null
        restoreUri = null
        _restore.value = RestoreStep.None
    }

    fun exportTo(uri: Uri?) {
        uri ?: return
        _status.value = DataStatus.Working("Writing the spreadsheet…")
        viewModelScope.launch {
            _status.value = runCatching { backups.exportCsv(uri) }.fold(
                onSuccess = { DataStatus.Done("Spreadsheet saved, with ${count(it, "transaction")}.") },
                onFailure = { DataStatus.Failed(it.message ?: "Couldn't save the spreadsheet.") },
            )
        }
    }

    /** The phone's own app for choosing files is turned off or missing. */
    fun noFileApp() {
        forgetPassword()
        _status.value = DataStatus.Failed("This phone has no app to choose files with. Turn its Files app on in the phone's settings, then try again.")
    }

    private fun forgetPassword() {
        backupPassword?.fill(' ')
        backupPassword = null
    }

    override fun onCleared() {
        forgetPassword()
        opened = null
    }
}

/** "1 rule", "2,712 transactions". */
private fun count(n: Int, noun: String) = NumberFormat.getIntegerInstance(Locale.US).format(n) + " " + if (n == 1) noun else noun + "s"

/** Backups, restoring one, and the spreadsheet export, on the Settings screen. */
@Composable
fun YourDataSection(viewModel: DataViewModel = hiltViewModel()) {
    val lastBackupMs by viewModel.lastBackupMs.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val restore by viewModel.restore.collectAsStateWithLifecycle()
    var askingBackupPassword by remember { mutableStateOf(false) }

    val today = LocalDate.now()
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"), viewModel::backUpTo)
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), viewModel::pickedBackup)
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv"), viewModel::exportTo)
    val working = status is DataStatus.Working

    YourDataCard(
        lastBackupMs = lastBackupMs,
        status = status,
        onBackUp = { askingBackupPassword = true },
        onRestore = { openBackup.launchOr(viewModel::noFileApp, arrayOf("*/*")) },
        onExport = { saveCsv.launchOr(viewModel::noFileApp, "my-finance-transactions-$today.csv") },
        enabled = !working,
    )

    if (askingBackupPassword) {
        BackupPasswordDialog(
            onDismiss = { askingBackupPassword = false },
            onChosen = { password ->
                askingBackupPassword = false
                viewModel.setBackupPassword(password)
                saveBackup.launchOr(viewModel::noFileApp, "my-finance-backup-$today.mfbackup")
            },
        )
    }
    when (val step = restore) {
        is RestoreStep.Password -> RestorePasswordDialog(step, onOpen = viewModel::openBackup, onDismiss = viewModel::cancelRestore)
        is RestoreStep.Confirm -> RestoreConfirmDialog(step.preview, onRestore = viewModel::confirmRestore, onDismiss = viewModel::cancelRestore)
        RestoreStep.None -> Unit
    }
}

private fun <I> ActivityResultLauncher<I>.launchOr(missing: () -> Unit, input: I) = try {
    launch(input)
} catch (e: ActivityNotFoundException) {
    missing()
}

/** The card itself, without the file pickers, so screenshots can show it. */
@Composable
fun YourDataCard(
    lastBackupMs: Long?,
    status: DataStatus,
    onBackUp: () -> Unit,
    onRestore: () -> Unit,
    onExport: () -> Unit,
    enabled: Boolean = true,
) {
    SectionCard("Your data") {
        Text(
            "Everything the app knows is only on this phone. A backup keeps a copy, locked with your password, " +
                "that you can restore on a new phone or after reinstalling. Save it to Google Drive or your computer.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (lastBackupMs != null) {
            val zone = ZoneId.systemDefault()
            val offset = zone.rules.getOffset(Instant.ofEpochMilli(lastBackupMs)).totalSeconds
            StatusLine(true, "Last backup ${Format.dateTime(lastBackupMs, offset)}.")
        } else {
            StatusLine(false, "No backup yet.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onBackUp, enabled = enabled) { Text("Back up") }
            OutlinedButton(onClick = onRestore, enabled = enabled) { Text("Restore") }
        }
        OutlinedButton(onClick = onExport, enabled = enabled) { Text("Export to a spreadsheet") }
        Text(
            "A CSV file of every transaction for Excel or Google Sheets. It isn't locked: anyone with the file can read it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (status) {
            DataStatus.Idle -> Unit
            is DataStatus.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(status.text, style = MaterialTheme.typography.bodyMedium)
            }
            is DataStatus.Done -> StatusLine(true, status.text)
            is DataStatus.Failed -> StatusLine(false, status.text)
        }
    }
}

private fun TextFieldState.chars(): CharArray = CharArray(text.length) { text[it] }

@Composable
fun BackupPasswordDialog(onDismiss: () -> Unit, onChosen: (CharArray) -> Unit) {
    val password = rememberTextFieldState()
    val again = rememberTextFieldState()
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lock your backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Choose a password of at least ${BackupCipher.MIN_PASSWORD} characters. You'll need it to restore, " +
                        "and no one can recover it if you forget it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PasswordField(password, "Password")
                PasswordField(again, "Password again", error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = when {
                    password.text.length < BackupCipher.MIN_PASSWORD -> "Use at least ${BackupCipher.MIN_PASSWORD} characters."
                    password.text.toString() != again.text.toString() -> "The two passwords are different."
                    else -> null
                }
                if (error == null) onChosen(password.chars())
            }) { Text("Choose where to save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun RestorePasswordDialog(step: RestoreStep.Password, onOpen: (CharArray) -> Unit, onDismiss: () -> Unit) {
    val password = rememberTextFieldState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open your backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Type the password you chose when you made it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PasswordField(password, "Password", step.error)
            }
        },
        confirmButton = {
            TextButton(onClick = { onOpen(password.chars()) }, enabled = !step.checking && password.text.isNotEmpty()) {
                Text(if (step.checking) "Opening…" else "Open")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun RestoreConfirmDialog(preview: BackupPreview, onRestore: () -> Unit, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val offset = zone.rules.getOffset(Instant.ofEpochMilli(preview.createdAt)).totalSeconds
    val holds = listOfNotNull(
        count(preview.transactions, "transaction"),
        count(preview.rules, "rule"),
        count(preview.budgets, "budget"),
        if (preview.settlements > 0) count(preview.settlements, "loan") + " marked paid back" else null,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restore this backup?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Made ${Format.dateTime(preview.createdAt, offset)}" +
                        (if (preview.appVersion.isNotBlank()) " by My Finance ${preview.appVersion}" else "") +
                        ". It has " + joinAnd(holds) + ".",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Restoring adds what this phone is missing and brings back your categories, notes, rules and loans. " +
                        "Nothing on this phone is deleted. Your PIN and Gmail connection stay as they are.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onRestore) { Text("Restore") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun joinAnd(parts: List<String>): String = when (parts.size) {
    0 -> "nothing"
    1 -> parts[0]
    else -> parts.dropLast(1).joinToString(", ") + " and " + parts.last()
}

@Composable
private fun PasswordField(state: TextFieldState, label: String, error: String? = null) {
    OutlinedSecureTextField(
        state = state,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
    )
}
