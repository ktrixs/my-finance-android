package app.myfinance.insights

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
