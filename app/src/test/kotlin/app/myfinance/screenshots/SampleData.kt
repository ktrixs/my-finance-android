package app.myfinance.screenshots

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceLink
import app.myfinance.data.BinanceSettings
import app.myfinance.data.BinanceState
import app.myfinance.data.BinanceStateBuilder
import app.myfinance.data.CardEmailsState
import app.myfinance.data.Ledger
import app.myfinance.data.Money
import app.myfinance.data.WalletSummary
import app.myfinance.data.db.BalanceCheckEntity
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.db.PlannedPaymentEntity
import app.myfinance.data.db.ReviewItemEntity
import app.myfinance.data.db.StartedPaymentEntity
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletEntity
import app.myfinance.data.settings.SyncedBalance
import app.myfinance.example.ExampleMonths
import app.myfinance.insights.Budget
import app.myfinance.insights.CategorizerSettings
import app.myfinance.insights.RateSource
import app.myfinance.insights.UsdtRate
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.SavedPayee
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.HomeUiState
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.pay.PayData
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.random.Random

/**
 * Half a year of made-up money for the screenshots: every name, phone and amount here is invented.
 * The shape follows real use (MoMo for daily spending, salary into the bank, money moved to MoMo).
 */
object SampleData {
    val today: LocalDate = LocalDate.of(2026, 12, 21)
    val offset: ZoneOffset = ZoneOffset.ofHours(2)

    val wallets = listOf(
        WalletEntity(1, Wallet.MOMO, "RWF", "MoMo"),
        WalletEntity(2, Wallet.MOMO_ADVANCE, "RWF", "MoMo overdraft"),
        WalletEntity(3, Wallet.IM_BANK, "RWF", "I&M Bank"),
        WalletEntity(4, Wallet.BINANCE, "USDT", "Binance"),
    )

    val rules = listOf(
        CategoryRuleEntity("n:ERIC HABIMANA", "home_rent", "Eric Habimana", 0),
        // Someone the owner often lends to: everything to and from her is a loan, however it's spelled.
        CategoryRuleEntity("p:SANDRINE UWERA", "loans", "Sandrine Uwera", 0),
    )

    /** The owner's name as typed at setup; the bank's greeting writes it surname-first. */
    val settings = CategorizerSettings(ownerNames = listOf("Sample Owner", "OWNER SAMPLE"))

    /** Moto riders paid by MoMo transfer: one-off people the owner never hears from again. */
    private val riders = listOf(
        "JEAN BOSCO NIYONZIMA", "EMMANUEL HAKIZIMANA", "CLAUDE MUNYANEZA", "OLIVIER NSENGIYUMVA",
        "INNOCENT TUYISENGE", "THEONESTE BIZIMANA", "FIDELE NDAYISABA", "JEAN PAUL HABIYAREMYE",
    )

    val budgets = listOf(
        Budget(null, 1_100_000),
        Budget("groceries", 120_000),
        Budget("eating_out", 35_000),
        Budget("transport", 45_000),
    )

    private class Builder {
        private var nextId = 1L
        private val random = Random(7)
        var momo = 64_000L
        var bank = 1_180_000L
        val list = mutableListOf<TransactionEntity>()

        fun rnd(from: Int, to: Int) = random.nextInt(from, to + 1)

        fun round(value: Int, step: Int) = value / step * step

        fun at(day: LocalDate, hour: Int = rnd(7, 21), minute: Int = rnd(0, 59)) = LocalDateTime.of(day, LocalTime.of(hour, minute))

        fun add(
            wallet: Long,
            direction: Direction,
            kind: TxKind,
            amount: Long,
            at: LocalDateTime,
            template: Template?,
            counterparty: String? = null,
            description: String? = null,
            fee: Long = 0,
            source: SourceChannel = SourceChannel.NOTIFICATION,
            currency: String = "RWF",
            overdraftAvailable: Long? = null,
            note: String? = null,
            categoryKey: String? = null,
            loanWith: String? = null,
            counterpartyBank: String? = null,
            token: String? = null,
        ) {
            val delta = if (direction == Direction.CREDIT) amount else -(amount + fee)
            val balance = when (wallet) {
                1L -> {
                    momo += delta
                    momo
                }
                3L -> {
                    bank += delta
                    bank
                }
                else -> null
            }
            val id = nextId++
            list += TransactionEntity(
                id = id,
                walletId = wallet,
                direction = direction,
                kind = kind,
                amountMinor = amount,
                currency = currency,
                feeMinor = fee,
                balanceAfterMinor = balance,
                occurredAt = at.toInstant(offset).toEpochMilli(),
                utcOffsetSeconds = offset.totalSeconds,
                counterparty = counterparty,
                counterpartyPhone = null,
                counterpartyBank = counterpartyBank,
                counterpartyWallet = null,
                description = description,
                source = source,
                template = template,
                externalId = "S$id",
                dedupKey = "sample:$id",
                linkedExternalId = null,
                valueDate = null,
                overdraftAvailableMinor = overdraftAvailable,
                token = token,
                createdAt = 0,
                note = note,
                categoryKey = categoryKey,
                loanWith = loanWith,
            )
        }

        fun pay(day: LocalDate, merchant: String, amount: Long, template: Template = Template.MOMO_MERCHANT_PAYMENT) =
            add(1, Direction.DEBIT, TxKind.EXPENSE, amount, at(day), template, counterparty = merchant)

        /** Electricity: MoMo's message brings the token, and the app adds the meter it was bought for once it is paid from there. */
        fun power(day: LocalDate, amount: Long) {
            val units = "Electricity units: ${amount / 256}.${amount / 26 % 10}kwH"
            val meter = if (day.monthValue == 12) ", meter ${if (day.dayOfMonth == 8) "12345678902" else "12345678901"}" else ""
            val token = List(4) { "%05d".format((day.toEpochDay() * 7_919 * (it + 3)) % 100_000) }.joinToString("-")
            add(1, Direction.DEBIT, TxKind.EXPENSE, amount, at(day), Template.MOMO_BILL_PAYMENT, counterparty = "MTN Cash Power", description = units + meter, token = token)
        }

