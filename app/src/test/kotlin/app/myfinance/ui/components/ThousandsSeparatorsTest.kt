package app.myfinance.ui.components

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class ThousandsSeparatorsTest {
    private fun shown(digits: String) = ThousandsSeparators.filter(AnnotatedString(digits))

    @Test
    fun `groups digits in threes`() {
        assertEquals("", shown("").text.text)
        assertEquals("850", shown("850").text.text)
        assertEquals("8,500", shown("8500").text.text)
        assertEquals("850,000", shown("850000").text.text)
        assertEquals("1,250,000", shown("1250000").text.text)
    }

    @Test
    fun `the cursor maps both ways and stays in range`() {
        for (digits in listOf("", "7", "8500", "850000", "1250000", "9999999999")) {
            val out = shown(digits)
            val map = out.offsetMapping
            for (i in 0..digits.length) {
                val t = map.originalToTransformed(i)
                assert(t in 0..out.text.length) { "$digits: $i -> $t" }
                assertEquals("$digits: back from $t", i, map.transformedToOriginal(t))
            }
            for (t in 0..out.text.length) {
                assert(map.transformedToOriginal(t) in 0..digits.length)
            }
        }
        // After "850" the cursor sits after the comma, ready for the next digit.
        assertEquals(4, shown("850000").offsetMapping.originalToTransformed(3))
    }
}
