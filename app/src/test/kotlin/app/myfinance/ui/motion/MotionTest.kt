package app.myfinance.ui.motion

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A screen on its way out of the card that was tapped. */
class OpeningTest {
    private val window = Size(720f, 1560f)
    private val card = Origin(Rect(32f, 300f, 688f, 560f), corner = 48f)

    private fun at(open: Float, pictured: Boolean = false) = Opening.at(card, window, open, screenCorner = 56f, pictured)

    @Test
    fun `it starts out exactly over what was tapped`() {
        val start = at(0f)
        assertEquals(card.bounds.left, start.left, 0.01f)
        assertEquals(card.bounds.top, start.top, 0.01f)
        assertEquals(card.bounds.width, window.width * start.scale, 0.01f)
        assertEquals(card.bounds.height, start.height * start.scale, 0.01f)
        assertEquals("as round as the card", card.corner, start.corner * start.scale, 0.01f)
        assertEquals("not there yet", 0f, start.alpha, 0f)
    }

    @Test
    fun `it ends as the whole window, with square corners`() {
        val end = at(1f)
        assertEquals(Opening(left = 0f, top = 0f, scale = 1f, height = window.height, corner = 0f, alpha = 1f), end)
        assertEquals(1f, Opening.wordsAt(1f), 0f)
    }

    @Test
    fun `it stays inside the window and only grows on the way`() {
        var before = at(0f)
        for (step in 1..100) {
            val now = at(step / 100f)
            assertTrue(now.left >= 0f && now.top >= 0f)
            assertTrue(now.left + window.width * now.scale <= window.width + 0.01f)
            assertTrue(now.top + now.height * now.scale <= window.height + 0.01f)
            assertTrue(now.scale >= before.scale && now.height * now.scale >= before.height * before.scale)
            before = now
        }
    }

    @Test
    fun `its words never show through those of the card underneath`() {
        for (step in 0..100) {
            val open = step / 100f
            if (at(open).alpha < 1f) assertEquals("at $open", 0f, Opening.wordsAt(open), 0f)
        }
    }

    @Test
    fun `with a picture of the card on it, it is the card itself that grows`() {
        assertEquals(at(0f).copy(alpha = 1f), at(0f, pictured = true))
        assertEquals(1f, Opening.pictureAt(0f), 0f)
        for (step in 0..100) {
            val open = step / 100f
            assertEquals("nothing underneath shows through at $open", 1f, at(open, pictured = true).alpha, 0f)
            assertTrue("the picture or the page can be seen at $open", Opening.pictureAt(open) + Opening.wordsAt(open) > 0.5f)
        }
        assertEquals("gone long before the page is there", 0f, Opening.pictureAt(0.5f), 0f)
    }
}

/** The digits of an amount turning from one figure to the next. */
class RollingTest {
    private val figures = listOf("0", "950", "1,050", "865,000", "2,883,883", "\u22121,091,870", "+223,230", "288.92", "12.0", "\u2022\u2022\u2022\u2022\u2022\u2022")

    @Test
    fun `every place goes from what stood there to what will`() {
        for (from in figures) for (to in figures) {
            val wheels = Wheels.between(from, to)
            assertEquals(from, wheels.reversed().mapNotNull { it.from }.joinToString(""))
            assertEquals(to, wheels.reversed().mapNotNull { it.to }.joinToString(""))
            wheels.filter { it.turns }.forEach { wheel ->
                assertEquals((wheel.from ?: '0') - '0', wheel.at(0f).toInt().mod(10))
                assertEquals((wheel.to ?: '0') - '0', wheel.at(1f).toInt().mod(10))
            }
        }
    }

    @Test
    fun `the units stay the units when a number gets longer`() {
        val wheels = Wheels.between("950", "1,050")
        assertEquals(listOf('0' to '0', '5' to '5', '9' to '0', null to ',', null to '1'), wheels.map { it.from to it.to })
        assertEquals("only the comma doesn't turn", listOf(true, true, true, false, true), wheels.map { it.turns })
    }

    @Test
    fun `more turns up and less turns down, also for money that went out`() {
        for ((less, more) in listOf("1,200" to "3,400", "\u22121,200" to "\u22123,400", "\u22120,000,000" to "\u22121,091,870", "999" to "1,000")) {
            assertTrue("$less to $more", Wheels.between(less, more).filter { it.turns }.all { it.at(1f) >= it.at(0f) })
            assertTrue("$more to $less", Wheels.between(more, less).filter { it.turns }.all { it.at(1f) <= it.at(0f) })
        }
    }

    @Test
    fun `money going out never shows more than it is on the way up from nothing`() {
        val largest = Wheels.between("\u22120,000,000", "\u22121,091,870").last { it.turns }
        for (step in 0..100) assertTrue(largest.at(step / 100f) <= 1f)
    }

