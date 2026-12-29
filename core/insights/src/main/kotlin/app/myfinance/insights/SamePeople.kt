package app.myfinance.insights

/**
 * Which keys (see [MatchKeys]) are one and the same person: MoMo and I&M write a name in different ways, and each way is
 * a key of its own. They all lead to the one with the fullest name. Where a short name could be more than one person,
 * nobody is put together. [names] are the keys of people, never of shops, those that are written most often first.
 */
class SamePeople(names: Collection<String>) {
    private val fullest: Map<String, String>

    init {
        // The same words in another order are the same name.
        val people = names.filter { it.startsWith(MatchKeys.NAME) }.distinct()
            .map { it to PersonNames.words(it.removePrefix(MatchKeys.NAME)) }
            .filter { (_, words) -> words.size >= 2 }
            .groupBy({ (_, words) -> words.sorted() }, { (key, _) -> key })
            .map { (words, keys) -> Person(words, keys) }
        val byWord = HashMap<String, MutableList<Person>>()
        people.forEach { person -> person.words.distinct().forEach { byWord.getOrPut(it) { ArrayList(2) } += person } }
        fun like(person: Person) = person.words.distinct().flatMap { byWord.getValue(it) }.distinct()
            .filter { it !== person && PersonNames.sameWords(person.words, it.words) }

        fullest = buildMap {
            val done = HashSet<Person>()
            for (person in people) {
                if (person in done) continue
                val all = like(person) + person
                // One of them could be yet another person: then none of them is taken for the others.
                val sure = all.all { one -> like(one).size == all.size - 1 }
                val group = if (sure) all else listOf(person)
                done += group
                val best = group.maxWith(compareBy<Person> { p -> p.words.sumOf { it.length } }.thenBy { it.words.size }).keys.first()
                group.flatMap { it.keys }.forEach { if (it != best) put(it, best) }
            }
        }
    }

    /** The key [key]'s person goes by: itself, for a shop and for someone who is always written the same way. */
    fun of(key: String): String = fullest[key] ?: key

    private class Person(val words: List<String>, val keys: List<String>)

    companion object {
        val NONE = SamePeople(emptyList())

        /** The people in [history]. */
        fun among(history: Iterable<Txn>): SamePeople {
            val times = LinkedHashMap<String, Int>()
            for (txn in history) {
                val name = txn.counterparty ?: continue
                val before = times[name]
                if (before != null) times[name] = before + 1 else if (PersonNames.isPerson(txn)) times[name] = 1
            }
            return SamePeople(times.entries.sortedByDescending { it.value }.map { MatchKeys.NAME + MatchKeys.normalize(it.key) })
        }
    }
}
