package app.myfinance.ingest

import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.parser.Template
import kotlin.math.abs

/**
 * Before v0.3.7 an I&M alert could be saved from its subject alone, with no reference, payee or balance:
 * the app read the email's empty text copy instead of its HTML. When the same alert is read again in full,
 * the row saved then takes the details and keeps your category, note and links, instead of a second row
 * being added.
 */
object EarlierAlerts {
    /** How far apart in time a subject-only row and its full alert may be. */
    const val MATCH_WINDOW_MS = 6 * 60 * 60 * 1000L

    /**
     * Fills in the row saved earlier for [entity] (an I&M alert read in full) and returns its id, or null
     * when there is none and [entity] should be saved as new. Rows match on account, direction and amount;
     * the closest time wins, to the email's Date header ([receivedAtMs], which a subject-only row was dated
     * by) or to the alert's own time.
     */
    suspend fun complete(transactions: TransactionDao, entity: TransactionEntity, receivedAtMs: Long?): Long? {
        if (entity.template != Template.IMBANK_EMAIL_ALERT || entity.externalId == null) return null
        if (transactions.hasDedupKey(entity.dedupKey)) return null
        val anchors = listOfNotNull(entity.occurredAt, receivedAtMs)
        val candidates = transactions.alertsMissingDetails(
            walletId = entity.walletId,
            direction = entity.direction,
            amountMinor = entity.amountMinor,
            fromMs = anchors.min() - MATCH_WINDOW_MS,
            toMs = anchors.max() + MATCH_WINDOW_MS,
        )
        val match = candidates.minByOrNull { row -> anchors.minOf { abs(row.occurredAt - it) } } ?: return null
        transactions.update(
            match.copy(
                kind = entity.kind,
                feeMinor = entity.feeMinor,
                balanceAfterMinor = entity.balanceAfterMinor,
                occurredAt = entity.occurredAt,
                utcOffsetSeconds = entity.utcOffsetSeconds,
                counterparty = entity.counterparty,
                counterpartyPhone = entity.counterpartyPhone,
                counterpartyBank = entity.counterpartyBank,
                counterpartyWallet = entity.counterpartyWallet,
                description = entity.description,
                externalId = entity.externalId,
                dedupKey = entity.dedupKey,
                linkedExternalId = entity.linkedExternalId,
                valueDate = entity.valueDate,
                token = entity.token,
            ),
        )
        return match.id
    }
}
