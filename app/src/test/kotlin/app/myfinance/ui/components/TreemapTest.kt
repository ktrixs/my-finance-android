package app.myfinance.ui.components

import androidx.compose.ui.geometry.Rect
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryTotal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TreemapTest {
    private val names = listOf(
        Categories.HOME_RENT, Categories.GROCERIES, Categories.TRANSPORT, Categories.HEALTH, Categories.EDUCATION,
        Categories.EATING_OUT, Categories.SHOPPING, Categories.AIRTIME_DATA, Categories.FEES, Categories.BETTING,
    )

    private fun totals(vararg amounts: Long): List<CategoryTotal> {
        val sum = amounts.sum().coerceAtLeast(1)
        return amounts.mapIndexed { i, amount -> CategoryTotal(names[i], amount, 1, (amount * 100 / sum).toInt(), 0) }
    }

    @Test
    fun `every field is as large as its share, and they fill the map without lying over each other`() {
        val values = listOf(500.0, 260.0, 90.0, 80.0, 40.0, 30.0)
        for ((width, height) in listOf(380f to 230f, 230f to 380f, 700f to 120f)) {
            val fields = squares(values, width, height)
            assertEquals(values.size, fields.size)
            fields.zip(values).forEach { (field, value) ->
                assertEquals(value / values.sum(), (field.width * field.height / (width * height)).toDouble(), 0.001)
                assertTrue("$field stays on the map", field.left > -0.5f && field.top > -0.5f && field.right < width + 0.5f && field.bottom < height + 0.5f)
            }
            for (i in fields.indices) for (j in 0 until i) assertTrue("${fields[i]} and ${fields[j]}", apart(fields[i], fields[j]))
        }
    }

    @Test
    fun `no field is a sliver where the shares are alike`() {
        squares(List(6) { 1.0 }, 380f, 230f).forEach { assertTrue("$it", it.width / it.height in 0.4f..2.5f) }
    }

    @Test
    fun `there is nothing to draw without spending or room`() {
        assertEquals(listOf(Rect.Zero, Rect.Zero), squares(listOf(0.0, 0.0), 380f, 230f))
        assertEquals(listOf(Rect.Zero), squares(listOf(5.0), 0f, 230f))
        assertEquals(emptyList<MapPart>(), mapParts(emptyList()))
        assertEquals(emptyList<MapPart>(), mapParts(totals(0, 0)))
    }

    @Test
    fun `categories large enough to tap each have a field, the largest first`() {
        val parts = mapParts(totals(200, 500, 300))
        assertEquals(listOf(500L, 300L, 200L), parts.map { it.minor })
        assertEquals(listOf(names[1], names[2], names[0]).map(Category::key), parts.map { it.key })
        assertTrue(parts.all { it.others == 0 })
    }

    @Test
    fun `the smallest go together in one field that can be tapped, and nothing is lost`() {
        val categories = totals(600, 250, 100, 20, 10, 8, 6, 4, 1, 1)
        val parts = mapParts(categories)
        val rest = parts.single { it.total == null }
        assertEquals(categories.sumOf { it.amountMinor }, parts.sumOf { it.minor })
        assertEquals(categories.size, parts.count { it.total != null } + rest.others)
        assertEquals(100, parts.sumOf { it.percent })
        // Together they are no smaller than the smallest that has a field of its own needs to be.
        assertTrue("${rest.minor}", rest.minor >= 50)
        assertNull(parts.firstOrNull { it.total != null && it.minor < 50 })
    }

    private fun apart(a: Rect, b: Rect) = a.right <= b.left + 0.5f || b.right <= a.left + 0.5f || a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f
}
