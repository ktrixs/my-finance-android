package app.myfinance.ingest.imap

import android.util.Log
import app.myfinance.data.security.SecretStore
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.binance.CardEmailSync
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/** What the app is doing about new alerts right now. */
enum class GmailState {
    /** The app isn't open, no Gmail is connected, or it refused the password. */
    OFF,

    /** Reading what has come in since the last time. */
    LOOKING,

    /** Everything there was has been read, and what comes in from now on shows by itself. */
    WATCHING,

    /** There is no connection to Gmail. */
    OFFLINE,
}

/**
 * Keeps up with Gmail while the app is open. Opening the app reads what is new at once, and then the connection stays, so
 * that a balance shows within seconds of the bank's email. Leaving the app hangs up; [SyncScheduler] looks in now and
 * then while it is closed.
 */
@Singleton
class GmailWatch internal constructor(
    private val settings: SettingsRepository,
    private val appPassword: () -> String?,
    private val alerts: GmailSync,
    private val cards: CardEmailSync,
    /** The network the phone is on; null while there is none. */
    private val network: Flow<Any?>,
    /** Called as the app is left, with whether it was still reading. */
    private val onLeft: (reading: Boolean) -> Unit,
    private val pace: Pace,
) {
    @Inject constructor(
        settings: SettingsRepository,
        secrets: SecretStore,
        alerts: GmailSync,
        cards: CardEmailSync,
        network: PhoneNetwork,
        scheduler: SyncScheduler,
    ) : this(settings, { secrets.getString(SecretStore.IMAP_PASSWORD) }, alerts, cards, network.current, scheduler::afterLeaving, Pace())

    /** How long to wait for what. */
    internal data class Pace(
        /** For Gmail to say by itself that an email came in, before asking whether one did. */
        val look: Duration = 20.seconds,
        /** After an email came in, because Gmail's search can take a moment to find it. */
        val lookAgain: Duration = 3.seconds,
        /** Before connecting again, the first time and after that. */
        val retry: List<Duration> = listOf(1.seconds, 5.seconds, 15.seconds, 30.seconds),
        /** For looking to begin after it was asked for. */
        val starts: Duration = 3.seconds,
    )

    private val _state = MutableStateFlow(GmailState.OFF)
    val state: StateFlow<GmailState> = _state.asStateFlow()

    private val asked = MutableStateFlow(0)

    /** Connects anew and reads what is there, for when you ask for it or have just connected Gmail. */
    fun lookNow() = asked.update { it + 1 }

    /** The same, until everything there is has been read. False when Gmail can't be reached or doesn't let the app in. */
    suspend fun look(): Boolean {
        lookNow()
        // It is at it in a moment, unless it can't be.
        withTimeoutOrNull(pace.starts) { state.first { it == GmailState.LOOKING } }
        return state.first { it != GmailState.LOOKING } == GmailState.WATCHING
    }

    /** Goes on for as long as the app runs, and does its work whenever the app is [inFront]. */
    suspend fun follow(inFront: Flow<Boolean>) = inFront.distinctUntilChanged().collectLatest { open ->
        if (!open) return@collectLatest
        val email = settings.settings.map { it.imapEmail }.distinctUntilChanged()
        try {
            combine(email, network.distinctUntilChanged(), asked) { address, on, _ -> address to (on != null) }.collectLatest { (address, online) ->
                val password = address?.let { appPassword() }
                when {
                    address == null || password == null -> _state.value = GmailState.OFF
                    !online -> _state.value = GmailState.OFFLINE
                    else -> keepUp(address, password)
                }
            }
        } finally {
            val left = _state.value
            _state.value = GmailState.OFF
            if (left != GmailState.OFF) onLeft(left == GmailState.LOOKING)
        }
    }

    /** Connects again whenever the connection drops, until Gmail refuses the password. */
    private suspend fun keepUp(email: String, password: String) {
        var drops = 0
        _state.value = GmailState.LOOKING
        while (true) {
            val problem = try {
                alerts.open(email, password).use { mailbox -> watch(mailbox, onHeld = { drops = 0 }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImapProblem.WrongPassword) {
                settings.recordImapError(e.message)
                _state.value = GmailState.OFF
                return
            } catch (e: ImapProblem) {
                e.message
            } catch (e: Exception) {
                Log.w(TAG, "Could not read Gmail", e)
                "Gmail sync failed: ${e.javaClass.simpleName}"
            }
            // Connections come and go. It is worth telling once it has stayed away for a moment.
            if (++drops == TELL_AFTER) settings.recordImapError(problem)
            _state.value = if (drops < TELL_AFTER) GmailState.LOOKING else GmailState.OFFLINE
            delay(pace.retry[minOf(drops, pace.retry.size) - 1])
        }
    }

    /** Reads what is there, then what comes in, for as long as the connection holds. */
    private suspend fun watch(mailbox: AlertMailbox, onHeld: () -> Unit): Nothing {
        alerts.check(mailbox)
        _state.value = GmailState.WATCHING
        var cardsAgain = cards.check(mailbox)
        var looksAgain = 0
        while (true) {
            val news = mailbox.awaitNews(if (looksAgain > 0) pace.lookAgain else pace.look)
            onHeld()
            alerts.check(mailbox)
            looksAgain = if (news) LOOKS_AGAIN else maxOf(looksAgain - 1, 0)
            if (looksAgain > 0 || cardsAgain) cardsAgain = cards.check(mailbox)
        }
    }

    private companion object {
        const val TAG = "GmailWatch"

        /** How often to look again after an email came in. */
        const val LOOKS_AGAIN = 3

        /** Times in a row that the connection fails before the app says so. */
        const val TELL_AFTER = 3
    }
}
