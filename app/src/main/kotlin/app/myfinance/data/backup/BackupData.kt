package app.myfinance.data.backup

import android.util.JsonReader
import android.util.JsonToken
import app.myfinance.data.db.BalanceCheckEntity
import app.myfinance.data.db.BudgetEntity
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.db.LoanSettlementEntity
import app.myfinance.data.db.PayeeEntity
import app.myfinance.data.db.PlannedPaymentEntity
import app.myfinance.data.db.ReviewItemEntity
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.TxStatus
import app.myfinance.data.db.WalletEntity
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.pay.Network
import app.myfinance.pay.PayeeKind
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The settings a backup carries. Never the PIN, the fingerprint switch or the Gmail app password. */
data class BackupSettings(
    val ownerName: String = "",
    val learnedNames: Set<String> = emptySet(),
    val budgetAlerts: Boolean = true,
    val askWhatFor: Boolean = true,
    val hideAmounts: Boolean = false,
    /** Light or dark, by its name, when one of them was chosen; null when the app goes by the phone. */
    val appearance: String? = null,
    val fareGuess: Boolean = true,
    val fareMinMinor: Long? = null,
    val fareMaxMinor: Long? = null,
    val salaryMinor: Long? = null,
    val savePercent: Int? = null,
    /** The growth chosen for living off your savings, in percent a year. */
    val growthPercent: Int? = null,
    /** RWF per USDT as typed, and when. */
    val usdtRate: String? = null,
    val usdtRateAtMs: Long? = null,
)

/** Everything you would lose with the phone: what the app read, and everything you sorted, named and set. */
data class BackupData(
    val createdAt: Long,
    val appVersion: String,
    val wallets: List<WalletEntity>,
    val transactions: List<TransactionEntity>,
    val rules: List<CategoryRuleEntity>,
    val budgets: List<BudgetEntity>,
    val settlements: List<LoanSettlementEntity>,
    val reviewItems: List<ReviewItemEntity>,
    val settings: BackupSettings,
    /** Payments to make (school fees, a loan); transactions name theirs by these ids. */
    val plannedPayments: List<PlannedPaymentEntity> = emptyList(),
    /** Balances you read in the Binance app. */
    val balanceChecks: List<BalanceCheckEntity> = emptyList(),
    /** Who you pay from the app, and your own bank accounts. */
    val payees: List<PayeeEntity> = emptyList(),
) {
    /** Transactions still shown (not removed). */
    val activeTransactions: Int get() = transactions.count { it.status != TxStatus.VOID }
}

/**
 * Writes a backup as gzipped JSON and reads it back. Field names follow the database columns. A
 * row with a value this version doesn't know (a new kind of account, say) is skipped, not fatal.
 */
object BackupJson {
    private const val FORMAT_NAME = "my-finance-backup"
    private const val VERSION = 1

    /** Bigger than any real backup once unzipped; a file claiming more is not one of ours. */
    private const val MAX_JSON_BYTES = 256L * 1024 * 1024

