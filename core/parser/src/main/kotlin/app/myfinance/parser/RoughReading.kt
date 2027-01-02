package app.myfinance.parser

import java.math.BigDecimal
import java.util.Locale

/**
 * What a message in words that no layout knows seems to tell: the amount, which way it went, its fee and who it names. A
 * first idea for you to check when you count such a message yourself. Nothing is ever counted from it alone.
 */
data class RoughReading(
    val amount: BigDecimal,
    /** Null where its words don't say which way the money went. */
    val direction: Direction?,
    val fee: BigDecimal? = null,
    val counterparty: String? = null,
    val counterpartyPhone: String? = null,
) {
    companion object {
        private val OPT = RegexOption.IGNORE_CASE

        /** "2000", "2,000", and as French and Kinyarwanda may write it "2 000" and "2.000". Never the end of a date or a time. */
        private const val NUMBER = """(?<![\d:/.,-])\d{1,3}(?:[ ,.]\d{3})+(?![\d])|(?<![\d.,])\d+(?:\.\d{1,2})?(?![\d])"""

        private val MONEY = Regex("""(?:RWF|FRW)\s*[.,:]?\s*(-?(?:$NUMBER))|($NUMBER)\s*(?:RWF|FRW)(?![a-z])""", OPT)

        /** What a balance and a fee are called, right before the amount. */
        private val BALANCE = Regex(
            """(?<![a-z])(?:balance|solde|asigaye|usigaranye|hasigaye|ufite|ufiteho|ifiteho|available|remaining)(?![a-z])[^\d]{0,30}$""", OPT,
        )
        private val FEE = Regex("""(?<![a-z])(?:fees?|charges?|charged|frais|ikiguzi|commission|tax|vat)(?![a-z])[^\d]{0,15}$""", OPT)

        private const val IN = "received|credited|refunded|reversed|added|deposited|reçu|recu|crédité|credite|remboursé|rembourse|" +
            "wakiriye|uhawe|wahawe|yakohererejwe|yakwoherereje|yagusubijwe|wabikije|kubitsa"
        private const val OUT = "sent|paid|transferred|withdrawn|withdrew|debited|deducted|bought|purchased|payment|envoyé|envoye|payé|" +
            "paiement|retiré|retire|transféré|transfere|débité|debite|wohereje|woherejwe|wishyuye|wabikuje|waguze|kohereza|kwishyura|kubikuza"

        /** Words for money that moved. Not "will be credited" or "can be paid", as an offer has it. */
        private val MOVED = Regex("""(?<!\bbe )(?<![a-zà-ÿ])(?:($IN)|($OUT))(?![a-zà-ÿ])""", OPT)

        /** Money that came back is money in, whatever else the message says about it. */
        private val CAME_BACK = Regex("""(?<![a-zà-ÿ])(?:reversed|refunded|remboursé|rembourse|yagusubijwe)(?![a-zà-ÿ])""", OPT)

        /** "You have just ...": how Kinyarwanda tells of something done. */
        private val JUST_DID = Regex("""(?<![a-z])umaze (?:ku|ko|kw|gu)""", OPT)

        /** A moment, to the minute, as a payment has it. */
        private val MOMENT = Regex("""\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}|\d{1,2}[/-]\d{1,2}[/-]\d{4}[^\d]{1,8}\d{1,2}:\d{2}""")

        /** An offer's last moment. */
        private val UNTIL = Regex("""(?<![a-zà-ÿ])(?:until|till|before|by|valid|ends?|expires?|due|kugeza|mbere|jusqu|avant)(?![a-zà-ÿ])[^\d]{0,15}$""", OPT)

        /** Who, right after the amount: "to HILLVIEW MARKET 012345 was completed", "from Silas S. (250788000001) on". */
        private val WHO = Regex(
            """^\s*(?:sent |paid |transferred )?(?:to|from|by|at|kuri|kwa|à|a|de|chez|pour)\s+(.{2,60}?)\s*""" +
                """(?:\(([^)]*)\)|[.,;]\s+(?!\()|\.?$|(?:was|has|on|at|with|le|ku wa|tariki|saa)(?![a-z]))""",
            OPT,
        )

        /** "to your mobile money account" names no one. */
        private val YOURS = Regex("""^(?:your|the|votre|ton|konti|compte)(?![a-z])""", OPT)

        /** How near a word about moving stands to the amount it is about. */
        private const val NEAR = 45

        /**
         * Whether [text] tells that money moved, in whatever words, and not only names a price or what you have: it has an amount
         * and the moment it moved, or the balance after it, or says so.
         */
        internal fun tellsOfMoney(text: String): Boolean {
            val amounts = amounts(text)
            val moved = amounts.filter { it.role == Role.MOVED }
            if (moved.isEmpty()) return false
            return amounts.any { it.role == Role.BALANCE } ||
                MOMENT.findAll(text).any { !UNTIL.containsMatchIn(text.substring(0, it.range.first)) } ||
                (MOVED.findAll(text) + JUST_DID.findAll(text)).any { word -> moved.any { apart(word.range, it.range) <= NEAR } }
        }

        /** What [text] seems to tell, or null when it names no amount that moved. */
        fun of(text: String): RoughReading? {
            val body = ParseUtils.normalizeSpaces(text)
            val amounts = amounts(body)
            val moved = amounts.firstOrNull { it.role == Role.MOVED } ?: return null
            val word = MOVED.find(body)
            val who = WHO.find(body.substring(moved.range.last + 1))?.takeIf { !YOURS.containsMatchIn(it.groupValues[1]) }
            return RoughReading(
                amount = moved.value,
                direction = when {
                    CAME_BACK.containsMatchIn(body) -> Direction.CREDIT
                    word == null -> null
                    word.groupValues[1].isNotEmpty() -> Direction.CREDIT
                    else -> Direction.DEBIT
                },
                fee = amounts.firstOrNull { it.role == Role.FEE }?.value?.takeIf { it.signum() > 0 },
                counterparty = who?.groupValues?.get(1)?.trim(' ', '-', ',')?.takeIf { name -> name.any(Char::isLetter) },
                counterpartyPhone = who?.groupValues?.get(2)?.filter { it.isDigit() || it == '*' || it == '+' }?.takeIf { it.length >= PHONE },
            )
        }

        private enum class Role { MOVED, BALANCE, FEE }

        private class Amount(val value: BigDecimal, val range: IntRange, val role: Role)

        private fun amounts(text: String): List<Amount> {
            var from = 0
            return MONEY.findAll(text).map { m ->
                // Only what stands between this amount and the one before is about this one.
                val before = text.substring(from, m.range.first)
                from = m.range.last + 1
                val after = text.substring(from).trimStart().lowercase(Locale.ROOT)
                val role = when {
                    FEE.containsMatchIn(before) || after.startsWith("fee") || after.startsWith("charge") -> Role.FEE
                    BALANCE.containsMatchIn(before) -> Role.BALANCE
                    else -> Role.MOVED
                }
                Amount(value(m.groupValues[1].ifEmpty { m.groupValues[2] }), m.range, role)
            }.filter { it.value.signum() != 0 || it.role != Role.MOVED }.toList()
        }

        /** Three digits after a dot are thousands here: nobody writes parts of a franc that way. */
        private fun value(number: String): BigDecimal =
            BigDecimal(number.replace(Regex("""[ ,]|\.(?=\d{3}(?!\d))"""), ""))

        private fun apart(a: IntRange, b: IntRange): Int = maxOf(b.first - a.last, a.first - b.last, 0)

        /** The shortest a phone number gets, hidden or not. */
        private const val PHONE = 9
    }
}
