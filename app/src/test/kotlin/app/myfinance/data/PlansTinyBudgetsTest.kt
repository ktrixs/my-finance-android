package app.myfinance.data

import android.app.Application
import app.myfinance.data.db.BudgetEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A plan of before v0.5.4 could leave next to nothing for a category. The app takes such a budget out again, and none of yours. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PlansTinyBudgetsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { TestLedger(folder.root) }
    private val plan = 1_766_300_000_000

    @After
    fun close() = app.close()

    private fun left(vararg budgets: Triple<String, Long, Long>): Map<String, Long> = runBlocking {
        budgets.forEach { (key, limit, at) -> app.db.budgets().upsert(BudgetEntity(key, "RWF", limit, at)) }
        app.analytics.dropPlansTinyBudgets()
        app.db.budgets().all().associate { it.categoryKey to it.limitMinor }
    }

    @Test
    fun `what a plan gave next to nothing goes, and the rest of it stays`() = assertEquals(
        mapOf(BudgetEntity.ALL to 160_000L, "transport" to 50_000L, "groceries" to 2_000L),
        left(Triple(BudgetEntity.ALL, 160_000, plan), Triple("transport", 50_000, plan), Triple("groceries", 2_000, plan), Triple("eating_out", 500, plan), Triple("fun", 1_000, plan)),
    )

    @Test
    fun `one you typed yourself stays, however small`() = assertEquals(
        mapOf(BudgetEntity.ALL to 160_000L, "transport" to 50_000L, "eating_out" to 500L),
        left(Triple(BudgetEntity.ALL, 160_000, plan), Triple("transport", 50_000, plan), Triple("eating_out", 500, plan + 86_400_000)),
    )

    @Test
    fun `a small monthly budget is yours too`() = assertEquals(
        mapOf(BudgetEntity.ALL to 1_500L, "transport" to 50_000L),
        left(Triple(BudgetEntity.ALL, 1_500, plan), Triple("transport", 50_000, plan)),
    )
}
