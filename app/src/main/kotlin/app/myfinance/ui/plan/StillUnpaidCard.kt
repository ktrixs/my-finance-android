package app.myfinance.ui.plan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.myfinance.data.Money
import app.myfinance.insights.StillUnpaid
import app.myfinance.ui.Format
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.unbroken
import java.time.format.TextStyle
import java.util.Locale

/** What there is to say about payments to make that are still unpaid. Home and the morning reminder have the same words. */
object UnpaidText {
    private const val CURRENCY = "RWF"

    /** "Tuition isn't paid yet", "Tuition and Bank Loan aren't paid yet". */
    fun title(unpaid: StillUnpaid): String {
        val names = unpaid.payments.map { it.payment.name }
        return joined(names) + if (names.size == 1) " isn't paid yet" else " aren't paid yet"
    }

    /**
     * "450,000 RWF is still to pay. Payday is in 4 days, on 25 Jan. You last paid it on 3 Dec.", or "Still to pay: Tuition
     * 450,000 RWF and Bank Loan 350,000 RWF. Payday is in 4 days, on 25 Jan."
     */
    fun text(unpaid: StillUnpaid): String {
        val single = unpaid.payments.singleOrNull()
        return listOfNotNull(
            if (single != null) {
                "${money(single.leftMinor)} is still to pay."
            } else {
                "Still to pay: ${joined(unpaid.payments.map { "${it.payment.name} ${money(it.leftMinor)}" })}."
            },
            if (unpaid.near) payday(unpaid) else null,
            single?.lastPaid?.let { "You last paid it on ${Format.dayMonth(it).unbroken()}." },
        ).joinToString(" ")
    }

    /** "Payday is in 4 days, on 25 Jan.", or "January is over in 4 days." without a salary. */
    private fun payday(unpaid: StillUnpaid): String {
        val days = if (unpaid.daysLeft == 1) "tomorrow" else "in ${unpaid.daysLeft} days"
        if (unpaid.paydayFromSalary) return "Payday is $days, on ${Format.dayMonth(unpaid.payday).unbroken()}."
        val month = unpaid.payday.minusDays(1).month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        // What begins tomorrow ends today.
        return if (unpaid.daysLeft == 1) "$month ends today." else "$month is over $days."
    }

    private fun money(minor: Long) = Money.format(minor, CURRENCY)

    private fun joined(parts: List<String>) =
        if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
}

/** Says that monthly payments are still to pay. Whoever paid one in a way the app can't tell says so on that payment. */
@Composable
fun StillUnpaidCard(unpaid: StillUnpaid, onOpenPlan: () -> Unit, onQuiet: (StillUnpaid) -> Unit, modifier: Modifier = Modifier) {
    NoticeCard(
        title = UnpaidText.title(unpaid),
        text = moneyWords(UnpaidText.text(unpaid)) + " Paid already? Open that payment and link it.",
        action = "See the plan",
        onAction = onOpenPlan,
        refusal = "Not this time",
        onRefuse = { onQuiet(unpaid) },
        icon = AppIcons.Clock,
        modifier = modifier,
    )
}
