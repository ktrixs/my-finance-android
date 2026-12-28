package app.myfinance.example

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Ledger
import app.myfinance.data.WalletSummary
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletEntity
import app.myfinance.insights.Budget
import app.myfinance.insights.Categories
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.random.Random

/** What the pages show beside the payments of an example: what MoMo holds in it, and its budgets. */
data class Example(val momo: WalletSummary, val budgets: List<Budget>) {
    /** [own] accounts, with the example on MoMo. */
    fun accounts(own: List<WalletSummary>): List<WalletSummary> = own.map { if (it.wallet.type == Wallet.MOMO) momo else it }

    companion object {
        /** Whether a payment is one of an example. None that is saved has such an id. */
        fun has(id: Long): Boolean = id < 0
    }
}

/**
 * Half a year on the MoMo of someone who doesn't exist, for whoever has nothing of their own in the app yet. What happens on a
 * day goes by its date alone, so the example is the same whenever it is looked at, and goes on with the days.
 */
object ExampleMonths {
    /** As many months as the chart of money in and out has, this one with them. */
    private const val MONTHS = 6L

    /** On MoMo when the first of those months began. */
    private const val AT_FIRST = 275_000L

    /** Far from any id a saved payment can have, and from what stands for none. */
    private const val FIRST_ID = -1_000_000_000L

    private val budgets = listOf(
        Budget(null, 400_000),
        Budget(Categories.GROCERIES.key, 90_000),
        Budget(Categories.EATING_OUT.key, 50_000),
        Budget(Categories.TRANSPORT.key, 40_000),
    )

    /** What the app makes of those months up to [now], on the account that [momo] is in the app. */
    fun ledger(momo: WalletEntity, now: ZonedDateTime): Ledger {
        val payments = payments(momo.id, now)
        val last = payments.first()
        val summary = WalletSummary(momo, last.balanceAfterMinor, last.occurredAt, trackedMinor = null, overdraftAvailableMinor = null, overdraftAt = null)
        return AnalyticsRepository.build(payments, listOf(momo), rules = emptyList(), today = now.toLocalDate()).copy(example = Example(summary, budgets))
    }

    /** Newest first, as saved ones are read. */
    private fun payments(walletId: Long, now: ZonedDateTime): List<TransactionEntity> {
        val today = now.toLocalDate()
        val all = ArrayList<TransactionEntity>()
        var balance = AT_FIRST
        var day = today.withDayOfMonth(1).minusMonths(MONTHS - 1)
        while (!day.isAfter(today)) {
            for (paid in on(day).sortedBy { it.at }) {
                val at = day.atTime(paid.at).atZone(now.zone)
                if (at.isAfter(now)) break
                balance += if (paid.comesIn) paid.minor else -(paid.minor + paid.fee)
                all += paid.entity(FIRST_ID + all.size, walletId, at, balance)
            }
            day = day.plusDays(1)
        }
        return all.asReversed()
    }

    /** One payment of a day. */
    private class Paid(
        val at: LocalTime,
        val who: String,
        val minor: Long,
        val how: Template,
        val fee: Long = 0,
        val what: String? = null,
        val comesIn: Boolean = false,
    ) {
        fun entity(id: Long, walletId: Long, at: ZonedDateTime, balance: Long) = TransactionEntity(
            id = id,
            walletId = walletId,
            direction = if (comesIn) Direction.CREDIT else Direction.DEBIT,
            kind = if (comesIn) TxKind.INCOME else TxKind.EXPENSE,
            amountMinor = minor,
            currency = "RWF",
            feeMinor = fee,
            balanceAfterMinor = balance,
            occurredAt = at.toInstant().toEpochMilli(),
            utcOffsetSeconds = at.offset.totalSeconds,
            counterparty = who,
            counterpartyPhone = null,
            counterpartyBank = null,
            counterpartyWallet = null,
            description = what,
            source = SourceChannel.SMS,
            template = how,
            externalId = null,
            dedupKey = "example:$id",
            linkedExternalId = null,
            valueDate = null,
            overdraftAvailableMinor = null,
            token = null,
            createdAt = 0,
        )
    }

    /**
     * What is paid on [day]. The names say what they are for instead of being anybody's, and the app files them by the same
     * rules as real ones, so nothing in the example waits for a category.
     */
    private fun on(day: LocalDate): List<Paid> = buildList {
        val chance = Random(day.toEpochDay())
        fun between(least: Int, most: Int, step: Int = 100): Long = chance.nextInt(least / step, most / step + 1) * step.toLong()
        fun about(hour: Int, minute: Int, minutes: Int = 30): LocalTime = LocalTime.of(hour, minute).plusMinutes(chance.nextLong(minutes.toLong()))
        fun oneIn(days: Int) = chance.nextInt(days) == 0

        when (day.dayOfMonth) {
            3, 18 -> add(Paid(about(19, 10), "Cash Power", between(6_000, 9_000, 500), Template.MOMO_BILL_PAYMENT))
            5 -> add(Paid(about(20, 0), "Internet", 15_000, Template.MOMO_BILL_PAYMENT))
            12 -> add(Paid(about(16, 40), "Agent", 20_000, Template.MOMO_CASH_OUT, fee = 350))
            25 -> add(Paid(about(8, 15), "Employer", 420_000, Template.MOMO_RECEIVED_WITH_SENDER_INFO, what = "Salary", comesIn = true))
            26 -> add(Paid(about(18, 0), "Landlord", 100_000, Template.MOMO_P2P_SENT, fee = 250, what = "Rent"))
            27 -> add(Paid(about(18, 30), "Savings group", 30_000, Template.MOMO_P2P_SENT, fee = 250))
            28 -> add(Paid(about(11, 0), "Mama", 20_000, Template.MOMO_P2P_SENT, fee = 250))
        }
        if (day.dayOfWeek <= DayOfWeek.FRIDAY) {
            add(Paid(about(6, 50), "Moto", between(700, 1_200), Template.MOMO_MERCHANT_PAYMENT))
            if (oneIn(2)) add(Paid(about(17, 45), "Moto", between(800, 1_500), Template.MOMO_MERCHANT_PAYMENT))
            if (oneIn(3)) add(Paid(about(12, 25, 50), "Lunch Cafe", between(2_000, 3_500, 500), Template.MOMO_MERCHANT_PAYMENT))
        }
        when (day.dayOfWeek) {
            DayOfWeek.MONDAY -> add(Paid(about(19, 40), "Airtime", between(1_000, 2_000, 500), Template.MOMO_BILL_PAYMENT))
            DayOfWeek.WEDNESDAY -> add(Paid(about(18, 40), "Corner Market", between(4_000, 9_000), Template.MOMO_MERCHANT_PAYMENT))
            DayOfWeek.FRIDAY -> if (oneIn(2)) add(Paid(about(19, 45, 60), "Friday Grill", between(6_000, 11_000, 500), Template.MOMO_MERCHANT_PAYMENT))
            DayOfWeek.SATURDAY -> {
                add(Paid(about(9, 30, 60), "Saturday Market", between(9_000, 16_000), Template.MOMO_MERCHANT_PAYMENT))
                if (oneIn(2)) add(Paid(about(15, 0), "Hair Salon", 3_000, Template.MOMO_MERCHANT_PAYMENT))
                if (oneIn(5)) add(Paid(about(16, 0), "Clothes Shop", between(10_000, 22_000, 500), Template.MOMO_MERCHANT_PAYMENT))
            }
            else -> Unit
        }
        if (oneIn(22)) add(Paid(about(17, 0), "Pharmacy", between(2_500, 8_000, 500), Template.MOMO_MERCHANT_PAYMENT))
    }
}
