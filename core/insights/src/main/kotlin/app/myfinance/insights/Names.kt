package app.myfinance.insights

import java.util.Locale

/**
 * How a payee's name is shown. MoMo and I&M write most names in capitals ("ERIC HABIMANA",
 * "BRIGHTWAVE LTD"), which reads like shouting in a list, so a name with no small letters is
 * shown in title case. A name that already mixes cases is left exactly as the sender wrote it.
 */
object Names {
    /** Short names that stay in capitals: brands, banks and agencies people know by their letters. */
    internal val KEEP_CAPS = setOf(
        "MTN", "BK", "KCB", "I&M", "IM", "RRA", "RDB", "REG", "WASAC", "RSSB", "SACCO", "PLC",
        "ATM", "POS", "USD", "RWF", "USDT", "DSTV", "NGO", "UK", "USA", "EU", "UN", "TV", "SMS",
    )

    fun display(raw: String?): String {
        val text = raw?.trim()?.let(::singleSpaced).orEmpty()
        if (text.none { it.isLetter() } || text.any { it.isLowerCase() }) return text
        return text.split(' ').joinToString(" ") { word -> word(word) }
    }

    private fun singleSpaced(text: String): String {
        if (text.indices.none { i -> text[i].isWhitespace() && (text[i] != ' ' || text[i + 1].isWhitespace()) }) return text
        return buildString(text.length) {
            for (c in text) if (!c.isWhitespace()) append(c) else if (last() != ' ') append(' ')
        }
    }

    private fun word(word: String): String {
        if (word.uppercase(Locale.ROOT) in KEEP_CAPS || word.any { it.isDigit() }) return word
        // Each part of "JEAN-PAUL" or "O'NEIL" gets its own capital.
        return buildString(word.length) {
            var i = 0
            while (i < word.length) {
                var end = i
                while (end < word.length && isPartOfName(word[end])) end++
                if (end == i) {
                    append(word[i])
                    i++
                } else {
                    append(part(word.substring(i, end)))
                    i = end
                }
            }
        }
    }

    private fun part(part: String): String =
        if (part.uppercase(Locale.ROOT) in KEEP_CAPS || part.length == 1) part
        else part.first() + part.substring(1).lowercase(Locale.ROOT)

    private fun isPartOfName(c: Char): Boolean =
        c.isLetter() || c == '&' || c.category == CharCategory.LETTER_NUMBER || c.category == CharCategory.OTHER_NUMBER
}