        fun send(day: LocalDate, person: String, amount: Long) =
            add(1, Direction.DEBIT, TxKind.EXPENSE, amount, at(day), Template.MOMO_P2P_SENT, counterparty = person, fee = if (amount > 1000) 100 else 0)
    }

    /** Newest first, as the database returns them. */
    val transactions: List<TransactionEntity> by lazy {
        val b = Builder()
        var day = LocalDate.of(2026, 7, 1)
        while (!day.isAfter(today)) {
            val d = day.dayOfMonth
            // Salary into the bank, and money moved to MoMo twice a month.
            if (d == 20) {
                b.add(3, Direction.CREDIT, TxKind.INCOME, 865_000, b.at(day, 9, 12), Template.IMBANK_EMAIL_ALERT, counterparty = "BRIGHTWAVE LTD", description = "17 261220 December 2026 Pay/BRIGHTWAVE LTD", source = SourceChannel.EMAIL)
            }
            if (d == 1 || d == 15) {
                val amount = if (d == 1) 450_000L else 300_000L
                val time = b.at(day, 8, 5)
                // Saved before the app knew the owner's name: read as own transfers when the ledger is built.
                val known = day.monthValue >= 9
                b.add(3, Direction.DEBIT, if (known) TxKind.INTERNAL_TRANSFER else TxKind.EXPENSE, amount, time, Template.IMBANK_EMAIL_ALERT, counterparty = "SAMPLE OWNER", description = "MB EKASH TO SAMPLE OWNER", fee = 20, source = SourceChannel.EMAIL)
                b.add(1, Direction.CREDIT, if (known) TxKind.INTERNAL_TRANSFER else TxKind.INCOME, amount, time.plusMinutes(1), Template.MOMO_RECEIVED_WITH_SENDER_INFO, counterparty = "SAMPLE OWNER", description = "Sender:SAMPLE OWNER,AcctId:XXXXXXXX002,FSP:IM Bank", counterpartyBank = "IMBANK")
            }
            // Rent, by MoMo to the landlord (a rule files it under Rent & home).
            if (d == 2) b.send(day, "ERIC HABIMANA", 250_000)
            // Monthly bills.
            if (d == 3) b.pay(day, "Urban Fit Gym", 30_000)
            if (d == 5) b.pay(day, "Canalplus", 20_000, Template.MOMO_BILL_PAYMENT)
            if (d == 8 || d == 22) b.power(day, b.round(b.rnd(9_000, 14_000), 500).toLong())
            if (day.dayOfWeek.value == 1) b.pay(day, "Airtime", listOf(2_000L, 3_000L, 5_000L)[b.rnd(0, 2)], Template.MOMO_BILL_PAYMENT)
            // Groceries twice a week, more in December.
            if (day.dayOfWeek.value == 3 || day.dayOfWeek.value == 6) {
                val base = if (day.monthValue == 12) 17_000 else 12_500
                b.pay(day, if (day.dayOfWeek.value == 6) "Hillview Market" else "Fresh Corner", b.round(b.rnd(base - 5_000, base + 9_000), 100).toLong())
            }
            // Getting around, most weekdays: a moto paid by MoMo transfer to the rider, or by MoMoPay.
            if (day.dayOfWeek.value <= 5 && b.rnd(0, 9) < 7) {
                val fare = b.round(b.rnd(600, 2_600), 100).toLong()
                if (b.rnd(0, 2) > 0) b.send(day, riders[b.rnd(0, riders.size - 1)], fare) else b.pay(day, "Swift Moto", fare)
            }
            if (b.rnd(0, 29) == 0) b.pay(day, "City Cab Co", b.round(b.rnd(4_000, 9_000), 500).toLong())
            // Eating out, more often in December.
            val cafeOdds = if (day.monthValue == 12) 4 else 7
            if (b.rnd(0, cafeOdds) == 0) b.pay(day, "Blue Lake Cafe", b.round(b.rnd(3_500, 7_500), 500).toLong())
            if (b.rnd(0, 13) == 0) b.pay(day, "Kivu Grill", b.round(b.rnd(8_000, 16_000), 500).toLong())
            // Now and then.
            if (b.rnd(0, 24) == 0) b.pay(day, "Sunrise Pharmacy", b.round(b.rnd(3_000, 14_000), 500).toLong())
            if (b.rnd(0, 34) == 0) b.pay(day, "Nova Shoes Store", b.round(b.rnd(18_000, 45_000), 1_000).toLong())
            if (b.rnd(0, 11) == 0) b.send(day, listOf("ALINE UWASE", "PATRICK NSHUTI", "GRACE INGABIRE")[b.rnd(0, 2)], b.round(b.rnd(5_000, 20_000), 1_000).toLong())
            if (d == 18) {
                val cashLoan = day.monthValue == 11
                b.add(
                    1, Direction.DEBIT, TxKind.EXPENSE, 40_000, b.at(day, 17, 40), Template.MOMO_CASH_OUT, counterparty = "JEAN KALISA", fee = 700,
                    categoryKey = if (cashLoan) "loans" else null, loanWith = if (cashLoan) "David Manzi" else null,
                )
            }
            if (d == 12 && day.monthValue % 2 == 0) {
                b.add(1, Direction.CREDIT, TxKind.INCOME, 25_000, b.at(day), Template.MOMO_RECEIVED, counterparty = "PATRICK NSHUTI")
            }
            // Payees the app can't place, for "Sort your spending".
            if (day.monthValue >= 11 && (d == 9 || d == 19)) b.pay(day, "Kamaliza Trading", b.round(b.rnd(6_000, 15_000), 500).toLong())
            if (day.monthValue == 12 && (d == 6 || d == 16)) b.pay(day, "Inzozi Ltd", b.round(b.rnd(9_000, 22_000), 500).toLong())
            // The overdraft, once, in December, paid back by the next money in (limit 25,000): 3.25% for using it
            // and 0.75% for the night, which only shows in what is taken back.
            if (day == LocalDate.of(2026, 12, 14)) {
                b.add(2, Direction.DEBIT, TxKind.INTERNAL_TRANSFER, 8_600, b.at(day, 19, 2), Template.MOMO_ADVANCE_USED, fee = 279, overdraftAvailable = 16_400)
            }
            if (day == LocalDate.of(2026, 12, 15)) {
                b.add(2, Direction.CREDIT, TxKind.INTERNAL_TRANSFER, 8_943, b.at(day, 8, 6), Template.MOMO_ADVANCE_REPAID)
            }
            // Loans: one paid back in September, one handed over in cash, one still open each way.
            if (day == LocalDate.of(2026, 8, 22)) {
                b.add(1, Direction.DEBIT, TxKind.EXPENSE, 15_000, b.at(day, 18, 10), Template.MOMO_P2P_SENT, counterparty = "ALINE UWASE", fee = 100, categoryKey = "loans")
            }
            if (day == LocalDate.of(2026, 9, 6)) {
                b.add(1, Direction.CREDIT, TxKind.INCOME, 15_000, b.at(day, 12, 40), Template.MOMO_RECEIVED, counterparty = "ALINE UWASE")
            }
            if (day == LocalDate.of(2026, 11, 25)) {
                b.add(1, Direction.CREDIT, TxKind.INCOME, 30_000, b.at(day, 9, 15), Template.MOMO_RECEIVED, counterparty = "GRACE INGABIRE", categoryKey = "loans")
            }
            if (day == LocalDate.of(2026, 12, 3)) {
                b.add(1, Direction.DEBIT, TxKind.EXPENSE, 40_000, b.at(day, 20, 5), Template.MOMO_P2P_SENT, counterparty = "PATRICK NSHUTI", fee = 100, categoryKey = "loans")
            }
            if (day == LocalDate.of(2026, 12, 10)) {
                b.add(1, Direction.DEBIT, TxKind.EXPENSE, 10_000, b.at(day, 13, 30), Template.MOMO_P2P_SENT, counterparty = "GRACE INGABIRE", fee = 100)
            }
            // Someone the owner often lends to, spelled three ways by MoMo and I&M.
            if (day == LocalDate.of(2026, 10, 5)) b.send(day, "SANDRINE UWERA", 20_000)
            if (day == LocalDate.of(2026, 10, 28)) {
                b.add(1, Direction.CREDIT, TxKind.INCOME, 20_000, b.at(day, 18, 20), Template.MOMO_RECEIVED, counterparty = "Uwera S.")
            }
            if (day == LocalDate.of(2026, 11, 30)) b.send(day, "SANDRINE UWERA", 15_000)
            if (day == LocalDate.of(2026, 12, 12)) {
                b.add(1, Direction.CREDIT, TxKind.INCOME, 5_000, b.at(day, 19, 45), Template.MOMO_RECEIVED, counterparty = "SANDRINE UWERA")
            }
            if (day == LocalDate.of(2026, 12, 19)) {
                b.add(3, Direction.DEBIT, TxKind.EXPENSE, 10_000, b.at(day, 10, 15), Template.IMBANK_EMAIL_ALERT, counterparty = "UWERA SANDRINE", description = "MB EKASH TO UWERA SANDRINE PAY", source = SourceChannel.EMAIL)
            }
            // Binance, typed in by hand.
            if (d == 10) {
                b.add(4, Direction.CREDIT, TxKind.INTERNAL_TRANSFER, 60_000_000, b.at(day, 20, 0), null, description = "Bought USDT", source = SourceChannel.MANUAL, currency = "USDT")
            }
            if (d == 11) {
                b.add(4, Direction.DEBIT, TxKind.EXPENSE, 9_990_000, b.at(day, 21, 0), null, description = "Spotify family", source = SourceChannel.MANUAL, currency = "USDT")
            }
            day = day.plusDays(1)
        }
        b.list.sortedWith(compareByDescending<TransactionEntity> { it.occurredAt }.thenByDescending { it.id })
    }

