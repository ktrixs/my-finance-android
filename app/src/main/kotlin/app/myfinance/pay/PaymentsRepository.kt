package app.myfinance.pay

import androidx.room.withTransaction
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.db.PayeeDao
import app.myfinance.data.db.PayeeEntity
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.db.StartedPaymentDao
import app.myfinance.data.db.StartedPaymentEntity
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.insights.Categories
import app.myfinance.parser.Direction
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton

/** A payment you are about to make: who gets it and how much, and what to file it under. */
data class NewPayment(
    val route: PayRoute,
    val payee: KnownPayee,
    val amountMinor: Long,
    val categoryKey: String? = null,
    val note: String? = null,
    /** Who you are paying back, when it was started from a loan. */
    val loanWith: String? = null,
)

/**
 * Payments started in the app, and who they go to. The app only opens MTN's window for one, so it is saved as
 * waiting, and MoMo's own message, read like any other, says whether it went through ([messageSaved],
 * [messageFailed]). The message then gets the category and note chosen here, and the app learns the payee's name.
 */
@Singleton
class PaymentsRepository @Inject constructor(
    private val db: AppDatabase,
    private val payees: PayeeDao,
    private val started: StartedPaymentDao,
    private val transactions: TransactionDao,
) {
    /** Everyone you paid from the app, and your own bank accounts. */
    val saved: Flow<List<SavedPayee>> = payees.observeAll().distinctUntilChanged().map { list -> list.map(::toSaved) }

    /** Payments whose code was opened and that MoMo has said nothing about, the last one first. */
    val waiting: Flow<List<StartedPaymentEntity>> = started.observeWaiting().distinctUntilChanged()

    fun observe(id: Long): Flow<StartedPaymentEntity?> = started.observe(id)

    /** Remembers a payment just before its code is opened. Returns its id. */
    suspend fun start(payment: NewPayment, now: OffsetDateTime = OffsetDateTime.now()): Long {
        started.forgetBefore(now.minus(KEPT).toInstant().toEpochMilli())
        return started.insert(
            StartedPaymentEntity(
                route = payment.route,
                digits = requireNotNull(payment.payee.digits) { "Nothing to pay without a number" },
                name = payment.payee.given,
                momoName = payment.payee.momoName,
                amountMinor = payment.amountMinor,
                startedAt = now.toInstant().toEpochMilli(),
                utcOffsetSeconds = now.offset.totalSeconds,
                categoryKey = payment.categoryKey,
                note = payment.note?.trim()?.ifEmpty { null },
                loanWith = payment.loanWith,
            ),
        )
    }

    /** The code is opened again: MoMo's message can take as long as the first time. */
    suspend fun startAgain(id: Long, now: OffsetDateTime = OffsetDateTime.now()) = change(id) {
        it.copy(status = PaymentStatus.WAITING, startedAt = now.toInstant().toEpochMilli(), utcOffsetSeconds = now.offset.totalSeconds)
    }

    /** You didn't pay after all. */
    suspend fun drop(id: Long) = change(id) { it.copy(status = PaymentStatus.DROPPED) }

    /** Whether MoMo said that a payment went through. */
    suspend fun wentThrough(id: Long): Boolean = started.byId(id)?.status == PaymentStatus.PAID

    /** Changes a payment MoMo hasn't confirmed: one that is paid stays paid, whichever comes first. */
    private suspend fun change(id: Long, to: (StartedPaymentEntity) -> StartedPaymentEntity) = db.withTransaction {
        started.byId(id)?.takeIf { it.status != PaymentStatus.PAID }?.let { started.update(to(it)) }
    }

    /** Keeps the number of your own account, so that it is typed once. */
    suspend fun saveAccount(digits: String, name: String, nowMs: Long = System.currentTimeMillis()) = db.withTransaction {
        val label = name.trim().ifEmpty { null }
        val here = payees.find(PayeeKind.BANK, digits)
        if (here == null) {
            payees.insert(PayeeEntity(kind = PayeeKind.BANK, digits = digits, name = label, createdAt = nowMs))
        } else {
            payees.update(here.copy(name = label ?: here.name))
        }
    }

    /** Forgets a payee. What you paid them stays in your transactions. */
    suspend fun forget(payeeId: Long) = payees.delete(payeeId)

    /**
     * Ties [tx], a message just saved, to the payment it is about, if the app started one: the payment is paid, and
     * the transaction gets what only you or the app knew. Returns the payment's id, or null.
     */
    suspend fun messageSaved(tx: TransactionEntity): Long? {
        val message = AnalyticsRepository.toTxn(tx, Wallet.MOMO)
        if (PaymentMatch.routesOf(message).isEmpty()) return null
        val candidates = around(tx.occurredAt)
        val found = PaymentMatch.find(message, candidates.map { waiting(it, tx.utcOffsetSeconds) })?.id ?: return null
        val payment = candidates.single { it.id == found }
        val completed = completed(tx, payment)
        if (completed != tx) transactions.update(completed)
        started.update(payment.copy(status = PaymentStatus.PAID, transactionId = tx.id))
        remember(payment, completed)
        return found
    }

    /** MoMo says a payment failed: marks the one it is about, going by its amount and when it was started. */
    suspend fun messageFailed(text: String, at: OffsetDateTime) {
        val candidates = around(at.toInstant().toEpochMilli()).filter { it.status == PaymentStatus.WAITING }
        val failed = PaymentMatch.findFailed(text, at.toLocalDateTime(), candidates.map { waiting(it, at.offset.totalSeconds) }) ?: return
        started.update(candidates.single { it.id == failed.id }.copy(status = PaymentStatus.FAILED))
    }

    private suspend fun around(atMs: Long): List<StartedPaymentEntity> =
        started.unpaid(atMs - PaymentMatch.LATE.toMillis(), atMs + PaymentMatch.EARLY.toMillis())

    /** What the message leaves out: the number MoMo masks, the name an eKash payment can lack, and what you chose. */
    private fun completed(tx: TransactionEntity, payment: StartedPaymentEntity): TransactionEntity {
        val nameless = PaymentMatch.namesOnlyEkash(tx.counterparty)
        val own = payment.route == PayRoute.EKASH_ACCOUNT
        val toAPerson = payment.route.to == PayeeKind.NUMBER
        return tx.copy(
            counterparty = if (nameless) payment.momoName ?: payment.name ?: tx.counterparty else tx.counterparty,
            counterpartyPhone = if (toAPerson && PhoneNumbers.local(tx.counterpartyPhone) == null) PhoneNumbers.abroad(payment.digits) else tx.counterpartyPhone,
            kind = if (own) TxKind.INTERNAL_TRANSFER else tx.kind,
            counterpartyWallet = if (own && tx.counterpartyBank == IMBANK) Wallet.IM_BANK else tx.counterpartyWallet,
            // MoMo's own words for such a payment ("a bill paid to eKash") would leave it unsorted.
            categoryKey = tx.categoryKey ?: payment.categoryKey ?: Categories.SENT_PEOPLE.key.takeIf { nameless && toAPerson },
            note = tx.note ?: payment.note,
            loanWith = tx.loanWith ?: payment.loanWith,
        )
    }

    /** Learns who the number belongs to, so that next time they are a tap away. */
    private suspend fun remember(payment: StartedPaymentEntity, tx: TransactionEntity) {
        val kind = payment.route.to
        val here = payees.find(kind, payment.digits)
        val momoName = tx.counterparty?.takeIf { it.isNotBlank() && !PaymentMatch.namesOnlyEkash(it) }
        val network = when (payment.route) {
            PayRoute.MOMO_NUMBER -> Network.MTN
            PayRoute.EKASH_NUMBER -> Network.AIRTEL
            else -> null
        }
        val known = (here ?: PayeeEntity(kind = kind, digits = payment.digits, createdAt = tx.createdAt))
        val learned = known.copy(
            name = payment.name ?: known.name,
            momoName = momoName ?: payment.momoName ?: known.momoName,
            // Only worth keeping where the number itself says something else.
            network = network?.takeIf { it != PhoneNumbers.network(payment.digits) },
            lastUsedAt = maxOf(tx.occurredAt, known.lastUsedAt ?: 0),
        )
        if (here == null) payees.insert(learned) else payees.update(learned)
    }

    private fun waiting(e: StartedPaymentEntity, offsetSeconds: Int) = WaitingPayment(
        id = e.id,
        route = e.route,
        digits = e.digits,
        amountMinor = e.amountMinor,
        // In the message's own zone, so that a phone set to another one doesn't matter.
        startedAt = local(e.startedAt, offsetSeconds),
        momoName = e.momoName,
        dropped = e.status != PaymentStatus.WAITING,
    )

    private fun toSaved(e: PayeeEntity) = SavedPayee(
        id = e.id,
        kind = e.kind,
        digits = e.digits,
        name = e.name,
        momoName = e.momoName,
        network = e.network,
        lastUsedAt = e.lastUsedAt?.let { local(it, KIGALI_OFFSET_SECONDS) },
    )

    private fun local(ms: Long, offsetSeconds: Int): LocalDateTime =
        Instant.ofEpochMilli(ms).atOffset(ZoneOffset.ofTotalSeconds(offsetSeconds)).toLocalDateTime()

    private companion object {
        const val IMBANK = "IMBANK"

        /** MoMo's messages are in Kigali time, which never changes for summer. */
        const val KIGALI_OFFSET_SECONDS = 2 * 60 * 60

        /** A started payment is only needed until its message; MoMo's messages are what is kept. */
        val KEPT: Duration = Duration.ofDays(30)
    }
}
