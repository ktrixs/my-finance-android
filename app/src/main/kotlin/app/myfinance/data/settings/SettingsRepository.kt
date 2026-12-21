package app.myfinance.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.myfinance.data.backup.BackupSettings
import app.myfinance.insights.CategorizerSettings
import app.myfinance.insights.Names
import app.myfinance.insights.SalaryPlanner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsStore by preferencesDataStore(name = "settings")

/** Values set during onboarding and in Settings. Nothing personal is built into the app. */
data class AppSettings(
    val ownerName: String = "",
    val onboarded: Boolean = false,
    val pinHash: String? = null,
    val biometricEnabled: Boolean = false,
    val imapEmail: String? = null,
    val imapLastSyncMs: Long? = null,
    val imapLastError: String? = null,
    /** Notify when a budget reaches 80% and 100%. */
    val budgetAlerts: Boolean = true,
    /** Hide balances on the home screen, for when someone is looking over your shoulder. */
    val hideAmounts: Boolean = false,
    /** The names I&M's alerts greet you by, so your own transfers are known even if you didn't type your name. */
    val learnedNames: Set<String> = emptySet(),
    /** Guess that small payments to people are transport fares. */
    val fareGuess: Boolean = true,
    val fareMinMinor: Long = CategorizerSettings.DEFAULT_FARES.first,
    val fareMaxMinor: Long = CategorizerSettings.DEFAULT_FARES.last,
    /** When you last saved a backup; null if never. */
    val lastBackupMs: Long? = null,
    /** Your monthly take-home pay as you set it for your plan; null until you make one. */
    val salaryMinor: Long? = null,
    /** The share of the salary your plan saves, in percent. */
    val savePercent: Int = SalaryPlanner.DEFAULT_SAVE_PERCENT,
) {
    /** What sorting transactions needs from your settings. */
    fun categorizerSettings() = CategorizerSettings(
        ownerNames = (listOf(ownerName) + learnedNames).filter { it.isNotBlank() }.distinct(),
        fareRangeMinor = if (fareGuess) fareMinMinor..fareMaxMinor else null,
    )
}

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private object Keys {
        val OWNER_NAME = stringPreferencesKey("owner_name")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val BIOMETRIC = booleanPreferencesKey("biometric_enabled")
        val IMAP_EMAIL = stringPreferencesKey("imap_email")
        val IMAP_LAST_SYNC = longPreferencesKey("imap_last_sync_ms")
        val IMAP_LAST_ERROR = stringPreferencesKey("imap_last_error")
        val BUDGET_ALERTS = booleanPreferencesKey("budget_alerts")
        val BUDGET_ALERTS_SENT = stringSetPreferencesKey("budget_alerts_sent")
        val HIDE_AMOUNTS = booleanPreferencesKey("hide_amounts")
        val LEARNED_NAMES = stringSetPreferencesKey("learned_names")
        val FARE_GUESS = booleanPreferencesKey("fare_guess")
        val FARE_MIN = longPreferencesKey("fare_min_minor")
        val FARE_MAX = longPreferencesKey("fare_max_minor")
        val LAST_BACKUP = longPreferencesKey("last_backup_ms")
        val SALARY = longPreferencesKey("salary_minor")
        val SAVE_PERCENT = intPreferencesKey("save_percent")
    }

    val settings: Flow<AppSettings> = context.settingsStore.data.map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setOwnerName(name: String) = edit { it[Keys.OWNER_NAME] = name.trim() }

    /** Remembers the name I&M's alerts greet you by, and fills in your name with it if you left that empty. */
    suspend fun learnAccountHolder(name: String) = edit { prefs ->
        val clean = name.trim()
        if (clean.isNotEmpty()) {
            prefs[Keys.LEARNED_NAMES] = prefs[Keys.LEARNED_NAMES].orEmpty() + clean
            if (prefs[Keys.OWNER_NAME].isNullOrBlank()) prefs[Keys.OWNER_NAME] = Names.display(clean)
        }
    }

    suspend fun setFareGuess(on: Boolean) = edit { it[Keys.FARE_GUESS] = on }

    suspend fun setFareRange(minMinor: Long, maxMinor: Long) = edit {
        it[Keys.FARE_MIN] = minOf(minMinor, maxMinor)
        it[Keys.FARE_MAX] = maxOf(minMinor, maxMinor)
    }

    suspend fun recordBackup(atMs: Long) = edit { it[Keys.LAST_BACKUP] = atMs }

    suspend fun setSalaryPlan(salaryMinor: Long, savePercent: Int) = edit {
        it[Keys.SALARY] = salaryMinor
        it[Keys.SAVE_PERCENT] = savePercent.coerceIn(0, SalaryPlanner.MAX_SAVE_PERCENT)
    }

    /**
     * Takes the settings a backup carries. Your name on this phone stays if you already typed one;
     * names learned from I&M are added to. The PIN, fingerprint and Gmail stay as they are here.
     */
    suspend fun restoreFrom(backup: BackupSettings) = edit { prefs ->
        if (prefs[Keys.OWNER_NAME].isNullOrBlank() && backup.ownerName.isNotBlank()) prefs[Keys.OWNER_NAME] = backup.ownerName
        if (backup.learnedNames.isNotEmpty()) prefs[Keys.LEARNED_NAMES] = prefs[Keys.LEARNED_NAMES].orEmpty() + backup.learnedNames
        prefs[Keys.BUDGET_ALERTS] = backup.budgetAlerts
        prefs[Keys.HIDE_AMOUNTS] = backup.hideAmounts
        prefs[Keys.FARE_GUESS] = backup.fareGuess
        val min = backup.fareMinMinor
        val max = backup.fareMaxMinor
        if (min != null && max != null && min in 1..max) {
            prefs[Keys.FARE_MIN] = min
            prefs[Keys.FARE_MAX] = max
        }
        if (backup.salaryMinor != null && prefs[Keys.SALARY] == null) {
            prefs[Keys.SALARY] = backup.salaryMinor
            backup.savePercent?.let { prefs[Keys.SAVE_PERCENT] = it.coerceIn(0, SalaryPlanner.MAX_SAVE_PERCENT) }
        }
    }

    suspend fun setOnboarded() = edit { it[Keys.ONBOARDED] = true }

    suspend fun setPinHash(hash: String) = edit { it[Keys.PIN_HASH] = hash }

    suspend fun setBiometricEnabled(enabled: Boolean) = edit { it[Keys.BIOMETRIC] = enabled }

    suspend fun setImapEmail(email: String?) = edit {
        if (email.isNullOrBlank()) it.remove(Keys.IMAP_EMAIL) else it[Keys.IMAP_EMAIL] = email.trim()
    }

    suspend fun recordImapSync(atMs: Long, error: String?) = edit {
        if (error == null) {
            it[Keys.IMAP_LAST_SYNC] = atMs
            it.remove(Keys.IMAP_LAST_ERROR)
        } else {
            it[Keys.IMAP_LAST_ERROR] = error
        }
    }

    suspend fun setBudgetAlerts(enabled: Boolean) = edit { it[Keys.BUDGET_ALERTS] = enabled }

    suspend fun setHideAmounts(hidden: Boolean) = edit { it[Keys.HIDE_AMOUNTS] = hidden }

    /** Alerts already sent, as "yyyy-MM|category|level", so each fires once a month. */
    suspend fun budgetAlertsSent(): Set<String> = context.settingsStore.data.first()[Keys.BUDGET_ALERTS_SENT].orEmpty()

    /** Records [key] as sent and forgets alerts from months before [month] ("yyyy-MM"). */
    suspend fun markBudgetAlertSent(key: String, month: String) = edit { prefs ->
        val kept = prefs[Keys.BUDGET_ALERTS_SENT].orEmpty().filter { it.substringBefore('|') >= month }
        prefs[Keys.BUDGET_ALERTS_SENT] = (kept + key).toSet()
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.settingsStore.edit { block(it) }
    }

    private fun Preferences.toSettings() = AppSettings(
        ownerName = this[Keys.OWNER_NAME].orEmpty(),
        onboarded = this[Keys.ONBOARDED] ?: false,
        pinHash = this[Keys.PIN_HASH],
        biometricEnabled = this[Keys.BIOMETRIC] ?: false,
        imapEmail = this[Keys.IMAP_EMAIL],
        imapLastSyncMs = this[Keys.IMAP_LAST_SYNC],
        imapLastError = this[Keys.IMAP_LAST_ERROR],
        budgetAlerts = this[Keys.BUDGET_ALERTS] ?: true,
        hideAmounts = this[Keys.HIDE_AMOUNTS] ?: false,
        learnedNames = this[Keys.LEARNED_NAMES].orEmpty(),
        fareGuess = this[Keys.FARE_GUESS] ?: true,
        fareMinMinor = this[Keys.FARE_MIN] ?: CategorizerSettings.DEFAULT_FARES.first,
        fareMaxMinor = this[Keys.FARE_MAX] ?: CategorizerSettings.DEFAULT_FARES.last,
        lastBackupMs = this[Keys.LAST_BACKUP],
        salaryMinor = this[Keys.SALARY],
        savePercent = this[Keys.SAVE_PERCENT] ?: SalaryPlanner.DEFAULT_SAVE_PERCENT,
    )
}
