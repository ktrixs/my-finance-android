package app.myfinance.pay

/** How much of a payment its code tells MTN. Whatever is left out is yours to choose or type in MTN's window. */
enum class FilledIn {
    /** Nothing: MTN's whole menu, where you first choose what to do. */
    NOTHING,

    /** What kind of payment it is: MTN asks who gets it, how much and for your PIN. */
    KIND,

    /** Who gets it too: MTN asks how much and for your PIN. */
    PAYEE,

    /** Who gets it and how much: MTN only asks for your PIN. */
    ALL,
}

/**
 * How much the app fills in for the payments of one route.
 *
 * It starts with all that a code can hold, so that little more than the PIN is left to type. MTN may refuse a code one
 * day: its menus change, or are out of order. Its refusal names no reason, and it comes in a window that this app can't read. So it is for you to
 * say, and then the app goes back to a code that MTN itself tells people to dial ([sure]). Once a payment went through
 * that way, more can be filled in again on [trial]: it stays if MoMo says that such a payment went through, and
 * otherwise the next one goes the way that worked before.
 */
data class CodeWay(
    /** What MTN takes, as far as anyone can tell. */
    val works: FilledIn,
    /** The most that is worth a try. */
    val most: FilledIn,
    /** The payment that was the first to have [most] filled in, or [NOT_USED]; null when nothing is being tried out. */
    val trial: Long? = null,
) {
    /** How much the next payment has filled in. */
    val filledIn: FilledIn get() = if (trial == null) works else most

    /** What the app can fill in from now on, to save you typing; null when this is all, or already being tried out. */
    val more: FilledIn? get() = most.takeIf { trial == null && most > works }

    /** You want to type less: from the next payment on, [more] is filled in. */
    fun trying(): CodeWay = if (more == null) this else copy(trial = NOT_USED)

    /** You would rather go on like this. */
    fun enough(): CodeWay = CodeWay(works, works)

    /** [payment] is about to be opened this way. */
    fun usedFor(payment: Long): CodeWay = if (trial == NOT_USED) copy(trial = payment) else this

    /** How the payment on [trial] ended. Not knowing counts as no, so that the next one isn't refused as well. */
    fun tried(wentThrough: Boolean): CodeWay = if (wentThrough) CodeWay(most, most) else copy(trial = null)

    /**
     * MTN refused a code for [route] with [what] filled in, and one with [instead] is opened. Something that was only a
     * try isn't tried again, though a little less may be. Something that worked until now may only be out of order, so
     * that can be tried again once a payment went through without it.
     */
    fun refused(route: PayRoute, what: FilledIn, instead: FilledIn): CodeWay =
        if (what > works) CodeWay(works, maxOf(works, MtnCodes.levels(route).last { it < what })) else CodeWay(instead, most)

    fun format(): String = listOfNotNull(works, most, trial).joinToString(",")

    companion object {
        /** On trial, with no payment opened yet. */
        const val NOT_USED = 0L

        /**
         * As much as can be filled in without a doubt. "Dial *182*8*1*CODE# and follow the prompts", says MTN about
         * shops; for sending money, MTN and Airtel only ever name the menus. For a bill it is MTN's menu for that bill.
         */
        fun sure(route: PayRoute): FilledIn = if (route == PayRoute.MOMO_PAY) FilledIn.PAYEE else FilledIn.KIND

        /** What to open when MTN refuses a code with [refused] filled in; null when nothing is surer than that. */
        fun surer(route: PayRoute, refused: FilledIn): FilledIn? = when {
            refused > sure(route) -> sure(route)
            refused > FilledIn.NOTHING -> FilledIn.NOTHING
            else -> null
        }

        /** How [route] starts out: with all that its code can hold. */
        fun start(route: PayRoute) = CodeWay(route.most, route.most)

        /** Reads what [format] wrote; null when it isn't that. */
        fun parse(text: String): CodeWay? {
            val parts = text.split(',')
            val works = named(parts[0]) ?: return null
            val most = parts.getOrNull(1)?.let(::named) ?: return null
            return CodeWay(works, most, parts.getOrNull(2)?.toLongOrNull())
        }

        private fun named(name: String): FilledIn? = FilledIn.entries.firstOrNull { it.name == name }
    }
}
