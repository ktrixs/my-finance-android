package app.myfinance.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.myfinance.data.Money
import app.myfinance.parser.Direction
import app.myfinance.parser.ImBankKeys
import app.myfinance.parser.Template

/**
 * Until v0.5.3 an I&M alert was known by the bank's reference alone. A payment and its charge share one, so
 * whichever came second was taken for the first and left out. What was saved then gets the key it has now
 * ([ImBankKeys]), on the phone by [migration] and in an older backup by [of]; otherwise reading the alerts again
 * would add every one of them a second time.
 */
object AlertKeys {
    private const val OLD_PREFIX = "IM_BANK:id:"

    /** The key [tx] has in this version, whichever version saved it. */
    fun of(tx: TransactionEntity): String {
        val reference = tx.externalId ?: return tx.dedupKey
        if (tx.template != Template.IMBANK_EMAIL_ALERT || tx.dedupKey != old(reference)) return tx.dedupKey
        return ImBankKeys.of(reference, tx.valueDate, tx.direction, Money.fromMinor(tx.amountMinor, tx.currency))
    }

    private fun old(reference: String) = OLD_PREFIX + reference.replace(" ", "")

    /** Version 7 of the database changes no table, only these keys. */
    val migration = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            val keys = LinkedHashMap<Long, String>()
            db.query(
                "SELECT id, external_id, value_date, direction, amount_minor, currency, dedup_key FROM transactions " +
                    "WHERE template = 'IMBANK_EMAIL_ALERT' AND external_id IS NOT NULL",
            ).use { row ->
                while (row.moveToNext()) {
                    if (row.getString(6) != old(row.getString(1))) continue
                    keys[row.getLong(0)] = ImBankKeys.of(
                        reference = row.getString(1),
                        valueDate = if (row.isNull(2)) null else row.getString(2),
                        direction = Direction.valueOf(row.getString(3)),
                        amount = Money.fromMinor(row.getLong(4), row.getString(5)),
                    )
                }
            }
            for ((id, key) in keys) db.execSQL("UPDATE transactions SET dedup_key = ? WHERE id = ?", arrayOf<Any>(key, id))
        }
    }
}
