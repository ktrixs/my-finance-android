package app.myfinance.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/** Shows "850000" as "850,000" while you type; the field keeps digits only. */
internal object ThousandsSeparators : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        val out = StringBuilder()
        val toTransformed = IntArray(digits.length + 1)
        digits.forEachIndexed { i, c ->
            if (i > 0 && (digits.length - i) % 3 == 0) out.append(',')
            toTransformed[i] = out.length
            out.append(c)
        }
        toTransformed[digits.length] = out.length
        val shown = out.toString()
        return TransformedText(
            AnnotatedString(shown),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = toTransformed[offset.coerceIn(0, digits.length)]

                override fun transformedToOriginal(offset: Int): Int = shown.take(offset.coerceIn(0, shown.length)).count { it != ',' }
            },
        )
    }
}
