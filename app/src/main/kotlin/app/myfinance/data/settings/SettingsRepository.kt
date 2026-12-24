package app.myfinance.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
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
import app.myfinance.insights.Independence
import app.myfinance.insights.Names
import app.myfinance.insights.SalaryPlanner
import app.myfinance.pay.CodeWay
import app.myfinance.pay.PayRoute
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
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
    /** What the last Gmail check found: alert emails read, new transactions, and earlier ones given their details. */
    val imapLastFound: Int? = null,
    val imapLastSaved: Int? = null,
    val imapLastCompleted: Int? = null,
    /**
     * Whether Gmail has been read again for alerts saved without their details (before v0.3.7).
     * False makes the next check go back to the oldest of them.
     */
    val imapDetailsReread: Boolean = false,
    /** Notify when a budget reaches 80% and 100%. */
    val budgetAlerts: Boolean = true,
    /** A morning reminder the day before a regular payment is due. */
    val billReminders: Boolean = true,
    /** On the 1st, a notification with what last month's money did. */
    val monthReview: Boolean = true,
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
    /** How much your savings grow a year after inflation, in percent, for living off them; null until you choose. */
    val growthPercent: Int? = null,
    /** RWF per USDT as you typed it, and when; your latest buy wins when it is newer. */
    val usdtRate: BigDecimal? = null,
    val usdtRateAtMs: Long? = null,
    /** The rate came from your latest Binance P2P order rather than from you. */
    val usdtRateFromP2p: Boolean = false,
    /** The end of your read-only Binance API key ("…7Q2x") while one is saved; null when Binance isn't connected. */
    val binanceKeyHint: String? = null,
    val binanceLastSyncMs: Long? = null,
    val binanceLastError: String? = null,
    /**
     * Everything on Binance as the syncs read it, in USDT's smallest unit: the last sync of each of the last
     * 40 days, oldest first. The last one is the balance now.
     */
    val binanceBalances: List<SyncedBalance> = emptyList(),
    /** What the last sync read wallet by wallet (Funding, Spot, Earn…), largest first. */
    val binanceWallets: Map<String, Long> = emptyMap(),
    /** P2P orders the last sync read, and how many it matched to a MoMo or I&M payment. */
    val binanceLastOrders: Int? = null,
    val binanceLastMatched: Int? = null,
    /** You were told what the phone permission is for when paying, and answered; without it, codes open in the dialer. */
    val phoneExplained: Boolean = false,
    /** You were shown what to paste and type in MTN's own menu. */
    val menuExplained: Boolean = false,
    /** The SIM card you said your MoMo is on, by Android's number for it; null leaves that to the app to find out. */
    val momoSim: Int? = null,
    /** How much the app fills in for each kind of payment, where that is no longer how it started out. */
    val codeWays: Map<PayRoute, CodeWay> = emptyMap(),
) {
    fun codeWay(route: PayRoute): CodeWay = codeWays[route] ?: CodeWay.START

    /** What sorting transactions needs from your settings. */
    fun categorizerSettings() = CategorizerSettings(
        ownerNames = (listOf(ownerName) + learnedNames).filter { it.isNotBlank() }.distinct(),
        fareRangeMinor = if (fareGuess) fareMinMinor..fareMaxMinor else null,
    )
}

@Singleton
class SettingsRepository(private val store: DataStore<Preferences>) {
    @Inject constructor(@ApplicationContext context: Context) : this(context.settingsStore)

