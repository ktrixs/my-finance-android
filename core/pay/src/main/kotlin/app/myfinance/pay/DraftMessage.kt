package app.myfinance.pay

import app.myfinance.insights.Txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.time.LocalDateTime

/**
 * A payment not made yet, the way MoMo's message will tell it once it is, so that the app can say beforehand what it
 * will be filed under and what it leaves.
 */
object DraftMessage {
    /** No saved transaction has this id. */
    const val ID = Long.MAX_VALUE

    fun of(route: PayRoute, payee: KnownPayee, amount: Long, fee: Long, at: LocalDateTime): Txn = Txn(
        id = ID,
        wallet = Wallet.MOMO,
        direction = Direction.DEBIT,
        kind = if (route == PayRoute.EKASH_ACCOUNT) TxKind.INTERNAL_TRANSFER else TxKind.EXPENSE,
        template = when (route) {
            PayRoute.MOMO_NUMBER -> Template.MOMO_P2P_SENT
            PayRoute.EKASH_NUMBER, PayRoute.EKASH_ACCOUNT -> Template.MOMO_BANK_TRANSFER
            PayRoute.MOMO_PAY -> Template.MOMO_MERCHANT_PAYMENT
            else -> Template.MOMO_BILL_PAYMENT
        },
        source = SourceChannel.SMS,
        amountMinor = amount,
        feeMinor = fee,
        currency = "RWF",
        at = at,
        // Rules are kept under MoMo's name for someone, so that one comes first. A bill always goes by its company's.
        counterparty = Billers.nameOf(route) ?: payee.momoName ?: payee.given,
        counterpartyPhone = payee.digits?.takeIf { payee.kind == PayeeKind.NUMBER }?.let(PhoneNumbers::abroad),
        counterpartyBank = when (route) {
            PayRoute.EKASH_NUMBER -> "AIRTEL"
            PayRoute.EKASH_ACCOUNT -> "IMBANK"
            else -> null
        },
    )
}
