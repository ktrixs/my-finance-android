package app.myfinance.ingest.binance

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.Money
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.WalletDao
import app.myfinance.data.security.SecretStore
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.parser.Wallet
import app.myfinance.widget.WidgetUpdater
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** How a Binance sync went. */
sealed interface BinanceSyncOutcome {
    data object NotConnected : BinanceSyncOutcome

    data class Done(val balanceMinor: Long, val applied: OrdersApplied) : BinanceSyncOutcome

    data class Failed(val message: String, val retry: Boolean) : BinanceSyncOutcome
}

/** Everything on Binance in USDT, wallet by wallet, from the BTC values Binance gives and the BTC price. */
object BinanceValue {
    /** Wallets worth less than this (a hundredth of a cent) are left out of the list. */
    private const val DUST_MINOR = 10L

    fun of(wallets: List<WalletValue>, btcPrice: BigDecimal): Pair<Long, Map<String, Long>> {
        val each = wallets.map { it.name to Money.toMinor(it.btc.multiply(btcPrice).setScale(6, RoundingMode.HALF_UP), CURRENCY) }
        val shown = each.filter { (_, minor) -> minor >= DUST_MINOR }.sortedByDescending { it.second }
        return each.sumOf { it.second } to shown.toMap(LinkedHashMap())
    }

    private const val CURRENCY = "USDT"
}

/**
 * Reads Binance with your read-only key: the value of every wallet, your P2P orders, which go in the ledger
 * matched to MoMo and I&M, and then what came from and went to other wallets or was paid by Binance Pay. The first
 * sync reads the 6 months Binance keeps; later ones the last 45 days, so a payment that arrives late is still matched.
 * One after the SMS inbox gave payments from long ago reads the 6 months again.
 */
@Singleton
class BinanceSync @Inject constructor(
    private val clients: BinanceClients,
    private val secrets: SecretStore,
    private val settings: SettingsRepository,
    private val ledger: LedgerRepository,
    private val analytics: AnalyticsRepository,
    transactions: TransactionDao,
    wallets: WalletDao,
    private val prices: DailyPrices,
    private val budgets: BudgetWatcher,
    private val widgets: WidgetUpdater,
) {
    private val orders = BinanceOrders(transactions, wallets)
    private val entries = BinanceEntries(transactions, wallets)
    private val running = Mutex()

    suspend fun run(nowMs: Long = System.currentTimeMillis()): BinanceSyncOutcome = running.withLock {
        val key = secrets.getString(SecretStore.BINANCE_API_KEY)
        val secret = secrets.getString(SecretStore.BINANCE_API_SECRET)
        if (key == null || secret == null || settings.current().binanceKeyHint == null) return BinanceSyncOutcome.NotConnected
        val reader = clients.reader(key, secret)
        val before = settings.current()
        val from = readFrom(before.binanceLastSyncMs.takeUnless { before.binanceAllOrders }, nowMs)
        try {
            val (value, found) = withContext(Dispatchers.IO) {
                val value = BinanceValue.of(reader.wallets(), reader.btcPriceInUsdt())
                val found = stretches(from, nowMs, BinanceApi.MAX_ORDER_WINDOW_MS).flatMap { (start, end) ->
                    reader.p2pOrders(buy = true, fromMs = start, toMs = end) + reader.p2pOrders(buy = false, fromMs = start, toMs = end)
                }
                value to found
            }
            ledger.ensureWallet(Wallet.BINANCE, BinanceOrders.CURRENCY)
            val applied = orders.apply(found, nowMs, analytics.ownTransfersNow())
            val (balance, byWallet) = value
            settings.recordBinanceSync(nowMs, balance, byWallet, applied.orders, applied.matched, allOrders = before.binanceAllOrders)
            // The newest P2P price you paid or got becomes the rate, unless you typed one since.
            found.filter { it.completed && it.asset == BinanceOrders.CURRENCY }
                .mapNotNull { order -> BinanceOrders.rwfRate(order)?.let { order.createdAtMs to it } }
                .maxByOrNull { it.first }
                ?.let { (atMs, rate) ->
                    if (atMs > (settings.current().usdtRateAtMs ?: Long.MIN_VALUE)) settings.setUsdtRate(rate, atMs, fromP2p = true)
                }
            if (readMoves(reader, nowMs) > 0) budgets.checkSoon()
            widgets.refresh()
            BinanceSyncOutcome.Done(balance, applied)
        } catch (e: BinanceProblem) {
            settings.recordBinanceError(e.message ?: "Binance sync failed.")
            BinanceSyncOutcome.Failed(e.message ?: "Binance sync failed.", e.retry)
        } catch (e: JSONException) {
            val message = "Binance answered in a way the app doesn't understand. It tries again later."
            settings.recordBinanceError(message)
            BinanceSyncOutcome.Failed(message, retry = true)
        }
    }

    /** What came from other wallets, what went to them, and Binance Pay: how many new ones there were. */
    private suspend fun readMoves(reader: BinanceReader, nowMs: Long): Int = withContext(Dispatchers.IO) {
        val read = BinanceMoves(entries, UsdtPrices(prices)).read(reader, readFrom(settings.current().binanceMovesMs, nowMs), nowMs)
        settings.recordBinanceMoves(nowMs, read.error)
        read.added
    }

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** Binance keeps 6 months of P2P orders; a day less leaves room for clocks. */
        private const val OLDEST_MS = 179 * DAY_MS

        /** Each sync reads this far back, so orders whose payment arrived late are matched once it has. */
        private const val RECHECK_MS = 45 * DAY_MS

        /** Where a sync starts reading orders: 6 months back the first time, else 45 days or a bit before the last sync. */
        fun readFrom(lastSyncMs: Long?, nowMs: Long): Long {
            val oldest = nowMs - OLDEST_MS
            if (lastSyncMs == null) return oldest
            return maxOf(oldest, minOf(lastSyncMs - 3 * DAY_MS, nowMs - RECHECK_MS))
        }

        /** From [fromMs] to [toMs] in stretches Binance takes in one call, oldest first. */
        internal fun stretches(fromMs: Long, toMs: Long, longestMs: Long): List<Pair<Long, Long>> =
            generateSequence(fromMs) { it + longestMs }.takeWhile { it < toMs }.map { it to minOf(it + longestMs - 1, toMs) }.toList()
    }
}

