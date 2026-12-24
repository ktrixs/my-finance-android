package app.myfinance.insights

import app.myfinance.parser.Direction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random

/**
 * Names, rule keys and keywords are worked out letter by letter, because that happens for every saved
 * transaction. These tests hold them to the regular expressions they replaced, on made-up texts that mix the
 * kinds of words, dates and marks that messages contain.
 */
class LetterByLetterTest {
    private val random = Random(2026)

    @Test
    fun `text is normalized as before`() = repeat(TEXTS) {
        val text = text()
        assertEquals(Patterns.normalize(text), MatchKeys.normalize(text), "for <$text>")
    }

    @Test
    fun `a rule's key leaves out the same dates as before`() = repeat(TEXTS) {
        val text = text()
        val txn = TestTxns.txn(LocalDate.of(2026, 12, 22), 1_000, description = text)
        assertEquals(Patterns.descriptionKey(text), MatchKeys.of(txn), "for <$text>")
    }

    @Test
    fun `names are shown as before`() = repeat(TEXTS) {
        // Mostly capitals, because a name with any small letter is left as written.
        val text = text().let { if (random.nextInt(4) > 0) it.uppercase(Locale.ROOT) else it }
        assertEquals(Patterns.display(text), Names.display(text), "for <$text>")
    }

    @Test
    fun `keywords give the same category as before`() {
        val found = mutableSetOf<String>()
        repeat(TEXTS) {
            val text = MatchKeys.normalize(text())
            Direction.entries.forEach { direction ->
                val expected = Patterns.keyword(text, direction)
                assertEquals(expected, Keywords.match(text, direction, bankCharges = true), "for <$text>, $direction")
                expected?.let { found += it.key }
            }
        }
        assertTrue(found.size > 15, "the made-up texts should reach most categories, not only $found")
    }

    @Test
    fun `every keyword is found on its own`() {
        listOf(Direction.DEBIT to Keywords.debit, Direction.CREDIT to Keywords.credit).forEach { (direction, entries) ->
            entries.flatMap { it.words }.forEach { word ->
                assertEquals(Patterns.keyword(word, direction), Keywords.match(word, direction, bankCharges = true), word)
                assertEquals(word, MatchKeys.normalize(word), "keywords are looked for in normalized text")
            }
        }
    }

    /** One to six words, months, numbers and marks, some joined without a space. */
    private fun text(): String = buildString {
        repeat(random.nextInt(1, 7)) {
            append(WORDS.random(random))
            append(BETWEEN.random(random))
        }
    }

    /** How these were written before, kept here to compare with. */
    private object Patterns {
        private val nonWord = Regex("""[^A-Z0-9& ]""")
        private val spaces = Regex("""\s+""")
        private val digits = Regex("""\d+""")
        private val marks = Regex("""\p{M}+""")
        private val months = Regex(
            """\b(JAN(UARY)?|FEB(RUARY)?|MAR(CH)?|APR(IL)?|MAY|JUNE?|JULY?|AUG(UST)?|SEPT?(EMBER)?|OCT(OBER)?|NOV(EMBER)?|DEC(EMBER)?)\b""",
        )
        private val namePart = Regex("""[\p{L}\p{N}&]+""")
        private val debit = Keywords.debit.map { it.category to wholeWords(it.words) }
        private val credit = Keywords.credit.map { it.category to wholeWords(it.words) }

        private fun wholeWords(words: List<String>) =
            Regex("""(?<![A-Z0-9])(""" + words.joinToString("|") { Regex.escape(it) } + """)(?![A-Z0-9])""")

        fun normalize(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "")
                .uppercase(Locale.ROOT).replace(nonWord, " ").replace(spaces, " ").trim()

        fun descriptionKey(text: String): String? =
            normalize(text).replace(digits, " ").replace(months, " ").replace(spaces, " ").trim()
                .takeIf { it.length >= 3 }?.let { "d:$it" }

        fun keyword(text: String, direction: Direction): Category? =
            (if (direction == Direction.DEBIT) debit else credit).firstOrNull { it.second.containsMatchIn(text) }?.first

        fun display(raw: String): String {
            val text = raw.trim().replace(spaces, " ")
            if (text.none { it.isLetter() } || text.any { it.isLowerCase() }) return text
            return text.split(' ').joinToString(" ") { word ->
                if (word.uppercase(Locale.ROOT) in Names.KEEP_CAPS || word.any { it.isDigit() }) {
                    word
                } else {
                    namePart.replace(word) { m ->
                        val part = m.value
                        if (part.uppercase(Locale.ROOT) in Names.KEEP_CAPS || part.length == 1) part
                        else part.first() + part.substring(1).lowercase(Locale.ROOT)
                    }
                }
            }
        }
    }

    private companion object {
        const val TEXTS = 20_000

        val BETWEEN = listOf(" ", " ", " ", " ", "  ", "", "-", "/", ".", ", ", "'", " & ", "&", "\t", ": ", " (", ") ")

        val WORDS = (Keywords.debit + Keywords.credit).flatMap { it.words } + listOf(
            "JAN", "January", "FEB", "MARCH", "Apr", "MAY", "June", "JULY", "AUG", "SEP", "SEPT", "September", "OCT",
            "November", "DEC", "MAYOR", "MARCHE", "DECO", "2026", "24", "7", "0788", "B12", "12DEC", "DEC26", "3RD",
            "ERIC", "Habimana", "KALISA", "NEZA", "Neza", "I&M", "MTN", "RRA", "O'NEIL", "JEAN-PAUL", "J", "Z",
            "Café", "ÉCOLE", "MÜLLER", "Ñandu", "STRAßE", "ŒUVRE", "Ⅻ", "½", "№", "*", "#", "", "PAID", "PAYE", "TO", "FROM",
        )
    }
}
