package app.myfinance.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import app.myfinance.insights.Hue
import app.myfinance.ui.components.note
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whether words can be read on every colour of the app, by what WCAG asks of them: a contrast of 4.5 to 1. */
class ContrastTest {
    private fun reads(what: String, ink: Color, on: Color) {
        val (light, dark) = listOf(ink.compositeOver(on).luminance(), on.luminance()).sortedDescending()
        val contrast = (light + 0.05f) / (dark + 0.05f)
        assertTrue("$what: $contrast", contrast >= 4.5f)
    }

    private fun inBoth(check: (mode: String, colors: AppColors) -> Unit) {
        for (dark in listOf(false, true)) check(if (dark) "dark" else "light", colorsOf(dark))
    }

    @Test
    fun `on every note, also where its pattern is`() = inBoth { mode, colors ->
        val notes = Hue.entries.associate { it.name to colors.note(it) } +
            mapOf("MoMo" to colors.momo, "I&M" to colors.bank, "MoKash" to colors.mokash, "Binance" to colors.binance, "paid" to colors.paid, "app" to colors.app)
        for ((name, note) in notes) {
            for (paper in listOf(note.paper, note.pattern)) {
                reads("$mode $name", note.ink, paper)
                reads("$mode $name, quiet", note.quietInk(), paper)
            }
        }
    }

    @Test
    fun `on the page and on what stands out from it`() = inBoth { mode, colors ->
        val inks = mapOf("ink" to colors.ink, "muted" to colors.muted, "money in" to colors.moneyIn, "warning" to colors.warning, "bad" to colors.bad)
        for ((name, ink) in inks) for (paper in listOf(colors.page, colors.box)) reads("$mode $name", ink, paper)
        reads("$mode button", colors.onInk, colors.ink)
        reads("$mode tab", colors.muted, colors.bar)
        reads("$mode open tab", colors.ink, colors.bar)
        reads("$mode what has just come in", colors.ink, colors.news)
    }

    /** How far a category's budget is over stands on the category's own colour. */
    @Test
    fun `over a budget`() = inBoth { mode, colors ->
        reads("$mode over", colors.bad, colors.page)
        reads("$mode over", colors.page, colors.bad)
    }

    @Test
    fun `on the sky, also where a ray is`() = inBoth { mode, colors ->
        val land = colors.land
        for (paper in listOf(land.sky, land.ray, land.box)) {
            reads("$mode ink", land.ink, paper)
            reads("$mode muted", land.muted, paper)
        }
    }
}
