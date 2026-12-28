package app.myfinance.ui.home

import app.myfinance.data.Money
import app.myfinance.insights.Budget
import app.myfinance.pay.PayeeKind
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.activity.ActivityStateBuilder
import app.myfinance.ui.activity.FlowFilter
import app.myfinance.ui.activity.WalletFilter
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.pay.PayData
import app.myfinance.ui.pay.PayForm
import app.myfinance.ui.pay.PayUi
import app.myfinance.widget.WidgetContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is left today is one figure: wherever the app says it, it is the same. */
class SameFigureTest {
    private val data = SampleData
    private val plan = PlanSettings(salaryMinor = 865_000, savePercent = 20)

    private fun check(budgets: List<Budget>, byBudget: Boolean) {
        val home = HomeStateBuilder.build(
            data.summaries, data.binanceLedger, budgets, 0, data.today, zone = data.offset, bank = BankLink.NONE, binance = data.binanceState, plan = plan,
        )
        val left = home.left!!
        assertEquals(byBudget, left.goesByBudget)
        assertTrue("the day has cost something", left.takenMinor > 0)
        val day = ActivityStateBuilder.build(data.binanceLedger, data.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today).days.first { it.date == data.today }
        assertEquals("Activity's today", day.spentMinor, left.spentMinor)
        assertTrue("the page behind it lists what made it up", day.items.map { it.id }.containsAll(home.spentToday.map { it.id }))

        assertEquals("Budgets", left, BudgetsStateBuilder.build(data.binanceLedger, budgets, true, data.today, plan, data.summaries, data.binanceState).left)
        val known = PayData(data.summaries, data.binanceLedger, data.rules, data.settings, data.payees, plan = plan, binance = data.binanceState, budgets = budgets)
        assertEquals("Pay, before there is an amount", left, PayUi.build(PayForm(PayeeKind.NUMBER), known, data.today.atTime(21, 49)).left)
        assertEquals("the widget", Money.number(left.leftMinor, "RWF"), WidgetContent.from(home, hideAmounts = false, data.today.atTime(21, 49)).today)
    }

    @Test
    fun `by the budget`() = check(data.budgets, byBudget = true)

    @Test
    fun `by the money until payday`() = check(emptyList(), byBudget = false)
}
