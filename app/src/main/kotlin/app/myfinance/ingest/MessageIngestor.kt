package app.myfinance.ingest

import androidx.room.withTransaction
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.db.ReviewItemEntity
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletDao
import app.myfinance.data.db.WalletEntity
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.imap.SyncScheduler
import app.myfinance.parser.IgnoreReason
import app.myfinance.parser.ParseResult
import app.myfinance.parser.ParserContext
import app.myfinance.parser.ParserEngine
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import app.myfinance.pay.PaymentsRepository
import app.myfinance.widget.WidgetUpdater
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import org.jsoup.Jsoup

/** What happened to one incoming message. */
sealed interface IngestOutcome {
    data class Saved(val transactionId: Long) : IngestOutcome

    /** An alert saved earlier without its details, now read in full: the saved row got them. */
    data class Completed(val transactionId: Long) : IngestOutcome

    /** An alert that had also been saved a second time, without its details: the copy is gone. */
    data class Merged(val transactionId: Long) : IngestOutcome

    /** The same transaction was already saved (for example from both the SMS and its notification). */
    data object Duplicate : IngestOutcome

    data class Skipped(val reason: IgnoreReason) : IngestOutcome

    /** From MoMo or I&M but in a layout the app doesn't know yet; kept for review. */
    data object NeedsReview : IngestOutcome
}

/** Counts for a batch, such as an SMS inbox import or a Gmail sync. */
data class IngestSummary(
    val saved: Int = 0,
    val duplicates: Int = 0,
    val skipped: Int = 0,
    val review: Int = 0,
    val completed: Int = 0,
    val merged: Int = 0,
) {
    /** Whether anything in the ledger is different now. */
    val changed: Boolean get() = saved > 0 || completed > 0 || merged > 0

    operator fun plus(other: IngestSummary) = IngestSummary(
        saved = saved + other.saved,
        duplicates = duplicates + other.duplicates,
        skipped = skipped + other.skipped,
        review = review + other.review,
        completed = completed + other.completed,
        merged = merged + other.merged,
    )

    operator fun plus(outcome: IngestOutcome) = when (outcome) {
        is IngestOutcome.Saved -> copy(saved = saved + 1)
        is IngestOutcome.Completed -> copy(completed = completed + 1)
        is IngestOutcome.Merged -> copy(merged = merged + 1)
        IngestOutcome.Duplicate -> copy(duplicates = duplicates + 1)
        is IngestOutcome.Skipped -> copy(skipped = skipped + 1)
        IngestOutcome.NeedsReview -> copy(review = review + 1)
    }
}

/**
 * The one path every message takes, whatever its source: parse it, find or create its wallet,
 * and save it once. The unique dedup key makes saving the same alert twice harmless.
 */