    val ledger: Ledger by lazy { AnalyticsRepository.build(transactions, wallets, rules, settings = settings) }

    /** Payments to make, added on 1 December: this term's school fees, and a loan paid back monthly. */
    /** Messages in words the app doesn't know: two from MoMo and one from MoKash. All of it is made up. */
    val unread: List<ReviewItemEntity> by lazy {
        fun item(id: Long, sender: String, text: String, at: LocalDateTime) =
            ReviewItemEntity(id, text, SourceChannel.SMS, sender, at.toInstant(offset).toEpochMilli(), "No known layout", "sample:$id")
        listOf(
            item(3, "M-Money", "Hello Sample, you have sent out 12,500 RWF to CLAUDINE UWASE (250788000123) on 2026-12-20 18:42:10. Fee: 100 RWF. Balance: 84,210 RWF.", LocalDateTime.of(2026, 12, 20, 18, 42)),
            item(2, "M-Money", "Payment ya 3,200 RWF kuri HILLVIEW MARKET yagenze neza. Asigaye: 96,810 RWF.", LocalDateTime.of(2026, 12, 18, 9, 5)),
            item(1, "MoKash", "Dear customer, 20,000 RWF was moved from your MoKash pocket to MoMo. New pocket balance 41,300 RWF.", LocalDateTime.of(2026, 12, 15, 20, 31)),
        )
    }

    val plannedPayments: List<PlannedPaymentEntity> by lazy {
        val added = LocalDateTime.of(2026, 12, 1, 9, 0).toInstant(offset).toEpochMilli()
        listOf(
            PlannedPaymentEntity(1, "School fees", 450_000, "RWF", monthly = false, createdAt = added, utcOffsetSeconds = offset.totalSeconds),
            PlannedPaymentEntity(2, "Loan", 350_000, "RWF", monthly = true, createdAt = added, utcOffsetSeconds = offset.totalSeconds),
        )
    }

    /** The school fees, paid from I&M on 4 December: the app links it to the plan by its amount. */
    val schoolFees = TransactionEntity(
        id = 100_000,
        walletId = 3,
        direction = Direction.DEBIT,
        kind = TxKind.EXPENSE,
        amountMinor = 450_000,
        currency = "RWF",
        feeMinor = 0,
        balanceAfterMinor = null,
        occurredAt = LocalDateTime.of(2026, 12, 4, 10, 15).toInstant(offset).toEpochMilli(),
        utcOffsetSeconds = offset.totalSeconds,
        counterparty = "LAKESIDE STARS SCHOOL",
        counterpartyPhone = null,
        counterpartyBank = null,
        counterpartyWallet = null,
        description = "TRF TO LAKESIDE STARS SCHOOL TERM 1",
        source = SourceChannel.EMAIL,
        template = Template.IMBANK_EMAIL_ALERT,
        externalId = "S100000",
        dedupKey = "sample:school-fees",
        linkedExternalId = null,
        valueDate = null,
        overdraftAvailableMinor = null,
        token = null,
        createdAt = 0,
    )

