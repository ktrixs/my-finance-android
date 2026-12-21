package app.myfinance.data.db

import android.app.Application
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import app.myfinance.parser.Wallet
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * People who installed 0.2 have a version 1 database. The update must keep every wallet and
 * transaction: this builds that database from the exported 1.json schema, then opens it with
 * the current app, which runs the migration and checks the result against the new schema.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MigrationTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun `an update from version 1 keeps wallets and transactions, and adds what later versions need`() = runBlocking {
        val name = "migration-test.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            createFromSchema(db, version = 1)
            db.insertOrThrow("wallets", null, ContentValues().apply {
                put("type", "MOMO")
                put("currency", "RWF")
                put("display_name", "MoMo")
                put("enabled", 1)
            })
            db.insertOrThrow("transactions", null, ContentValues().apply {
                put("wallet_id", 1)
                put("direction", "DEBIT")
                put("kind", "EXPENSE")
                put("amount_minor", 3_500)
                put("currency", "RWF")
                put("fee_minor", 0)
                put("balance_after_minor", 41_500)
                put("occurred_at", 1_766_300_000_000)
                put("utc_offset_seconds", 7_200)
                put("counterparty", "SAMPLE SHOP")
                put("source", "SMS")
                put("template", "MOMO_MERCHANT_PAYMENT")
                put("dedup_key", "momo:tx:1")
                put("status", "ACTIVE")
                put("created_at", 1_766_300_000_000)
            })
        }

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            val wallets = room.wallets().all()
            assertEquals(listOf(Wallet.MOMO), wallets.map { it.type })
            val txs = room.transactions().allActive()
            assertEquals(1, txs.size)
            assertEquals(3_500L, txs.single().amountMinor)
            assertEquals("SAMPLE SHOP", txs.single().counterparty)
            assertNull(txs.single().categoryKey)
            assertNull(txs.single().note)
            // The new tables exist and work.
            assertTrue(room.categoryRules().all().isEmpty())
            room.budgets().upsert(BudgetEntity(BudgetEntity.ALL, "RWF", 100_000, 0))
            assertEquals(1, room.budgets().all().size)
            room.transactions().setCategory(txs.single().id, "groceries")
            assertEquals("groceries", room.transactions().allActive().single().categoryKey)
            // Version 3: loans.
            assertNull(txs.single().loanWith)
            room.transactions().setLoanWith(txs.single().id, "Sample Friend")
            assertEquals("Sample Friend", room.transactions().allActive().single().loanWith)
            room.loanSettlements().insert(LoanSettlementEntity(personKey = "n:SAMPLE FRIEND", personName = "Sample Friend", currency = "RWF", amountMinor = 5_000, settledAt = 0, utcOffsetSeconds = 7_200, createdAt = 0))
            assertEquals(1, room.loanSettlements().all().size)
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    /** Creates the tables exactly as the app at [version] did, from Room's exported schema. */
    private fun createFromSchema(db: SQLiteDatabase, version: Int) {
        val schema = JSONObject(File("schemas/${AppDatabase::class.java.name}/$version.json").readText())
            .getJSONObject("database")
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val table = entity.getString("tableName")
            db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = entity.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) {
                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
            }
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
        db.version = version
    }
}
