package app.myfinance.insights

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
    fun same(a: String?, b: String?): Boolean {
        val wa = words(a)
        val wb = words(b)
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

    private fun initial(a: String, b: String): Boolean =
        (a.length == 1 && b.length > 1 && b[0] == a[0]) || (b.length == 1 && a.length > 1 && a[0] == b[0])

    /** The key a "this person, however it's spelled" rule is saved under. */
    fun ruleKey(name: String): String = PERSON_PREFIX + MatchKeys.normalize(name)

    /** The name a person rule was made for, or null when [key] is an ordinary payee rule. */
    fun nameOfRule(key: String): String? = key.takeIf { it.startsWith(PERSON_PREFIX) }?.removePrefix(PERSON_PREFIX)

    const val PERSON_PREFIX = "p:"
}