    /** Money taken out at an agent on 12 December to buy crypto, filed under Savings & crypto. */
    val savingsMove = schoolFees.copy(
        id = 100_001,
        walletId = 1,
        amountMinor = 60_000,
        occurredAt = LocalDateTime.of(2026, 12, 12, 18, 5).toInstant(offset).toEpochMilli(),
        counterparty = "CORNER AGENT 12",
        description = null,
        source = SourceChannel.SMS,
        template = Template.MOMO_CASH_OUT,
        externalId = "S100001",
        dedupKey = "sample:savings",
        categoryKey = "savings",
    )

    /** The same half year with payments to make, the school fees that paid one, and some saving. */
    val plannedLedger: Ledger by lazy {
        val all = (transactions + schoolFees + savingsMove).sortedWith(compareByDescending<TransactionEntity> { it.occurredAt }.thenByDescending { it.id })
        AnalyticsRepository.build(all, wallets, rules, settings = settings, planned = plannedPayments)
    }

    private fun todayRow(id: Long, walletId: Long, amount: Long, hour: Int, minute: Int, template: Template, name: String?, description: String? = null) =
        schoolFees.copy(
            id = id,
            walletId = walletId,
            amountMinor = amount,
            occurredAt = LocalDateTime.of(today, LocalTime.of(hour, minute)).toInstant(offset).toEpochMilli(),
            counterparty = name,
            description = description,
            source = if (walletId == 3L) SourceChannel.EMAIL else SourceChannel.SMS,
            template = template,
            externalId = "S$id",
            dedupKey = "sample:$id",
        )

    /** What a day like any other cost: 43,000 out, with 15,000 from a friend. */
    private val ordinaryDay = listOf(
        todayRow(200_001, 1, 1_500, 13, 24, Template.MOMO_P2P_SENT, "ERIC NDOLI"),
        todayRow(200_002, 1, 8_000, 14, 42, Template.MOMO_MERCHANT_PAYMENT, "KIVU NIGHT CLUB"),
        todayRow(200_003, 1, 15_000, 17, 28, Template.MOMO_RECEIVED, "ANGEL RUSARO").copy(direction = Direction.CREDIT, kind = TxKind.INCOME),
        todayRow(200_004, 3, 32_000, 17, 29, Template.IMBANK_EMAIL_ALERT, "SAMUEL GATETE", "MB EKASH TO SAMUEL GATETE PAY"),
        todayRow(200_005, 1, 1_500, 21, 5, Template.MOMO_MERCHANT_PAYMENT, "Swift Moto"),
    )

    /** 50,000 arriving on MoMo at 13:24 from the owner's own I&M account. */
    val arrivedOnMomo = todayRow(200_006, 1, 50_000, 13, 24, Template.MOMO_RECEIVED_WITH_SENDER_INFO, "SAMPLE OWNER", "Sender:SAMPLE OWNER,AcctId:XXXXXXXX002,FSP:IM Bank")
        .copy(direction = Direction.CREDIT, kind = TxKind.INTERNAL_TRANSFER, counterpartyBank = "IMBANK")

    /** The same 50,000 leaving I&M a minute earlier, to [name] and any words I&M put after it. */
    fun leftBank(name: String?, kind: TxKind = TxKind.EXPENSE) =
        todayRow(200_007, 3, 50_000, 13, 23, Template.IMBANK_EMAIL_ALERT, name, name?.let { "MB EKASH TO $it PFZ" }).copy(kind = kind)

    /** The half year up to yesterday, then [ordinaryDay] with [extra]. */
    fun ledgerWithToday(vararg extra: TransactionEntity): Ledger {
        val midnight = today.atStartOfDay().toInstant(offset).toEpochMilli()
        val all = (transactions.filter { it.occurredAt < midnight } + ordinaryDay + extra)
            .sortedWith(compareByDescending<TransactionEntity> { it.occurredAt }.thenByDescending { it.id })
        return AnalyticsRepository.build(all, wallets, rules, settings = settings, planned = plannedPayments)
    }

    /** A bet of [amount], or a payout when it is below 0. */
    private fun bet(id: Long, month: Int, day: Int, hour: Int, amount: Long, company: String = "KIVU BET Ltd") = schoolFees.copy(
        id = 400_000 + id,
        walletId = 1,
        direction = if (amount > 0) Direction.DEBIT else Direction.CREDIT,
        kind = if (amount > 0) TxKind.EXPENSE else TxKind.INCOME,
        amountMinor = abs(amount),
        occurredAt = LocalDateTime.of(2026, month, day, hour, 10).toInstant(offset).toEpochMilli(),
        counterparty = company,
        description = if (amount > 0) null else "Withdrawal",
        source = SourceChannel.SMS,
        template = if (amount > 0) Template.MOMO_REQUEST_TO_PAY else Template.MOMO_RECEIVED_WITH_SENDER_INFO,
        externalId = "S${400_000 + id}",
        dedupKey = "sample:${400_000 + id}",
    )

    /** Some betting: every month costs something, except November, which ends 43,000 ahead. */
    private val bets: List<TransactionEntity> by lazy {
        listOf(
            bet(1, 7, 4, 15, 4_000), bet(2, 7, 18, 16, 8_000),
            bet(3, 8, 8, 14, 12_000), bet(4, 8, 15, 14, 8_000), bet(5, 8, 16, 9, -5_000),
            bet(6, 9, 12, 17, 15_000),
            bet(7, 10, 3, 13, 20_000), bet(8, 10, 17, 13, 10_000, "LAKE CASINO Ltd"), bet(9, 10, 18, 10, -18_000),
            bet(10, 11, 7, 12, 15_000), bet(11, 11, 8, 11, -60_000), bet(12, 11, 21, 12, 10_000), bet(13, 11, 22, 8, -8_000),
            bet(14, 12, 5, 15, 14_000), bet(15, 12, 12, 15, 6_000, "LAKE CASINO Ltd"), bet(16, 12, 13, 9, -7_500, "LAKE CASINO Ltd"),
            bet(17, 12, 19, 14, 10_000), bet(18, 12, 19, 21, -2_000),
        )
    }

