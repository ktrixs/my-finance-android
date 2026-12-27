package app.myfinance.ingest.imap

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Alerts laid out like I&M's, with made-up names, references and amounts. */
object BankAlerts {
    private val template = requireNotNull(javaClass.getResource("/fixtures/imbank/alert_layout_2026_12.html")).readText()
    private val clock = DateTimeFormatter.ofPattern("HH:mm")
    private val day = DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.US)

    /** [amount] was paid, which leaves [balance]. The bank's own time has no seconds. */
    fun debit(number: Int, amount: String, balance: String, sentAt: Instant, payee: String = "ALICE UWASE"): AlertEmail {
        val at = sentAt.atOffset(ZoneOffset.ofHours(2))
        return AlertEmail(
            from = "IMebanking@imbank.co.rw",
            subject = "IMBank RW Transaction Alert [Debit: $amount RWF]",
            body = html(
                "BANNER" to "Debit", "GREETING_NAME" to "MUGISHA JEAN", "ACCOUNT" to "1234*****56",
                "REFERENCE" to "2010 / 0$number", "BRANCH" to "KIGALI HQ", "DESCRIPTION" to "MB EKASH TO $payee PDF",
                "AMOUNT" to amount, "CURRENCY" to "RWF", "VALUE_DATE" to day.format(at), "AS_AT" to clock.format(at), "BALANCE" to balance,
            ),
            sentAt = sentAt,
        )
    }

    private fun html(vararg values: Pair<String, String>) = values.fold(template) { acc, (k, v) -> acc.replace("{{$k}}", v) }
}
