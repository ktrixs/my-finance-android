package app.myfinance.ui

import app.myfinance.data.LedgerRow
import app.myfinance.data.db.TransactionEntity
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.insights.CategoryType
import app.myfinance.insights.Names
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet

/** How a transaction is named on screen. */
object TxText {
    /** As [title], but your own money moving reads "To your MoMo", "From your I&M" and so on. */
    fun title(row: LedgerRow): String = ownTransfer(row) ?: title(row.entity)

    /**
     * What your own money moving between your accounts did, or null when the row isn't that. Only
     * transfers the app recognised, by your name or by their other side, never one you filed there yourself.
     */
    fun ownTransfer(row: LedgerRow): String? {
        val c = row.categorized
        if (c.category != Categories.TRANSFERS || c.source != CategorySource.AUTO) return null
        val e = row.entity
        val credit = e.direction == Direction.CREDIT
        return when (e.template) {
            Template.IMBANK_EMAIL_ALERT -> when {
                e.kind == TxKind.REFUND -> "Transfer to your MoMo returned"
                credit -> "From your MoMo"
                else -> "To your MoMo"
            }
            Template.MOMO_RECEIVED, Template.MOMO_RECEIVED_WITH_SENDER_INFO ->
                if (e.counterpartyBank == "IMBANK") "From your I&M" else "From your own account"
            Template.MOMO_BANK_TRANSFER ->
                if (e.counterpartyBank == null || e.counterpartyBank == "IMBANK") "To your I&M" else "To your own account"
            Template.MOMO_P2P_SENT -> "To your own number"
            else -> null
        }
    }

    /**
     * The category as a list row shows it: "Transport (guess)" when the app guessed, and the payment to
     * make's name ("School fees") when the transaction pays one.
     */
    fun categoryLabel(row: LedgerRow): String =
        row.planned?.name ?: (row.categorized.category.name + if (row.categorized.source == CategorySource.GUESS) " (guess)" else "")

    /** What the transaction counts as, in words; a loan or your own money moving says so. */
    fun kind(row: LedgerRow): String = when (row.categorized.category.type) {
        CategoryType.LOAN -> "Loan"
        CategoryType.TRANSFER -> when {
            row.entity.conversionId != null && row.entity.direction == Direction.DEBIT && row.wallet.type != Wallet.BINANCE ->
                "Saved: bought USDT"
            row.entity.kind == TxKind.INTERNAL_TRANSFER || ownTransfer(row) != null -> "Between your accounts"
            else -> "Not spending or income"
        }
        else -> kind(row.entity.kind)
    }

    fun title(tx: TransactionEntity): String = when (tx.template) {
        Template.MOMO_CASH_OUT -> "Cash-out" + (tx.counterparty?.takeIf { it.isNotBlank() }?.let { " · " + Names.display(it) } ?: "")
        Template.MOMO_ADVANCE_USED -> "Overdraft used"
        Template.MOMO_ADVANCE_REPAID -> "Overdraft repaid"
        Template.MOMO_BANK_DEPOSIT -> "Deposit from a bank"
        // A P2P order read from Binance: the other side is a Binance nickname, which the details show.
        else -> if (tx.source == SourceChannel.API) p2p(tx) else payee(tx) ?: unnamed(tx)
    }

    private fun p2p(tx: TransactionEntity): String =
        if (tx.direction == Direction.CREDIT) "Bought on P2P" else "Sold on P2P"

    /** A title for a transaction that names no one: what it did, from its kind and account. */
    private fun unnamed(tx: TransactionEntity): String {
        val credit = tx.direction == Direction.CREDIT
        return when {
            tx.source == SourceChannel.MANUAL -> when (tx.kind) {
                TxKind.EXPENSE -> "Spent"
                TxKind.INCOME -> "Received"
                TxKind.INTERNAL_TRANSFER -> if (credit) "Moved in" else "Sold or moved out"
                TxKind.REFUND -> "Money back"
            }
            tx.template == Template.IMBANK_EMAIL_ALERT -> if (credit) "Paid into I&M" else "Paid from I&M"
            else -> if (credit) "Money in" else "Money out"
        }
    }

    /** Who the money went to or came from, as a list shows it; null when the message names no one. */
    fun payee(tx: TransactionEntity): String? =
        (tx.counterparty?.takeIf { it.isNotBlank() } ?: tx.description?.takeIf { it.isNotBlank() })?.let(Names::display)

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
        SourceChannel.API -> "Binance P2P, synced"
    }

    fun wallet(type: Wallet): String = when (type) {
        Wallet.MOMO -> "MoMo"
        Wallet.MOMO_ADVANCE -> "MoMo overdraft"
        Wallet.IM_BANK -> "I&M Bank"
        Wallet.BINANCE -> "Binance"
    }
}
