package app.myfinance.ui.land

import java.time.LocalDate
import java.time.Month

/** What the land is dressed for when the app opens, and what it says under its name then. */
enum class Season(val greeting: String) {
    EVERY_DAY("All your money in one place"),
    HOLIDAYS("Happy holidays"),
    NEW_YEAR("Happy New Year"),
    ;

    companion object {
        fun on(day: LocalDate): Season = when {
            day.month == Month.DECEMBER && day.dayOfMonth == 31 || day.month == Month.JANUARY && day.dayOfMonth <= 3 -> NEW_YEAR
            day.month == Month.DECEMBER && day.dayOfMonth >= 10 -> HOLIDAYS
            else -> EVERY_DAY
        }
    }
}