    /** The half year with it. */
    val bettingLedger: Ledger by lazy {
        val all = (transactions + bets).sortedWith(compareByDescending<TransactionEntity> { it.occurredAt }.thenByDescending { it.id })
        AnalyticsRepository.build(all, wallets, rules, settings = settings)
    }

    /** [amount] put on MTN's virtual card, or what came back from it when that is below 0. */
    private fun card(id: Long, month: Int, day: Int, amount: Long) = bet(1_000 + id, month, day, 10, amount, "MOBILE MONEY RWANDA Limited").copy(
        kind = if (amount > 0) TxKind.EXPENSE else TxKind.REFUND,
        description = if (amount > 0) null else "Card offload",
    )

    /**
     * Money that came back, in every way it does: from MTN's virtual card in the same month, the next one, whole, in part, and
     * once more than was ever put on it; from I&M, which cuts the name of who it was for short; from a shop; and from one that
     * the app knows no payment to.
     */
    val cameBack: List<TransactionEntity> by lazy {
        val lessons = schoolFees.copy(
            id = 420_001, amountMinor = 50_000, occurredAt = LocalDateTime.of(2026, 10, 12, 9, 30).toInstant(offset).toEpochMilli(),
            counterparty = "LAKESIDE DRIVING LESSONS", description = "MB EKASH TO LAKESIDE DRIVING LESSONS PAY", externalId = "S420001", dedupKey = "sample:420001",
        )
        val fan = schoolFees.copy(
            id = 420_003, walletId = 1, amountMinor = 32_000, occurredAt = LocalDateTime.of(2026, 11, 20, 12, 0).toInstant(offset).toEpochMilli(),
            counterparty = "KIVU BOOKS", description = null, source = SourceChannel.SMS, template = Template.MOMO_MERCHANT_PAYMENT, externalId = "S420003", dedupKey = "sample:420003",
        )
        listOf(
            card(0, 7, 2, -5_000),
            card(1, 7, 10, 90_000), card(2, 7, 14, 120_000), card(3, 7, 16, -120_000), card(4, 8, 9, -40_000),
            card(5, 10, 5, 60_000), card(6, 10, 6, -60_000), card(7, 10, 26, 200_000),
            card(8, 11, 3, 28_000), card(9, 11, 10, 8_000),
            lessons,
            lessons.copy(
                id = 420_002, direction = Direction.CREDIT, kind = TxKind.REFUND, occurredAt = lessons.occurredAt + 60_000,
                description = "REVERSED : MB EKASH TO LAKESIDE DRIVING LE", counterparty = "LAKESIDE DRIVING LE", externalId = "S420002", dedupKey = "sample:420002",
            ),
            fan,
            fan.copy(
                id = 420_004, direction = Direction.CREDIT, kind = TxKind.REFUND, amountMinor = 12_000, occurredAt = fan.occurredAt + 26 * 3_600_000L,
                template = Template.MOMO_RECEIVED, externalId = "S420004", dedupKey = "sample:420004",
            ),
            fan.copy(
                id = 420_005, direction = Direction.CREDIT, kind = TxKind.REFUND, amountMinor = 4_000, occurredAt = LocalDateTime.of(2026, 8, 20, 11, 0).toInstant(offset).toEpochMilli(),
                counterparty = "HILLTOP HOMES", template = Template.MOMO_RECEIVED, externalId = "S420005", dedupKey = "sample:420005",
            ),
        )
    }

    /** The half year with the money that [cameBack], and nothing else on top. */
    val backLedger: Ledger by lazy {
        AnalyticsRepository.build(newestFirst(transactions + cameBack), wallets, rules, settings = settings)
    }

    /** Tuition that is due every month beside the loan, added on 1 December. [paidBy] is the category you said pays it, if you did. */
    fun tuition(paidBy: String? = null): List<PlannedPaymentEntity> =
        plannedPayments.map { if (it.id == 1L) it.copy(name = "Tuition", amountMinor = 150_000, monthly = true, categoryKey = paidBy) else it }

    /** December's fees, paid to the school from I&M in two parts. Neither is the planned amount. */
    val feesInParts: List<TransactionEntity> by lazy {
        listOf(
            schoolFees.copy(id = 440_001, amountMinor = 90_000, externalId = "S440001", dedupKey = "sample:440001"),
            schoolFees.copy(
                id = 440_002, amountMinor = 45_000, occurredAt = inDecember(15, 9, 40).toInstant(offset).toEpochMilli(), externalId = "S440002", dedupKey = "sample:440002",
            ),
        )
    }

    /** What every payment to MTN's virtual card and everything back from it is known by. */
    const val CARD_KEY = "n:MOBILE MONEY RWANDA LIMITED"

    /**
     * The half year of someone who paid the school with MTN's virtual card until November and from the bank since: what
     * went on the card and came back from it ([cameBack]), and December's fees in parts. [cardWas] is your answer to
     * what the card paid for, and [tuitionIs] the category you said the payment to make is.
     */
    fun feesByCardLedger(cardWas: String? = null, tuitionIs: String? = null): Ledger {
        val told = listOfNotNull(cardWas?.let { CategoryRuleEntity(CARD_KEY, it, "Mobile Money Rwanda Limited", 5) })
        return AnalyticsRepository.build(newestFirst(transactions + cameBack + feesInParts), wallets, rules + told, settings = settings, planned = tuition(tuitionIs))
    }

    /** All of it at once: betting, what came back, Binance with its card, payments to make, loans and savings. */
    val everythingLedger: Ledger by lazy {
        val linked = transactions.map { if (it.id == decemberUsdt.id) it.copy(conversionId = usdtPayment.id) else it }
        val rate = UsdtRate(binanceSync.rate!!, RateSource.P2P, inDecember(19, 17, 45))
        val all = linked + bets + cameBack + schoolFees + savingsMove + usdtPayment + syncedBuy + besidesP2p
        AnalyticsRepository.build(newestFirst(all), wallets, rules, settings = settings, planned = plannedPayments, usdtRate = rate)
    }

