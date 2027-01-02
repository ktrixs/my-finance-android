package app.myfinance.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import app.myfinance.BuildConfig
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.db.AlertKeys
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.TxStatus
import app.myfinance.data.db.countedByHand
import app.myfinance.data.settings.Appearance
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.insights.PlannedPayments
import app.myfinance.parser.TxKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a restore changed on this phone. */
data class RestoreResult(
    /** Transactions the phone didn't have (ones you had removed are added too, but not counted). */
    val added: Int,
    /** Transactions it had, given back your category, note or loan details, or removed as you had. */
    val updated: Int,
)

/**
 * Backups you keep wherever you like (Google Drive, your computer), locked with your password, and
 * a spreadsheet of every transaction. A restore adds what the backup has and keeps everything already
 * on the phone, so restoring twice, or onto a phone that has read new messages since, loses nothing.
 */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
) {
    suspend fun collect(nowMs: Long = System.currentTimeMillis()): BackupData = withContext(Dispatchers.IO) {
        val s = settings.current()
        collectFrom(
            db,
            BackupSettings(
                ownerName = s.ownerName,
                learnedNames = s.learnedNames,
                budgetAlerts = s.budgetAlerts,
                askWhatFor = s.askWhatFor,
                hideAmounts = s.hideAmounts,
                appearance = s.appearance.takeIf { it != Appearance.PHONE }?.name,
                fareGuess = s.fareGuess,
                fareMinMinor = s.fareMinMinor,
                fareMaxMinor = s.fareMaxMinor,
                salaryMinor = s.salaryMinor,
                savePercent = s.salaryMinor?.let { s.savePercent },
                growthPercent = s.growthPercent,
                usdtRate = s.usdtRate?.toPlainString(),
                usdtRateAtMs = s.usdtRate?.let { s.usdtRateAtMs },
            ),
            nowMs,
        )
    }

    /** Writes a backup locked with [password] to [uri] (a file you picked), and returns what it holds. */
    suspend fun writeBackup(uri: Uri, password: CharArray): BackupData {
        val data = collect()
        val sealed = withContext(Dispatchers.Default) { BackupCipher.seal(BackupJson.encode(data), password) }
        withContext(Dispatchers.IO) {
            val out = openEmpty(uri) ?: throw IOException("Couldn't open the file to save the backup.")
            out.use { it.write(sealed) }
        }
        settings.recordBackup(data.createdAt)
        return data
    }

    /** Opens the backup at [uri] with [password]. Nothing on the phone changes until [restore]. */
    suspend fun readBackup(uri: Uri, password: CharArray): BackupData {
        val bytes = withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Couldn't open that file.")
            input.use { readLimited(it) }
        }
        return withContext(Dispatchers.Default) { BackupJson.decode(BackupCipher.open(bytes, password)) }
    }

    suspend fun restore(data: BackupData): RestoreResult {
        val result = restoreInto(db, data)
        settings.restoreFrom(data.settings)
        // What you counted yourself there may be read here already, from the message itself: reading that again puts the two together.
        if (data.transactions.any { it.countedByHand }) settings.recordSmsToReadAgain()
        return result
    }

    /** Writes every transaction, from every account, to [uri] as a spreadsheet. Returns how many. */
    suspend fun exportCsv(uri: Uri): Int {
        val rows = withContext(Dispatchers.IO) {
            AnalyticsRepository.build(
                txs = db.transactions().allActive(),
                // Hidden accounts too: the export is everything.
                wallets = db.wallets().all().map { it.copy(enabled = true) },
                rules = db.categoryRules().all(),
                settlements = db.loanSettlements().all(),
                settings = settings.current().categorizerSettings(),
            ).rows
        }
        withContext(Dispatchers.IO) {
            val out = openEmpty(uri) ?: throw IOException("Couldn't open the file to save the spreadsheet.")
            OutputStreamWriter(out, Charsets.UTF_8).buffered().use { CsvExport.write(rows.asReversed(), it) }
        }
        return rows.size
    }

    /**
     * Opens [uri] to be written from the start, with nothing of an older file left after the end. Since Android 10 "w" alone may
     * leave that there, and a backup with more behind it no longer opens. Not every app that keeps files knows "wt".
     */
    private fun openEmpty(uri: Uri): OutputStream? = try {
        context.contentResolver.openOutputStream(uri, "wt")
    } catch (e: Exception) {
        if (e !is FileNotFoundException && e !is IllegalArgumentException && e !is UnsupportedOperationException) throw e
        context.contentResolver.openOutputStream(uri, "w")
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (out.size() + n > MAX_FILE_BYTES) throw NotABackupException()
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    companion object {
        /** Far bigger than any real backup (they are a few hundred KB). */
        private const val MAX_FILE_BYTES = 64 * 1024 * 1024

        suspend fun collectFrom(db: AppDatabase, settings: BackupSettings, nowMs: Long): BackupData = BackupData(
            createdAt = nowMs,
            appVersion = BuildConfig.VERSION_NAME,
            wallets = db.wallets().all(),
            transactions = db.transactions().everything(),
            rules = db.categoryRules().all(),
            budgets = db.budgets().all(),
            settlements = db.loanSettlements().all(),
            reviewItems = db.reviewItems().all(),
            settings = settings,
            plannedPayments = db.plannedPayments().all(),
            balanceChecks = db.balanceChecks().all(),
            payees = db.payees().all(),
        )

        /**
         * Adds the backup to [db] in one go (all or nothing). Accounts are matched by type and currency,
         * transactions by the key that stops one alert being saved twice. A transaction already here
         * takes your category, note and loan details from the backup, and is removed if you had removed
         * it. Rules and budgets from the backup replace the same ones here. Payments to make are added
         * unless the same one is already here, and transactions keep which payment they pay. So are the
         * people and shops you pay, and one already here only takes what it doesn't know yet.
         */
        suspend fun restoreInto(db: AppDatabase, data: BackupData): RestoreResult = db.withTransaction {
            val walletIds = HashMap<Long, Long>()
            for (wallet in data.wallets) {
                val here = db.wallets().find(wallet.type, wallet.currency)
                walletIds[wallet.id] = if (here == null) {
                    db.wallets().insert(wallet.copy(id = 0))
                } else {
                    if (here.enabled != wallet.enabled) db.wallets().update(here.copy(enabled = wallet.enabled))
                    here.id
                }
            }

            // Payment ids differ between phones: map the backup's to this phone's.
            val plannedIds = HashMap<Long, Long>()
            val plannedHere = db.plannedPayments().all()
            for (payment in data.plannedPayments) {
                val same = plannedHere.firstOrNull {
                    it.name == payment.name && it.amountMinor == payment.amountMinor && it.currency == payment.currency &&
                        it.monthly == payment.monthly && it.createdAt == payment.createdAt
                }
                plannedIds[payment.id] = same?.id ?: db.plannedPayments().insert(payment.copy(id = 0))
                // Which category pays it: what you said on this phone stays, and where nothing was said the backup's answer comes in.
                if (same != null && same.categoryKey == null && payment.categoryKey != null) db.plannedPayments().update(same.copy(categoryKey = payment.categoryKey))
            }
            fun plannedChoice(backup: Long?): Long? = when (backup) {
                null -> null
                PlannedPayments.NONE -> PlannedPayments.NONE
                else -> plannedIds[backup]
            }

            var added = 0
            var updated = 0
            // Row ids differ between phones too: USDT buys name their other side by id, so remember the mapping.
            val txIds = HashMap<Long, Long>()
            for (saved in data.transactions) {
                val walletId = walletIds[saved.walletId] ?: continue
                // A backup made before v0.5.4 has I&M's alerts under their old keys.
                val tx = saved.copy(dedupKey = AlertKeys.of(saved))
                val here = db.transactions().findByDedupKey(tx.dedupKey)
                if (here == null) {
                    val newId = db.transactions().insert(
                        tx.copy(id = 0, walletId = walletId, plannedPaymentId = plannedChoice(tx.plannedPaymentId), conversionId = null),
                    )
                    if (newId > 0) txIds[tx.id] = newId
                    if (newId > 0 && tx.status != TxStatus.VOID) added++
                    continue
                }
                txIds[tx.id] = here.id
                val merged = here.copy(
                    categoryKey = tx.categoryKey ?: here.categoryKey,
                    note = tx.note ?: here.note,
                    loanWith = tx.loanWith ?: here.loanWith,
                    plannedPaymentId = plannedChoice(tx.plannedPaymentId) ?: here.plannedPaymentId,
                    // Paid to your own account from the app, which the message alone doesn't always tell.
                    kind = if (tx.kind == TxKind.INTERNAL_TRANSFER) tx.kind else here.kind,
                    counterpartyWallet = here.counterpartyWallet ?: tx.counterpartyWallet,
                    status = if (tx.status == TxStatus.VOID) TxStatus.VOID else here.status,
                )
                if (merged != here) {
                    db.transactions().update(merged)
                    updated++
                }
            }

            for (tx in data.transactions) {
                val other = tx.conversionId?.let(txIds::get) ?: continue
                val mine = txIds[tx.id] ?: continue
                db.transactions().setConversionIfNone(mine, other)
            }

            val checked = db.balanceChecks().all().map { Triple(it.wallet, it.checkedAt, it.balanceMinor) }.toHashSet()
            data.balanceChecks
                .filter { Triple(it.wallet, it.checkedAt, it.balanceMinor) !in checked }
                .forEach { db.balanceChecks().insert(it.copy(id = 0)) }

            for (payee in data.payees) {
                val here = db.payees().find(payee.kind, payee.digits)
                if (here == null) {
                    db.payees().insert(payee.copy(id = 0))
                } else {
                    val merged = here.copy(
                        name = here.name ?: payee.name,
                        momoName = here.momoName ?: payee.momoName,
                        network = here.network ?: payee.network,
                        lastUsedAt = listOfNotNull(here.lastUsedAt, payee.lastUsedAt).maxOrNull(),
                    )
                    if (merged != here) db.payees().update(merged)
                }
            }

            data.rules.forEach { db.categoryRules().upsert(it) }
            data.budgets.forEach { db.budgets().upsert(it) }

            val settled = db.loanSettlements().all().map { Triple(it.personKey, it.amountMinor, it.settledAt) }.toHashSet()
            data.settlements
                .filter { Triple(it.personKey, it.amountMinor, it.settledAt) !in settled }
                .forEach { db.loanSettlements().insert(it.copy(id = 0)) }

            data.reviewItems.forEach { db.reviewItems().insert(it.copy(id = 0)) }
            // You counted some of them on this phone, or on the other.
            db.reviewItems().deleteCounted()
            RestoreResult(added, updated)
        }
    }
}
