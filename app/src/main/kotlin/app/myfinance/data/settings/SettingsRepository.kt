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
import app.myfinance.ingest.imap.ReadEmails
import app.myfinance.insights.CategorizerSettings
import app.myfinance.insights.Independence
import app.myfinance.insights.Names
import app.myfinance.insights.RateSource
import app.myfinance.insights.SalaryPlanner
import app.myfinance.insights.UsdtRate
import app.myfinance.pay.CodeWay
import app.myfinance.pay.PayRoute
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "settings")

/** Values set during onboarding and in Settings. Nothing personal is built into the app. */
data class AppSettings(
    val ownerName: String = "",
    val onboarded: Boolean = false,
    val pinHash: String? = null,
    /** How many digits that PIN has, so that the app opens with the last one; null until it was typed once. */
    val pinLength: Int? = null,
    val biometricEnabled: Boolean = false,
    val imapEmail: String? = null,
    val imapLastSyncMs: Long? = null,
    val imapLastError: String? = null,
    /**
     * What the last Gmail check found: alert emails read, new transactions, earlier ones given their details, and
     * ones that had been saved twice.
     */
    val imapLastFound: Int? = null,
    val imapLastSaved: Int? = null,
    val imapLastCompleted: Int? = null,
    val imapLastMerged: Int? = null,
    /** The newest alert read by a check whose connection then dropped: the next one goes on from there. */
    val imapReachedMs: Long? = null,
    /** What the folder with all mail is called in the Gmail that is connected; null until it was opened once. */
    val imapFolder: String? = null,
    /** The alerts of the last days that were read, so that checks leave them out. */
    val imapRead: ReadEmails = ReadEmails.NONE,
    /** Which way of reading alerts everything in Gmail was last read with; see [ALERT_READING]. */
    val alertReading: Int = 0,
    /** Whose SMS the inbox was last read for, to the end; see [SMS_READING]. 0 while the first reading, or one you asked for, isn't. */
    val smsReading: Int = 0,
    /** When the newest SMS came that a reading of the whole inbox got to, while it isn't at the end: the next one goes on from there. */
    val smsReachedMs: Long? = null,
    /** Notify when a budget reaches 80% and 100%. */
    val budgetAlerts: Boolean = true,
    /** A morning reminder the day before a regular payment is due, and when a payment to make is still unpaid close to payday. */
    val billReminders: Boolean = true,
    /** The unpaid payments to make you don't want to hear of until payday, as StillUnpaid calls them. */
    val unpaidQuiet: Set<String> = emptySet(),
    /** On the 1st, a notification with what last month's money did. */
    val monthReview: Boolean = true,
    /** Ask in a notification what a payment was for, when the app can't tell. */
    val askWhatFor: Boolean = true,
    /** Hide balances on the home screen, for when someone is looking over your shoulder. */
    val hideAmounts: Boolean = false,
    /** Whether the app is light, dark, or as the phone is. */
    val appearance: Appearance = Appearance.PHONE,
    /** Whether the app opens with its land and its name, before the page it opens on. */
    val openingScene: Boolean = true,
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
    /** The day you said your next salary comes, and the day you said it; null goes by the day of the last one. */
    val nextPayday: LocalDate? = null,
    val nextPaydaySetOn: LocalDate? = null,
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
    /** Payments from long ago came in, so the next sync looks for the orders they belong to as far back as Binance keeps them. */
    val binanceAllOrders: Boolean = false,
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
    /** When a sync last read deposits, withdrawals and Binance Pay to the end. */
    val binanceMovesMs: Long? = null,
    /** Which of those the last sync couldn't read, and why; null once it read them all. */
    val binanceMovesError: String? = null,
    /** You let the app read Binance's emails about card payments in the Gmail that is connected. */
    val cardEmails: Boolean = false,
    /** When all of those emails were last read. */
    val cardEmailsLastMs: Long? = null,
    /** The newest one read by a check that then had to stop: the next one goes on from there. */
    val cardEmailsReachedMs: Long? = null,
    /** The ones of the last days that were read, so that checks leave them out. */
    val cardEmailsRead: ReadEmails = ReadEmails.NONE,
    val cardEmailsError: String? = null,
    /** You took away the example that stands in for your own payments until the first of them comes in. */
    val exampleGone: Boolean = false,
    /** You were told what the phone permission is for when paying, and answered; without it, codes open in the dialer. */
    val phoneExplained: Boolean = false,
    /** You were shown what to paste and type in MTN's own menu. */
    val menuExplained: Boolean = false,
    /** The SIM card you said your MoMo is on, by Android's number for it; null leaves that to the app to find out. */
    val momoSim: Int? = null,
    /** How much the app fills in for each kind of payment, where that is no longer how it started out. */
    val codeWays: Map<PayRoute, CodeWay> = emptyMap(),
) {
    /** Whether every alert in Gmail was read the way this version reads them; if not, the next check reads them all. */
    val alertsUpToDate: Boolean get() = alertReading >= ALERT_READING

    /** Whether the SMS inbox was read for everyone this version reads. */
    val smsUpToDate: Boolean get() = smsReading >= SMS_READING

    fun codeWay(route: PayRoute): CodeWay = codeWays[route] ?: CodeWay.start(route)

    /** What sorting transactions needs from your settings. */
    fun categorizerSettings() = CategorizerSettings(
        ownerNames = (listOf(ownerName) + learnedNames).filter { it.isNotBlank() }.distinct(),
        fareRangeMinor = if (fareGuess) fareMinMinor..fareMaxMinor else null,
    )

    /** The rate you typed or your newest P2P order's, with the moment it is from. */
    fun savedUsdtRate(zone: ZoneId = ZoneId.systemDefault()): UsdtRate? = usdtRate?.let { rate ->
        val at = usdtRateAtMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }
        UsdtRate(rate, if (usdtRateFromP2p) RateSource.P2P else RateSource.TYPED, at)
    }

    companion object {
        /**
         * Goes up when a version reads alerts better, so that the ones already saved are read again once and
         * corrected. 1: keeps a payment and its charge apart, and puts alerts saved twice together (v0.5.4). 2: sees a balance
         * below zero, and finds any alert that never reached the app before it says that one is missing (v0.17.0).
         */
        const val ALERT_READING = 2

        /**
         * Goes up when a version reads SMS that earlier ones left out, so that the whole inbox is read once more. 1: MoKash's
         * (v0.5.4). 2: MoMo's that a first reading didn't get to because the app was closed meanwhile (v0.17.2). 3: those
         * that tell of money in words the app doesn't know, which it took for adverts (v0.19.0). A parser that keeps more
         * says from which reading on, in its `since`.
         */
        const val SMS_READING = 3
    }
}

