package app.myfinance.ui

import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.isP2pOrder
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
        val e = row.entity
        val credit = e.direction == Direction.CREDIT
        if (c.otherSide == Wallet.MOKASH) {
            return when {
                c.category == Categories.SAVINGS -> if (credit) "From your MoKash" else "To your MoKash"
                else -> if (credit) "Loan from MoKash" else "MoKash loan paid back"
            }
        }
        if (c.category != Categories.TRANSFERS || c.source != CategorySource.AUTO) return null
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

    /** "Transport · MoMo": what it is filed under and which account it is from. */
    fun filedAndWhere(row: LedgerRow): String = "${categoryLabel(row)} · ${row.wallet.displayName}"

    /**
     * What a list says of a payment that came back, or of the money that did, in place of the category: the amount of such a
     * row isn't the one in its message. Null for every other row.
     */
    fun cameBack(row: LedgerRow): String? {
        val c = row.categorized
        val back = c.back.ifEmpty { return null }
        val credit = row.entity.direction == Direction.CREDIT
        return when {
            !credit && c.countsMinor == 0L -> "All of it came back"
            !credit -> "${Money.format(c.backMinor, row.entity.currency)} came back"
            c.countsMinor > 0 -> "The other ${Money.format(c.backMinor, row.entity.currency)} came off what you paid"
            back.size == 1 -> "Taken off your payment of ${Format.dayMonth(back.first().at.toLocalDate())}"
            else -> "Taken off ${back.size} of your payments"
        }
    }

    /** What the transaction counts as, in words; a loan or your own money moving says so. */
    fun kind(row: LedgerRow): String = when (row.categorized.category.type) {
        CategoryType.LOAN -> "Loan"
        CategoryType.TRANSFER -> when {
            row.entity.conversionId != null && row.entity.direction == Direction.DEBIT && row.wallet.type != Wallet.BINANCE ->
                "Saved: bought USDT"
            row.entity.kind == TxKind.INTERNAL_TRANSFER || ownTransfer(row) != null -> "Between your accounts"
            else -> "Not spending or income"
        }
        else -> if (row.isBettingPayout) "Back from betting" else kind(row.entity.kind)
    }

    private val LedgerRow.isBettingPayout: Boolean
        get() = categorized.category == Categories.BETTING && entity.direction == Direction.CREDIT

    /** What a transaction with a betting company does to its month's figures; null for a bet that is plain spending. */
    fun betting(row: LedgerRow): String? {
        val c = row.inRwf
        val t = c.txn
        val won = c.wonMinor
        fun money(minor: Long) = Money.format(minor, t.currency)
        return when {
            c.category != Categories.BETTING -> null
            t.direction == Direction.DEBIT -> when {
                won == 0L -> null
                -won == t.amountMinor -> "You were ahead in betting this month, so it came out of your winnings and isn't spending."
                else -> "${money(-won)} of it came out of your winnings of the month. The other ${money(t.amountMinor + won)} is spending."
            }
            won == 0L -> "It comes off what you had put into betting that month, so it isn't income."
            won == t.amountMinor -> "You had already got back all you put into betting that month, so it counts as income."
            else -> "${money(t.amountMinor - won)} of it comes off what you had put into betting that month. The other ${money(won)} is on top, so it counts as income."
        }
    }

    fun title(tx: TransactionEntity): String = when (tx.template) {
        Template.MOMO_CASH_OUT -> "Cash-out" + (tx.counterparty?.takeIf { it.isNotBlank() }?.let { " · " + Names.display(it) } ?: "")
        Template.MOMO_ADVANCE_USED -> "Overdraft used"
        Template.MOMO_ADVANCE_REPAID -> "Overdraft repaid"
        Template.MOMO_BANK_DEPOSIT -> "Deposit from a bank"
        Template.MOKASH_SAVED -> "From your MoMo"
        Template.MOKASH_TAKEN_OUT -> "To your MoMo"
        Template.BINANCE_DEPOSIT -> "From another wallet"
        Template.BINANCE_WITHDRAWAL -> "To another wallet"
        Template.BINANCE_PAY_PURCHASE, Template.BINANCE_PAY_TRANSFER -> named(tx) ?: "Binance Pay"
        // A P2P order read from Binance: the other side is a Binance nickname, which the details show.
        else -> if (tx.isP2pOrder) p2p(tx) else payee(tx) ?: unnamed(tx)
    }

    /** The fee as a line of the details, saying so when the app worked it out; null when there was none. */
    fun fee(row: LedgerRow): Pair<String, String>? {
        val t = row.categorized.txn
        if (t.feeMinor <= 0) return null
        val amount = Money.format(t.feeMinor, t.currency)
        return when {
            isInterest(row) -> "Interest in it" to "$amount, worked out: what came back beyond what you used and its fees"
            t.feeWorkedOut -> "Fee" to "$amount, worked out from the balance after it"
            else -> "Fee" to amount
        }
    }

    /** Interest on the overdraft is part of what MoMo took back, not something on top of it. */
    fun isInterest(row: LedgerRow): Boolean = row.entity.template == Template.MOMO_ADVANCE_REPAID && row.feeMinor > 0

    private fun p2p(tx: TransactionEntity): String =
        if (tx.direction == Direction.CREDIT) "Bought on P2P" else "Sold on P2P"

    /** A title for a transaction that names no one: what it did, from its kind and account. */
    private fun unnamed(tx: TransactionEntity): String {
        val credit = tx.direction == Direction.CREDIT
        return when {
            // Only Binance is typed in, in USDT.
            tx.source == SourceChannel.MANUAL && tx.currency == "RWF" -> if (credit) "Came without an alert" else "Left without an alert"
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
    fun payee(tx: TransactionEntity): String? = named(tx) ?: tx.description?.takeIf { it.isNotBlank() }?.let(Names::display)

    private fun named(tx: TransactionEntity): String? = Names.payee(tx.counterparty, tx.template)

    fun kind(kind: TxKind): String = when (kind) {
        TxKind.EXPENSE -> "Spending"
        TxKind.INCOME -> "Income"
        TxKind.INTERNAL_TRANSFER -> "Between your accounts"
        TxKind.REFUND -> "Money back"
    }

    /** Where a transaction was read. MoMo and MoKash both write SMS, I&M and Binance both emails: [wallet] tells which. */
    fun source(source: SourceChannel, wallet: Wallet? = null): String = when (source) {
        SourceChannel.SMS -> if (wallet == Wallet.MOKASH) "MoKash SMS" else "MoMo SMS"
        SourceChannel.NOTIFICATION -> if (wallet == Wallet.MOKASH) "MoKash SMS notification" else "MoMo SMS notification"
        SourceChannel.EMAIL -> if (wallet == Wallet.BINANCE) "Binance card email" else "I&M alert email"
        SourceChannel.MANUAL -> if (wallet == Wallet.IM_BANK) "I&M's balances, counted by you" else "Typed in by you"
        SourceChannel.API -> "Binance, synced"
    }

    fun wallet(type: Wallet): String = when (type) {
        Wallet.MOMO -> "MoMo"
        Wallet.MOMO_ADVANCE -> "MoMo overdraft"
        Wallet.IM_BANK -> "I&M Bank"
        Wallet.MOKASH -> "MoKash"
        Wallet.BINANCE -> "Binance"
    }
}