    /** Written row by row: ten years of payments as one text, beside themselves, would fill the memory of a small phone. */
    fun encode(data: BackupData): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).bufferedWriter(Charsets.UTF_8).use { json ->
            val head = JSONObject()
                .put("format", FORMAT_NAME)
                .put("version", VERSION)
                .put("created_at", data.createdAt)
                .put("app_version", data.appVersion)
            json.append(head.toString().removeSuffix("}"))
            json.rows("wallets", data.wallets, ::wallet)
            json.rows("transactions", data.transactions, ::transaction)
            json.rows("category_rules", data.rules, ::rule)
            json.rows("budgets", data.budgets, ::budget)
            json.rows("loan_settlements", data.settlements, ::settlement)
            json.rows("review_items", data.reviewItems, ::reviewItem)
            json.rows("planned_payments", data.plannedPayments, ::planned)
            json.rows("balance_checks", data.balanceChecks, ::balanceCheck)
            json.rows("payees", data.payees, ::payee)
            json.append(",\"settings\":").append(settings(data.settings).toString()).append('}')
        }
        return out.toByteArray()
    }

    private fun <T> Appendable.rows(name: String, rows: List<T>, write: (T) -> JSONObject) {
        append(",\"").append(name).append("\":[")
        rows.forEachIndexed { i, row ->
            if (i > 0) append(',')
            append(write(row).toString())
        }
        append(']')
    }

    /** Read row by row too, for the same reason. */
    fun decode(gzipped: ByteArray): BackupData = try {
        GZIPInputStream(ByteArrayInputStream(gzipped)).use { decode(JsonReader(Limited(it).bufferedReader(Charsets.UTF_8))) }
    } catch (_: IOException) {
        throw NotABackupException()
    } catch (_: JSONException) {
        throw NotABackupException()
    } catch (_: IllegalStateException) {
        // Something else stands where a name or a number should.
        throw NotABackupException()
    } catch (_: NumberFormatException) {
        throw NotABackupException()
    }

    private fun decode(json: JsonReader): BackupData {
        // All but the rows, which are long.
        val head = JSONObject()
        var data = BackupData(0, "", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), BackupSettings())
        json.beginObject()
        while (json.hasNext()) {
            when (val name = json.nextName()) {
                "wallets" -> data = data.copy(wallets = json.rows(::wallet))
                "transactions" -> data = data.copy(transactions = json.rows(::transaction))
                "category_rules" -> data = data.copy(rules = json.rows(::rule))
                "budgets" -> data = data.copy(budgets = json.rows(::budget))
                "loan_settlements" -> data = data.copy(settlements = json.rows(::settlement))
                "review_items" -> data = data.copy(reviewItems = json.rows(::reviewItem))
                "planned_payments" -> data = data.copy(plannedPayments = json.rows(::planned))
                "balance_checks" -> data = data.copy(balanceChecks = json.rows(::balanceCheck))
                "payees" -> data = data.copy(payees = json.rows(::payee))
                else -> head.put(name, json.value())
            }
        }
        json.endObject()
        if (json.peek() != JsonToken.END_DOCUMENT || head.optString("format") != FORMAT_NAME) throw NotABackupException()
        if (head.getInt("version") > VERSION) throw NewerBackupException()
        return data.copy(
            createdAt = head.getLong("created_at"),
            appVersion = head.optString("app_version"),
            settings = head.optJSONObject("settings")?.let(::settings) ?: BackupSettings(),
        )
    }

    /** Reads each row that comes next; a row this version can't read is left out. */
    private fun <T> JsonReader.rows(read: (JSONObject) -> T): List<T> {
        if (peek() != JsonToken.BEGIN_ARRAY) {
            skipValue()
            return emptyList()
        }
        val rows = ArrayList<T>()
        beginArray()
        while (hasNext()) {
            val row = value() as? JSONObject ?: continue
            try {
                rows += read(row)
            } catch (_: IllegalArgumentException) {
                // A kind of account or payment from a later version.
            } catch (_: JSONException) {
                // Something it needs is missing.
            }
        }
        endArray()
        return rows
    }

    /** What comes next, as org.json would have it. */
    private fun JsonReader.value(): Any = when (peek()) {
        JsonToken.BEGIN_OBJECT -> JSONObject().also {
            beginObject()
            while (hasNext()) it.put(nextName(), value())
            endObject()
        }
        JsonToken.BEGIN_ARRAY -> JSONArray().also {
            beginArray()
            while (hasNext()) it.put(value())
            endArray()
        }
        JsonToken.NUMBER -> nextString().let { it.toLongOrNull() ?: it.toDouble() }
        JsonToken.BOOLEAN -> nextBoolean()
        JsonToken.NULL -> JSONObject.NULL.also { nextNull() }
        else -> nextString()
    }

    /** Ends the reading of a file that unzips to more than any backup. */
    private class Limited(input: InputStream) : FilterInputStream(input) {
        private var total = 0L

        override fun read(): Int = super.read().also { if (it >= 0) took(1) }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) took(it) }

        private fun took(n: Int) {
            total += n
            if (total > MAX_JSON_BYTES) throw IOException("longer than any backup")
        }
    }

    private fun wallet(w: WalletEntity) = JSONObject()
        .put("id", w.id)
        .put("type", w.type.name)
        .put("currency", w.currency)
        .put("display_name", w.displayName)
        .putNullable("account_masked", w.accountMasked)
        .put("enabled", w.enabled)

    private fun wallet(o: JSONObject) = WalletEntity(
        id = o.getLong("id"),
        type = Wallet.valueOf(o.getString("type")),
        currency = o.getString("currency"),
        displayName = o.getString("display_name"),
        accountMasked = o.str("account_masked"),
        enabled = o.optBoolean("enabled", true),
    )

    private fun transaction(t: TransactionEntity) = JSONObject()
        .put("id", t.id)
        .put("wallet_id", t.walletId)
        .put("direction", t.direction.name)
        .put("kind", t.kind.name)
        .put("amount_minor", t.amountMinor)
        .put("currency", t.currency)
        .put("fee_minor", t.feeMinor)
        .putNullable("balance_after_minor", t.balanceAfterMinor)
        .put("occurred_at", t.occurredAt)
        .put("utc_offset_seconds", t.utcOffsetSeconds)
        .putNullable("counterparty", t.counterparty)
        .putNullable("counterparty_phone", t.counterpartyPhone)
        .putNullable("counterparty_bank", t.counterpartyBank)
        .putNullable("counterparty_wallet", t.counterpartyWallet?.name)
        .putNullable("description", t.description)
        .putNullable("category_id", t.categoryId)
        .put("source", t.source.name)
        .putNullable("template", t.template?.name)
        .putNullable("external_id", t.externalId)
        .put("dedup_key", t.dedupKey)
        .putNullable("transfer_id", t.transferId)
        .putNullable("conversion_id", t.conversionId)
        .putNullable("linked_external_id", t.linkedExternalId)
        .putNullable("value_date", t.valueDate)
        .putNullable("overdraft_available_minor", t.overdraftAvailableMinor)
        .putNullable("token", t.token)
        .put("status", t.status.name)
        .put("created_at", t.createdAt)
        .putNullable("category_key", t.categoryKey)
        .putNullable("note", t.note)
        .putNullable("loan_with", t.loanWith)
        .putNullable("planned_payment_id", t.plannedPaymentId)

    private fun transaction(o: JSONObject) = TransactionEntity(
        id = o.getLong("id"),
        walletId = o.getLong("wallet_id"),
        direction = Direction.valueOf(o.getString("direction")),
        kind = TxKind.valueOf(o.getString("kind")),
        amountMinor = o.getLong("amount_minor"),
        currency = o.getString("currency"),
        feeMinor = o.optLong("fee_minor", 0),
        balanceAfterMinor = o.long("balance_after_minor"),
        occurredAt = o.getLong("occurred_at"),
        utcOffsetSeconds = o.getInt("utc_offset_seconds"),
        counterparty = o.str("counterparty"),
        counterpartyPhone = o.str("counterparty_phone"),
        counterpartyBank = o.str("counterparty_bank"),
        counterpartyWallet = o.str("counterparty_wallet")?.let(Wallet::valueOf),
        description = o.str("description"),
        categoryId = o.long("category_id"),
        source = SourceChannel.valueOf(o.getString("source")),
        template = o.str("template")?.let(Template::valueOf),
        externalId = o.str("external_id"),
        dedupKey = o.getString("dedup_key"),
        transferId = o.long("transfer_id"),
        conversionId = o.long("conversion_id"),
        linkedExternalId = o.str("linked_external_id"),
        valueDate = o.str("value_date"),
        overdraftAvailableMinor = o.long("overdraft_available_minor"),
        token = o.str("token"),
        status = o.str("status")?.let(TxStatus::valueOf) ?: TxStatus.ACTIVE,
        createdAt = o.getLong("created_at"),
        categoryKey = o.str("category_key"),
        note = o.str("note"),
        loanWith = o.str("loan_with"),
        plannedPaymentId = o.long("planned_payment_id"),
    )

    private fun rule(r: CategoryRuleEntity) = JSONObject()
        .put("match_key", r.matchKey)
        .put("category_key", r.categoryKey)
        .put("label", r.label)
        .put("created_at", r.createdAt)

    private fun rule(o: JSONObject) = CategoryRuleEntity(
        matchKey = o.getString("match_key"),
        categoryKey = o.getString("category_key"),
        label = o.getString("label"),
        createdAt = o.getLong("created_at"),
    )

    private fun budget(b: BudgetEntity) = JSONObject()
        .put("category_key", b.categoryKey)
        .put("currency", b.currency)
        .put("limit_minor", b.limitMinor)
        .put("created_at", b.createdAt)

    private fun budget(o: JSONObject) = BudgetEntity(
        categoryKey = o.getString("category_key"),
        currency = o.getString("currency"),
        limitMinor = o.getLong("limit_minor"),
        createdAt = o.getLong("created_at"),
    )

    private fun settlement(s: LoanSettlementEntity) = JSONObject()
        .put("id", s.id)
        .put("person_key", s.personKey)
        .put("person_name", s.personName)
        .put("currency", s.currency)
        .put("amount_minor", s.amountMinor)
        .put("settled_at", s.settledAt)
        .put("utc_offset_seconds", s.utcOffsetSeconds)
        .put("created_at", s.createdAt)

    private fun settlement(o: JSONObject) = LoanSettlementEntity(
        id = o.getLong("id"),
        personKey = o.getString("person_key"),
        personName = o.getString("person_name"),
        currency = o.getString("currency"),
        amountMinor = o.getLong("amount_minor"),
        settledAt = o.getLong("settled_at"),
        utcOffsetSeconds = o.getInt("utc_offset_seconds"),
        createdAt = o.getLong("created_at"),
    )

    private fun planned(p: PlannedPaymentEntity) = JSONObject()
        .put("id", p.id)
        .put("name", p.name)
        .put("amount_minor", p.amountMinor)
        .put("currency", p.currency)
        .put("monthly", p.monthly)
        .put("created_at", p.createdAt)
        .put("utc_offset_seconds", p.utcOffsetSeconds)
        .putNullable("category_key", p.categoryKey)

    private fun planned(o: JSONObject) = PlannedPaymentEntity(
        id = o.getLong("id"),
        name = o.getString("name"),
        amountMinor = o.getLong("amount_minor"),
        currency = o.getString("currency"),
        monthly = o.getBoolean("monthly"),
        createdAt = o.getLong("created_at"),
        utcOffsetSeconds = o.getInt("utc_offset_seconds"),
        // Backups from before 0.18.0 have none: then it is asked about again.
        categoryKey = o.str("category_key"),
    )

    private fun balanceCheck(c: BalanceCheckEntity) = JSONObject()
        .put("id", c.id)
        .put("wallet", c.wallet.name)
        .put("currency", c.currency)
        .put("balance_minor", c.balanceMinor)
        .put("checked_at", c.checkedAt)
        .put("utc_offset_seconds", c.utcOffsetSeconds)
        .put("created_at", c.createdAt)

    private fun balanceCheck(o: JSONObject) = BalanceCheckEntity(
        id = o.getLong("id"),
        wallet = Wallet.valueOf(o.getString("wallet")),
        currency = o.getString("currency"),
        balanceMinor = o.getLong("balance_minor"),
        checkedAt = o.getLong("checked_at"),
        utcOffsetSeconds = o.getInt("utc_offset_seconds"),
        createdAt = o.getLong("created_at"),
    )

    private fun payee(p: PayeeEntity) = JSONObject()
        .put("id", p.id)
        .put("kind", p.kind.name)
        .put("digits", p.digits)
        .putNullable("name", p.name)
        .putNullable("momo_name", p.momoName)
        .putNullable("network", p.network?.name)
        .putNullable("last_used_at", p.lastUsedAt)
        .put("created_at", p.createdAt)

    private fun payee(o: JSONObject) = PayeeEntity(
        id = o.getLong("id"),
        kind = PayeeKind.valueOf(o.getString("kind")),
        digits = o.getString("digits"),
        name = o.str("name"),
        momoName = o.str("momo_name"),
        network = o.str("network")?.let(Network::valueOf),
        lastUsedAt = o.long("last_used_at"),
        createdAt = o.getLong("created_at"),
    )

    private fun reviewItem(r: ReviewItemEntity) = JSONObject()
        .put("id", r.id)
        .put("raw_text", r.rawText)
        .put("channel", r.channel.name)
        .putNullable("sender", r.sender)
        .put("received_at", r.receivedAt)
        .put("reason", r.reason)
        .put("fingerprint", r.fingerprint)

    private fun reviewItem(o: JSONObject) = ReviewItemEntity(
        id = o.getLong("id"),
        rawText = o.getString("raw_text"),
        channel = SourceChannel.valueOf(o.getString("channel")),
        sender = o.str("sender"),
        receivedAt = o.getLong("received_at"),
        reason = o.getString("reason"),
        fingerprint = o.getString("fingerprint"),
    )

    private fun settings(s: BackupSettings) = JSONObject()
        .put("owner_name", s.ownerName)
        .put("learned_names", JSONArray(s.learnedNames.sorted()))
        .put("budget_alerts", s.budgetAlerts)
        .put("ask_what_for", s.askWhatFor)
        .put("hide_amounts", s.hideAmounts)
        .putNullable("appearance", s.appearance)
        .put("fare_guess", s.fareGuess)
        .putNullable("fare_min_minor", s.fareMinMinor)
        .putNullable("fare_max_minor", s.fareMaxMinor)
        .putNullable("salary_minor", s.salaryMinor)
        .putNullable("save_percent", s.savePercent)
        .putNullable("growth_percent", s.growthPercent)
        .putNullable("usdt_rate", s.usdtRate)
        .putNullable("usdt_rate_at_ms", s.usdtRateAtMs)

    private fun settings(o: JSONObject) = BackupSettings(
        ownerName = o.optString("owner_name", ""),
        learnedNames = o.optJSONArray("learned_names")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty(),
        budgetAlerts = o.optBoolean("budget_alerts", true),
        askWhatFor = o.optBoolean("ask_what_for", true),
        hideAmounts = o.optBoolean("hide_amounts", false),
        appearance = o.str("appearance"),
        fareGuess = o.optBoolean("fare_guess", true),
        fareMinMinor = o.long("fare_min_minor"),
        fareMaxMinor = o.long("fare_max_minor"),
        salaryMinor = o.long("salary_minor"),
        savePercent = o.int("save_percent"),
        growthPercent = o.int("growth_percent"),
        usdtRate = if (o.has("usdt_rate")) o.str("usdt_rate") else null,
        usdtRateAtMs = if (o.has("usdt_rate_at_ms")) o.long("usdt_rate_at_ms") else null,
    )

    private fun JSONObject.putNullable(name: String, value: Any?): JSONObject = put(name, value ?: JSONObject.NULL)

    /** A string, or null when it is missing or null (optString would give "null"). */
    private fun JSONObject.str(name: String): String? = if (isNull(name)) null else getString(name)

    private fun JSONObject.long(name: String): Long? = if (isNull(name)) null else getLong(name)

    private fun JSONObject.int(name: String): Int? = if (isNull(name)) null else getInt(name)
}
