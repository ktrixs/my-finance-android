package app.myfinance.widget

import app.myfinance.data.Money
import app.myfinance.ui.home.HomeUiState
import app.myfinance.ui.home.LeftText
import app.myfinance.ui.land.pointsLit
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** What the home screen widget says: what is left to spend today, everything you have, and this month's spending. */
data class WidgetContent(
    val time: String,
    /** The figure Home has for today, and what follows it. */
    val today: String,
    val todaySays: String,
    /** How many points of the sun are lit; see [pointsLit]. */
    val sunLit: Int,
    val total: String,
    val totalNote: String,
    val spentLabel: String,
    val spentValue: String,
    val spentNote: String,
) {
    companion object {
        private const val CURRENCY = "RWF"
        private const val HIDDEN = "••••••"
        private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

        /** With [hideAmounts], dots stand in for every figure, as on Home. */
        fun from(home: HomeUiState, hideAmounts: Boolean, now: LocalDateTime): WidgetContent {
            val money = { minor: Long -> if (hideAmounts) HIDDEN else Money.format(minor, CURRENCY) }
            val today = now.toLocalDate()
            val left = home.left
            val summary = home.summary
            val spentNote = summary?.takeIf { !hideAmounts && it.previousSpentSameDayMinor > 0 }?.let {
                val before = today.minusMonths(1).month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                val change = ((it.spentMinor - it.previousSpentSameDayMinor) * 100.0 / it.previousSpentSameDayMinor).roundToInt()
                when {
                    change > 0 -> "$change% more than $before"
                    change < 0 -> "${-change}% less than $before"
                    else -> "Same as $before"
                }
            } ?: "So far"
            val accounts = home.wallets.count { it.sharePercent != null }
            return WidgetContent(
                time = now.format(TIME),
                today = when {
                    left == null -> "—"
                    hideAmounts -> HIDDEN
                    else -> Money.number(LeftText.figure(left), CURRENCY)
                },
                todaySays = when {
                    left == null -> "Needs a ${home.spendsFrom.joinToString(" or ")} balance"
                    left.shortMinor > 0 -> "$CURRENCY short " + if (left.safe?.paydayFromSalary == true) "before payday" else "this month"
                    else -> "$CURRENCY ${LeftText.says(left)}"
                },
                sunLit = left?.let { pointsLit(it.part) } ?: 0,
                total = home.totalMinor?.let(money) ?: "—",
                totalNote = when (accounts) {
                    0 -> "No balance yet"
                    1 -> "On one account"
                    else -> "On $accounts accounts"
                },
                spentLabel = "Spent in ${LeftText.month(today)}",
                spentValue = summary?.let { money(it.spentMinor) } ?: "—",
                spentNote = spentNote,
            )
        }
    }
}
