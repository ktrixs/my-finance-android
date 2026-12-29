package app.myfinance.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The small line under a name, with a dot between its parts: each part in one piece where there is room for the longest,
 * and never a word cut in two where there isn't. With real text sizes, since that is what it goes by.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-xxhdpi", application = Application::class)
class DottedLineTest {
    @get:Rule
    val compose = createComposeRule()

    private val parts = listOf("Every month", "Education payments", "part paid on 15\u00A0Dec")

    private fun show(room: Dp) = compose.setContent { MyFinanceTheme { Box(Modifier.width(room)) { DottedLine(parts) } } }

    /** The text of each line as it is laid out. */
    private fun SemanticsNodeInteraction.lines(): List<String> {
        val results = ArrayList<TextLayoutResult>()
        fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val layout = results.single()
        val text = layout.layoutInput.text.text
        return (0 until layout.lineCount).map { text.substring(layout.getLineStart(it), layout.getLineEnd(it)) }
    }

    @Test
    fun `with room for the longest part each stays in one piece and a line ends after a dot`() {
        show(200.dp)
        val line = compose.onNodeWithText("Every\u00A0month\u00A0· Education\u00A0payments\u00A0· part\u00A0paid\u00A0on\u00A015\u00A0Dec")
        line.assertIsDisplayed()
        val lines = line.lines()
        assertTrue("$lines", lines.size > 1)
        assertTrue("$lines", lines.dropLast(1).all { it.endsWith("· ") })
    }

    @Test
    fun `with less room than that its words go over two lines, and no word is cut in two`() {
        // Beside "15,000 RWF to go" on a phone 360 dp wide: held in one piece, "Education payments" was cut after "paym".
        show(100.dp)
        val line = compose.onNodeWithText("Every month\u00A0· Education payments\u00A0· part paid on 15\u00A0Dec")
        line.assertIsDisplayed()
        val lines = line.lines()
        assertTrue("$lines", lines.size > 2)
        assertTrue("$lines", lines.dropLast(1).all { it.endsWith(" ") })
        assertTrue("$lines", lines.none { it.startsWith("·") })
    }

    @Test
    fun `no line begins with the dot, whichever way it is put together`() {
        assertEquals("Every\u00A0month\u00A0· Education\u00A0payments", dotted(listOf("Every month", "Education payments")))
        assertEquals("Every month\u00A0· Education payments", dotted(listOf("Every month", "Education payments"), whole = false))
    }
}
