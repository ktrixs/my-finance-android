package app.myfinance.ingest

import app.myfinance.data.Money
import app.myfinance.data.db.TransactionEntity
import app.myfinance.parser.ParsedTransaction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Wallet

/** Turns what a parser read into the row the database keeps. */
object TransactionMapper {
    fun toEntity(
        tx: ParsedTransaction,
        walletId: Long,
        source: SourceChannel,
        nowMs: Long,
    ): TransactionEntity {
        val currency = tx.currency
        return TransactionEntity(
            walletId = walletId,
            direction = tx.direction,
            kind = tx.kind,
            amountMinor = Money.toMinor(tx.amount, currency),
            currency = currency,
            feeMinor = Money.toMinor(tx.fee, currency),
            balanceAfterMinor = tx.balanceAfter?.let { Money.toMinor(it, currency) },
            occurredAt = tx.timestamp.toInstant().toEpochMilli(),
            utcOffsetSeconds = tx.timestamp.offset.totalSeconds,
            counterparty = tx.counterparty,
            counterpartyPhone = tx.counterpartyPhone,
            counterpartyBank = tx.counterpartyBank,
            counterpartyWallet = tx.counterpartyWallet,
            description = tx.description,
            source = source,
            template = tx.template,
            externalId = tx.externalId,
            dedupKey = tx.dedupKey,
            linkedExternalId = tx.linkedExternalId,
            valueDate = tx.valueDate?.toString(),
            overdraftAvailableMinor = tx.overdraftAvailable?.let { Money.toMinor(it, currency) },
            token = tx.token,
            createdAt = nowMs,
        )
    }

    /** The name a wallet gets when the first message for it arrives. */
    fun walletDisplayName(type: Wallet, currency: String): String = when (type) {
        Wallet.MOMO -> "MoMo"
        Wallet.MOMO_ADVANCE -> "MoMo overdraft"
        Wallet.MOKASH -> "MoKash"
        Wallet.IM_BANK -> if (currency.equals("RWF", ignoreCase = true)) "I&M Bank" else "I&M Bank $currency"
        Wallet.BINANCE -> "Binance"
    }

    /** The currency each wallet starts with. I&M gets a second row when a USD alert arrives. */
    fun defaultCurrency(type: Wallet): String = when (type) {
        Wallet.BINANCE -> "USDT"
        else -> "RWF"
    }
}
