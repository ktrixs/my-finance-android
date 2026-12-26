package app.myfinance.ui.pay

import androidx.compose.runtime.Immutable
import app.myfinance.data.Ledger
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.db.StartedPaymentEntity
import app.myfinance.insights.Category
import app.myfinance.pay.BankAccounts
import app.myfinance.pay.CodeWay
import app.myfinance.pay.FilledIn
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.MtnCodes
import app.myfinance.pay.NewPayment
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PhoneNumbers
import app.myfinance.pay.SimCard

/** The SIM card a code went out on, in a phone where it could have been another. */
@Immutable
data class SimUsed(
    val card: SimCard,
    /** The other one, as long as it wasn't tried for this payment. */
    val other: SimCard?,
    /** MoMo's messages come in on [card], so MoMo is on it. */
    val sure: Boolean,
)

/** A payment whose code the app opened, or is about to, and what MoMo's message said about it. */
@Immutable
data class StartedUi(
    val id: Long,
    val status: PaymentStatus,
    val route: PayRoute,
    /** Who gets it, or for a bill what it is for: "Electricity for Home". */
    val name: String,
    /** The number, the shop's code or the end of the account, where [name] doesn't say it already. */
    val to: String?,
    /** What MTN's window should call them, when the app knows. */
    val nameAtMtn: String?,
    /** How much you filled in; [app.myfinance.pay.AMOUNT_AT_MTN] when that is for MTN's window to say. */
    val amountMinor: Long,
    /** The number, code or account itself, to paste where MTN's menu asks for it. */
    val digits: String,
    /** How much of this the code tells MTN; the rest is yours to type in its window. */
    val filledIn: FilledIn,
    val startedAt: Long,
    val paid: Paid? = null,
) {
    val kind: PayeeKind get() = route.to

    /** What is dialled, to dial by hand if nothing opens. */
    val code: String get() = MtnCodes.code(route, digits, amountMinor, filledIn)

    /** With less filled in, for when MTN refuses [code]; null when that is as sure as it gets. */
    val surer: FilledIn? get() = CodeWay.surer(route, filledIn)

    /** What MoMo's message says about it. */
    @Immutable
    data class Paid(
        val txId: Long,
        /** How much it was in the end: MTN's window may have been told another amount. */
        val amountMinor: Long,
        val feeMinor: Long,
        val balanceMinor: Long?,
        /** The name on the message: who really got it. */
        val name: String?,
        /** Null until the ledger has read the message too. */
        val category: Category?,
        /** The electricity itself, to type into the meter. */
        val token: TokenUi? = null,
        val less: LessToType? = null,
    )

    /** How the next payment like this one can take less typing. */
    @Immutable
    data class LessToType(
        val filledIn: FilledIn,
        /** You said yes to it. */
        val chosen: Boolean,
    )

    companion object {
        /** A payment just filled in, before anything is opened. */
        fun of(payment: NewPayment, filledIn: FilledIn): StartedUi =
            build(0, PaymentStatus.WAITING, payment.route, payment.payee, payment.amountMinor, filledIn, startedAt = 0, paid = null)

        /** [way] is how the app opens such payments by now. */
        fun of(payment: StartedPaymentEntity, ledger: Ledger?, filledIn: FilledIn, way: CodeWay): StartedUi {
            val row = payment.transactionId?.let { id -> ledger?.rows?.firstOrNull { it.id == id } }
            val paid = payment.transactionId?.takeIf { payment.status == PaymentStatus.PAID }?.let { id ->
                Paid(
                    txId = id,
                    amountMinor = row?.entity?.amountMinor ?: payment.amountMinor,
                    feeMinor = row?.entity?.feeMinor ?: 0,
                    balanceMinor = row?.entity?.balanceAfterMinor,
                    // The company of a bill is no news.
                    name = row?.entity?.counterparty?.takeUnless { payment.route.to.isBill }?.let { KnownPayee(payment.route.to, null, momoName = it).name },
                    category = row?.categorized?.category,
                    token = row?.entity?.let { tx -> TokenUi.of(tx, payment.name?.let { mapOf(payment.digits to it) }.orEmpty()) },
                    less = less(filledIn, way),
                )
            }
            val payee = KnownPayee(payment.route.to, payment.digits, payment.name, (payment.momoName ?: row?.entity?.counterparty).takeUnless { payment.route.to.isBill })
            return build(payment.id, payment.status, payment.route, payee, payment.amountMinor, filledIn, payment.startedAt, paid)
        }

        /** Offered after a payment that went the way such payments go now. */
        private fun less(filledIn: FilledIn, way: CodeWay): LessToType? = when {
            way.trial == CodeWay.NOT_USED -> LessToType(way.filledIn, chosen = true)
            way.filledIn != filledIn -> null
            else -> way.more?.let { LessToType(it, chosen = false) }
        }

        private fun build(
            id: Long,
            status: PaymentStatus,
            route: PayRoute,
            payee: KnownPayee,
            amountMinor: Long,
            filledIn: FilledIn,
            startedAt: Long,
            paid: Paid?,
        ): StartedUi {
            val digits = requireNotNull(payee.digits) { "Nothing to pay without a number" }
            val number = when (route.to) {
                PayeeKind.NUMBER -> PhoneNumbers.spaced(digits)
                PayeeKind.BANK -> BankAccounts.masked(digits)
                else -> digits
            }
            val (name, to) = if (route.to.isBill) PayText.billFor(payee) else payee.name to number.takeIf { payee.given != null || payee.momoName != null }
            return StartedUi(
                id = id,
                status = status,
                route = route,
                name = name,
                to = to,
                nameAtMtn = payee.momoName?.let { KnownPayee(route.to, null, momoName = it).name },
                amountMinor = amountMinor,
                digits = digits,
                filledIn = filledIn,
                startedAt = startedAt,
                paid = paid,
            )
        }
    }
}