/** Schedules the Binance sync: every 6 hours while online, and at once when asked. */
@Singleton
class BinanceScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    private val workManager get() = WorkManager.getInstance(context)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<BinanceSyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun syncNow() {
        val request = OneTimeWorkRequestBuilder<BinanceSyncWorker>().setConstraints(online).build()
        workManager.enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel() {
        workManager.cancelUniqueWork(PERIODIC)
        workManager.cancelUniqueWork(NOW)
    }

    /** Whether a sync is running now, asked for or on schedule. Waiting for a connection doesn't count. */
    val syncing: Flow<Boolean>
        get() = combine(
            workManager.getWorkInfosForUniqueWorkFlow(NOW),
            workManager.getWorkInfosForUniqueWorkFlow(PERIODIC),
        ) { now, periodic -> (now + periodic).any { it.state == WorkInfo.State.RUNNING } }.distinctUntilChanged()

    private companion object {
        const val PERIODIC = "binance-sync"
        const val NOW = "binance-sync-now"
    }
}

@HiltWorker
class BinanceSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val sync: BinanceSync,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        when (val outcome = sync.run()) {
            BinanceSyncOutcome.NotConnected, is BinanceSyncOutcome.Done -> Result.success()
            is BinanceSyncOutcome.Failed -> if (outcome.retry && runAttemptCount < 3) Result.retry() else Result.failure()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure()
    }
}

/** Connects Binance with a read-only API key, or disconnects it. */
@Singleton
class BinanceConnection @Inject constructor(
    private val clients: BinanceClients,
    private val settings: SettingsRepository,
    private val secrets: SecretStore,
    private val scheduler: BinanceScheduler,
    private val ledger: LedgerRepository,
) {
    /**
     * Asks Binance what the key may do and keeps it only if it can read and nothing else: no trading, no
     * withdrawals, no moving money. Returns an error to show, or null once connected and syncing.
     */
    suspend fun connect(apiKey: String, secretKey: String): String? {
        val key = apiKey.filterNot(Char::isWhitespace)
        val secret = secretKey.filterNot(Char::isWhitespace)
        if (key.length < MIN_LENGTH || secret.length < MIN_LENGTH) {
            return "Paste the whole API key and the whole secret key. Each is a long line of letters and numbers."
        }
        val permissions = withContext(Dispatchers.IO) { runCatching { clients.reader(key, secret).permissions() } }
        val allowed = permissions.getOrElse { e ->
            if (e is CancellationException) throw e
            return (e as? BinanceProblem)?.message ?: "Binance answered in a way the app doesn't understand. Try again."
        }
        if (!allowed.reading) return "This key can't read your account. Make a key with \"Enable Reading\" ticked."
        if (allowed.extras.isNotEmpty()) {
            return "This key can also ${inWords(allowed.extras)}. For your safety the app only takes a key that can do nothing " +
                "but read: make one with only \"Enable Reading\" ticked, and delete this one in Binance."
        }
        secrets.putString(SecretStore.BINANCE_API_KEY, key)
        secrets.putString(SecretStore.BINANCE_API_SECRET, secret)
        settings.setBinanceKey("\u2026" + key.takeLast(4))
        ledger.ensureWallet(Wallet.BINANCE, BinanceOrders.CURRENCY)
        scheduler.schedulePeriodic()
        scheduler.syncNow()
        return null
    }

    /** Forgets the key and what the syncs read. Entries already synced stay. */
    suspend fun disconnect() {
        scheduler.cancel()
        secrets.remove(SecretStore.BINANCE_API_KEY)
        secrets.remove(SecretStore.BINANCE_API_SECRET)
        settings.setBinanceKey(null)
    }

    fun syncNow() = scheduler.syncNow()

    companion object {
        /** Binance keys and secrets are 64 characters; anything much shorter was cut off when copied. */
        private const val MIN_LENGTH = 32

        /** Where keys are made, for a browser; the app's own menu is Profile, Account, API Management. */
        const val API_MANAGEMENT_URL = "https://www.binance.com/en/my/settings/api-management"
    }
}

/** "withdraw", "withdraw and trade", "withdraw, trade and move money". */
internal fun inWords(list: List<String>): String = when (list.size) {
    1 -> list[0]
    else -> list.dropLast(1).joinToString(", ") + " and " + list.last()
}
