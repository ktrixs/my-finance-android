package app.myfinance.pay

/** How much of a payment its code tells MTN. Whatever is left out, MTN's window asks for. */
enum class FilledIn {
    /** Nothing: MTN's own menu, which asks who gets it, how much and for your PIN. */
    NOTHING,

    /** Who gets it: MTN asks how much and for your PIN. */
    PAYEE,

    /** Who gets it and how much: MTN only asks for your PIN. */
    ALL;

    val less: FilledIn get() = entries[(ordinal - 1).coerceAtLeast(0)]
    val more: FilledIn get() = entries[(ordinal + 1).coerceAtMost(entries.lastIndex)]
}

/**
 * How much the app fills in for the payments of one route.
 *
 * MTN doesn't take every code. Its refusal names no reason, and it comes in a window that this app can't read. So a
 * route starts with the code MTN itself tells people to dial ([sure]), and fills in more only when you ask for it, on
 * [trial]: it stays that way once MoMo says that such a payment went through, and otherwise the next one goes the way
 * that worked before.
 */
data class CodeWay(
    val filledIn: FilledIn,
    /** The most that is worth a try; MTN refused what is beyond it. */
    val most: FilledIn,
    /** The payment that was the first to have this much filled in, or [NOT_USED]; null once it is known to work. */
    val trial: Long? = null,
) {
    /** What the app could fill in next time, now that [payment] went through this way; null when that is all. */
    fun nextAfter(payment: Long): FilledIn? = filledIn.more.takeIf { (trial == null || trial == payment) && filledIn < most }

    /** You want to type less: from the next payment on, [more] is filled in. */
    fun trying(more: FilledIn): CodeWay = if (more > filledIn && more <= most) CodeWay(more, most, NOT_USED) else this

    /** You would rather go on like this. */
    fun enough(): CodeWay = copy(most = filledIn)

    /** [payment] is about to be opened this way. */
    fun usedFor(payment: Long): CodeWay = if (trial == NOT_USED) copy(trial = payment) else this

    /** How the payment on [trial] ended. Not knowing counts as no, so that the next one isn't refused as well. */
    fun tried(wentThrough: Boolean): CodeWay = if (wentThrough) copy(trial = null) else copy(filledIn = filledIn.less, trial = null)

    /** MTN refused a code that had [what] filled in: nothing goes that way anymore. */
    fun refused(what: FilledIn): CodeWay = if (filledIn < what) this else CodeWay(what.less, what.less)

    fun format(): String = listOfNotNull(filledIn, most, trial).joinToString(",")

    companion object {
        /** On trial, with no payment opened yet. */
        const val NOT_USED = 0L

        /**
         * As much as can be filled in without a doubt. "Dial *182*8*1*CODE# and follow the prompts", says MTN about
         * shops; for sending money, MTN and Airtel only ever name the menus.
         */
        fun sure(route: PayRoute): FilledIn = if (route == PayRoute.MOMO_PAY) FilledIn.PAYEE else FilledIn.NOTHING

        /**
         * How a route starts out. For an MTN number a code with everything in it isn't worth a try: MTN refused it at
         * once on the first line it was used on (December 2026), and took the same payment by its menu.
         */
        fun startOf(route: PayRoute) = CodeWay(sure(route), if (route == PayRoute.MOMO_NUMBER) FilledIn.PAYEE else FilledIn.ALL)

        /** Reads what [format] wrote; null when it isn't that. */
        fun parse(text: String): CodeWay? {
            val parts = text.split(',')
            val filledIn = named(parts[0]) ?: return null
            val most = parts.getOrNull(1)?.let(::named) ?: return null
            return CodeWay(filledIn, most, parts.getOrNull(2)?.toLongOrNull())
        }

        private fun named(name: String): FilledIn? = FilledIn.entries.firstOrNull { it.name == name }
    }
}
