package app.myfinance.parser

import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/** The wallets the app tracks. */
enum class Wallet {
    MOMO,
    IM_BANK,
    BINANCE,

    /**
     * MoMo's overdraft (MoMoAdvance), kept as its own account whose balance is minus what you owe.
     * Using it moves money into [MOMO]; repaying it moves money back.
     */
    MOMO_ADVANCE,

    /** MoKash, the savings account inside MoMo, which sends messages of its own. */
    MOKASH,
}

/** Where a raw message came from. */
enum class SourceChannel {
    SMS,
    NOTIFICATION,
    EMAIL,
    MANUAL,

    /** Read from an account's own API: what moved on Binance, with a read-only key. */
    API,
}

/** Money left the wallet (DEBIT) or came in (CREDIT). */
enum class Direction { DEBIT, CREDIT }

/**
 * Accounting kind as first classified by the parser. The domain layer may later
 * reclassify (cross-wallet matching, Binance P2P conversion, user rules).
 */
enum class TxKind {
    EXPENSE,
    INCOME,
    INTERNAL_TRANSFER,

    /**
     * Money given back for an earlier debit: a reversed transfer, or what was left on MoMo's virtual
     * card coming back ("Card offload"). Lowers spending; is not income.
     */
    REFUND,
}

/** Which known message layout produced a transaction. Useful for debugging and analytics. */
enum class Template {
    MOMO_MERCHANT_PAYMENT,

    /**
     * "*164*S*Y'ello, A transaction of ... by FIDOTECH RWANDA Ltd was completed at ...": a payment a
     * merchant or its payment gateway asked for and you approved on your phone (MTN's "request to pay").
     */
    MOMO_REQUEST_TO_PAY,
    MOMO_P2P_SENT,
    MOMO_RECEIVED,

    /** "You have received ... on your mobile money account ... Message from Sender:...,FSP:IM Bank." */
    MOMO_RECEIVED_WITH_SENDER_INFO,
    MOMO_BANK_TRANSFER,

    /** "You have via agent: ..., withdrawn ..." */
    MOMO_CASH_OUT,

    /**
     * "*113*R*A bank deposit of ... has been added to your mobile money account at ...": money pushed in from
     * a bank account, MoMo's wording until mid-2026. The "R" here is not a failure.
     */
    MOMO_BANK_DEPOSIT,

    /** "*162*TxId:...*S*Your payment of ... to Airtime / MTN Cash Power / Canalplus with token ..." */
    MOMO_BILL_PAYMENT,

    /** "You have used ... with access fee ... from MoMoAdvance. Your available overdraft balance is ..." */
    MOMO_ADVANCE_USED,

    /** "The amount ... RWF has been repaid from your account ...": MoMoAdvance taking its money back. */
    MOMO_ADVANCE_REPAID,

    /** "Umaze kubitsa RWF ... kuri Mokash ...": saved on MoKash from MoMo. */
    MOKASH_SAVED,

    /** "Umaze kohereza RWF ... kuva kuri konti Mokash ...": taken out of MoKash, to MoMo. */
    MOKASH_TAKEN_OUT,

    /** "Uhawe inyungu ya RWF ...": interest on what is saved on MoKash. */
    MOKASH_INTEREST,
    IMBANK_EMAIL_ALERT,

    /** "You've paid 12.50 USD at ...": Binance's email about a payment with its card. */
    BINANCE_CARD_PAYMENT,

    /** Crypto that came to Binance from another wallet. */
    BINANCE_DEPOSIT,

    /** Crypto sent from Binance to another wallet. */
    BINANCE_WITHDRAWAL,

    /** A purchase with Binance Pay, or its refund. */
    BINANCE_PAY_PURCHASE,

    /** Sent to another person on Binance, or received from one. */
    BINANCE_PAY_TRANSFER,
}

/**
 * A raw incoming message, exactly as captured by ingestion. Nothing here is stored
 * long-term by default; only the parsed result is.
 */
data class RawMessage(
    val channel: SourceChannel,
    val body: String,
    /** SMS sender id / notification package / email From address, if known. */
    val sender: String? = null,
    /** Email subject, when the message is an email. */
    val subject: String? = null,
    /** When the device received it; used only as a fallback timestamp. */
    val receivedAt: OffsetDateTime? = null,
)

/** User settings the parsers need. No personal data is hard-coded anywhere. */
data class ParserContext(
    /** The user's full name as it appears on bank transfers; matched case-insensitively. */
    val ownerName: String? = null,
    /** Zone used for timestamps that carry no offset. */
    val zone: ZoneId = ZoneId.of("Africa/Kigali"),
)

data class ParsedTransaction(
    val wallet: Wallet,
    val template: Template,
    val direction: Direction,
    val kind: TxKind,
    val amount: BigDecimal,
    val currency: String,
    val fee: BigDecimal,
    val balanceAfter: BigDecimal?,
    val timestamp: OffsetDateTime,
    /** Provider id (MoMo TxId / FT Id, I&M transaction reference) when the message has one. */
    val externalId: String?,
    /** Stable key used to drop duplicates; always present. */
    val dedupKey: String,
    val counterparty: String? = null,
    val counterpartyPhone: String? = null,
    /** For transfers to a bank, e.g. "IMBANK". */
    val counterpartyBank: String? = null,
    /** Wallet on the other side when [kind] is INTERNAL_TRANSFER, if known. */
    val counterpartyWallet: Wallet? = null,
    /**
     * Id of the same money movement as the other provider knows it. I&M eKash credits carry the
     * MoMo TxId ("EKASH 32600000630 FROM ..."), which lets the two legs of a transfer be linked exactly.
     */
    val linkedExternalId: String? = null,
    val description: String? = null,
    val accountMasked: String? = null,
    val branch: String? = null,
    /** Bank value date. Can fall days after [timestamp] (weekends, holidays). */
    val valueDate: LocalDate? = null,
    /** Prepaid token from a bill payment, e.g. the Cash Power electricity code, so it can be found again. */
    val token: String? = null,
    /** Overdraft still available after this transaction, as a MoMoAdvance message states it. */
    val overdraftAvailable: BigDecimal? = null,
    /** The account holder's name as the bank's greeting writes it (I&M alerts), so the app can learn yours. */
    val accountHolder: String? = null,
)

sealed interface ParseResult {
    data class Parsed(val transaction: ParsedTransaction) : ParseResult

    /** A message we recognise but deliberately skip (failed, pending, OTP, promo...). */
    data class Ignored(val reason: IgnoreReason) : ParseResult

    /**
     * Looks like a transaction from a supported provider but matches no known template.
     * The app should keep it in a review queue so new formats are noticed.
     *
     * [since] says which reading of the whole SMS inbox was the first to keep such a message, counted as the app counts
     * them: the ones before it took it for an advert and said nothing.
     */
    data class Unrecognized(val wallet: Wallet, val hint: String, val since: Int = 1) : ParseResult

    companion object {
        /** [Unrecognized.since] of a message that only [RoughReading] can tell from an advert (v0.19.0). */
        const val IN_OTHER_WORDS = 3
    }
}

enum class IgnoreReason { FAILED, PENDING, OTP, PROMO_OR_INFO, NOT_SUPPORTED_PROVIDER }