    private object Keys {
        val OWNER_NAME = stringPreferencesKey("owner_name")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val BIOMETRIC = booleanPreferencesKey("biometric_enabled")
        val IMAP_EMAIL = stringPreferencesKey("imap_email")
        val IMAP_LAST_SYNC = longPreferencesKey("imap_last_sync_ms")
        val IMAP_LAST_ERROR = stringPreferencesKey("imap_last_error")
        val IMAP_LAST_FOUND = intPreferencesKey("imap_last_found")
        val IMAP_LAST_SAVED = intPreferencesKey("imap_last_saved")
        val IMAP_LAST_COMPLETED = intPreferencesKey("imap_last_completed")
        val IMAP_DETAILS_REREAD = booleanPreferencesKey("imap_details_reread")
        val BUDGET_ALERTS = booleanPreferencesKey("budget_alerts")
        val BUDGET_ALERTS_SENT = stringSetPreferencesKey("budget_alerts_sent")
        val BILL_REMINDERS = booleanPreferencesKey("bill_reminders")
        val MONTH_REVIEW = booleanPreferencesKey("month_review")
        val REMINDERS_SENT = stringSetPreferencesKey("reminders_sent")
        val HIDE_AMOUNTS = booleanPreferencesKey("hide_amounts")
        val LEARNED_NAMES = stringSetPreferencesKey("learned_names")
        val FARE_GUESS = booleanPreferencesKey("fare_guess")
        val FARE_MIN = longPreferencesKey("fare_min_minor")
        val FARE_MAX = longPreferencesKey("fare_max_minor")
        val LAST_BACKUP = longPreferencesKey("last_backup_ms")
        val SALARY = longPreferencesKey("salary_minor")
        val SAVE_PERCENT = intPreferencesKey("save_percent")
        val GROWTH_PERCENT = intPreferencesKey("growth_percent")
        val USDT_RATE = stringPreferencesKey("usdt_rate")
        val USDT_RATE_AT = longPreferencesKey("usdt_rate_at_ms")
        val USDT_RATE_P2P = booleanPreferencesKey("usdt_rate_p2p")
        val BINANCE_KEY_HINT = stringPreferencesKey("binance_key_hint")
        val BINANCE_LAST_SYNC = longPreferencesKey("binance_last_sync_ms")
        val BINANCE_LAST_ERROR = stringPreferencesKey("binance_last_error")
        val BINANCE_BALANCES = stringPreferencesKey("binance_balances")
        val BINANCE_WALLETS = stringPreferencesKey("binance_wallets")
        val BINANCE_LAST_ORDERS = intPreferencesKey("binance_last_orders")
        val BINANCE_LAST_MATCHED = intPreferencesKey("binance_last_matched")
        val PHONE_EXPLAINED = booleanPreferencesKey("phone_explained")
        val MENU_EXPLAINED = booleanPreferencesKey("menu_explained")
        val MOMO_SIM = intPreferencesKey("momo_sim")

        /** Not "code_ways": what was in there could come from a SIM card without MoMo, where MTN refuses everything. */
        val CODE_WAYS = stringPreferencesKey("code_ways_on_sim")

        /** The SIM card on which [CODE_WAYS] was found out. */
        val CODE_WAYS_SIM = intPreferencesKey("code_ways_sim")
        val BINANCE_ALL = listOf(
            BINANCE_KEY_HINT, BINANCE_LAST_SYNC, BINANCE_LAST_ERROR, BINANCE_BALANCES, BINANCE_WALLETS,
            BINANCE_LAST_ORDERS, BINANCE_LAST_MATCHED,
        )
    }

    val settings: Flow<AppSettings> = store.data.map { it.toSettings() }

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

    /** The growth a year, after inflation, that living off your savings is worked out with. */
    suspend fun setGrowthPercent(percent: Int) = edit {
        it[Keys.GROWTH_PERCENT] = percent.coerceIn(0, Independence.MAX_GROWTH_PERCENT)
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
        val backupRate = backup.usdtRate?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
        val backupRateAt = backup.usdtRateAtMs
        if (backupRate != null && backupRateAt != null && backupRateAt > (prefs[Keys.USDT_RATE_AT] ?: Long.MIN_VALUE)) {
            prefs[Keys.USDT_RATE] = backupRate.toPlainString()
            prefs[Keys.USDT_RATE_AT] = backupRateAt
            prefs.remove(Keys.USDT_RATE_P2P)
        }
        if (backup.salaryMinor != null && prefs[Keys.SALARY] == null) {
            prefs[Keys.SALARY] = backup.salaryMinor
            backup.savePercent?.let { prefs[Keys.SAVE_PERCENT] = it.coerceIn(0, SalaryPlanner.MAX_SAVE_PERCENT) }
        }
        if (backup.growthPercent != null && prefs[Keys.GROWTH_PERCENT] == null) {
            prefs[Keys.GROWTH_PERCENT] = backup.growthPercent.coerceIn(0, Independence.MAX_GROWTH_PERCENT)
        }
    }

