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
