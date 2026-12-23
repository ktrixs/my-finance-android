package app.myfinance.ui.pay

import androidx.compose.runtime.Immutable
import app.myfinance.data.Ledger
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.db.StartedPaymentEntity
import app.myfinance.insights.Category
import app.myfinance.pay.BankAccounts
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.MtnCodes
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PhoneNumbers

/** A payment whose code the app opened, and what MoMo's message said about it. */
@Immutable
data class StartedUi(
    val id: Long,
    val status: PaymentStatus,
    val kind: PayeeKind,
    val name: String,
    /** The number, the shop's code or the end of the account, where [name] doesn't say it already. */
    val to: String?,
    /** What MTN's window should call them, when the app knows. */
    val nameAtMtn: String?,
    val amountMinor: Long,
    /** The number, code or account itself, to paste where MTN's menu asks for it. */
    val digits: String,
    /** What was dialled, to dial by hand if nothing opened. */
    val code: String,
    /** Opens MTN's own menu at this payment, for when it refuses [code]. */
    val menuCode: String,
    val startedAt: Long,
    val paid: Paid? = null,
) {
    /** What MoMo's message says about it. */
    @Immutable
    data class Paid(
        val txId: Long,
        val feeMinor: Long,
        val balanceMinor: Long?,
        /** The name on the message: who really got it. */
        val name: String?,
        /** Null until the ledger has read the message too. */
        val category: Category?,
    )

    companion object {
        fun of(payment: StartedPaymentEntity, ledger: Ledger?): StartedUi {
            val kind = payment.route.to
            val row = payment.transactionId?.let { id -> ledger?.rows?.firstOrNull { it.id == id } }
            val payee = KnownPayee(kind, payment.digits, payment.name, payment.momoName ?: row?.entity?.counterparty)
            val number = when (kind) {
                PayeeKind.NUMBER -> PhoneNumbers.spaced(payment.digits)
                PayeeKind.SHOP -> payment.digits
                PayeeKind.BANK -> BankAccounts.masked(payment.digits)
            }
            return StartedUi(
                id = payment.id,
                status = payment.status,
                kind = kind,
                name = payee.name,
                to = number.takeIf { payment.name != null || payee.momoName != null },
                nameAtMtn = payee.momoName?.let { KnownPayee(kind, null, momoName = it).name },
                amountMinor = payment.amountMinor,
                digits = payment.digits,
                code = MtnCodes.pay(payment.route, payment.digits, payment.amountMinor),
                menuCode = MtnCodes.menu(payment.route),
                startedAt = payment.startedAt,
                paid = payment.transactionId?.takeIf { payment.status == PaymentStatus.PAID }?.let { id ->
                    Paid(
                        txId = id,
                        feeMinor = row?.entity?.feeMinor ?: 0,
                        balanceMinor = row?.entity?.balanceAfterMinor,
                        name = row?.entity?.counterparty?.let { KnownPayee(kind, null, momoName = it).name },
                        category = row?.categorized?.category,
                    )
                },
            )
        }
    }
}