    /** Two payments of one day, between which something left that no alert told of. */
    private val beforeAndAfter: List<TransactionEntity> by lazy {
        fun paid(id: Long, hour: Int, amount: Long, name: String) = schoolFees.copy(
            id = id, amountMinor = amount, occurredAt = inDecember(9, hour, 10).toInstant(offset).toEpochMilli(),
            counterparty = name, description = "MB EKASH TO $name PAY", externalId = "S$id", dedupKey = "sample:$id",
        )
        listOf(paid(430_001, 9, 30_000, "SAMUEL GATETE"), paid(430_002, 18, 6_500, "ANGEL RUSARO"))
    }

    /** What moved on I&M without an alert, to the hour. Only the balances of the alerts around it show it. */
    private val untold = listOf(
        LocalDateTime.of(2026, 10, 4, 9, 0) to 240_000L,
        LocalDateTime.of(2026, 11, 17, 10, 0) to -12_040L,
        LocalDateTime.of(2026, 12, 9, 14, 0) to -86_040L,
    )

    /** The half year with money that moved on I&M without an alert, and with the [counted] of it. */
    fun untoldLedger(vararg counted: TransactionEntity): Ledger {
        var holds = 1_180_000L
        val waiting = untold.toMutableList()
        val payments = (transactions + beforeAndAfter).sortedBy { it.occurredAt }.map { t ->
            if (t.walletId != 3L) return@map t
            while (waiting.isNotEmpty() && waiting.first().first.toInstant(offset).toEpochMilli() < t.occurredAt) holds += waiting.removeAt(0).second
            holds += if (t.direction == Direction.CREDIT) t.amountMinor else -(t.amountMinor + t.feeMinor)
            t.copy(balanceAfterMinor = holds)
        }
        return AnalyticsRepository.build(newestFirst(payments + counted), wallets, rules, settings = settings)
    }

    /** December's 86,040, as the app saves it once it is to be counted. */
    val countedByYou: TransactionEntity by lazy {
        schoolFees.copy(
            id = 430_003, amountMinor = 86_040, occurredAt = inDecember(9, 18, 10).toInstant(offset).toEpochMilli(),
            counterparty = null, description = null, source = SourceChannel.MANUAL, template = null, externalId = null, dedupKey = "sample:430003",
        )
    }

    private fun newestFirst(all: List<TransactionEntity>) = all.sortedWith(compareByDescending<TransactionEntity> { it.occurredAt }.thenByDescending { it.id })

    /** December's USDT, typed in on 10 December. */
    private val decemberUsdt: TransactionEntity by lazy {
        transactions.first {
            it.walletId == 4L && it.direction == Direction.CREDIT &&
                Instant.ofEpochMilli(it.occurredAt).atOffset(offset).toLocalDate() == LocalDate.of(2026, 12, 10)
        }
    }

    /** What paid for it: 87,600 RWF sent by MoMo to a Binance P2P seller just before. 1 USDT = 1,460 RWF. */
    val usdtPayment: TransactionEntity by lazy {
        schoolFees.copy(
            id = 100_002,
            walletId = 1,
            amountMinor = 87_600,
            feeMinor = 100,
            occurredAt = decemberUsdt.occurredAt - 10 * 60_000L,
            counterparty = "OLIVIA MUHIRE",
            description = null,
            source = SourceChannel.SMS,
            template = Template.MOMO_P2P_SENT,
            externalId = "S100002",
            dedupKey = "sample:usdt-buy",
            conversionId = decemberUsdt.id,
        )
    }

    /** A Binance card payment after the last balance check. */
    val binanceCardSpend: TransactionEntity by lazy {
        decemberUsdt.copy(
            id = 100_003,
            direction = Direction.DEBIT,
            kind = TxKind.EXPENSE,
            amountMinor = 12_500_000,
            occurredAt = LocalDateTime.of(2026, 12, 20, 13, 10).toInstant(offset).toEpochMilli(),
            description = "Sunset Books",
            externalId = "S100003",
            dedupKey = "sample:binance-card",
            categoryKey = "shopping",
        )
    }

    /** The half year with Binance filled in, December's buy linked to its MoMo payment and a card payment, and [more]. */
    private fun withBinance(more: List<TransactionEntity> = emptyList()): Ledger {
        val linked = transactions.map { if (it.id == decemberUsdt.id) it.copy(conversionId = usdtPayment.id) else it }
        val all = (linked + schoolFees + savingsMove + usdtPayment + binanceCardSpend + more)
            .sortedWith(compareByDescending<TransactionEntity> { it.occurredAt }.thenByDescending { it.id })
        return AnalyticsRepository.build(all, wallets, rules, settings = settings, planned = plannedPayments)
    }

    val binanceLedger: Ledger by lazy { withBinance() }

    /** The balance read in the Binance app on 18 December. */
    val binanceChecks = listOf(
        BalanceCheckEntity(
            id = 1,
            wallet = Wallet.BINANCE,
            currency = "USDT",
            balanceMinor = 301_420_000,
            checkedAt = LocalDateTime.of(2026, 12, 18, 21, 30).toInstant(offset).toEpochMilli(),
            utcOffsetSeconds = offset.totalSeconds,
            createdAt = 0,
        ),
    )

    val binanceState: BinanceState by lazy { BinanceStateBuilder.build(binanceLedger, binanceChecks, null, null, today, shown = true) }

    /** A P2P buy read from Binance on 19 December that no MoMo or I&M payment went with. */
    val syncedBuy: TransactionEntity by lazy {
        decemberUsdt.copy(
            id = 100_004,
            kind = TxKind.INTERNAL_TRANSFER,
            amountMinor = 25_000_000,
            occurredAt = LocalDateTime.of(2026, 12, 19, 17, 45).toInstant(offset).toEpochMilli(),
            counterparty = "CryptoKigali",
            description = "Paid 36,625 RWF, 1,465 RWF per USDT",
            source = SourceChannel.API,
            template = null,
            externalId = "22874120055501",
            dedupKey = "BINANCE:p2p:22874120055501",
            conversionId = null,
            categoryKey = null,
        )
    }

    /** The half year with Binance connected: the synced P2P buy joins the entries. */
    val syncedLedger: Ledger by lazy { withBinance(listOf(syncedBuy)) }

