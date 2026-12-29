package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Made-up transactions for tests. Names and amounts are invented. */
object TestTxns {
    private var nextId = 1L

    fun txn(
        date: LocalDate,
        amount: Long,
        template: Template? = Template.MOMO_MERCHANT_PAYMENT,
        counterparty: String? = null,
        direction: Direction = Direction.DEBIT,
        kind: TxKind = if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.INCOME,
        fee: Long = 0,
        description: String? = null,
        wallet: Wallet = Wallet.MOMO,
        source: SourceChannel = SourceChannel.SMS,
        currency: String = "RWF",
        override: String? = null,
        time: LocalTime = LocalTime.NOON,
        balanceAfter: Long? = null,
        overdraftAvailable: Long? = null,
        loanWith: String? = null,
        planned: Long? = null,
    ) = Txn(
        id = nextId++,
        wallet = wallet,
        direction = direction,
        kind = kind,
        template = template,
        source = source,
        amountMinor = amount,
        feeMinor = fee,
        currency = currency,
        at = LocalDateTime.of(date, time),
        counterparty = counterparty,
        description = description,
        categoryOverride = override,
        balanceAfterMinor = balanceAfter,
        overdraftAvailableMinor = overdraftAvailable,
        loanWith = loanWith,
        plannedChoice = planned,
    )

    /** Sorted, with what came back taken off what was paid, as the app does it with everything it reads. */
    fun categorize(
        vararg txns: Txn,
        rules: Map<String, String> = emptyMap(),
        settings: CategorizerSettings = CategorizerSettings(),
    ): List<Categorized> = MoneyBack.settle(Categorizer(rules, settings, txns.toList()).categorizeAll(txns.toList()))
}