    /**
     * The USDT rate (RWF per USDT) you typed, or that your latest P2P order on Binance paid ([fromP2p]); null
     * forgets it, so your buys set it.
     */
    suspend fun setUsdtRate(rwfPerUsdt: BigDecimal?, atMs: Long = System.currentTimeMillis(), fromP2p: Boolean = false) = edit {
        if (rwfPerUsdt == null || rwfPerUsdt.signum() <= 0) {
            it.remove(Keys.USDT_RATE)
            it.remove(Keys.USDT_RATE_AT)
            it.remove(Keys.USDT_RATE_P2P)
        } else {
            it[Keys.USDT_RATE] = rwfPerUsdt.stripTrailingZeros().toPlainString()
            it[Keys.USDT_RATE_AT] = atMs
            if (fromP2p) it[Keys.USDT_RATE_P2P] = true else it.remove(Keys.USDT_RATE_P2P)
        }
    }

    /** A Binance key was saved (its last characters, to show), or removed with everything the syncs read (null). */
    suspend fun setBinanceKey(hint: String?) = edit { prefs ->
        if (hint == null) {
            Keys.BINANCE_ALL.forEach { prefs.remove(it) }
        } else {
            prefs[Keys.BINANCE_KEY_HINT] = hint
            prefs.remove(Keys.BINANCE_LAST_ERROR)
        }
    }

    /** A Binance sync that worked, with what it read. */
    suspend fun recordBinanceSync(
        atMs: Long,
        balanceMinor: Long,
        wallets: Map<String, Long>,
        orders: Int,
        matched: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ) = edit { prefs ->
        prefs[Keys.BINANCE_LAST_SYNC] = atMs
        prefs.remove(Keys.BINANCE_LAST_ERROR)
        val balances = SyncedBalance.add(SyncedBalance.parse(prefs[Keys.BINANCE_BALANCES]), SyncedBalance(atMs, balanceMinor), zone)
        prefs[Keys.BINANCE_BALANCES] = SyncedBalance.format(balances)
        prefs[Keys.BINANCE_WALLETS] = wallets.entries.joinToString(";") { (name, minor) -> "${name.replace(";", " ").replace("=", " ")}=$minor" }
        prefs[Keys.BINANCE_LAST_ORDERS] = orders
        prefs[Keys.BINANCE_LAST_MATCHED] = matched
    }

    /** A Binance sync that failed: the message shows until one works. */
    suspend fun recordBinanceError(error: String) = edit { it[Keys.BINANCE_LAST_ERROR] = error }

    suspend fun setOnboarded() = edit { it[Keys.ONBOARDED] = true }

    suspend fun setPinHash(hash: String) = edit { it[Keys.PIN_HASH] = hash }

    suspend fun setBiometricEnabled(enabled: Boolean) = edit { it[Keys.BIOMETRIC] = enabled }

    suspend fun setImapEmail(email: String?) = edit {
        if (email.isNullOrBlank()) it.remove(Keys.IMAP_EMAIL) else it[Keys.IMAP_EMAIL] = email.trim()
    }

    /** A Gmail check that failed: the error shows until a check works. */
    suspend fun recordImapSync(atMs: Long, error: String?) = edit {
        if (error == null) {
            it[Keys.IMAP_LAST_SYNC] = atMs
            it.remove(Keys.IMAP_LAST_ERROR)
        } else {
            it[Keys.IMAP_LAST_ERROR] = error
        }
    }

    /** A Gmail check that worked, with what it found. */
    suspend fun recordImapSync(atMs: Long, found: Int, saved: Int, completed: Int, detailsReread: Boolean) = edit {
        it[Keys.IMAP_LAST_SYNC] = atMs
        it.remove(Keys.IMAP_LAST_ERROR)
        it[Keys.IMAP_LAST_FOUND] = found
        it[Keys.IMAP_LAST_SAVED] = saved
        it[Keys.IMAP_LAST_COMPLETED] = completed
        if (detailsReread) it[Keys.IMAP_DETAILS_REREAD] = true
    }

    /** Makes the next Gmail check read every alert of the last 120 days again. */
    suspend fun rereadAllAlerts() = edit {
        it.remove(Keys.IMAP_LAST_SYNC)
        it[Keys.IMAP_DETAILS_REREAD] = false
    }

