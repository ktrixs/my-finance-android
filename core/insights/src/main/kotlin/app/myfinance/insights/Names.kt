package app.myfinance.insights

import app.myfinance.parser.Template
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

    /**
     * Who a message names, as every page writes it: a shop without the code MoMo puts behind its name, and MTN's own company,
     * which moves money to its virtual card and back, as that card. Null when it names no one.
     */
    fun payee(counterparty: String?, template: Template?): String? = counterparty?.takeIf { it.isNotBlank() }?.let {
        when {
            template == Template.MOMO_MERCHANT_PAYMENT -> display(ShopNames.withoutCode(it))
            template in VIRTUAL_CARD && it.contains("MOBILE MONEY RWANDA", ignoreCase = true) -> "MTN virtual card"
            else -> display(it)
        }
    }

    private val VIRTUAL_CARD = setOf(Template.MOMO_REQUEST_TO_PAY, Template.MOMO_RECEIVED_WITH_SENDER_INFO)

    /** The same for [txn], and what its message says instead where it names no one. */
    fun payee(txn: Txn): String = payee(txn.counterparty, txn.template) ?: display(txn.description)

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

/** The name and the MoMoPay code in a shop's name as MoMo writes it, "KAMALIZA TRADING 05234". */
object ShopNames {
    /** Fewer digits than four are taken as part of the name ("STUDIO 54"). */
    private val LENGTHS = 4..8

    fun codeIn(momoName: String): String? = momoName.trim().let { name -> startOfCode(name)?.let(name::substring) }

    fun withoutCode(momoName: String): String = momoName.trim().let { name -> startOfCode(name)?.let { name.substring(0, it).trimEnd() } ?: name }

    /**
     * What tells the shop from others: its name alone, since a supermarket has a code at every till. Of someone who sells
     * under their own name MoMo writes only the first, and there is many an "Emmanuel 02111": then the code belongs to it.
     */
    fun toldBy(momoName: String): String {
        val name = withoutCode(momoName)
        return if (name.indices.count { i -> name[i].isLetter() && (i == 0 || name[i - 1] == ' ') } >= 2) name else momoName
    }

    /** The codes of the shops in one list that are called like another of them, by key. [names] is what each is called, by [MatchKeys] key. */
    fun codesOfNamesakes(names: Map<String, String>): Map<String, String> {
        val times = names.values.groupingBy { it }.eachCount()
        return names.filterValues { times.getValue(it) > 1 }.keys.mapNotNull { key -> codeIn(key.substringAfter(':'))?.let { key to it } }.toMap()
    }

    /** Null when [name] ends in no code, or is nothing but digits. Looked for in every payment's name, so without regular expressions. */
    private fun startOfCode(name: String): Int? {
        var at = name.length
        while (at > 0 && name[at - 1] in '0'..'9') at--
        return at.takeIf { name.length - it in LENGTHS && it > 0 && name[it - 1].isWhitespace() && (0 until it).any { i -> name[i].isLetter() } }
    }
}
