package app.myfinance.ingest

import androidx.room.withTransaction
import app.myfinance.BuildConfig
import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.Money
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.HAND_KEY
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.db.ReviewItemEntity
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.TxStatus
import app.myfinance.data.db.WalletDao
import app.myfinance.data.db.WalletEntity
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.imap.SyncScheduler
import app.myfinance.parser.Direction
import app.myfinance.parser.IgnoreReason
import app.myfinance.parser.ParseResult
import app.myfinance.parser.ParserContext
import app.myfinance.parser.ParserEngine
import app.myfinance.parser.RawMessage
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.pay.PaymentsRepository
import app.myfinance.widget.WidgetUpdater
import java.math.BigDecimal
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

/** What you say a message tells that the app can't read. */
data class CountedByYou(
    val direction: Direction,
    val amount: BigDecimal,
    val fee: BigDecimal = BigDecimal.ZERO,
    /** Who the money went to or came from, as the message writes it. */
    val counterparty: String? = null,
    val counterpartyPhone: String? = null,
)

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
        private const val RWF = "RWF"

        /** The time in MoMo's and MoKash's messages. */
        private val KIGALI = ZoneId.of("Africa/Kigali")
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
    ): IngestOutcome = take(message, nowMs, checkBudgets, again, transactions.countedByHand()) { keepForReview(message, it.hint, nowMs) }

    /** Saves what [message] says. When the app can't read it, and you haven't counted it yourself ([byHand]), [onUnread] hears why. */
    private suspend fun take(
        message: RawMessage,
        nowMs: Long,
        checkBudgets: Boolean,
        again: Boolean,
        byHand: List<String>,
        onUnread: suspend (ParseResult.Unrecognized) -> Unit,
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
        // Hardly ever any, so that an import of years doesn't work out the key of every message for nothing.
        val yours = if (byHand.isEmpty()) null else (HAND_KEY + fingerprint(message)).takeIf { it in byHand }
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
                    yours?.let { transactions.findByDedupKey(it) }?.let { takeOver(it, entity) }
                        ?: EarlierAlerts.settle(transactions, entity, message.receivedAt?.toInstant()?.toEpochMilli())
                        ?: save(entity)
                }
                // An email is only kept as text, so reading it again is the one way to find out that the app can by now.
                if (message.channel == SourceChannel.EMAIL) reviewItems.deleteByFingerprint(fingerprint(message))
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
            is ParseResult.Unrecognized -> if (yours != null) {
                IngestOutcome.Duplicate
            } else {
                onUnread(result)
                IngestOutcome.NeedsReview
            }
        }
    }

    /**
     * The app can read by now what you had [counted] yourself: the row becomes what the message says, and keeps what you sorted
     * on it. Where the same payment was read from elsewhere meanwhile, your row goes, and what you sorted moves there.
     */
    private suspend fun takeOver(counted: TransactionEntity, read: TransactionEntity): IngestOutcome {
        val other = transactions.findByDedupKey(read.dedupKey)
        if (other != null) return EarlierAlerts.merge(transactions, counted, other)
        val now = read.copy(
            id = counted.id,
            status = counted.status,
            createdAt = counted.createdAt,
            categoryKey = counted.categoryKey,
            note = counted.note,
            loanWith = counted.loanWith,
            plannedPaymentId = counted.plannedPaymentId,
            conversionId = counted.conversionId,
        )
        transactions.update(now)
        if (now.status == TxStatus.VOID) return IngestOutcome.Duplicate
        payments.messageSaved(now)
        return IngestOutcome.Completed(now.id)
    }

    /**
     * Counts a message of MoMo or MoKash the app can't read, the way you say it, and takes it off the review page. It is known by
     * its text, so once a version of the app reads that it says more about this payment and doesn't count it a second time.
     */
    suspend fun countByHand(item: ReviewItemEntity, said: CountedByYou, nowMs: Long = System.currentTimeMillis()): Long {
        val mokash = NotificationText.isMokashSender(item.sender)
        val walletId = walletId(if (mokash) Wallet.MOKASH else Wallet.MOMO, RWF)
        val at = Instant.ofEpochMilli(item.receivedAt).atZone(KIGALI)
        val id = db.withTransaction {
            val row = TransactionEntity(
                walletId = walletId,
                direction = said.direction,
                kind = when {
                    // What goes to MoKash or comes from there stays yours.
                    mokash -> TxKind.INTERNAL_TRANSFER
                    said.direction == Direction.DEBIT -> TxKind.EXPENSE
                    else -> TxKind.INCOME
                },
                amountMinor = Money.toMinor(said.amount, RWF),
                currency = RWF,
                feeMinor = Money.toMinor(said.fee, RWF),
                balanceAfterMinor = null,
                occurredAt = item.receivedAt,
                utcOffsetSeconds = at.offset.totalSeconds,
                counterparty = said.counterparty?.trim()?.ifEmpty { null },
                counterpartyPhone = said.counterpartyPhone,
                counterpartyBank = null,
                counterpartyWallet = Wallet.MOMO.takeIf { mokash },
                description = null,
                source = item.channel,
                template = null,
                externalId = null,
                dedupKey = HAND_KEY + item.fingerprint,
                linkedExternalId = null,
                valueDate = null,
                overdraftAvailableMinor = null,
                token = null,
                createdAt = nowMs,
            )
            val saved = transactions.insert(row)
            reviewItems.delete(item.id)
            if (saved != -1L) saved else requireNotNull(transactions.findByDedupKey(row.dedupKey)).id
        }
        budgets.checkSoon()
        widgets.get().refresh()
        return id
    }

    /**
     * Tries what was kept for review again, once with every version: this one may know its words. Emails aren't among it, as only
     * their text is kept; those come again when Gmail is read.
     */
    suspend fun readKeptAgain(version: Int = BuildConfig.VERSION_CODE): IngestSummary {
        if (settings.reviewReadBy() == version) return IngestSummary()
        var summary = IngestSummary()
        val byHand = transactions.countedByHand()
        for (item in reviewItems.all()) {
            if (item.channel != SourceChannel.SMS && item.channel != SourceChannel.NOTIFICATION) continue
            val at = Instant.ofEpochMilli(item.receivedAt).atZone(KIGALI).toOffsetDateTime()
            val message = RawMessage(item.channel, item.rawText, item.sender, receivedAt = at)
            db.withTransaction {
                val outcome = take(message, System.currentTimeMillis(), checkBudgets = false, again = true, byHand) {}
                if (outcome != IngestOutcome.NeedsReview) reviewItems.delete(item.id)
                summary += outcome
            }
        }
        settings.recordReviewRead(version)
        finish(summary)
        return summary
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
     * What the app can't read is kept for review. If [lastReading] of the whole inbox went through these messages before, you may
     * have dismissed one long ago, which the app doesn't remember. Then one is only kept next to a payment that is new, as nobody
     * read that part, or when no reading up to that one kept such a message.
     */
    suspend fun ingestSome(messages: List<RawMessage>, again: Boolean = false, lastReading: Int = 0): IngestSummary {
        val nowMs = System.currentTimeMillis()
        val outcomes = mutableListOf<IngestOutcome>()
        val unread = mutableMapOf<Int, ReviewItemEntity>()
        db.withTransaction {
            val byHand = transactions.countedByHand()
            val overlooked = mutableSetOf<Int>()
            messages.forEachIndexed { i, message ->
                outcomes += take(message, nowMs, checkBudgets = false, again, byHand) {
                    unread[i] = reviewItem(message, it.hint, nowMs)
                    if (it.since > lastReading) overlooked += i
                }
            }
            // With the payments, so that an app closed right here doesn't leave them out.
            val kept = settings.keptForReview(day(nowMs))
            unread.entries.removeAll { (i, item) -> item.fingerprint in kept || i !in overlooked && !outcomes.newBeside(i) }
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
