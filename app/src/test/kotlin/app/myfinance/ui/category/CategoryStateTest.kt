package app.myfinance.ui.category

import app.myfinance.data.Ledger
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.screenshots.SampleData
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a category's page lists when a payment is filed from it, on the made-up half year. */
class CategoryStateTest {
    private val data = SampleData
    private val december = YearMonth.of(2026, 12)

    /** The newest payment that has no category. */
    private val row = data.ledger.rows.first { it.unsorted }
    private val before = other(data.ledger)

    private fun other(ledger: Ledger, vararg justFiled: Long) =
        CategoryStateBuilder.build(ledger, emptyList(), Categories.OTHER.key, december, "RWF", data.today, justFiled.toSet())

    /** The same with that one filed under Groceries, and it alone. */
    private val filed = data.ledger.copy(
        rows = data.ledger.rows.map {
            if (it.id != row.id) it else it.copy(categorized = it.categorized.copy(category = Categories.GROCERIES, source = CategorySource.YOU), inRwf = it.inRwf.copy(category = Categories.GROCERIES))
        },
    )

    @Test
    fun `Other spending asks once about each payee`() {
        assertEquals(listOf("Kamaliza Trading", "Inzozi Ltd"), before.days.flatMap { it.items }.filter { it.ask != null }.map { it.title })
        val groceries = CategoryStateBuilder.build(data.ledger, emptyList(), Categories.GROCERIES.key, december, "RWF", data.today)
        assertEquals("what is filed isn't asked about", emptyList<Any>(), groceries.days.flatMap { it.items }.mapNotNull { it.ask })
    }

    @Test
    fun `what was just filed is still listed, and counts no longer`() {
        val amount = row.entity.amountMinor
        val after = other(filed, row.id)
        assertEquals(before.days.flatMap { it.items }.map { it.id }, after.days.flatMap { it.items }.map { it.id })
        assertNull(after.days.flatMap { it.items }.first { it.id == row.id }.ask)
        assertEquals(before.count - 1, after.count)
        assertEquals(before.totalMinor - amount, after.totalMinor)
        assertEquals("nor on its day", 0L, after.days.first().spentMinor)
        assertEquals(10_000L, before.days.first().spentMinor)
        // On another page it is gone.
        assertEquals(before.count - 1, other(filed).days.sumOf { it.items.size })
    }
}
