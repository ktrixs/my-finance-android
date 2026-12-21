package app.myfinance.insights

import java.util.Locale

/**
 * How a payee's name is shown. MoMo and I&M write most names in capitals ("ERIC HABIMANA",
 * "BRIGHTWAVE LTD"), which reads like shouting in a list, so a name with no small letters is
 * shown in title case. A name that already mixes cases is left exactly as the sender wrote it.
 */
object Names {
    /** Short names that stay in capitals: brands, banks and agencies people know by their letters. */
    private val KEEP_CAPS = setOf(
        "MTN", "BK", "KCB", "I&M", "IM", "RRA", "RDB", "REG", "WASAC", "RSSB", "SACCO", "PLC",
        "ATM", "POS", "USD", "RWF", "USDT", "DSTV", "NGO", "UK", "USA", "EU", "UN", "TV", "SMS",
    )
    private val SPACES = Regex("""\s+""")
    private val WORD_PART = Regex("""[\p{L}\p{N}&]+""")

    fun display(raw: String?): String {
        val text = raw?.trim()?.replace(SPACES, " ").orEmpty()
        if (text.none { it.isLetter() } || text.any { it.isLowerCase() }) return text
        return text.split(' ').joinToString(" ") { word -> word(word) }
    }

    private fun word(word: String): String {
        if (word.uppercase(Locale.ROOT) in KEEP_CAPS || word.any { it.isDigit() }) return word
        // Each part of "JEAN-PAUL" or "O'NEIL" gets its own capital.
        return WORD_PART.replace(word) { m ->
            val part = m.value
            if (part.uppercase(Locale.ROOT) in KEEP_CAPS || part.length == 1) part
            else part.first() + part.substring(1).lowercase(Locale.ROOT)
        }
    }
}