@Singleton
class SettingsRepository(private val store: DataStore<Preferences>) {
    @Inject constructor(@ApplicationContext context: Context) : this(context.settingsStore)

    private object Keys {
        val OWNER_NAME = stringPreferencesKey("owner_name")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_LENGTH = intPreferencesKey("pin_length")
        val BIOMETRIC = booleanPreferencesKey("biometric_enabled")
        val IMAP_EMAIL = stringPreferencesKey("imap_email")
        val IMAP_LAST_SYNC = longPreferencesKey("imap_last_sync_ms")
        val IMAP_LAST_ERROR = stringPreferencesKey("imap_last_error")
        val IMAP_LAST_FOUND = intPreferencesKey("imap_last_found")
        val IMAP_LAST_SAVED = intPreferencesKey("imap_last_saved")
        val IMAP_LAST_COMPLETED = intPreferencesKey("imap_last_completed")
        val IMAP_LAST_MERGED = intPreferencesKey("imap_last_merged")
        val IMAP_REACHED = longPreferencesKey("imap_reached_ms")
        val IMAP_FOLDER = stringPreferencesKey("imap_folder")
        val IMAP_READ = stringPreferencesKey("imap_read")
        val ALERT_READING = intPreferencesKey("alert_reading")
        val SMS_READING = intPreferencesKey("sms_reading")

        /** Of this reading only: the next one begins at the beginning. */
        val SMS_REACHED = longPreferencesKey("sms_reached_ms_${AppSettings.SMS_READING}")