    @Test
    fun `the units settle last, and all of them get there`() {
        for (count in 1..9) {
            for (i in 0 until count) {
                assertEquals(0f, Wheels.turnOf(i, count, 0f), 0f)
                assertEquals(1f, Wheels.turnOf(i, count, 1f), 0f)
            }
            val halfWay = List(count) { Wheels.turnOf(it, count, 0.5f) }
            assertEquals(halfWay.sorted(), halfWay)
        }
    }
}

/** An amount while it is typed: which of its characters stay, and which come and go. */
class TypingTest {
    private fun digits(vararg places: Int) = places.map { Mark.Digit(it) }.toSet<Mark>()

    @Test
    fun `every character has its own mark, and nothing typed yet is a nought`() {
        assertEquals(listOf(Mark.Nought, Mark.Suffix), Mark.of(""))
        assertEquals(listOf(Mark.Digit(0), Mark.Comma(1), Mark.Digit(1), Mark.Digit(2), Mark.Digit(3), Mark.Suffix), Mark.of("1,250"))
    }

    @Test
    fun `the digits you typed stay the same ones, while the comma finds a new place`() {
        assertEquals(digits(0, 1, 2, 3) + Mark.Suffix, Mark.staying("1,250", "12,500"))
        assertEquals("taken back", digits(0, 1, 2, 3) + Mark.Suffix, Mark.staying("12,500", "1,250"))
        assertEquals("a comma that fits both", digits(0, 1, 2, 3, 4, 5) + Mark.Comma(3) + Mark.Suffix, Mark.staying("125,000", "125,000,000").minus(Mark.Comma(6)))
    }

    @Test
    fun `another amount altogether comes as a whole`() {
        assertEquals(setOf<Mark>(Mark.Suffix), Mark.staying("1,250", "5,000"))
        assertEquals(setOf<Mark>(Mark.Suffix), Mark.staying("", "5"))
        assertEquals(setOf<Mark>(Mark.Suffix), Mark.staying("5", ""))
    }
}

/** Columns and lines on their way to new figures. */
class MovingTest {
    private fun Moving.toList() = List(size) { get(it) }

    @Test
    fun `columns rise from nothing, one after another`() = runBlocking {
        val heights = floatArrayOf(10f, 10f, 10f, 10f)
        val columns = Moving(heights, line = false, there = false)
        assertEquals(listOf(0f, 0f, 0f, 0f), columns.toList())
        val time = columns.moveTo(heights)
        time.snapTo(0.3f)
        val risen = columns.toList()
        assertEquals(risen.sortedDescending(), risen)
        assertTrue(risen.first() > risen.last())
        time.snapTo(1f)
        assertEquals(heights.toList(), columns.toList())
    }

    @Test
    fun `new figures are reached from where the columns are, without a jump`() = runBlocking {
        val columns = Moving(floatArrayOf(4f, 8f), line = false, there = false)
        columns.moveTo(floatArrayOf(4f, 8f)).snapTo(0.4f)
        val halfWay = columns.toList()
        val time = columns.moveTo(floatArrayOf(20f, 0f))
        assertEquals(halfWay, columns.toList())
        time.snapTo(1f)
        assertEquals(listOf(20f, 0f), columns.toList())
    }

    @Test
    fun `a chart with more or fewer columns goes on with the ones it has`() = runBlocking {
        val columns = Moving(floatArrayOf(4f, 8f), line = false, there = true)
        val more = columns.moveTo(floatArrayOf(4f, 8f, 6f))
        assertEquals("the new one rises from nothing", listOf(4f, 8f, 0f), columns.toList())
        more.snapTo(1f)
        columns.moveTo(floatArrayOf(5f)).snapTo(1f)
        assertEquals(listOf(5f), columns.toList())
    }

    @Test
    fun `a line told with more points is still the same line`() {
        val line = floatArrayOf(0f, 10f, 4f)
        assertArrayEquals(floatArrayOf(0f, 5f, 10f, 7f, 4f), line.stretchedTo(5), 0.001f)
        assertArrayEquals(line, line.stretchedTo(5).stretchedTo(3), 0.001f)
        assertArrayEquals(line, line.stretchedTo(3), 0f)
        assertArrayEquals(floatArrayOf(4f), line.stretchedTo(1), 0f)
        assertArrayEquals(floatArrayOf(0f, 0f), floatArrayOf().stretchedTo(2), 0f)
    }

    @Test
    fun `a line starts from nothing to show and gets its first points at once`() = runBlocking {
        val line = Moving(floatArrayOf(), line = true, there = true)
        val time = line.moveTo(floatArrayOf(3f, 5f))
        assertEquals(listOf(3f, 5f), line.toList())
        time.snapTo(1f)
        assertEquals(listOf(3f, 5f), line.toList())
    }
}
