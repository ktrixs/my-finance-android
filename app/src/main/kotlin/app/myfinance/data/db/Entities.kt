package app.myfinance.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.pay.Network
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind

/** One account the app tracks. I&M can have an RWF and a USD row. */
@Entity(tableName = "wallets", indices = [Index(value = ["type", "currency"], unique = true)])
data class WalletEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: Wallet,
    val currency: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "account_masked") val accountMasked: String? = null,
    val enabled: Boolean = true,
)

enum class TxStatus { ACTIVE, PENDING_MATCH, VOID }

/** One money movement. Amounts are in the currency's smallest unit (see Money). */
@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["dedup_key"], unique = true),
        Index(value = ["wallet_id"]),
        Index(value = ["occurred_at"]),
    ],
    foreignKeys = [
        ForeignKey(entity = WalletEntity::class, parentColumns = ["id"], childColumns = ["wallet_id"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "wallet_id") val walletId: Long,
    val direction: Direction,
    val kind: TxKind,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: String,
    @ColumnInfo(name = "fee_minor") val feeMinor: Long,
    @ColumnInfo(name = "balance_after_minor") val balanceAfterMinor: Long?,
    /** When the money moved, as epoch milliseconds. */
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    /** The UTC offset the message stated, so times show as the provider wrote them. */
    @ColumnInfo(name = "utc_offset_seconds") val utcOffsetSeconds: Int,
    val counterparty: String?,
    @ColumnInfo(name = "counterparty_phone") val counterpartyPhone: String?,
    @ColumnInfo(name = "counterparty_bank") val counterpartyBank: String?,
    @ColumnInfo(name = "counterparty_wallet") val counterpartyWallet: Wallet?,
    val description: String?,
    @ColumnInfo(name = "category_id") val categoryId: Long? = null,
    val source: SourceChannel,
    /** Which message layout produced it; null for entries typed by hand. */
    val template: Template?,
    @ColumnInfo(name = "external_id") val externalId: String?,
    @ColumnInfo(name = "dedup_key") val dedupKey: String,
    @ColumnInfo(name = "transfer_id") val transferId: Long? = null,
    @ColumnInfo(name = "conversion_id") val conversionId: Long? = null,
    @ColumnInfo(name = "linked_external_id") val linkedExternalId: String?,
    /** ISO date (yyyy-MM-dd) the bank values the transaction, when it says. */
    @ColumnInfo(name = "value_date") val valueDate: String?,
    @ColumnInfo(name = "overdraft_available_minor") val overdraftAvailableMinor: Long?,
    val token: String?,
    val status: TxStatus = TxStatus.ACTIVE,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    /** The category you picked for this transaction; null lets your rules and the app decide. */
    @ColumnInfo(name = "category_key") val categoryKey: String? = null,
    /** A note you wrote on it. */
    val note: String? = null,
    /** For a loan: who it is with, when you named someone other than the payee. */
    @ColumnInfo(name = "loan_with") val loanWith: String? = null,
    /**
     * Which payment to make this pays, as you said: null lets the app match it by amount, 0 means
     * none of them, anything else is a [PlannedPaymentEntity] id.
     */
    @ColumnInfo(name = "planned_payment_id") val plannedPaymentId: Long? = null,
)

/** A P2P order the app read from Binance: the one thing it reads there that has no [TransactionEntity.template]. */
val TransactionEntity.isP2pOrder: Boolean get() = source == SourceChannel.API && template == null

/** What the key of a message begins with that you counted yourself, because the app couldn't read it. Its fingerprint follows. */
const val HAND_KEY = "hand:"

/** You read the message yourself and said how much moved. The app may learn to read it later, and then takes over. */
val TransactionEntity.countedByHand: Boolean get() = dedupKey.startsWith(HAND_KEY)

/** Money you must pay out of the salary (school fees, a loan): the plan sets it aside before spending. */
@Entity(tableName = "planned_payments")
data class PlannedPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: String,
    /** Due every month; otherwise once. */
    val monthly: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    /** The phone's offset when it was added, so "from when you added it" reads in local time. */
    @ColumnInfo(name = "utc_offset_seconds") val utcOffsetSeconds: Int,
    /**
     * The category whose payments pay it, by its key. Null until you are asked, and empty once you said that it isn't
     * what any one category holds.
     */
    @ColumnInfo(name = "category_key") val categoryKey: String? = null,
)

