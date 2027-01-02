package app.myfinance.insights

import java.time.LocalDate

/**
 * Payments to make every month that it is time to say something about: payday is close and they are still to pay, or the day
 * you usually pay them has passed.
 */
data class StillUnpaid(
    val payments: List<Unpaid>,
    /** The day the next salary is expected; the first of next month when no salary was found. */
    val payday: LocalDate,
    val paydayFromSalary: Boolean,
    /** Days until then, today included: 1 when it is tomorrow. */
    val daysLeft: Int,
) {
    /** Payday is close. Otherwise they are only late. */
    val near: Boolean get() = daysLeft <= CLOSE_DAYS

    /** What you answer with that you don't want to hear of [unpaid] any more until payday. */
    fun key(unpaid: Unpaid): String = key(unpaid.payment.id, payday)

    companion object {
        /** So close to payday there is still time to pay, and little reason to wait. */
        const val CLOSE_DAYS = 5

        /** A payment moves by a few days from month to month. */
        const val LATE_DAYS = 3L

        private fun key(paymentId: Long, payday: LocalDate) = "$paymentId|$payday"

        /**
         * Null when there is nothing to say. [asked] are the payments the app has a question about, which may well be paid: that
         * question comes first. [quiet] has the keys of those you don't want to hear of.
         */
        fun of(safe: SafeToSpend?, today: LocalDate, asked: Set<Long> = emptySet(), quiet: Set<String> = emptySet()): StillUnpaid? {
            if (safe == null) return null
            val near = safe.daysLeft <= CLOSE_DAYS
            val those = safe.unpaid.filter { one ->
                (near || one.usuallyBy != null && !today.isBefore(one.usuallyBy.plusDays(LATE_DAYS))) &&
                    one.payment.id !in asked && key(one.payment.id, safe.payday) !in quiet
            }
            return if (those.isEmpty()) null else StillUnpaid(those, safe.payday, safe.paydayFromSalary, safe.daysLeft)
        }
    }
}
