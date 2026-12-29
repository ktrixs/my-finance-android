package app.myfinance.ingest

import android.util.Log
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.di.ApplicationScope
import app.myfinance.ingest.binance.BinanceSync
import app.myfinance.ingest.binance.BinanceSyncOutcome
import app.myfinance.ingest.imap.GmailConnection
import app.myfinance.sms.SmsFeature
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What there is to say about asking your accounts for news. */
sealed interface AccountsNews {
    /** They are being asked: these. */
    data class Asking(val accounts: List<String>) : AccountsNews

    /** They were [asked]. The app has so many [new] entries of them, and the [silent] ones didn't answer. */
    data class Told(val asked: List<String>, val new: Int, val silent: List<String>) : AccountsNews
}

/**
 * Asks every account that can be asked for what is new there, all at the same time: MoMo and MoKash in the phone's inbox,
 * I&M in Gmail, and Binance. The app finds it all by itself too, sooner or later. This is for when you want to be sure.
 */
@Singleton
class AccountsCheck internal constructor(
    private val accounts: List<Account>,
    /** How many entries the app has. */
    private val entries: suspend () -> Int,
    private val scope: CoroutineScope,
    private val pace: Pace = Pace(),
) {
    @Inject constructor(
        sms: SmsFeature,
        gmail: GmailConnection,
        binance: BinanceSync,
        settings: SettingsRepository,
        transactions: TransactionDao,
        @ApplicationScope scope: CoroutineScope,
    ) : this(
        listOf(
            Account("MoMo", { sms.allowed }, sms::readLatest),
            Account("I&M", { settings.current().imapEmail != null }, gmail::look),
            Account("Binance", { settings.current().binanceKeyHint != null }, { binance.run() is BinanceSyncOutcome.Done }),
        ),
        transactions::count,
        scope,
    )

    /** An account by its [name]: whether it can be asked now, and asking it, which says whether it answered. */
    internal class Account(val name: String, val isThere: suspend () -> Boolean, val ask: suspend () -> Boolean)

    internal data class Pace(
        /** So that it is seen to happen. */
        val atLeast: Duration = 900.milliseconds,
        /** Before an account counts as silent. */
        val atMost: Duration = 25.seconds,
        /** How long to go on telling what came of it. */
        val told: Duration = 2_600.milliseconds,
    )

    private val _news = MutableStateFlow<AccountsNews?>(null)

    /** Null when there is nothing to say. */
    val news: StateFlow<AccountsNews?> = _news.asStateFlow()

    private var asking: Job? = null

    /** Asks them, unless that is going on already. */
    fun ask() {
        if (_news.value is AccountsNews.Asking) return
        val last = asking
        last?.cancel()
        asking = scope.launch {
            last?.join()
            try {
                askThem()
                delay(pace.told)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not ask the accounts", e)
            }
            _news.value = null
        }
    }

    private suspend fun askThem() = coroutineScope {
        val there = accounts.filter { it.isThere() }
        val names = there.map { it.name }
        val before = entries()
        val answered = if (there.isEmpty()) {
            emptyList()
        } else {
            _news.value = AccountsNews.Asking(names)
            val seen = launch { delay(pace.atLeast) }
            there.map { async { answers(it) } }.awaitAll().also { seen.join() }
        }
        _news.value = AccountsNews.Told(names, (entries() - before).coerceAtLeast(0), names.filterIndexed { i, _ -> !answered[i] })
    }

    private suspend fun answers(account: Account): Boolean = try {
        withTimeoutOrNull(pace.atMost) { account.ask() } ?: false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not ask ${account.name}", e)
        false
    }

    private companion object {
        const val TAG = "AccountsCheck"
    }
}
