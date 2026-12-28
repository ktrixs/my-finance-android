package app.myfinance.insights

import app.myfinance.parser.Template

/**
 * Tells whether two names are the same person. MoMo and I&M write one person's name in different
 * ways: "SANDRINE UWERA", "UWERA SANDRINE", "Uwera S." and, at I&M, sometimes with one more word.
 */
object PersonNames {
    /** The words of a name, upper case, without accents, punctuation or numbers. */
    fun words(name: String?): List<String> =
        name?.let(MatchKeys::normalize)?.split(' ')?.filter { w -> w.isNotEmpty() && !w.all(Char::isDigit) }.orEmpty()

    /**
     * True when [a] and [b] name the same person: the same words in any order, where a one-letter word
     * stands for a word starting with that letter, and the longer name may have one word more. At least
     * one whole word must match, and a one-word name matches only that same word, so "SANDRINE" alone is
     * never taken for "SANDRINE UWERA".
     */
    fun same(a: String?, b: String?): Boolean = sameWords(words(a), words(b))

    /** [same], for names already split into [words]. */
    fun sameWords(wa: List<String>, wb: List<String>): Boolean {
        if (wa.isEmpty() || wb.isEmpty()) return false
        val (short, long) = if (wa.size <= wb.size) wa to wb else wb to wa
        if (long.size - short.size > 1) return false
        if (short.size == 1) return long.size == 1 && short[0] == long[0]
        val left = long.toMutableList()
        var whole = 0
        // Whole words first, so "P" can't take "PATRICK" before "PATRICK" does.
        for (word in short.sortedByDescending { it.length }) {
            val exact = left.indexOf(word)
            val i = if (exact >= 0) exact else left.indexOfFirst { initial(word, it) }
            if (i < 0) return false
            if (exact >= 0 && word.length > 1) whole++
            left.removeAt(i)
        }
        return whole >= 1
    }

    /**
     * True when [text] begins with [name], its words in any order, and goes on with others: I&M writes the
     * reason you typed, and a code of its own, straight after the payee's name ("JEAN MUGISHA MOMO TOP UP
     * PFZ"). A name further on is part of the reason ("ANGEL RUSARO FROM JEAN MUGISHA"), a word in between
     * makes it someone else ("JEAN BOSCO MUGISHA"), and one word isn't enough to tell.
     */
    fun startsWith(text: List<String>, name: List<String>): Boolean =
        name.size >= 2 && text.size > name.size && text.take(name.size).sorted() == name.sorted()

    private fun initial(a: String, b: String): Boolean =
        (a.length == 1 && b.length > 1 && b[0] == a[0]) || (b.length == 1 && a.length > 1 && a[0] == b[0])

    /** Messages about money that goes from one person to another. */
    private val BETWEEN_PEOPLE = setOf(
        Template.MOMO_P2P_SENT, Template.MOMO_RECEIVED, Template.MOMO_RECEIVED_WITH_SENDER_INFO,
        Template.MOMO_BANK_TRANSFER, Template.BINANCE_PAY_TRANSFER,
    )

    /** Whether the other side of [txn] is someone by their full name, and not a shop or a company, as far as its message tells. */
    fun isPerson(txn: Txn): Boolean {
        val between = txn.template in BETWEEN_PEOPLE ||
            // I&M's message about a transfer to a phone. Its others are about shops, salaries and charges.
            (txn.template == Template.IMBANK_EMAIL_ALERT && txn.description.orEmpty().contains("EKASH", ignoreCase = true))
        if (!between || Hints.isCompany(txn.counterparty)) return false
        val name = words(txn.counterparty)
        return name.size >= 2 && !Keywords.isBetting(name.joinToString(" "))
    }

    /** The key a "this person, however it's spelled" rule is saved under. */
    fun ruleKey(name: String): String = PERSON_PREFIX + MatchKeys.normalize(name)

    /** The name a person rule was made for, or null when [key] is an ordinary payee rule. */
    fun nameOfRule(key: String): String? = key.takeIf { it.startsWith(PERSON_PREFIX) }?.removePrefix(PERSON_PREFIX)

    const val PERSON_PREFIX = "p:"
}

/**
 * Names to look a person up in, however their name is spelled. Two names of the same person always
 * share at least one word (see [PersonNames.same]), so only names with a word in common are compared:
 * looking up one name stays quick with thousands of people.
 */
class PersonIndex(names: Collection<String>) {
    private val people: List<List<String>> = names.map(PersonNames::words).filter { it.isNotEmpty() }
    private val byWord: Map<String, List<Int>> = HashMap<String, MutableList<Int>>().also { index ->
        people.forEachIndexed { i, words -> words.distinct().forEach { index.getOrPut(it) { ArrayList(2) }.add(i) } }
    }

    val size: Int get() = people.size

    /** True when one of the names is the same person as [name]. */
    fun contains(name: String?): Boolean = containsWords(PersonNames.words(name))

    /** [contains], for a name already split into [PersonNames.words]. */
    fun containsWords(words: List<String>): Boolean {
        if (words.isEmpty()) return false
        for (word in words.distinct()) {
            val candidates = byWord[word] ?: continue
            if (candidates.any { PersonNames.sameWords(words, people[it]) }) return true
        }
        return false
    }
}
