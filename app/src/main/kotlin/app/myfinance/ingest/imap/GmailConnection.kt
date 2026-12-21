package app.myfinance.ingest.imap

import app.myfinance.data.security.SecretStore
import app.myfinance.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Connects and disconnects the Gmail account that receives the I&M alerts. */
@Singleton
class GmailConnection @Inject constructor(
    private val client: ImapAlertClient,
    private val settings: SettingsRepository,
    private val secrets: SecretStore,
    private val scheduler: SyncScheduler,
) {
    /** Checks the email and app password with Gmail, then saves them and starts syncing. Returns an error to show, or null. */
    suspend fun connect(email: String, appPassword: String): String? {
        val address = email.trim()
        val password = appPassword.replace(" ", "")
        if (!address.contains('@')) return "Enter the full Gmail address."
        if (password.length < 16) return "An app password has 16 letters. Copy it from Google again."
        val problem = withContext(Dispatchers.IO) { runCatching { client.verify(address, password) }.exceptionOrNull() }
        if (problem != null) return problem.message ?: "Could not sign in to Gmail."
        secrets.putString(SecretStore.IMAP_PASSWORD, password)
        settings.setImapEmail(address)
        scheduler.schedulePeriodic()
        scheduler.syncNow()
        return null
    }

    suspend fun disconnect() {
        scheduler.cancel()
        secrets.remove(SecretStore.IMAP_PASSWORD)
        settings.setImapEmail(null)
    }

    fun syncNow() = scheduler.syncNow()

    companion object {
        const val APP_PASSWORDS_URL = "https://myaccount.google.com/apppasswords"
    }
}