    /** Binance connected with a read-only key, last synced this morning at 10:32. */
    val binanceSync: BinanceSettings by lazy {
        BinanceSettings(
            rate = BigDecimal("1465"),
            rateAtMs = syncedBuy.occurredAt,
            rateFromP2p = true,
            link = BinanceLink(
                keyHint = "\u2026Q7x2",
                lastSyncAt = LocalDateTime.of(2026, 12, 21, 10, 32),
                error = null,
                wallets = linkedMapOf("Funding" to 280_120_000L, "Spot" to 8_800_000L, "Earn" to 7_480_000L),
                orders = 3,
                matched = 2,
            ),
            synced = listOf(
                SyncedBalance(LocalDateTime.of(2026, 12, 20, 20, 15).toInstant(offset).toEpochMilli(), 283_100_000),
                SyncedBalance(LocalDateTime.of(2026, 12, 21, 10, 32).toInstant(offset).toEpochMilli(), 296_400_000),
            ),
        )
    }

    val binanceSyncedState: BinanceState by lazy {
        BinanceStateBuilder.build(
            syncedLedger, binanceChecks, binanceSync.rate, binanceSync.rateAtMs, today, shown = true, settings = binanceSync, zone = offset,
        )
    }

    /** Something Binance told about December in one of its emails or to a sync, besides P2P. */
    private fun onBinance(
        id: Long,
        at: LocalDateTime,
        template: Template,
        usdt: String,
        with: String?,
        description: String? = null,
        direction: Direction = Direction.DEBIT,
        kind: TxKind = TxKind.EXPENSE,
        fee: String = "0",
    ) = syncedBuy.copy(
        id = id,
        direction = direction,
        kind = kind,
        amountMinor = Money.toMinor(BigDecimal(usdt), "USDT"),
        feeMinor = Money.toMinor(BigDecimal(fee), "USDT"),
        occurredAt = at.toInstant(offset).toEpochMilli(),
        counterparty = with,
        description = description,
        source = if (template == Template.BINANCE_CARD_PAYMENT) SourceChannel.EMAIL else SourceChannel.API,
        template = template,
        externalId = "S$id",
        dedupKey = "sample:$id",
    )

    private fun inDecember(day: Int, hour: Int, minute: Int) = LocalDateTime.of(2026, 12, day, hour, minute)

    /** The school fees, paid with the Binance card in euros: about what the plan sets aside for them. */
    val feesByCard: TransactionEntity by lazy {
        onBinance(300_001, inDecember(4, 11, 6), Template.BINANCE_CARD_PAYMENT, "310.315", "portal.lakeside.edu", "Card payment of 265.00 EUR")
    }

    /** Crypto that came from another wallet, which may have been bought. */
    val fromOtherWallet: TransactionEntity by lazy {
        onBinance(300_002, inDecember(6, 19, 20), Template.BINANCE_DEPOSIT, "50", null, "On BSC", Direction.CREDIT, TxKind.INTERNAL_TRANSFER)
    }

    /** What December looks like with the card, another wallet and Binance Pay. */
    private val besidesP2p: List<TransactionEntity> by lazy {
        listOf(
            feesByCard,
            fromOtherWallet,
            onBinance(300_003, inDecember(3, 8, 4), Template.BINANCE_CARD_PAYMENT, "11.99", "STREAMLY PREMIUM"),
            onBinance(300_004, inDecember(18, 20, 31), Template.BINANCE_CARD_PAYMENT, "24.5", "KAMALIZA TRADING"),
            onBinance(300_005, inDecember(15, 9, 12), Template.BINANCE_WITHDRAWAL, "40", "0x12ab\u2026cd34", "On BSC", kind = TxKind.INTERNAL_TRANSFER, fee = "0.29"),
            onBinance(300_006, inDecember(17, 13, 45), Template.BINANCE_PAY_PURCHASE, "8", "NOVA SHOP", "Binance Pay"),
        )
    }

    /**
     * The half year with all of that, and the school fees paid by card instead of from I&M. [feesWere] is your answer to
     * what that payment was: null while the app still asks.
     */
    fun cardLedger(feesWere: Long? = null, planned: List<PlannedPaymentEntity> = plannedPayments): Ledger {
        val linked = transactions.map { if (it.id == decemberUsdt.id) it.copy(conversionId = usdtPayment.id) else it }
        val card = besidesP2p.map { if (it.id == feesByCard.id) it.copy(plannedPaymentId = feesWere) else it }
        val all = (linked + savingsMove + usdtPayment + syncedBuy + card)
            .sortedWith(compareByDescending<TransactionEntity> { it.occurredAt }.thenByDescending { it.id })
        val rate = UsdtRate(binanceSync.rate!!, RateSource.P2P, inDecember(19, 17, 45))
        return AnalyticsRepository.build(all, wallets, rules, settings = settings, planned = planned, usdtRate = rate)
    }

    /** The Gmail check that read Binance's card emails this morning. */
    val cardEmailsRead = CardEmailsState(on = true, gmail = true, lastReadAt = LocalDateTime.of(2026, 12, 21, 10, 32))

    /** Binance connected, with 396.40 USDT on it this morning. */
    fun cardState(ledger: Ledger = cardLedger(), cards: CardEmailsState = cardEmailsRead): BinanceState {
        val sync = binanceSync.copy(
            link = binanceSync.link!!.copy(wallets = linkedMapOf("Funding" to 380_120_000L, "Spot" to 8_800_000L, "Earn" to 7_480_000L)),
            synced = listOf(SyncedBalance(inDecember(21, 10, 32).toInstant(offset).toEpochMilli(), 396_400_000)),
            cards = cards,
        )
        return BinanceStateBuilder.build(ledger, binanceChecks, sync.rate, sync.rateAtMs, today, shown = true, settings = sync, zone = offset)
    }

