package app.myfinance.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.theme.MyFinanceTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What stands under a payment the app can't tell the category of. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-xxhdpi", application = Application::class)
class SortHereTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val row = data.ledger.rows.first { it.unsorted }
    private val ask = data.ledger.ask(row, data.today)!!
    private var item by mutableStateOf(row.toItem().copy(ask = ask))
    private val filed = mutableStateOf(emptyMap<Long, JustFiled>())
    private val picked = mutableListOf<Category>()
    private var more = 0
    private var undone: Long? = null

    private val sorting = Sorting(filed, onFile = { _, category -> picked += category }, onMore = { more++ }, onUndo = { undone = it })

    private fun show() = compose.setContent {
        MyFinanceTheme(false) {
            CompositionLocalProvider(LocalSorting provides sorting) { Column { PaymentRow(item, onClick = {}, Modifier.testTag("payment")) } }
        }
    }

    private fun file(category: String) = compose.onNodeWithContentDescription("File under $category")

    private val others get() = compose.onNodeWithContentDescription("Another category")

    @Test
    fun `one tap on a likely category files it`() {
        show()
        assertEquals(listOf(Categories.GROCERIES, Categories.SHOPPING, Categories.EATING_OUT), ask.likely)
        file("Groceries").assertIsDisplayed().performClick()
        assertEquals(listOf(Categories.GROCERIES), picked)
        others.performClick()
        assertEquals(1, more)
    }

    @Test
    fun `all of them are large enough for a finger`() {
        show()
        listOf(file("Groceries"), file("Shopping"), file("Eating out")).forEach { it.assertHeightIsAtLeast(47.5.dp).assertWidthIsAtLeast(48.dp) }
        others.assertHeightIsAtLeast(47.5.dp)
        val end = others.getUnclippedBoundsInRoot().right
        assertTrue("$end", end <= 411.dp - 12.dp)
    }

    @Test
    fun `what was filed says so, and can be taken back`() {
        show()
        val before = compose.onNodeWithTag("payment").getUnclippedBoundsInRoot().bottom
        filed.value = mapOf(item.id to JustFiled(item.id, Categories.GROCERIES, everyTime = true, others = 22))
        item = item.copy(category = Categories.GROCERIES, ask = null)
        compose.onNodeWithText("Filed, and the 22 before too").assertIsDisplayed()
        file("Groceries").assertDoesNotExist()
        val after = compose.onNodeWithTag("payment").getUnclippedBoundsInRoot().bottom
        assertTrue("what is below doesn't jump: $before to $after", abs((after - before).value) <= 1)
        compose.onNodeWithText("Undo").performClick()
        assertEquals(item.id, undone)
    }

    @Test
    fun `what was taken back is asked about again, before the list knows it`() {
        show()
        val what = JustFiled(item.id, Categories.GROCERIES, everyTime = true)
        filed.value = mapOf(item.id to what)
        item = item.copy(category = Categories.GROCERIES, ask = null)
        compose.onNodeWithText("Undo").assertIsDisplayed()
        filed.value = mapOf(item.id to what.copy(takenBack = true))
        file("Groceries").assertIsDisplayed()
        compose.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test
    fun `on another page the payment is like any other`() {
        show()
        filed.value = mapOf(item.id to JustFiled(item.id, Categories.GROCERIES, everyTime = true))
        item = item.copy(category = Categories.GROCERIES, ask = null)
        compose.onNodeWithText("Undo").assertIsDisplayed()
        filed.value = emptyMap()
        compose.waitForIdle()
        compose.onNodeWithText("Undo").assertDoesNotExist()
        file("Groceries").assertDoesNotExist()
        val height = compose.onNodeWithTag("payment").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue("$height", height < 70.dp)
    }

    @Test
    fun `another payment being filed changes nothing here`() {
        show()
        filed.value = mapOf(item.id + 1 to JustFiled(item.id + 1, Categories.GROCERIES, everyTime = true))
        file("Shopping").assertIsDisplayed()
        compose.onNodeWithText("Undo").assertDoesNotExist()
    }

    /** Filing another payment can change what is the likeliest here, just as you are about to tap. */
    @Test
    fun `the likely ones stay where they are`() {
        show()
        val before = listOf(file("Groceries"), file("Shopping"), file("Eating out")).map { it.getUnclippedBoundsInRoot() }
        item = item.copy(ask = ask.copy(likely = listOf(Categories.EATING_OUT, Categories.GROCERIES, Categories.TRANSPORT)))
        compose.waitForIdle()
        assertEquals(before, listOf(file("Groceries"), file("Shopping"), file("Eating out")).map { it.getUnclippedBoundsInRoot() })
    }

    @Test
    @Config(qualifiers = "w320dp-h592dp-xhdpi")
    fun `what has no room on a small phone is behind the other button`() {
        show()
        file("Groceries").assertIsDisplayed()
        file("Shopping").assertIsDisplayed()
        file("Eating out").assertIsNotDisplayed()
        others.assertIsDisplayed()
    }
}