        val CARD_EMAILS = booleanPreferencesKey("card_emails")
        val CARD_EMAILS_LAST = longPreferencesKey("card_emails_last_ms")
        val CARD_EMAILS_REACHED = longPreferencesKey("card_emails_reached_ms")
        val CARD_EMAILS_READ = stringPreferencesKey("card_emails_read")
        val CARD_EMAILS_ERROR = stringPreferencesKey("card_emails_error")

        /** Where the checks have got to in one mailbox, and whether they may read Binance's card emails in it. */
        val IMAP_PLACE = listOf(
            IMAP_LAST_SYNC, IMAP_LAST_ERROR, IMAP_LAST_FOUND, IMAP_LAST_SAVED, IMAP_LAST_COMPLETED, IMAP_LAST_MERGED, IMAP_REACHED, IMAP_FOLDER,
            IMAP_READ, ALERT_READING, CARD_EMAILS, CARD_EMAILS_LAST, CARD_EMAILS_REACHED, CARD_EMAILS_READ, CARD_EMAILS_ERROR,
        )
        val KEPT_FOR_REVIEW = stringSetPreferencesKey("kept_for_review")
        val REVIEW_READ_BY = intPreferencesKey("review_read_by")
        val BUDGET_ALERTS = booleanPreferencesKey("budget_alerts")
        val BUDGET_ALERTS_SENT = stringSetPreferencesKey("budget_alerts_sent")
        val BILL_REMINDERS = booleanPreferencesKey("bill_reminders")
        val MONTH_REVIEW = booleanPreferencesKey("month_review")
        val ASK_WHAT_FOR = booleanPreferencesKey("ask_what_for")
        val REMINDERS_SENT = stringSetPreferencesKey("reminders_sent")
        val UNPAID_QUIET = stringSetPreferencesKey("unpaid_quiet")
        val HIDE_AMOUNTS = booleanPreferencesKey("hide_amounts")
        val APPEARANCE = stringPreferencesKey("appearance")
        val OPENING_SCENE = booleanPreferencesKey("opening_scene")
        val LEARNED_NAMES = stringSetPreferencesKey("learned_names")
        val FARE_GUESS = booleanPreferencesKey("fare_guess")
        val FARE_MIN = longPreferencesKey("fare_min_minor")
        val FARE_MAX = longPreferencesKey("fare_max_minor")
        val LAST_BACKUP = longPreferencesKey("last_backup_ms")
        val SALARY = longPreferencesKey("salary_minor")
        val SAVE_PERCENT = intPreferencesKey("save_percent")
        val NEXT_PAYDAY = longPreferencesKey("next_payday_day")
        val NEXT_PAYDAY_SET_ON = longPreferencesKey("next_payday_set_on_day")
        val GROWTH_PERCENT = intPreferencesKey("growth_percent")
        val USDT_RATE = stringPreferencesKey("usdt_rate")
        val USDT_RATE_AT = longPreferencesKey("usdt_rate_at_ms")
        val USDT_RATE_P2P = booleanPreferencesKey("usdt_rate_p2p")
        val BINANCE_KEY_HINT = stringPreferencesKey("binance_key_hint")
        val BINANCE_LAST_SYNC = longPreferencesKey("binance_last_sync_ms")
        val BINANCE_ALL_ORDERS = booleanPreferencesKey("binance_all_orders")
        val BINANCE_LAST_ERROR = stringPreferencesKey("binance_last_error")
        val BINANCE_BALANCES = stringPreferencesKey("binance_balances")
        val BINANCE_WALLETS = stringPreferencesKey("binance_wallets")
        val BINANCE_LAST_ORDERS = intPreferencesKey("binance_last_orders")
        val BINANCE_LAST_MATCHED = intPreferencesKey("binance_last_matched")
        val BINANCE_MOVES = longPreferencesKey("binance_moves_ms")
        val BINANCE_MOVES_ERROR = stringPreferencesKey("binance_moves_error")
        val EXAMPLE_GONE = booleanPreferencesKey("example_gone")
        val PHONE_EXPLAINED = booleanPreferencesKey("phone_explained")
        val MENU_EXPLAINED = booleanPreferencesKey("menu_explained")
        val MOMO_SIM = intPreferencesKey("momo_sim")

