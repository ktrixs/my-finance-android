package app.myfinance.ui

import app.myfinance.data.db.TransactionEntity
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet

/** How a transaction is named on screen. */
object TxText {
    fun title(tx: TransactionEntity): String = when (tx.template) {
        Template.MOMO_CASH_OUT -> "Cash-out" + (tx.counterparty?.let { " · $it" } ?: "")
        Template.MOMO_ADVANCE_USED -> "Overdraft used"
        Template.MOMO_ADVANCE_REPAID -> "Overdraft repaid"
        Template.MOMO_BANK_DEPOSIT -> "Deposit from a bank"
        else -> tx.counterparty?.takeIf { it.isNotBlank() }
            ?: tx.description?.takeIf { it.isNotBlank() }
            ?: if (tx.direction == Direction.CREDIT) "Money in" else "Money out"
    }

    fun kind(kind: TxKind): String = when (kind) {
        TxKind.EXPENSE -> "Spending"
        TxKind.INCOME -> "Income"
        TxKind.INTERNAL_TRANSFER -> "Between your accounts"
        TxKind.REFUND -> "Money back"
    }

    fun source(source: SourceChannel): String = when (source) {
        SourceChannel.SMS -> "MoMo SMS"
        SourceChannel.NOTIFICATION -> "MoMo SMS notification"
        SourceChannel.EMAIL -> "I&M alert email"
        SourceChannel.MANUAL -> "Typed in by you"
    }

    fun wallet(type: Wallet): String = when (type) {
        Wallet.MOMO -> "MoMo"
        Wallet.MOMO_ADVANCE -> "MoMo overdraft"
        Wallet.IM_BANK -> "I&M Bank"
        Wallet.BINANCE -> "Binance"
    }
}
