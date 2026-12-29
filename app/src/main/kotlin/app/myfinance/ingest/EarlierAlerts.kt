package app.myfinance.ingest

import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.TxStatus
import app.myfinance.parser.Template
import kotlin.math.abs

/**
 * An I&M alert can be saved from its email's subject alone, which says how much and which way, but not to whom, nor
 * the balance: before v0.3.7 the app read the email's empty text copy instead of its HTML, and until v0.5.3 a
 * connection that dropped while an email was being read did the same. Such a row is dated by the email itself, so
 * reading that email in full finds it again:
 *
 * - the alert isn't there in full yet: the row takes its details, and keeps your category, note and links;
 * - it is: the row is a copy of it, so it goes, and what you sorted on it moves to the full one.
 *
 * An alert that was there in full all along may name who it was for better than the app could read it then, or a balance
 * below zero, which it read without its minus until v0.17.0.
 */
object EarlierAlerts {
    /** The email behind a row saved from a subject is dated to the second; a minute leaves room for rounding. */
    private const val SAME_EMAIL_MS = 60 * 1000L

    /** Alerts are sent within a minute or two of the payment, now and then ten. */
    private const val SAME_PAYMENT_MS = 12 * 60 * 1000L

    /**
     * What [entity], just read from an email sent at [sentAtMs], did to a row already there, or null when there is
     * none and it should be saved as new.
     */
    suspend fun settle(transactions: TransactionDao, entity: TransactionEntity, sentAtMs: Long?): IngestOutcome? {
        if (entity.template != Template.IMBANK_EMAIL_ALERT) return null
        val sentAt = sentAtMs ?: entity.occurredAt
        if (entity.externalId == null) {
            val known = transactions.hasFullAlert(
                entity.walletId, entity.direction, entity.amountMinor, sentAt - SAME_PAYMENT_MS, sentAt + SAME_PAYMENT_MS,
            )
            return if (known) IngestOutcome.Duplicate else null
        }
        val full = transactions.findByDedupKey(entity.dedupKey)?.let { saved ->
            asReadNow(saved, entity).also { if (it != saved) transactions.update(it) }
        }
        val row = transactions
            .alertsMissingDetails(entity.walletId, entity.direction, entity.amountMinor, sentAt - SAME_EMAIL_MS, sentAt + SAME_EMAIL_MS)
            .minByOrNull { abs(it.occurredAt - sentAt) }
            ?: return null
        return if (full == null) complete(transactions, row, entity) else merge(transactions, row, full)
    }

    /** [saved] with who the money went to or came from, and what it left on the account, as [entity] says it. */
    private fun asReadNow(saved: TransactionEntity, entity: TransactionEntity): TransactionEntity = saved.copy(
        kind = entity.kind,
        balanceAfterMinor = entity.balanceAfterMinor ?: saved.balanceAfterMinor,
        counterparty = entity.counterparty,
        counterpartyPhone = entity.counterpartyPhone,
        counterpartyWallet = entity.counterpartyWallet,
        linkedExternalId = entity.linkedExternalId,
    )

    private suspend fun complete(transactions: TransactionDao, row: TransactionEntity, full: TransactionEntity): IngestOutcome {
        transactions.update(
            row.copy(
                kind = full.kind,
                feeMinor = full.feeMinor,
                balanceAfterMinor = full.balanceAfterMinor,
                occurredAt = full.occurredAt,
                utcOffsetSeconds = full.utcOffsetSeconds,
                counterparty = full.counterparty,
                counterpartyPhone = full.counterpartyPhone,
                counterpartyBank = full.counterpartyBank,
                counterpartyWallet = full.counterpartyWallet,
                description = full.description,
                externalId = full.externalId,
                dedupKey = full.dedupKey,
                linkedExternalId = full.linkedExternalId,
                valueDate = full.valueDate,
                token = full.token,
            ),
        )
        return IngestOutcome.Completed(row.id)
    }

    /**
     * Leaves one of the two: [full], with what you sorted on either. Whichever you removed, the payment stays as long
     * as one of them was there. The copy keeps the reference, so that it isn't taken for an alert without details.
     */
    private suspend fun merge(transactions: TransactionDao, copy: TransactionEntity, full: TransactionEntity): IngestOutcome {
        if (copy.status != TxStatus.VOID) {
            val (first, second) = if (full.status == TxStatus.VOID) copy to full else full to copy
            transactions.update(
                full.copy(
                    status = copy.status,
                    categoryKey = first.categoryKey ?: second.categoryKey,
                    note = first.note ?: second.note,
                    loanWith = first.loanWith ?: second.loanWith,
                    plannedPaymentId = first.plannedPaymentId ?: second.plannedPaymentId,
                    conversionId = first.conversionId ?: second.conversionId,
                ),
            )
            // A USDT buy or sale that named the copy as its payment names the full one from now on.
            copy.conversionId?.let { transactions.byId(it) }
                ?.takeIf { it.conversionId == copy.id }
                ?.let { transactions.setConversion(it.id, full.id) }
        }
        transactions.update(copy.copy(status = TxStatus.VOID, externalId = full.externalId, conversionId = null, plannedPaymentId = null))
        return IngestOutcome.Merged(full.id)
    }
}
