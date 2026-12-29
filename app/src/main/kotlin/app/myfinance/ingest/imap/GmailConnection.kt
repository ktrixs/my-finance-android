package app.myfinance.ingest.imap

import app.myfinance.data.security.SecretStore
import app.myfinance.data.settings.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.StateFlow

/** Connects and disconnects the Gmail account that receives the I&M alerts. */
@Singleton
class GmailConnection @Inject constructor(
    private val client: ImapAlertClient,
    private val settings: SettingsRepository,
    private val secrets: SecretStore,
    private val scheduler: SyncScheduler,
    private val watch: GmailWatch,
) {
    /** Checks the email and app password with Gmail, then saves them and starts syncing. Returns an error to show, or null. */
    suspend fun connect(email: String, appPassword: String): String? {
        val address = email.trim()
        val password = appPassword.replace(" ", "")
        if (!address.contains('@')) return "Enter the full Gmail address."
        if (password.length < 16) return "An app password has 16 letters. Copy it from Google again."
        try {
            client.verify(address, password)
        } catch (e: ImapProblem.Unreachable) {
            return "${e.message} Check your internet connection and try again."
        } catch (e: ImapProblem) {
            return e.message
        }
        secrets.putString(SecretStore.IMAP_PASSWORD, password)
        settings.setImapEmail(address)
        scheduler.schedulePeriodic()
        watch.lookNow()
        return null
    }

    suspend fun disconnect() {
        scheduler.cancel()
        secrets.remove(SecretStore.IMAP_PASSWORD)
        settings.setImapEmail(null)
    }

    /** What the app is doing about new alerts right now. */
    val state: StateFlow<GmailState> get() = watch.state

    fun lookNow() = watch.lookNow()

    /** Reads what is new and waits for it. False when Gmail can't be reached or doesn't let the app in. */
    suspend fun look(): Boolean = watch.look()

    /** Reads every alert again, as far back as the app reads. */
    suspend fun readAllAgain() {
        settings.rereadAllAlerts()
        watch.lookNow()
    }

    companion object {
        const val APP_PASSWORDS_URL = "https://myaccount.google.com/apppasswords"
    }
}
