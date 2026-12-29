package app.myfinance.ui.category

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.myfinance.insights.Categories
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The shops and people on a category's page, on the made-up half year. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h3200dp-mdpi", application = Application::class)
class CategoryPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val transport = CategoryStateBuilder.build(data.ledger, emptyList(), Categories.TRANSPORT.key, YearMonth.of(2026, 12), "RWF", data.today)

    @Test
    fun `the five that cost the most are there, the others one tap away, and each opens its own page`() {
        val opened = mutableListOf<String>()
        compose.setContent { MyFinanceTheme { CategoryContent(transport, onOpenPayee = { opened += it }) } }
        val names = transport.places.map { it.name }
        assertTrue("made for more than five, not ${names.size}", names.size > 5)
        // A payment further down can have the name as well: what is counted is how often each one stands on the page.
        fun onPage(name: String) = compose.onAllNodesWithText(name).fetchSemanticsNodes().size
        val before = names.map(::onPage)
        compose.onNodeWithText("All ${names.size}").assertIsDisplayed().performClick()
        assertEquals("only those that weren't there come", before.mapIndexed { i, n -> if (i < 5) n else n + 1 }, names.map(::onPage))
        compose.onNodeWithText("All ${names.size}").assertDoesNotExist()
        compose.onAllNodesWithText(names[5])[0].performClick()
        assertEquals(listOf(transport.places[5].matchKey), opened)
    }
}
