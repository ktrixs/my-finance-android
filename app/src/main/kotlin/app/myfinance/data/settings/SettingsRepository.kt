package app.myfinance.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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
)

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
    }

    val settings: Flow<AppSettings> = context.settingsStore.data.map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setOwnerName(name: String) = edit { it[Keys.OWNER_NAME] = name.trim() }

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
    )
}