    /** Payees remembered from payments made in the app, and the owner's own account. Every number and code is made up. */
    val payees = listOf(
        SavedPayee(1, PayeeKind.NUMBER, "0780000001", name = "Aline", momoName = "ALINE UWASE", lastUsedAt = today.minusDays(3).atTime(12, 10)),
        SavedPayee(2, PayeeKind.NUMBER, "0720000002", momoName = "PATRICK NSHUTI", lastUsedAt = today.minusDays(18).atTime(20, 5)),
        SavedPayee(3, PayeeKind.SHOP, "052341", momoName = "Hillview Market", lastUsedAt = today.minusDays(2).atTime(17, 40)),
        SavedPayee(4, PayeeKind.BANK, "20000000123", name = "I&M Bank", lastUsedAt = today.minusDays(9).atTime(8, 15)),
        SavedPayee(5, PayeeKind.METER, "12345678901", name = "Home", lastUsedAt = today.minusDays(4).atTime(19, 20)),
        SavedPayee(6, PayeeKind.METER, "12345678902", name = "Shop", lastUsedAt = today.minusDays(13).atTime(8, 40)),
        SavedPayee(7, PayeeKind.WATER, "30001234", name = "Home", lastUsedAt = today.minusDays(16).atTime(18, 0)),
        SavedPayee(8, PayeeKind.LINE, "0780000001", name = "Aline", lastUsedAt = today.minusDays(6).atTime(10, 30)),
    )

    /** The moment the pages for paying are looked at. */
    val payAt: Long = today.atTime(18, 30).toInstant(offset).toEpochMilli()

    /** What the Pay screen works with. */
    fun payData(saved: List<SavedPayee> = payees, waiting: List<StartedPaymentEntity> = emptyList(), ledger: Ledger = binanceLedger) =
        PayData(summaries, ledger, rules, settings, saved, waiting, PlanSettings(salaryMinor = 865_000, savePercent = 20))

    /** Paid by eKash to an Airtel number, which MoMo's message leaves out. */
    private fun toAirtel(id: Long, daysAgo: Long, name: String, amount: Long) = schoolFees.copy(
        id = 500_000 + id,
        walletId = 1,
        amountMinor = amount,
        feeMinor = 20,
        occurredAt = today.minusDays(daysAgo).atTime(16, 5).toInstant(offset).toEpochMilli(),
        counterparty = name,
        counterpartyBank = "AIRTEL",
        description = null,
        source = SourceChannel.SMS,
        template = Template.MOMO_BANK_TRANSFER,
        externalId = "S${500_000 + id}",
        dedupKey = "sample:${500_000 + id}",
    )

    /** The half year with a few payments to people on Airtel, from before the app could pay. */
    val airtelLedger: Ledger by lazy {
        withBinance(
            listOf(
                toAirtel(1, 40, "SANDRINE UWERA", 9_000), toAirtel(2, 12, "SANDRINE UWERA", 15_000),
                toAirtel(3, 5, "DAVID GASANA", 2_000), toAirtel(4, 9, "PATRICK NSHUTI", 7_000),
            ),
        )
    }

    /** The accounts of someone who saves on MoKash too, the savings account inside MoMo. */
    val summariesWithMokash: List<WalletSummary> by lazy {
        val saved = today.atTime(9, 12).toInstant(offset).toEpochMilli()
        val mokash = WalletSummary(WalletEntity(5, Wallet.MOKASH, "RWF", "MoKash"), balanceMinor = 24_600, balanceAt = saved, null, null, null)
        summaries.flatMap { if (it.wallet.type == Wallet.IM_BANK) listOf(it, mokash) else listOf(it) }
    }

    val summaries: List<WalletSummary> by lazy { summariesOf(transactions) }

    /** What each account holds after [payments], the newest first. */
    fun summariesOf(payments: List<TransactionEntity>): List<WalletSummary> =
        wallets.map { wallet ->
            val mine = payments.filter { it.walletId == wallet.id }
            val latestBalance = mine.firstOrNull { it.balanceAfterMinor != null }
            val latestOverdraft = mine.firstOrNull { it.overdraftAvailableMinor != null }
            WalletSummary(
                wallet = wallet,
                balanceMinor = latestBalance?.balanceAfterMinor,
                balanceAt = latestBalance?.occurredAt,
                trackedMinor = if (wallet.type == Wallet.BINANCE) {
                    mine.sumOf { if (it.direction == Direction.CREDIT) it.amountMinor else -(it.amountMinor + it.feeMinor) }
                } else {
                    null
                },
                overdraftAvailableMinor = latestOverdraft?.overdraftAvailableMinor,
                overdraftAt = latestOverdraft?.occurredAt,
            )
        }

    /** Someone who has just set the app up with nothing but MoMo, before its first message comes in. */
    object Newcomer {
        val wallets = SampleData.wallets.filter { it.type == Wallet.MOMO || it.type == Wallet.MOMO_ADVANCE }
        val ledger = AnalyticsRepository.build(emptyList(), wallets, emptyList(), today = today)
        val summaries = wallets.map { WalletSummary(it, balanceMinor = null, balanceAt = null, null, null, null) }
        val home get() = HomeStateBuilder.build(summaries, ledger, emptyList(), 0, today, zone = offset, bank = BankLink.NONE)
    }

    /** The same someone while the pages show an example. The [plan] and the [budgets] are what they have set on Home already. */
    object FirstDay {
        val ledger = ExampleMonths.ledger(wallets.first { it.type == Wallet.MOMO }, today.atTime(18, 40).atZone(offset))
        fun home(plan: PlanSettings = PlanSettings(), budgets: List<Budget> = emptyList()) =
            HomeStateBuilder.build(Newcomer.summaries, ledger, budgets, 0, today, zone = offset, bank = BankLink.NONE, plan = plan)

        /** Home with the first payment of their own in it, in the place of the example. */
        fun homeAfterFirst(plan: PlanSettings, budgets: List<Budget>): HomeUiState {
            val first = todayRow(300_001, 1, 2_000, 18, 41, Template.MOMO_MERCHANT_PAYMENT, "HILLVIEW MARKET").copy(balanceAfterMinor = 148_300)
            val summaries = Newcomer.summaries.map {
                if (it.wallet.type == Wallet.MOMO) it.copy(balanceMinor = first.balanceAfterMinor, balanceAt = first.occurredAt) else it
            }
            val own = AnalyticsRepository.build(listOf(first), Newcomer.wallets, emptyList(), today = today)
            return HomeStateBuilder.build(summaries, own, budgets, 0, today, zone = offset, bank = BankLink.NONE, plan = plan)
        }
    }
}
