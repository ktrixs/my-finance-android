package app.myfinance.insights

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What each of [parts] is of them all, in whole percents that add up to 100, as anyone who adds up a list
 * of shares expects. Rounding each share on its own can end at 99 or 101. Here every share is rounded down
 * first, and the points that are left go to the shares that lost most by it. A part of zero or less, such
 * as a category that got more back than it cost, has no share.
 */
fun wholePercents(parts: List<Long>): List<Int> {
    val counted = parts.map { it.coerceAtLeast(0) }
    val total = counted.sum()
    if (total == 0L) return parts.map { 0 }
    val percents = counted.map { (it * 100 / total).toInt() }.toIntArray()
    counted.indices.sortedByDescending { counted[it] * 100 % total }.take(100 - percents.sum()).forEach { percents[it]++ }
    return percents.toList()
}

/** What something came to against what it was [before], which has to be more than 0, in the same words on every page. */
class Change(now: Long, before: Long) {
    /** Rounded; negative when it is less. */
    val percent: Int = ((now - before) * 100.0 / before).roundToInt()

    private val times: Int = (now.toDouble() / before).roundToInt()
    private val same: Boolean get() = abs(percent) < SAME

    /** "29% more", "4% less", "About the same" or, where percents say nothing any more, "18 times as much". */
    val words: String get() = when {
        same -> "About the same"
        percent < 0 -> "${-percent}% less"
        times < MANY -> "$percent% more"
        else -> "$times times as much"
    }

    /** What goes after [words]: "than November", or "as November". */
    fun against(what: String): String = (if (same || times >= MANY) "as " else "than ") + what

    /** Both in one: "29% more than November". */
    fun than(what: String): String = "$words ${against(what)}"

    private companion object {
        /** So many percent up or down are no change worth telling. */
        const val SAME = 3

        /** From here on it is told in times. */
        const val MANY = 4
    }
}