@Singleton
class MessageIngestor @Inject constructor(
    private val db: AppDatabase,
    private val engine: ParserEngine,
    private val settings: SettingsRepository,
    private val wallets: WalletDao,
    private val transactions: TransactionDao,
    private val reviewItems: ReviewItemDao,
    private val budgets: BudgetWatcher,
    private val payments: PaymentsRepository,
    private val gmail: SyncScheduler,
    // Lazy: the widget reads the ledger, which uses this class.
    private val widgets: dagger.Lazy<WidgetUpdater>,
) {
    companion object {
        /** How many messages of a longer import are saved together. */
        const val BATCH = 50
        private const val IMBANK = "IMBANK"
        private val BANK_TEMPLATES = setOf(Template.MOMO_BANK_TRANSFER, Template.MOMO_BANK_DEPOSIT)
    }

    /**
     * With [checkBudgets], a saved transaction also triggers the budget alerts check. A message that is read [again] may be
     * known already: that a payment failed then says nothing about the one that waits now.
     */
    suspend fun ingest(
        message: RawMessage,
        nowMs: Long = System.currentTimeMillis(),
        checkBudgets: Boolean = true,
        again: Boolean = false,
    ): IngestOutcome = take(message, nowMs, checkBudgets, again) { keepForReview(message, it, nowMs) }

    /** Saves what [message] says. When the app can't read it, [onUnread] hears why. */
    private suspend fun take(
        message: RawMessage,
        nowMs: Long,
        checkBudgets: Boolean,
        again: Boolean,
        onUnread: suspend (String) -> Unit,
    ): IngestOutcome {
        val current = settings.current()
        val context = ParserContext(ownerName = current.ownerName.ifBlank { current.learnedNames.firstOrNull() })
        // A layout that trips a parser goes to review instead of stopping a whole import or sync.
        val result = try {
            engine.parse(message, context)
        } catch (e: RuntimeException) {
            val wallet = if (message.channel == SourceChannel.EMAIL) Wallet.IM_BANK else Wallet.MOMO
            ParseResult.Unrecognized(wallet, "Could not read this alert (${e.javaClass.simpleName})")
        }
        return when (result) {
            is ParseResult.Parsed -> {
                val tx = result.transaction
                // I&M's greeting names the account holder: you. Remembered so your own transfers are known.
                tx.accountHolder?.let { if (it !in current.learnedNames) settings.learnAccountHolder(it) }
                val walletId = walletId(tx.wallet, tx.currency)
                val entity = TransactionMapper.toEntity(tx, walletId, message.channel, nowMs)
                // One write, so that a payment started here never shows without the category chosen for it, nor one
                // alert as two rows.
                val outcome = db.withTransaction {
                    EarlierAlerts.settle(transactions, entity, message.receivedAt?.toInstant()?.toEpochMilli()) ?: save(entity)
                }
                if (checkBudgets && outcome != IngestOutcome.Duplicate) {
                    budgets.checkSoon()
                    widgets.get().refresh()
                    // MoMo tells at once that money went to a bank account or came from one. I&M's email with its own balance follows.
                    if (current.imapEmail != null && (tx.template in BANK_TEMPLATES || tx.counterpartyBank == IMBANK)) gmail.checkForBank()
                }
                outcome
            }
            is ParseResult.Ignored -> {
                if (result.reason == IgnoreReason.FAILED && !again) payments.messageFailed(message.body, receivedAt(message, nowMs))
                IngestOutcome.Skipped(result.reason)
            }
            is ParseResult.Unrecognized -> {
                onUnread(result.hint)
                IngestOutcome.NeedsReview
            }
        }
    }

    /** Keeps a message the app can't count for the review screen, with the [reason]. Once you dismissed it, it doesn't come back. */
    suspend fun keepForReview(message: RawMessage, reason: String, nowMs: Long = System.currentTimeMillis()) {
        val item = reviewItem(message, reason, nowMs)
        if (item.fingerprint in settings.keptForReview(day(nowMs))) return
        reviewItems.insert(item)
        settings.recordKeptForReview(listOf(item.fingerprint), day(nowMs))
    }

    private fun reviewItem(message: RawMessage, reason: String, nowMs: Long) = ReviewItemEntity(
        rawText = reviewText(message),
        channel = message.channel,
        sender = message.sender,
        receivedAt = message.receivedAt?.toInstant()?.toEpochMilli() ?: nowMs,
        reason = reason,
        fingerprint = fingerprint(message),
    )

    private fun day(nowMs: Long): LocalDate = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate()

    private suspend fun save(entity: TransactionEntity): IngestOutcome {
        val id = transactions.insert(entity)
        if (id == -1L) return IngestOutcome.Duplicate
        payments.messageSaved(entity.copy(id = id))
        return IngestOutcome.Saved(id)
    }

    /**
     * Imports a batch, then checks the budgets once rather than after every message. Saved [BATCH] at a time:
     * writing them together is much faster, and the screens catch up once per batch instead of once per message. [again] as
     * for [ingest].
     */
    suspend fun ingestAll(messages: List<RawMessage>, again: Boolean = false): IngestSummary {
        val summary = messages.chunked(BATCH).fold(IngestSummary()) { before, batch -> before + ingestSome(batch, again) }
        finish(summary)
        return summary
    }

    /**
     * Saves a part of a longer import in one write. Whoever imports calls [finish] at the end. [again] as for [ingest].
     *
     * What the app can't read is kept for review. If the app may have [seen] these messages before, you may have dismissed one
     * long ago, which the app doesn't remember. Then one is only kept next to a payment that is new: nobody read that part.
     */
    suspend fun ingestSome(messages: List<RawMessage>, again: Boolean = false, seen: Boolean = false): IngestSummary {
        val nowMs = System.currentTimeMillis()
        val outcomes = mutableListOf<IngestOutcome>()
        val unread = mutableMapOf<Int, ReviewItemEntity>()
        db.withTransaction {
            messages.forEachIndexed { i, message ->
                outcomes += take(message, nowMs, checkBudgets = false, again) { unread[i] = reviewItem(message, it, nowMs) }
            }
            // With the payments, so that an app closed right here doesn't leave them out.
            val kept = settings.keptForReview(day(nowMs))
            unread.entries.removeAll { (i, item) -> item.fingerprint in kept || seen && !outcomes.newBeside(i) }
            unread.values.forEach { reviewItems.insert(it) }
        }
        if (unread.isNotEmpty()) settings.recordKeptForReview(unread.values.map { it.fingerprint }, day(nowMs))
        return outcomes.fold(IngestSummary(), IngestSummary::plus)
    }

    /** Whether the payment right before the message at [i], or the one right after it, is new to the app. */
    private fun List<IngestOutcome>.newBeside(i: Int): Boolean {
        fun isPayment(outcome: IngestOutcome) = outcome !is IngestOutcome.Skipped && outcome != IngestOutcome.NeedsReview
        return subList(0, i).lastOrNull(::isPayment) is IngestOutcome.Saved || subList(i + 1, size).firstOrNull(::isPayment) is IngestOutcome.Saved
    }

    /** Checks the budgets and the widget after an import that changed something. */
    fun finish(summary: IngestSummary) {
        if (!summary.changed) return
        budgets.checkSoon()
        widgets.get().refresh()
    }

    /**
     * The id of the wallet row for [type] in [currency], created the first time it is needed. The table keeps
     * the row unique, so no lock is needed here. One would freeze both sides if a message held it while waiting
     * for an import to finish writing, and that import came to its own first message from the same wallet.
     */
    suspend fun walletId(type: Wallet, currency: String): Long {
        val code = currency.uppercase(Locale.ROOT)
        wallets.find(type, code)?.let { return it.id }
        val id = wallets.insert(
            WalletEntity(type = type, currency = code, displayName = TransactionMapper.walletDisplayName(type, code)),
        )
        return if (id != -1L) id else requireNotNull(wallets.find(type, code)).id
    }

    private fun receivedAt(message: RawMessage, nowMs: Long): OffsetDateTime =
        message.receivedAt ?: Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toOffsetDateTime()

    /** What the review screen shows: an email's subject and text without its HTML. */
    private fun reviewText(message: RawMessage): String {
        if (message.channel != SourceChannel.EMAIL) return message.body
        val text = Jsoup.parse(message.body).text()
        return listOfNotNull(message.subject, text).joinToString("\n\n")
    }

    private fun fingerprint(message: RawMessage): String {
        val canonical = listOf(message.channel.name, message.sender.orEmpty(), message.subject.orEmpty(), message.body)
            .joinToString("|") { it.trim().replace(Regex("""\s+"""), " ") }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