    suspend fun setBudgetAlerts(enabled: Boolean) = edit { it[Keys.BUDGET_ALERTS] = enabled }

    suspend fun setBillReminders(enabled: Boolean) = edit { it[Keys.BILL_REMINDERS] = enabled }

    suspend fun setMonthReview(enabled: Boolean) = edit { it[Keys.MONTH_REVIEW] = enabled }

    /** Reminders already sent, as "bills|2026-12-23" or "month|2026-11". */
    suspend fun remindersSent(): Set<String> = store.data.first()[Keys.REMINDERS_SENT].orEmpty()

    /** Remembers a sent reminder, forgetting those older than about two months. */
    suspend fun markReminderSent(key: String, today: LocalDate) = edit { prefs ->
        val from = YearMonth.from(today).minusMonths(2).toString()
        val kept = prefs[Keys.REMINDERS_SENT].orEmpty().filter { it.substringAfter('|') >= from }
        prefs[Keys.REMINDERS_SENT] = (kept + key).toSet()
    }

    suspend fun setHideAmounts(hidden: Boolean) = edit { it[Keys.HIDE_AMOUNTS] = hidden }

    suspend fun setPhoneExplained() = edit { it[Keys.PHONE_EXPLAINED] = true }

    suspend fun setMenuExplained() = edit { it[Keys.MENU_EXPLAINED] = true }

    /** You said which SIM card your MoMo is on. */
    suspend fun setMomoSim(card: Int) = edit { it[Keys.MOMO_SIM] = card }

    /** The next codes go out on [card]. What MTN took or refused on another one says nothing about it. */
    suspend fun dialOn(card: Int) = edit { prefs ->
        val before = prefs[Keys.CODE_WAYS_SIM]
        if (before != null && before != card) prefs.remove(Keys.CODE_WAYS)
        prefs[Keys.CODE_WAYS_SIM] = card
    }

    /** Changes how much the app fills in for payments by [route]. */
    suspend fun changeCodeWay(route: PayRoute, to: (CodeWay) -> CodeWay) = edit { prefs ->
        val ways = waysOf(prefs[Keys.CODE_WAYS])
        val before = ways[route] ?: CodeWay.START
        val after = to(before)
        if (after != before) {
            prefs[Keys.CODE_WAYS] = (ways + (route to after)).entries.joinToString(";") { (r, way) -> "${r.name}=${way.format()}" }
        }
    }

    /** Alerts already sent, as "yyyy-MM|category|level", so each fires once a month. */
    suspend fun budgetAlertsSent(): Set<String> = store.data.first()[Keys.BUDGET_ALERTS_SENT].orEmpty()

    /** Records [key] as sent and forgets alerts from months before [month] ("yyyy-MM"). */
    suspend fun markBudgetAlertSent(key: String, month: String) = edit { prefs ->
        val kept = prefs[Keys.BUDGET_ALERTS_SENT].orEmpty().filter { it.substringBefore('|') >= month }
        prefs[Keys.BUDGET_ALERTS_SENT] = (kept + key).toSet()
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        store.edit { block(it) }
    }

