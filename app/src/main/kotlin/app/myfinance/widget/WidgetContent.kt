package app.myfinance.widget

import app.myfinance.data.Money
import app.myfinance.ui.Format
import app.myfinance.ui.home.HomeUiState
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** What the home screen widget says: your total, what is safe to spend a day, and this month's spending. */
data class WidgetContent(
    val time: String,
    val total: String,
    val safeLabel: String,
    val safeValue: String,
    val safeNote: String,
    val spentLabel: String,
    val spentValue: String,
    val spentNote: String,
) {
    /** The one line under the total on the small widget: "54,200 RWF a day", or "Short by 12,000 RWF". */
    val smallNote: String
        get() = when {
            safeValue == "—" -> safeNote
            safeLabel == SAFE -> "$safeValue a day"
            else -> "Short by $safeValue"
        }

    /** [safeLabel] for where [safeNote] doesn't fit: the figure is still for one day. */
    val safeLabelAlone: String get() = if (safeLabel == SAFE) "$SAFE a day" else safeLabel

    companion object {
        private const val SAFE = "Safe to spend"
        private const val CURRENCY = "RWF"
        private const val HIDDEN = "••••••"
        private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

        /** With [hideAmounts], dots stand in for every figure, as on Home. */
        fun from(home: HomeUiState, hideAmounts: Boolean, now: LocalDateTime): WidgetContent {
            val money = { minor: Long -> if (hideAmounts) HIDDEN else Money.format(minor, CURRENCY) }
            val today = now.toLocalDate()
            val safe = home.safe
            val until = safe?.let {
                if (it.paydayFromSalary) Format.dayMonth(it.payday) else Format.dayMonth(it.payday.minusDays(1))
            }
            val summary = home.summary
            val month = today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            val spentNote = summary?.takeIf { !hideAmounts && it.previousSpentSameDayMinor > 0 }?.let {
                val before = today.minusMonths(1).month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                val change = ((it.spentMinor - it.previousSpentSameDayMinor) * 100.0 / it.previousSpentSameDayMinor).roundToInt()
                when {
                    change > 0 -> "$change% more than $before"
                    change < 0 -> "${-change}% less than $before"
                    else -> "Same as $before"
                }
            } ?: "So far"
            return WidgetContent(
                time = now.format(TIME),
                total = home.totalMinor?.let(money) ?: "—",
                safeLabel = if (safe != null && safe.shortMinor > 0) "Short before payday" else SAFE,
                safeValue = when {
                    safe == null -> "—"
                    safe.shortMinor > 0 -> money(safe.shortMinor)
                    else -> money(safe.perDayMinor)
                },
                safeNote = when {
                    safe == null -> "Needs a ${home.spendsFrom.joinToString(" or ")} balance"
                    safe.shortMinor > 0 -> "by $until"
                    else -> "a day to $until"
                },
                spentLabel = "Spent in $month",
                spentValue = summary?.let { money(it.spentMinor) } ?: "—",
                spentNote = spentNote,
            )
        }
    }
}
