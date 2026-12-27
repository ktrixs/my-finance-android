package app.myfinance.ingest.imap

import android.util.Log
import app.myfinance.data.security.SecretStore
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.binance.CardEmailSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A look at Gmail while the app isn't open: saves what I&M sent, then Binance's emails about card payments if you turned
 * those on. It ends as soon as you open the app, because [GmailWatch] looks from then on.
 */
@Singleton
class GmailLookIn internal constructor(
    private val settings: SettingsRepository,
    private val appPassword: () -> String?,
    private val alerts: GmailSync,
    private val cards: CardEmailSync,
    /** What the app does about new alerts while it is open. */
    private val watch: Flow<GmailState>,
) {
    @Inject constructor(settings: SettingsRepository, secrets: SecretStore, alerts: GmailSync, cards: CardEmailSync, watch: GmailWatch) :
        this(settings, { secrets.getString(SecretStore.IMAP_PASSWORD) }, alerts, cards, watch.state)

    enum class End { DONE, TRY_AGAIN, FAILED }

    private val looking = AtomicBoolean()

    /** Unless this is the [lastTry], a problem isn't worth telling yet: the next try is a moment away and goes on from here. */
    suspend fun look(lastTry: Boolean): End {
        if (watch.first() != GmailState.OFF) return End.DONE
        // Once the phone is back on a network, Android starts everything that waited for one, all at the same time.
        if (!looking.compareAndSet(false, true)) return End.DONE
        val opened = watch.filter { it != GmailState.OFF }.map { End.DONE }
        return try {
            merge(opened, flow { emit(read(lastTry)) }).first()
        } finally {
            looking.set(false)
        }
    }

    private suspend fun read(lastTry: Boolean): End {
        val email = settings.current().imapEmail ?: return End.DONE
        val password = appPassword() ?: return End.DONE
        return try {
            alerts.open(email, password).use { mailbox ->
                alerts.check(mailbox)
                // Why the card emails couldn't be read is told on the Binance page; I&M's were.
                if (cards.check(mailbox) && !lastTry) End.TRY_AGAIN else End.DONE
            }
        } catch (e: ImapProblem.WrongPassword) {
            settings.recordImapError(e.message)
            End.FAILED
        } catch (e: ImapProblem) {
            if (lastTry) settings.recordImapError(e.message)
            if (lastTry) End.FAILED else End.TRY_AGAIN
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not read Gmail", e)
            settings.recordImapError("Gmail sync failed: ${e.javaClass.simpleName}")
            End.FAILED
        }
    }

    private companion object {
        const val TAG = "GmailLookIn"
    }
}