/**
 * The balance you read in an app whose movements the app can't see (Binance), at a moment. The wallet's
 * balance is the latest check plus what you recorded after it, so you never have to log every trade.
 */
@Entity(tableName = "balance_checks", indices = [Index(value = ["wallet", "checked_at"])])
data class BalanceCheckEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val wallet: Wallet,
    val currency: String,
    @ColumnInfo(name = "balance_minor") val balanceMinor: Long,
    @ColumnInfo(name = "checked_at") val checkedAt: Long,
    @ColumnInfo(name = "utc_offset_seconds") val utcOffsetSeconds: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** Someone you paid from the app, your own account at a bank, or your number for a bill: where the money goes, and what you call it. */
@Entity(tableName = "payees", indices = [Index(value = ["kind", "digits"], unique = true)])
data class PayeeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: PayeeKind,
    /** The phone number, shop's code, account number or meter. */
    val digits: String,
    /** The name you gave it; null leaves it to MoMo's. */
    val name: String? = null,
    /** Their name as MoMo writes it, learned from its message about a payment. */
    @ColumnInfo(name = "momo_name") val momoName: String? = null,
    /** The network you said a number is on, where its start says otherwise. */
    val network: Network? = null,
    @ColumnInfo(name = "last_used_at") val lastUsedAt: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

enum class PaymentStatus {
    /** The code was opened. Only MoMo's message can tell whether you went on and typed your PIN. */
    WAITING,
    PAID,
    FAILED,

    /** You said you didn't pay after all. */
    DROPPED,
}

/**
 * A payment whose code the app opened, kept until MoMo's message about it comes: the message gets the category and
 * note you chose, and the app learns who the number belongs to.
 */
@Entity(tableName = "started_payments", indices = [Index(value = ["started_at"])])
data class StartedPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val route: PayRoute,
    val digits: String,
    /** The name you gave the payee, and the one MoMo wrote before; both null for a number you typed the first time. */
    val name: String?,
    @ColumnInfo(name = "momo_name") val momoName: String?,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "utc_offset_seconds") val utcOffsetSeconds: Int,
    /** The category you chose; null leaves it to the app. */
    @ColumnInfo(name = "category_key") val categoryKey: String? = null,
    val note: String? = null,
    /** Who you are paying back, when the payment was started from a loan. */
    @ColumnInfo(name = "loan_with") val loanWith: String? = null,
    val status: PaymentStatus = PaymentStatus.WAITING,
    @ColumnInfo(name = "transaction_id") val transactionId: Long? = null,
)

/** "Every payment to this payee is <category>": made when you sort a transaction and keep the box ticked. */
@Entity(tableName = "category_rules")
data class CategoryRuleEntity(
    /** Who the money goes to or comes from, as MatchKeys writes it. */
    @PrimaryKey @ColumnInfo(name = "match_key") val matchKey: String,
    @ColumnInfo(name = "category_key") val categoryKey: String,
    /** The payee's name as it appeared when you made the rule, for the rules list. */
    val label: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** A monthly spending limit for one category, or for everything when the key is [ALL]. */
@Entity(tableName = "budgets")
data class BudgetEntity(
    @PrimaryKey @ColumnInfo(name = "category_key") val categoryKey: String,
    val currency: String,
    @ColumnInfo(name = "limit_minor") val limitMinor: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
) {
    companion object {
        const val ALL = "*"
    }
}

/**
 * A loan cleared outside the accounts the app reads: paid back in cash, or forgiven. It moves that
 * person's balance toward zero by [amountMinor].
 */
@Entity(tableName = "loan_settlements")
data class LoanSettlementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The person, as the loan's transactions key them ("n:PATRICK NSHUTI"). */
    @ColumnInfo(name = "person_key") val personKey: String,
    @ColumnInfo(name = "person_name") val personName: String,
    val currency: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "settled_at") val settledAt: Long,
    @ColumnInfo(name = "utc_offset_seconds") val utcOffsetSeconds: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** An alert no layout matched. Kept (encrypted with the database) until you resolve it. */
@Entity(tableName = "review_items", indices = [Index(value = ["fingerprint"], unique = true)])
data class ReviewItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "raw_text") val rawText: String,
    val channel: SourceChannel,
    val sender: String?,
    @ColumnInfo(name = "received_at") val receivedAt: Long,
    val reason: String,
    /** Hash of the text, so the same alert is queued once. */
    val fingerprint: String,
)
