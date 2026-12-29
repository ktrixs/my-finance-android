package app.myfinance.data.db

import android.app.Application
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import app.myfinance.parser.Wallet
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import java.io.File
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

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*AppDatabase.MIGRATIONS).build()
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
            // Version 4: payments to make, and which transaction pays each.
            assertNull(txs.single().plannedPaymentId)
            val fees = room.plannedPayments().insert(PlannedPaymentEntity(name = "School fees", amountMinor = 450_000, currency = "RWF", monthly = false, createdAt = 0, utcOffsetSeconds = 7_200))
            room.transactions().setPlannedPayment(txs.single().id, fees)
            assertEquals(fees, room.transactions().allActive().single().plannedPaymentId)
            room.transactions().forgetPlannedPayment(fees)
            assertNull(room.transactions().allActive().single().plannedPaymentId)
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    /** Phones on 0.3.1 to 0.3.4 have version 3: everything you sorted, named and noted stays. */
    @Test
    fun `an update from version 3 keeps your categories, notes and loans`() = runBlocking {
        val name = "migration-test-3.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            createFromSchema(db, version = 3)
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
                put("amount_minor", 20_000)
                put("currency", "RWF")
                put("fee_minor", 100)
                put("occurred_at", 1_766_300_000_000)
                put("utc_offset_seconds", 7_200)
                put("counterparty", "SAMPLE FRIEND")
                put("source", "SMS")
                put("template", "MOMO_P2P_SENT")
                put("dedup_key", "momo:tx:2")
                put("status", "ACTIVE")
                put("created_at", 1_766_300_000_000)
                put("category_key", "loans")
                put("note", "For the bus ticket")
                put("loan_with", "Sample Friend")
            })
            db.insertOrThrow("budgets", null, ContentValues().apply {
                put("category_key", "*")
                put("currency", "RWF")
                put("limit_minor", 400_000)
                put("created_at", 0)
            })
        }

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*AppDatabase.MIGRATIONS).build()
        try {
            val tx = room.transactions().allActive().single()
            assertEquals("loans", tx.categoryKey)
            assertEquals("For the bus ticket", tx.note)
            assertEquals("Sample Friend", tx.loanWith)
            assertNull(tx.plannedPaymentId)
            assertEquals(400_000L, room.budgets().all().single().limitMinor)
            assertTrue(room.plannedPayments().all().isEmpty())
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    /** Phones on 0.3.5 and 0.3.6 have version 4: payments to make and what pays them stay, and Binance checks can be saved. */
    @Test
    fun `an update from version 4 keeps payments to make and adds Binance balance checks`() = runBlocking {
        val name = "migration-test-4.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            createFromSchema(db, version = 4)
            db.insertOrThrow("wallets", null, ContentValues().apply {
                put("type", "IM_BANK")
                put("currency", "RWF")
                put("display_name", "I&M Bank")
                put("enabled", 1)
            })
            db.insertOrThrow("planned_payments", null, ContentValues().apply {
                put("name", "School fees")
                put("amount_minor", 450_000)
                put("currency", "RWF")
                put("monthly", 0)
                put("created_at", 1_766_300_000_000)
                put("utc_offset_seconds", 7_200)
            })
            db.insertOrThrow("transactions", null, ContentValues().apply {
                put("wallet_id", 1)
                put("direction", "DEBIT")
                put("kind", "EXPENSE")
                put("amount_minor", 450_000)
                put("currency", "RWF")
                put("fee_minor", 0)
                put("occurred_at", 1_766_300_000_000)
                put("utc_offset_seconds", 7_200)
                put("source", "EMAIL")
                put("template", "IMBANK_EMAIL_ALERT")
                put("dedup_key", "im:tx:4")
                put("status", "ACTIVE")
                put("created_at", 1_766_300_000_000)
                put("planned_payment_id", 1)
            })
        }

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*AppDatabase.MIGRATIONS).build()
        try {
            val tx = room.transactions().allActive().single()
            assertEquals(1L, tx.plannedPaymentId)
            assertNull(tx.conversionId)
            assertEquals("School fees", room.plannedPayments().all().single().name)
            // Saved without its details: the next Gmail check fills it in.
            assertEquals(1_766_300_000_000L, room.transactions().oldestAlertMissingDetails())
            assertTrue(room.balanceChecks().all().isEmpty())
            room.balanceChecks().insert(
                BalanceCheckEntity(wallet = Wallet.BINANCE, currency = "USDT", balanceMinor = 301_420_000, checkedAt = 1, utcOffsetSeconds = 7_200, createdAt = 1),
            )
            assertEquals(301_420_000L, room.balanceChecks().all().single().balanceMinor)
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    /** Phones on 0.3.7 to 0.4.1 have version 5: everything stays, and payments can be started from the app. */
    @Test
    fun `an update from version 5 keeps the balance checks and adds paying from the app`() = runBlocking {
        val name = "migration-test-5.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            createFromSchema(db, version = 5)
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
                put("amount_minor", 5_000)
                put("currency", "RWF")
                put("fee_minor", 100)
                put("occurred_at", 1_766_300_000_000)
                put("utc_offset_seconds", 7_200)
                put("counterparty", "ALINE UWASE")
                put("source", "SMS")
                put("template", "MOMO_P2P_SENT")
                put("dedup_key", "momo:5")
                put("status", "ACTIVE")
                put("created_at", 1_766_300_000_000)
            })
            db.insertOrThrow("balance_checks", null, ContentValues().apply {
                put("wallet", "BINANCE")
                put("currency", "USDT")
                put("balance_minor", 301_420_000)
                put("checked_at", 1)
                put("utc_offset_seconds", 7_200)
                put("created_at", 1)
            })
        }

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*AppDatabase.MIGRATIONS).build()
        try {
            assertEquals("ALINE UWASE", room.transactions().allActive().single().counterparty)
            assertEquals(301_420_000L, room.balanceChecks().all().single().balanceMinor)
            assertTrue(room.payees().all().isEmpty())
            room.payees().insert(PayeeEntity(kind = PayeeKind.NUMBER, digits = "0780000001", createdAt = 1))
            assertEquals("0780000001", room.payees().find(PayeeKind.NUMBER, "0780000001")!!.digits)
            val started = StartedPaymentEntity(route = PayRoute.MOMO_NUMBER, digits = "0780000001", name = null, momoName = null, amountMinor = 5_000, startedAt = 10, utcOffsetSeconds = 7_200)
            room.startedPayments().insert(started)
            assertEquals(PaymentStatus.WAITING, room.startedPayments().unpaid(0, 20).single().status)
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    /** Phones on 0.5.0 to 0.5.3 have version 6, where an I&M alert is known by its reference alone. */
    @Test
    fun `an update from version 6 gives I&M's alerts their new keys, and leaves everything else alone`() = runBlocking {
        val name = "migration-test-6.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        fun alert(key: String, reference: String?, amount: Int, currency: String = "RWF", valueDate: String? = "2026-12-21", direction: String = "DEBIT") = ContentValues().apply {
            put("wallet_id", 1)
            put("direction", direction)
            put("kind", "EXPENSE")
            put("amount_minor", amount)
            put("currency", currency)
            put("fee_minor", 0)
            put("occurred_at", 1_766_300_000_000)
            put("utc_offset_seconds", 7_200)
            put("source", "EMAIL")
            put("template", "IMBANK_EMAIL_ALERT")
            put("external_id", reference)
            put("dedup_key", key)
            put("value_date", valueDate)
            put("status", "ACTIVE")
            put("created_at", 1_766_300_000_000)
        }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            createFromSchema(db, version = 6)
            db.insertOrThrow("wallets", null, ContentValues().apply {
                put("type", "IM_BANK")
                put("currency", "RWF")
                put("display_name", "I&M Bank")
                put("enabled", 1)
            })
            db.insertOrThrow("transactions", null, alert("IM_BANK:id:2010/0220417", "2010 / 0220417", 15_000).apply { put("category_key", "groceries") })
            db.insertOrThrow("transactions", null, alert("IM_BANK:id:2010/0220522", "2010 / 0220522", 1_250_50, "USD", null, "CREDIT"))
            // One saved from its email's subject, and a MoMo payment whose key looks much the same.
            db.insertOrThrow("transactions", null, alert("IM_BANK:h:0011", null, 2_000, valueDate = null))
            db.insertOrThrow("transactions", null, alert("MOMO:id:32600000630", "32600000630", 3_500).apply { put("template", "MOMO_MERCHANT_PAYMENT") })
        }

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*AppDatabase.MIGRATIONS).build()
        try {
            val rows = room.transactions().everything()
            assertEquals(
                listOf("IM_BANK:id:2010/0220417:2026-12-21:D:15000", "IM_BANK:id:2010/0220522::C:1250.5", "IM_BANK:h:0011", "MOMO:id:32600000630"),
                rows.map { it.dedupKey },
            )
            assertEquals("groceries", rows.first().categoryKey)
            assertEquals("a row already changed stays as it is", rows.map { it.dedupKey }, rows.map(AlertKeys::of))
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    /** Phones on 0.5.4 to 0.17.2 have version 7: payments to make stay as they are, and each can then name the category that pays it. */
    @Test
    fun `an update from version 7 keeps payments to make and what pays them, and each can then name a category`() = runBlocking {
        val name = "migration-test-7.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        fun payment(key: String, amount: Int, pays: Long?) = ContentValues().apply {
            put("wallet_id", 1)
            put("direction", "DEBIT")
            put("kind", "EXPENSE")
            put("amount_minor", amount)
            put("currency", "RWF")
            put("fee_minor", 0)
            put("occurred_at", 1_766_300_000_000)
            put("utc_offset_seconds", 7_200)
            put("counterparty", "LAKESIDE STARS SCHOOL")
            put("source", "SMS")
            put("template", "MOMO_MERCHANT_PAYMENT")
            put("dedup_key", key)
            put("status", "ACTIVE")
            put("created_at", 1_766_300_000_000)
            put("planned_payment_id", pays)
        }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            createFromSchema(db, version = 7)
            db.insertOrThrow("wallets", null, ContentValues().apply {
                put("type", "MOMO")
                put("currency", "RWF")
                put("display_name", "MoMo")
                put("enabled", 1)
            })
            listOf(Triple("School fees", 450_000, 1), Triple("Loan", 350_000, 0)).forEach { (name, amount, monthly) ->
                db.insertOrThrow("planned_payments", null, ContentValues().apply {
                    put("name", name)
                    put("amount_minor", amount)
                    put("currency", "RWF")
                    put("monthly", monthly)
                    put("created_at", 1_766_200_000_000)
                    put("utc_offset_seconds", 7_200)
                })
            }
            db.insertOrThrow("transactions", null, payment("momo:71", 180_000, pays = 1))
            db.insertOrThrow("transactions", null, payment("momo:72", 350_000, pays = 0))
            db.insertOrThrow("transactions", null, payment("momo:73", 9_000, pays = null))
            db.insertOrThrow("category_rules", null, ContentValues().apply {
                put("match_key", "n:LAKESIDE STARS SCHOOL")
                put("category_key", "education")
                put("label", "Lakeside Stars School")
                put("created_at", 1)
            })
            db.insertOrThrow("budgets", null, ContentValues().apply {
                put("category_key", "*")
                put("currency", "RWF")
                put("limit_minor", 400_000)
                put("created_at", 0)
            })
        }

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*AppDatabase.MIGRATIONS).build()
        try {
            val payments = room.plannedPayments().all()
            assertEquals(listOf("School fees", "Loan"), payments.map { it.name })
            assertEquals(listOf(450_000L, 350_000L), payments.map { it.amountMinor })
            assertEquals(listOf(true, false), payments.map { it.monthly })
            assertEquals(listOf(1_766_200_000_000L, 1_766_200_000_000L), payments.map { it.createdAt })
            // Nothing was said about a category yet, so that is asked.
            assertEquals(listOf(null, null), payments.map { it.categoryKey })
            assertEquals(listOf(1L, 0L, null), room.transactions().everything().sortedBy { it.dedupKey }.map { it.plannedPaymentId })
            assertEquals("education", room.categoryRules().all().single().categoryKey)
            assertEquals(400_000L, room.budgets().all().single().limitMinor)
            // The new column takes a category, and "none" as well.
            room.plannedPayments().update(payments[0].copy(categoryKey = "education"))
            room.plannedPayments().update(payments[1].copy(categoryKey = ""))
            assertEquals(listOf("education", ""), room.plannedPayments().all().map { it.categoryKey })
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