        /** Not "code_ways": what was in there could come from a SIM card without MoMo, where MTN refuses everything. */
        val CODE_WAYS = stringPreferencesKey("code_ways_on_sim")

        /** The SIM card on which [CODE_WAYS] was found out. */
        val CODE_WAYS_SIM = intPreferencesKey("code_ways_sim")
        val BINANCE_ALL = listOf(
            BINANCE_KEY_HINT, BINANCE_LAST_SYNC, BINANCE_LAST_ERROR, BINANCE_BALANCES, BINANCE_WALLETS,
            BINANCE_LAST_ORDERS, BINANCE_LAST_MATCHED, BINANCE_MOVES, BINANCE_MOVES_ERROR, BINANCE_ALL_ORDERS,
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

    /** The day your next salary comes, as you said it [today]; null forgets it. */
    suspend fun setNextPayday(date: LocalDate?, today: LocalDate) = edit {
        if (date == null) {
            it.remove(Keys.NEXT_PAYDAY)
            it.remove(Keys.NEXT_PAYDAY_SET_ON)
        } else {
            it[Keys.NEXT_PAYDAY] = date.toEpochDay()
            it[Keys.NEXT_PAYDAY_SET_ON] = today.toEpochDay()
        }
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
        prefs[Keys.ASK_WHAT_FOR] = backup.askWhatFor
        prefs[Keys.HIDE_AMOUNTS] = backup.hideAmounts
        if (backup.appearance != null && prefs[Keys.APPEARANCE] == null) prefs[Keys.APPEARANCE] = Appearance.of(backup.appearance).name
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

    /** A Binance sync that worked, with what it read; [allOrders] if it went as far back as Binance keeps them. */
    suspend fun recordBinanceSync(
        atMs: Long,
        balanceMinor: Long,
        wallets: Map<String, Long>,
        orders: Int,
        matched: Int,
        zone: ZoneId = ZoneId.systemDefault(),
        allOrders: Boolean = false,
    ) = edit { prefs ->
        prefs[Keys.BINANCE_LAST_SYNC] = atMs
        if (allOrders) prefs.remove(Keys.BINANCE_ALL_ORDERS)
        prefs.remove(Keys.BINANCE_LAST_ERROR)
        val balances = SyncedBalance.add(SyncedBalance.parse(prefs[Keys.BINANCE_BALANCES]), SyncedBalance(atMs, balanceMinor), zone)
        prefs[Keys.BINANCE_BALANCES] = SyncedBalance.format(balances)
        prefs[Keys.BINANCE_WALLETS] = wallets.entries.joinToString(";") { (name, minor) -> "${name.replace(";", " ").replace("=", " ")}=$minor" }
        prefs[Keys.BINANCE_LAST_ORDERS] = orders
        prefs[Keys.BINANCE_LAST_MATCHED] = matched
    }

    /** Deposits, withdrawals and Binance Pay were read by a sync; with an [error], not all of them. */
    suspend fun recordBinanceMoves(atMs: Long, error: String? = null) = edit {
        if (error == null) {
            it[Keys.BINANCE_MOVES] = atMs
            it.remove(Keys.BINANCE_MOVES_ERROR)
        } else {
            it[Keys.BINANCE_MOVES_ERROR] = error
        }
    }

    /** A Binance sync that failed: the message shows until one works. */
    suspend fun recordBinanceError(error: String) = edit { it[Keys.BINANCE_LAST_ERROR] = error }

    suspend fun setOnboarded() = edit { it[Keys.ONBOARDED] = true }

    suspend fun takeExampleAway() = edit { it[Keys.EXAMPLE_GONE] = true }

    suspend fun setPinHash(hash: String, length: Int? = null) = edit {
        it[Keys.PIN_HASH] = hash
        if (length == null) it.remove(Keys.PIN_LENGTH) else it[Keys.PIN_LENGTH] = length
    }

    /** For a PIN from before the app kept its length. */
    suspend fun setPinLength(length: Int) = edit { it[Keys.PIN_LENGTH] = length }

    suspend fun setBiometricEnabled(enabled: Boolean) = edit { it[Keys.BIOMETRIC] = enabled }

    /** Another mailbox (or one connected again) is read from the start. */
    suspend fun setImapEmail(email: String?) = edit {
        val address = email?.trim().orEmpty()
        if (address != it[Keys.IMAP_EMAIL].orEmpty()) Keys.IMAP_PLACE.forEach { key -> it.remove(key) }
        if (address.isEmpty()) it.remove(Keys.IMAP_EMAIL) else it[Keys.IMAP_EMAIL] = address
    }

    /** A Gmail check that failed: the error shows until a check works. */
    suspend fun recordImapError(error: String?) = edit {
        if (error == null) it.remove(Keys.IMAP_LAST_ERROR) else it[Keys.IMAP_LAST_ERROR] = error
    }

    /** How far a Gmail check has got, for the next one to go on from if this one doesn't reach the end. */
    suspend fun recordImapReached(sentAtMs: Long) = edit { it[Keys.IMAP_REACHED] = maxOf(sentAtMs, it[Keys.IMAP_REACHED] ?: 0) }

    /** What the folder with all mail is called, to open it without asking. */
    suspend fun setImapFolder(name: String) = edit { it[Keys.IMAP_FOLDER] = name }

    /** A Gmail check that read everything there was, with what it found, and the emails that don't have to be [read] again. */
    suspend fun recordImapSync(atMs: Long, found: Int, saved: Int, completed: Int, merged: Int, read: ReadEmails) = edit {
        it[Keys.IMAP_LAST_SYNC] = atMs
        it.remove(Keys.IMAP_LAST_ERROR)
        it.remove(Keys.IMAP_REACHED)
        it[Keys.IMAP_LAST_FOUND] = found
        it[Keys.IMAP_LAST_SAVED] = saved
        it[Keys.IMAP_LAST_COMPLETED] = completed
        it[Keys.IMAP_LAST_MERGED] = merged
        it[Keys.IMAP_READ] = read.asText()
        it[Keys.ALERT_READING] = AppSettings.ALERT_READING
    }

    /** Makes the next Gmail check read every alert again, as far back as the app reads. */
    suspend fun rereadAllAlerts() = edit {
        it.remove(Keys.ALERT_READING)
        it.remove(Keys.IMAP_REACHED)
    }

    /** Whether Binance's emails about card payments may be read. What was read before stays read. */
    suspend fun setCardEmails(on: Boolean) = edit {
        if (on) it[Keys.CARD_EMAILS] = true else it.remove(Keys.CARD_EMAILS)
        it.remove(Keys.CARD_EMAILS_ERROR)
    }

    /** How far reading the card emails has got, for the next check to go on from if this one has to stop. */
    suspend fun recordCardEmailsReached(sentAtMs: Long) = edit {
        it[Keys.CARD_EMAILS_REACHED] = maxOf(sentAtMs, it[Keys.CARD_EMAILS_REACHED] ?: 0)
    }

    /** A check that read all the card emails, and the ones that don't have to be [read] again. */
    suspend fun recordCardEmails(atMs: Long, read: ReadEmails) = edit {
        it[Keys.CARD_EMAILS_LAST] = atMs
        it[Keys.CARD_EMAILS_READ] = read.asText()
        it.remove(Keys.CARD_EMAILS_REACHED)
        it.remove(Keys.CARD_EMAILS_ERROR)
    }

    /** A check of the card emails that had to stop. */
    suspend fun recordCardEmailsError(error: String) = edit { it[Keys.CARD_EMAILS_ERROR] = error }

    /**
     * The messages that were kept for review in the last days. Checks read those days again, and one you dismissed shouldn't
     * come back with each of them.
     */
    suspend fun keptForReview(today: LocalDate): Set<String> =
        store.data.first()[Keys.KEPT_FOR_REVIEW].orEmpty().filter { it.isRecent(today) }.map { it.substringAfter('|') }.toSet()

    /** Notes that messages were kept for review, once they are. */
    suspend fun recordKeptForReview(fingerprints: List<String>, today: LocalDate) = edit { prefs ->
        val kept = prefs[Keys.KEPT_FOR_REVIEW].orEmpty().filter { it.isRecent(today) }
        val known = kept.map { it.substringAfter('|') }
        prefs[Keys.KEPT_FOR_REVIEW] = (kept + (fingerprints - known.toSet()).map { "${today.toEpochDay()}|$it" }).toSet()
    }

    /** The version of the app that last tried to read what was kept for review; null before the first did. */
    suspend fun reviewReadBy(): Int? = store.data.first()[Keys.REVIEW_READ_BY]

    suspend fun recordReviewRead(version: Int) = edit { it[Keys.REVIEW_READ_BY] = version }

    private fun String.isRecent(today: LocalDate) = substringBefore('|').toLong() > today.toEpochDay() - REVIEW_DAYS

    /** You asked for the whole SMS inbox to be read, whether it was before or not. */
    suspend fun recordSmsUnread() = edit {
        it.remove(Keys.SMS_READING)
        it.remove(Keys.SMS_REACHED)
    }

    /** The whole SMS inbox has to be read once more, though earlier readings went through it. */
    suspend fun recordSmsToReadAgain() = edit {
        it[Keys.SMS_READING]?.let { done -> it[Keys.SMS_READING] = done.coerceAtMost(AppSettings.SMS_READING - 1) }
        it.remove(Keys.SMS_REACHED)
    }

    /** The SMS inbox was read for everyone this version reads, to the end. */
    suspend fun recordSmsRead() = edit {
        it[Keys.SMS_READING] = AppSettings.SMS_READING
        it.remove(Keys.SMS_REACHED)
    }

    /** A reading of the whole inbox got to the SMS of [atMs], and has [saved] any since it last said so. */
    suspend fun recordSmsReached(atMs: Long, saved: Boolean) = edit {
        it[Keys.SMS_REACHED] = atMs
        if (saved) it[Keys.BINANCE_ALL_ORDERS] = true
    }

    suspend fun setBudgetAlerts(enabled: Boolean) = edit { it[Keys.BUDGET_ALERTS] = enabled }

    suspend fun setBillReminders(enabled: Boolean) = edit { it[Keys.BILL_REMINDERS] = enabled }

    suspend fun setMonthReview(enabled: Boolean) = edit { it[Keys.MONTH_REVIEW] = enabled }

    suspend fun setAskWhatFor(enabled: Boolean) = edit { it[Keys.ASK_WHAT_FOR] = enabled }

    /** Reminders already sent, as "bills|2026-12-23" or "month|2026-11". */
    suspend fun remindersSent(): Set<String> = store.data.first()[Keys.REMINDERS_SENT].orEmpty()

    /** Remembers a sent reminder, forgetting those older than about two months. */
    suspend fun markReminderSent(key: String, today: LocalDate) = edit { prefs ->
        val from = YearMonth.from(today).minusMonths(2).toString()
        val kept = prefs[Keys.REMINDERS_SENT].orEmpty().filter { it.substringAfter('|') >= from }
        prefs[Keys.REMINDERS_SENT] = (kept + key).toSet()
    }

    /** You don't want to hear of these unpaid payments until payday; see StillUnpaid. Those of paydays long gone are forgotten. */
    suspend fun setUnpaidQuiet(keys: List<String>, today: LocalDate) = edit { prefs ->
        val from = today.minusMonths(1).toString()
        prefs[Keys.UNPAID_QUIET] = prefs[Keys.UNPAID_QUIET].orEmpty().filter { it.substringAfter('|') >= from }.toSet() + keys
    }

    suspend fun setHideAmounts(hidden: Boolean) = edit { it[Keys.HIDE_AMOUNTS] = hidden }

    suspend fun setAppearance(appearance: Appearance) = edit { it[Keys.APPEARANCE] = appearance.name }

    suspend fun setOpeningScene(shown: Boolean) = edit { it[Keys.OPENING_SCENE] = shown }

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
        val before = ways[route] ?: CodeWay.start(route)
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
        pinLength = this[Keys.PIN_LENGTH],
        biometricEnabled = this[Keys.BIOMETRIC] ?: false,
        imapEmail = this[Keys.IMAP_EMAIL],
        imapLastSyncMs = this[Keys.IMAP_LAST_SYNC],
        imapLastError = this[Keys.IMAP_LAST_ERROR],
        imapLastFound = this[Keys.IMAP_LAST_FOUND],
        imapLastSaved = this[Keys.IMAP_LAST_SAVED],
        imapLastCompleted = this[Keys.IMAP_LAST_COMPLETED],
        imapLastMerged = this[Keys.IMAP_LAST_MERGED],
        imapReachedMs = this[Keys.IMAP_REACHED],
        imapFolder = this[Keys.IMAP_FOLDER],
        imapRead = ReadEmails.of(this[Keys.IMAP_READ]),
        alertReading = this[Keys.ALERT_READING] ?: 0,
        smsReading = this[Keys.SMS_READING] ?: 0,
        smsReachedMs = this[Keys.SMS_REACHED],
        budgetAlerts = this[Keys.BUDGET_ALERTS] ?: true,
        billReminders = this[Keys.BILL_REMINDERS] ?: true,
        unpaidQuiet = this[Keys.UNPAID_QUIET].orEmpty(),
        monthReview = this[Keys.MONTH_REVIEW] ?: true,
        askWhatFor = this[Keys.ASK_WHAT_FOR] ?: true,
        hideAmounts = this[Keys.HIDE_AMOUNTS] ?: false,
        appearance = Appearance.of(this[Keys.APPEARANCE]),
        openingScene = this[Keys.OPENING_SCENE] ?: true,
        learnedNames = this[Keys.LEARNED_NAMES].orEmpty(),
        fareGuess = this[Keys.FARE_GUESS] ?: true,
        fareMinMinor = this[Keys.FARE_MIN] ?: CategorizerSettings.DEFAULT_FARES.first,
        fareMaxMinor = this[Keys.FARE_MAX] ?: CategorizerSettings.DEFAULT_FARES.last,
        lastBackupMs = this[Keys.LAST_BACKUP],
        salaryMinor = this[Keys.SALARY],
        savePercent = this[Keys.SAVE_PERCENT] ?: SalaryPlanner.DEFAULT_SAVE_PERCENT,
        nextPayday = this[Keys.NEXT_PAYDAY]?.let(LocalDate::ofEpochDay),
        nextPaydaySetOn = this[Keys.NEXT_PAYDAY_SET_ON]?.let(LocalDate::ofEpochDay),
        growthPercent = this[Keys.GROWTH_PERCENT],
        usdtRate = this[Keys.USDT_RATE]?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 },
        usdtRateAtMs = this[Keys.USDT_RATE_AT],
        usdtRateFromP2p = this[Keys.USDT_RATE_P2P] ?: false,
        binanceKeyHint = this[Keys.BINANCE_KEY_HINT],
        binanceLastSyncMs = this[Keys.BINANCE_LAST_SYNC],
        binanceAllOrders = this[Keys.BINANCE_ALL_ORDERS] ?: false,
        binanceLastError = this[Keys.BINANCE_LAST_ERROR],
        binanceBalances = SyncedBalance.parse(this[Keys.BINANCE_BALANCES]),
        binanceWallets = walletsOf(this[Keys.BINANCE_WALLETS]),
        binanceLastOrders = this[Keys.BINANCE_LAST_ORDERS],
        binanceLastMatched = this[Keys.BINANCE_LAST_MATCHED],
        binanceMovesMs = this[Keys.BINANCE_MOVES],
        binanceMovesError = this[Keys.BINANCE_MOVES_ERROR],
        cardEmails = this[Keys.CARD_EMAILS] ?: false,
        cardEmailsLastMs = this[Keys.CARD_EMAILS_LAST],
        cardEmailsReachedMs = this[Keys.CARD_EMAILS_REACHED],
        cardEmailsRead = ReadEmails.of(this[Keys.CARD_EMAILS_READ]),
        cardEmailsError = this[Keys.CARD_EMAILS_ERROR],
        exampleGone = this[Keys.EXAMPLE_GONE] ?: false,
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

    private companion object {
        /** Longer than any check reads back for emails that came late. */
        const val REVIEW_DAYS = 7
    }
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
