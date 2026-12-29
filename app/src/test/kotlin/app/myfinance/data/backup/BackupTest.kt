package app.myfinance.data.backup

import android.app.Application
import androidx.room.Room
import app.myfinance.data.db.AppDatabase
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
import app.myfinance.insights.PlannedPayments
import app.myfinance.parser.Direction
import app.myfinance.parser.ImBankKeys
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.pay.Network
import app.myfinance.pay.PayeeKind
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Backups lock with a password, hold everything, and restore without losing what the phone has. Data is made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BackupTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val databases = mutableListOf<AppDatabase>()

    private fun newDb(): AppDatabase =
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build().also { databases += it }

    @After
    fun close() = databases.forEach { it.close() }

    private val password = "correct horse battery".toCharArray()

    // --- The lock -------------------------------------------------------------------------------

    @Test
    fun `a sealed backup opens with its password and not with another`() {
        val plain = "made-up backup contents".toByteArray()
        val sealed = BackupCipher.seal(plain, password.copyOf(), iterations = 1_000)
        assertTrue(BackupCipher.looksLikeBackup(sealed))
        assertFalse(sealed.toString(Charsets.ISO_8859_1).contains("made-up"))
        assertArrayEquals(plain, BackupCipher.open(sealed, password.copyOf()))
        assertThrows(WrongPasswordException::class.java) { BackupCipher.open(sealed, "wrong password".toCharArray()) }
    }

    @Test
    fun `the default strength works and two backups of the same data differ`() {
        val plain = ByteArray(1_000) { it.toByte() }
        val a = BackupCipher.seal(plain, password.copyOf())
        val b = BackupCipher.seal(plain, password.copyOf())
        assertFalse(a.contentEquals(b))
        assertArrayEquals(plain, BackupCipher.open(a, password.copyOf()))
    }

    @Test
    fun `a changed byte anywhere, header included, is refused`() {
        val sealed = BackupCipher.seal("contents".toByteArray(), password.copyOf(), iterations = 1_000)
        for (i in listOf(12, 30, sealed.size - 1)) {
            val changed = sealed.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows(WrongPasswordException::class.java) { BackupCipher.open(changed, password.copyOf()) }
        }
    }

    @Test
    fun `other files are not taken for a backup`() {
        assertThrows(NotABackupException::class.java) { BackupCipher.open("Date,Time,Amount\n".toByteArray(), password) }
        assertThrows(NotABackupException::class.java) { BackupCipher.open(ByteArray(0), password) }
        val sealed = BackupCipher.seal("contents".toByteArray(), password.copyOf(), iterations = 1_000)
        assertThrows(NotABackupException::class.java) { BackupCipher.open(sealed.copyOf(20), password) }
    }

    // --- The contents ---------------------------------------------------------------------------

    @Test
    fun `everything comes back exactly as it was saved`() {
        val data = sample()
        val back = BackupJson.decode(BackupJson.encode(data))
        assertEquals(data, back)
        // Through the lock too.
        val sealed = BackupCipher.seal(BackupJson.encode(data), password.copyOf(), iterations = 1_000)
        assertEquals(data, BackupJson.decode(BackupCipher.open(sealed, password.copyOf())))
    }

    @Test
    fun `a backup from a newer app is refused, and an unknown kind of account is skipped`() {
        val json = JSONObject(BackupJson.encode(sample()).gunzip())
        assertThrows(NewerBackupException::class.java) { BackupJson.decode(json.put("version", 99).toString().gzip()) }

        json.put("version", 1)
        json.getJSONArray("wallets").put(JSONObject().put("id", 9).put("type", "SOME_FUTURE_WALLET").put("currency", "XYZ").put("display_name", "Future"))
        val read = BackupJson.decode(json.toString().gzip())
        assertEquals(sample().wallets, read.wallets)
        assertThrows(NotABackupException::class.java) { BackupJson.decode("{\"format\":\"something else\"}".gzip()) }
        assertThrows(NotABackupException::class.java) { BackupJson.decode("not gzip".toByteArray()) }
    }

    // --- Restoring ------------------------------------------------------------------------------

    @Test
    fun `a new phone gets everything back, matched to its own accounts`() = runBlocking {
        val old = newDb()
        fill(old)
        val data = BackupRepository.collectFrom(old, BackupSettings(ownerName = "Sample Owner"), nowMs = 1_766_400_000_000)

        // The new phone set up its accounts in another order, so their ids differ.
        val phone = newDb()
        val binanceId = phone.wallets().insert(WalletEntity(type = Wallet.BINANCE, currency = "USDT", displayName = "Binance"))
        val momoId = phone.wallets().insert(WalletEntity(type = Wallet.MOMO, currency = "RWF", displayName = "MoMo"))

        val result = BackupRepository.restoreInto(phone, data)
        // Four come back; the one you had removed stays removed and isn't counted.
        assertEquals(RestoreResult(added = 3, updated = 0), result)
        assertEquals(4, phone.transactions().everything().size)

        val txs = phone.transactions().everything().associateBy { it.dedupKey }
        assertEquals(momoId, txs.getValue("momo:1").walletId)
        assertEquals(binanceId, txs.getValue("binance:manual:1").walletId)
        assertEquals("groceries", txs.getValue("momo:1").categoryKey)
        assertEquals("For the party", txs.getValue("momo:2").note)
        assertEquals("Sample Friend", txs.getValue("momo:2").loanWith)
        assertEquals(TxStatus.VOID, txs.getValue("momo:3").status)
        assertEquals(old.categoryRules().all().toSet(), phone.categoryRules().all().toSet())
        assertEquals(old.budgets().all(), phone.budgets().all())
        assertEquals(1, phone.loanSettlements().all().size)
        assertEquals(1, phone.reviewItems().all().size)
        // The I&M account came back too, hidden as it was.
        assertFalse(phone.wallets().find(Wallet.IM_BANK, "RWF")!!.enabled)
    }

    @Test
    fun `payments to make come back, and each transaction still pays the right one`() = runBlocking {
        val old = newDb()
        fill(old)
        val fees = old.plannedPayments().insert(
            PlannedPaymentEntity(name = "School fees", amountMinor = 450_000, currency = "RWF", monthly = false, createdAt = 10, utcOffsetSeconds = 7_200, categoryKey = "education"),
        )
        // One that you said no category pays, and one that was never asked about.
        old.plannedPayments().insert(PlannedPaymentEntity(name = "Loan", amountMinor = 350_000, currency = "RWF", monthly = true, createdAt = 11, utcOffsetSeconds = 7_200, categoryKey = ""))
        old.plannedPayments().insert(PlannedPaymentEntity(name = "Insurance", amountMinor = 30_000, currency = "RWF", monthly = true, createdAt = 12, utcOffsetSeconds = 7_200))
        val byKey = old.transactions().everything().associateBy { it.dedupKey }
        old.transactions().setPlannedPayment(byKey.getValue("momo:2").id, fees)
        old.transactions().setPlannedPayment(byKey.getValue("momo:1").id, PlannedPayments.NONE)
        val data = BackupRepository.collectFrom(old, BackupSettings(), nowMs = 0)
        assertEquals(data, BackupJson.decode(BackupJson.encode(data)))

        // The new phone already has a payment of its own, so the ids differ.
        val phone = newDb()
        phone.plannedPayments().insert(PlannedPaymentEntity(name = "Rent", amountMinor = 200_000, currency = "RWF", monthly = true, createdAt = 5, utcOffsetSeconds = 7_200))
        BackupRepository.restoreInto(phone, data)
        val payments = phone.plannedPayments().all()
        assertEquals(listOf("Rent", "School fees", "Loan", "Insurance"), payments.map { it.name })
        // The category each is paid by comes back as it was said, or not said.
        assertEquals(listOf(null, "education", "", null), payments.map { it.categoryKey })
        val txs = phone.transactions().everything().associateBy { it.dedupKey }
        assertEquals(payments[1].id, txs.getValue("momo:2").plannedPaymentId)
        assertEquals(PlannedPayments.NONE, txs.getValue("momo:1").plannedPaymentId)
        assertNull(txs.getValue("momo:3").plannedPaymentId)

        // Again: the payment isn't added twice, and what you said about its category on this phone since stays.
        phone.plannedPayments().update(payments[1].copy(categoryKey = ""))
        BackupRepository.restoreInto(phone, data)
        assertEquals(4, phone.plannedPayments().all().size)
        assertEquals("", phone.plannedPayments().all()[1].categoryKey)
        // Where this phone says nothing about it, the backup's answer comes in.
        phone.plannedPayments().update(payments[1].copy(categoryKey = null))
        BackupRepository.restoreInto(phone, data)
        assertEquals(listOf(null, "education", "", null), phone.plannedPayments().all().map { it.categoryKey })
    }

    @Test
    fun `a backup from before payments could name a category opens, and nothing is said about one`() {
        val json = JSONObject(BackupJson.encode(sample()).gunzip())
        val payment = json.getJSONArray("planned_payments").getJSONObject(0)
        assertEquals("education", payment.getString("category_key"))
        payment.remove("category_key")
        assertNull(BackupJson.decode(json.toString().gzip()).plannedPayments.single().categoryKey)
    }

    @Test
    fun `a USDT buy comes back linked to its payment, and balance checks come back once`() = runBlocking {
        val old = newDb()
        val oldMomo = old.wallets().insert(WalletEntity(type = Wallet.MOMO, currency = "RWF", displayName = "MoMo"))
        val oldBinance = old.wallets().insert(WalletEntity(type = Wallet.BINANCE, currency = "USDT", displayName = "Binance"))
        val payment = old.transactions().insert(tx(oldMomo, "momo:p2p", 87_600, template = Template.MOMO_P2P_SENT))
        val usdt = old.transactions().insert(
            tx(oldBinance, "binance:manual:7", 60_000_000, template = null, source = SourceChannel.MANUAL, currency = "USDT", direction = Direction.CREDIT),
        )
        old.transactions().setConversion(payment, usdt)
        old.transactions().setConversion(usdt, payment)
        old.balanceChecks().insert(BalanceCheckEntity(wallet = Wallet.BINANCE, currency = "USDT", balanceMinor = 301_420_000, checkedAt = 1_766_088_600_000, utcOffsetSeconds = 7_200, createdAt = 1))
        val data = BackupRepository.collectFrom(old, BackupSettings(usdtRate = "1460", usdtRateAtMs = 5), nowMs = 0)
        assertEquals(data, BackupJson.decode(BackupJson.encode(data)))

        // The new phone has other transactions first, so every id differs.
        val phone = newDb()
        val momo = phone.wallets().insert(WalletEntity(type = Wallet.MOMO, currency = "RWF", displayName = "MoMo"))
        repeat(3) { phone.transactions().insert(tx(momo, "momo:earlier:$it", 1_000 + it.toLong())) }
        BackupRepository.restoreInto(phone, data)
        val txs = phone.transactions().everything().associateBy { it.dedupKey }
        val paid = txs.getValue("momo:p2p")
        val bought = txs.getValue("binance:manual:7")
        assertEquals(bought.id, paid.conversionId)
        assertEquals(paid.id, bought.conversionId)
        assertNull(txs.getValue("momo:earlier:0").conversionId)
        assertEquals(1, phone.balanceChecks().all().size)

        // Again: still linked the same way, and the check isn't added twice.
        BackupRepository.restoreInto(phone, data)
        assertEquals(bought.id, phone.transactions().findByDedupKey("momo:p2p")!!.conversionId)
        assertEquals(1, phone.balanceChecks().all().size)
    }

    @Test
    fun `the people, shops and bills you pay come back, and keep what this phone already knows`() = runBlocking {
        val old = newDb()
        old.payees().insert(PayeeEntity(kind = PayeeKind.NUMBER, digits = "0780000001", name = "My sister", momoName = "ALINE UWASE", network = Network.AIRTEL, lastUsedAt = 50, createdAt = 1))
        old.payees().insert(PayeeEntity(kind = PayeeKind.SHOP, digits = "05234", momoName = "KAMALIZA TRADING 05234", lastUsedAt = 40, createdAt = 2))
        old.payees().insert(PayeeEntity(kind = PayeeKind.BANK, digits = "12345678002", name = "I&M Bank", createdAt = 3))
        old.payees().insert(PayeeEntity(kind = PayeeKind.METER, digits = "12345678901", name = "Home", lastUsedAt = 30, createdAt = 4))
        old.payees().insert(PayeeEntity(kind = PayeeKind.WATER, digits = "30001234", name = "Home", createdAt = 5))
        val momo = old.wallets().insert(WalletEntity(type = Wallet.MOMO, currency = "RWF", displayName = "MoMo"))
        old.transactions().insert(tx(momo, "momo:own", 50_000, template = Template.MOMO_BANK_TRANSFER).copy(kind = TxKind.INTERNAL_TRANSFER))
        val data = BackupRepository.collectFrom(old, BackupSettings(), nowMs = 0)
        assertEquals(data, BackupJson.decode(BackupJson.encode(data)))

        val phone = newDb()
        phone.payees().insert(PayeeEntity(kind = PayeeKind.SHOP, digits = "1", createdAt = 1))
        phone.payees().insert(PayeeEntity(kind = PayeeKind.NUMBER, digits = "0780000001", name = "Aline", lastUsedAt = 90, createdAt = 2))
        val here = phone.wallets().insert(WalletEntity(type = Wallet.MOMO, currency = "RWF", displayName = "MoMo"))
        phone.transactions().insert(tx(here, "momo:own", 50_000, template = Template.MOMO_BANK_TRANSFER))
        repeat(2) { BackupRepository.restoreInto(phone, data) }

        val payees = phone.payees().all().associateBy { it.digits }
        assertEquals(setOf("1", "0780000001", "05234", "12345678002", "12345678901", "30001234"), payees.keys)
        val meter = payees.getValue("12345678901")
        assertEquals(listOf(PayeeKind.METER, "Home", 30L), listOf(meter.kind, meter.name, meter.lastUsedAt))
        val aline = payees.getValue("0780000001")
        assertEquals(listOf("Aline", "ALINE UWASE", Network.AIRTEL, 90L), listOf(aline.name, aline.momoName, aline.network, aline.lastUsedAt))
        assertEquals("your own money moving", TxKind.INTERNAL_TRANSFER, phone.transactions().findByDedupKey("momo:own")!!.kind)
    }

    @Test
    fun `restoring twice changes nothing the second time`() = runBlocking {
        val old = newDb()
        fill(old)
        val data = BackupRepository.collectFrom(old, BackupSettings(), nowMs = 0)
        val phone = newDb()
        BackupRepository.restoreInto(phone, data)
        val before = phone.transactions().everything()
        assertEquals(RestoreResult(added = 0, updated = 0), BackupRepository.restoreInto(phone, data))
        assertEquals(before, phone.transactions().everything())
        assertEquals(1, phone.loanSettlements().all().size)
        assertEquals(1, phone.reviewItems().all().size)
    }

    @Test
    fun `what the phone already has keeps its newer messages and gets your sorting back`() = runBlocking {
        val old = newDb()
        fill(old)
        val data = BackupRepository.collectFrom(old, BackupSettings(), nowMs = 0)

        // The new phone read the same SMS again (no category, no note), and one newer one.
        val phone = newDb()
        val momo = phone.wallets().insert(WalletEntity(type = Wallet.MOMO, currency = "RWF", displayName = "MoMo"))
        phone.transactions().insert(tx(momo, "momo:1", 3_500))
        phone.transactions().insert(tx(momo, "momo:3", 1_000))
        phone.transactions().insert(tx(momo, "momo:4", 9_900, note = "Newer than the backup"))

        val result = BackupRepository.restoreInto(phone, data)
        assertEquals(RestoreResult(added = 2, updated = 2), result)
        val txs = phone.transactions().everything().associateBy { it.dedupKey }
        assertEquals("groceries", txs.getValue("momo:1").categoryKey)
        assertEquals(TxStatus.VOID, txs.getValue("momo:3").status)
        assertEquals("Newer than the backup", txs.getValue("momo:4").note)
        assertEquals(5, txs.size)
    }

    @Test
    fun `an I&M alert from an older app's backup is the one the phone already has`() = runBlocking {
        fun alert(walletId: Long, dedupKey: String, categoryKey: String? = null) =
            tx(walletId, dedupKey, 14_500, categoryKey = categoryKey, template = Template.IMBANK_EMAIL_ALERT, source = SourceChannel.EMAIL)
                .copy(externalId = "F1 2500")
        val old = newDb()
        old.transactions().insert(alert(old.wallets().insert(bank()), "IM_BANK:id:F12500", categoryKey = "groceries"))
        val data = BackupRepository.collectFrom(old, BackupSettings(), nowMs = 0)

        val phone = newDb()
        phone.transactions().insert(alert(phone.wallets().insert(bank()), ImBankKeys.of("F1 2500", "2026-12-21", Direction.DEBIT, 14_500.toBigDecimal())))
        assertEquals(RestoreResult(added = 0, updated = 1), BackupRepository.restoreInto(phone, data))
        assertEquals("groceries", phone.transactions().everything().single().categoryKey)

        // On a new phone it gets its new key, so that reading the alerts again doesn't add it a second time.
        val empty = newDb()
        BackupRepository.restoreInto(empty, data)
        assertEquals(phone.transactions().everything().single().dedupKey, empty.transactions().everything().single().dedupKey)
    }

    // --- Made-up data ---------------------------------------------------------------------------

    private fun bank() = WalletEntity(type = Wallet.IM_BANK, currency = "RWF", displayName = "I&M Bank")

    private suspend fun fill(db: AppDatabase) {
        val momo = db.wallets().insert(WalletEntity(type = Wallet.MOMO, currency = "RWF", displayName = "MoMo"))
        db.wallets().insert(WalletEntity(type = Wallet.IM_BANK, currency = "RWF", displayName = "I&M Bank", accountMasked = "****1234", enabled = false))
        val binance = db.wallets().insert(WalletEntity(type = Wallet.BINANCE, currency = "USDT", displayName = "Binance"))
        db.transactions().insert(tx(momo, "momo:1", 3_500, categoryKey = "groceries"))
        db.transactions().insert(tx(momo, "momo:2", 20_000, note = "For the party", loanWith = "Sample Friend", template = Template.MOMO_P2P_SENT))
        db.transactions().insert(tx(momo, "momo:3", 1_000, status = TxStatus.VOID))
        db.transactions().insert(
            tx(binance, "binance:manual:1", 12_500_000, template = null, source = SourceChannel.MANUAL, currency = "USDT", direction = Direction.CREDIT),
        )
        db.categoryRules().upsert(CategoryRuleEntity("n:SAMPLE SHOP", "groceries", "Sample Shop", 1))
        db.categoryRules().upsert(CategoryRuleEntity("p:SAMPLE FRIEND", "loans", "Sample Friend", 2))
        db.budgets().upsert(BudgetEntity(BudgetEntity.ALL, "RWF", 300_000, 3))
        db.loanSettlements().insert(LoanSettlementEntity(personKey = "n:SAMPLE FRIEND", personName = "Sample Friend", currency = "RWF", amountMinor = 5_000, settledAt = 4, utcOffsetSeconds = 7_200, createdAt = 4))
        db.reviewItems().insert(ReviewItemEntity(rawText = "An alert in a new layout", channel = SourceChannel.SMS, sender = "M-Money", receivedAt = 5, reason = "unknown layout", fingerprint = "abc"))
    }

    private fun tx(
        walletId: Long,
        dedupKey: String,
        amount: Long,
        categoryKey: String? = null,
        note: String? = null,
        loanWith: String? = null,
        status: TxStatus = TxStatus.ACTIVE,
        template: Template? = Template.MOMO_MERCHANT_PAYMENT,
        source: SourceChannel = SourceChannel.SMS,
        currency: String = "RWF",
        direction: Direction = Direction.DEBIT,
    ) = TransactionEntity(
        walletId = walletId,
        direction = direction,
        kind = if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.INCOME,
        amountMinor = amount,
        currency = currency,
        feeMinor = 0,
        balanceAfterMinor = 50_000,
        occurredAt = 1_766_300_000_000,
        utcOffsetSeconds = 7_200,
        counterparty = "SAMPLE SHOP",
        counterpartyPhone = null,
        counterpartyBank = null,
        counterpartyWallet = null,
        description = null,
        source = source,
        template = template,
        externalId = "ext-$dedupKey",
        dedupKey = dedupKey,
        linkedExternalId = null,
        valueDate = "2026-12-21",
        overdraftAvailableMinor = null,
        token = null,
        status = status,
        createdAt = 1_766_300_000_000,
        categoryKey = categoryKey,
        note = note,
        loanWith = loanWith,
    )

    private fun sample() = BackupData(
        createdAt = 1_766_400_000_000,
        appVersion = "0.3.3",
        wallets = listOf(
            WalletEntity(id = 1, type = Wallet.MOMO, currency = "RWF", displayName = "MoMo"),
            WalletEntity(id = 2, type = Wallet.IM_BANK, currency = "RWF", displayName = "I&M Bank", accountMasked = "****1234", enabled = false),
        ),
        transactions = listOf(
            tx(1, "momo:1", 3_500, categoryKey = "groceries", note = "Quote \" and comma, ok").copy(plannedPaymentId = 6),
            tx(2, "im:1", 120_000, status = TxStatus.VOID, template = Template.IMBANK_EMAIL_ALERT, source = SourceChannel.EMAIL)
                .copy(counterpartyWallet = Wallet.MOMO, counterpartyPhone = "07*****123", transferId = 7, token = "1234-5678"),
        ),
        rules = listOf(CategoryRuleEntity("n:SAMPLE SHOP", "groceries", "Sample Shop", 1)),
        budgets = listOf(BudgetEntity("transport", "RWF", 40_000, 2)),
        settlements = listOf(LoanSettlementEntity(id = 3, personKey = "n:SAMPLE FRIEND", personName = "Sample Friend", currency = "RWF", amountMinor = 5_000, settledAt = 4, utcOffsetSeconds = 7_200, createdAt = 4)),
        reviewItems = listOf(ReviewItemEntity(id = 5, rawText = "Some new layout", channel = SourceChannel.NOTIFICATION, sender = null, receivedAt = 6, reason = "unknown", fingerprint = "f")),
        settings = BackupSettings(
            ownerName = "Sample Owner", learnedNames = setOf("OWNER SAMPLE"), hideAmounts = true, appearance = "DARK", fareGuess = false,
            fareMinMinor = 600, fareMaxMinor = 2_500, salaryMinor = 850_000, savePercent = 15, growthPercent = 3,
            usdtRate = "1459.85", usdtRateAtMs = 1_766_350_000_000,
        ),
        plannedPayments = listOf(
            PlannedPaymentEntity(id = 6, name = "School fees", amountMinor = 450_000, currency = "RWF", monthly = false, createdAt = 7, utcOffsetSeconds = 7_200, categoryKey = "education"),
        ),
        balanceChecks = listOf(
            BalanceCheckEntity(id = 8, wallet = Wallet.BINANCE, currency = "USDT", balanceMinor = 301_420_000, checkedAt = 1_766_088_600_000, utcOffsetSeconds = 7_200, createdAt = 9),
        ),
    )

    private fun ByteArray.gunzip(): String = java.util.zip.GZIPInputStream(inputStream()).readBytes().toString(Charsets.UTF_8)

    private fun String.gzip(): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(toByteArray()) } }.toByteArray()

    @Test
    fun `the settings a backup carries leave out the PIN and passwords`() {
        val json = JSONObject(BackupJson.encode(sample()).gunzip())
        val settings = json.getJSONObject("settings")
        assertEquals(
            setOf(
                "owner_name", "learned_names", "budget_alerts", "ask_what_for", "hide_amounts", "appearance", "fare_guess", "fare_min_minor",
                "fare_max_minor", "salary_minor", "save_percent", "growth_percent", "usdt_rate", "usdt_rate_at_ms",
            ),
            settings.keys().asSequence().toSet(),
        )
        assertNull(json.optJSONObject("secrets"))
    }
}