    private fun Preferences.toSettings() = AppSettings(
        ownerName = this[Keys.OWNER_NAME].orEmpty(),
        onboarded = this[Keys.ONBOARDED] ?: false,
        pinHash = this[Keys.PIN_HASH],
        biometricEnabled = this[Keys.BIOMETRIC] ?: false,
        imapEmail = this[Keys.IMAP_EMAIL],
        imapLastSyncMs = this[Keys.IMAP_LAST_SYNC],
        imapLastError = this[Keys.IMAP_LAST_ERROR],
        imapLastFound = this[Keys.IMAP_LAST_FOUND],
        imapLastSaved = this[Keys.IMAP_LAST_SAVED],
        imapLastCompleted = this[Keys.IMAP_LAST_COMPLETED],
        imapDetailsReread = this[Keys.IMAP_DETAILS_REREAD] ?: false,
        budgetAlerts = this[Keys.BUDGET_ALERTS] ?: true,
        billReminders = this[Keys.BILL_REMINDERS] ?: true,
        monthReview = this[Keys.MONTH_REVIEW] ?: true,
        hideAmounts = this[Keys.HIDE_AMOUNTS] ?: false,
        learnedNames = this[Keys.LEARNED_NAMES].orEmpty(),
        fareGuess = this[Keys.FARE_GUESS] ?: true,
        fareMinMinor = this[Keys.FARE_MIN] ?: CategorizerSettings.DEFAULT_FARES.first,
        fareMaxMinor = this[Keys.FARE_MAX] ?: CategorizerSettings.DEFAULT_FARES.last,
        lastBackupMs = this[Keys.LAST_BACKUP],
        salaryMinor = this[Keys.SALARY],
        savePercent = this[Keys.SAVE_PERCENT] ?: SalaryPlanner.DEFAULT_SAVE_PERCENT,
        growthPercent = this[Keys.GROWTH_PERCENT],
        usdtRate = this[Keys.USDT_RATE]?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 },
        usdtRateAtMs = this[Keys.USDT_RATE_AT],
        usdtRateFromP2p = this[Keys.USDT_RATE_P2P] ?: false,
        binanceKeyHint = this[Keys.BINANCE_KEY_HINT],
        binanceLastSyncMs = this[Keys.BINANCE_LAST_SYNC],
        binanceLastError = this[Keys.BINANCE_LAST_ERROR],
        binanceBalances = SyncedBalance.parse(this[Keys.BINANCE_BALANCES]),
        binanceWallets = walletsOf(this[Keys.BINANCE_WALLETS]),
        binanceLastOrders = this[Keys.BINANCE_LAST_ORDERS],
        binanceLastMatched = this[Keys.BINANCE_LAST_MATCHED],
        phoneExplained = this[Keys.PHONE_EXPLAINED] ?: false,
        menuExplained = this[Keys.MENU_EXPLAINED] ?: false,
        momoSim = this[Keys.MOMO_SIM],
        codeWays = waysOf(this[Keys.CODE_WAYS]),
    )

    /** "MOMO_NUMBER=KIND,ALL,42;MOMO_PAY=ALL,ALL". */
    private fun waysOf(text: String?): Map<PayRoute, CodeWay> =
        text.orEmpty().split(';').mapNotNull { part ->
            val route = PayRoute.entries.firstOrNull { it.name == part.substringBefore('=') } ?: return@mapNotNull null
            CodeWay.parse(part.substringAfter('='))?.let { route to it }
        }.toMap()

    /** "Funding=280120000;Spot=8800000", in the order Binance listed them. */
    private fun walletsOf(text: String?): Map<String, Long> =
        text.orEmpty().split(';').mapNotNull { part ->
            val name = part.substringBefore('=', "").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            part.substringAfter('=').toLongOrNull()?.let { name to it }
        }.toMap()
}

/** Everything on Binance in USDT's smallest unit, as one sync read it at [atMs]. */
data class SyncedBalance(val atMs: Long, val usdtMinor: Long) {
    companion object {
        /** Days of synced balances kept: enough for Home's 30-day trend. */
        const val KEEP_DAYS = 40L

        /** Adds [new], keeping only the last sync of each day and the last [KEEP_DAYS] days, oldest first. */
        fun add(list: List<SyncedBalance>, new: SyncedBalance, zone: ZoneId): List<SyncedBalance> {
            val day = { b: SyncedBalance -> Instant.ofEpochMilli(b.atMs).atZone(zone).toLocalDate() }
            val oldest = day(new).minusDays(KEEP_DAYS - 1)
            return (list.filter { day(it) != day(new) && it.atMs < new.atMs } + new)
                .filter { !day(it).isBefore(oldest) }
                .sortedBy { it.atMs }
        }

        fun format(list: List<SyncedBalance>): String = list.joinToString(";") { "${it.atMs}=${it.usdtMinor}" }

        fun parse(text: String?): List<SyncedBalance> = text.orEmpty().split(';').mapNotNull { part ->
            val at = part.substringBefore('=', "").toLongOrNull() ?: return@mapNotNull null
            part.substringAfter('=').toLongOrNull()?.let { SyncedBalance(at, it) }
        }.sortedBy { it.atMs }
    }
}
