package app.myfinance.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.unbroken

// What gives way when the text is set large on the phone, or its screen is narrow.

/**
 * [style] for [texts] of one line each that have [room]: as it is, or just small enough for the longest of them. Names
 * side by side so stay the same size as each other, where a large text size on the phone leaves them too little room.
 */
@Composable
fun rememberFitting(texts: List<String>, style: TextStyle, room: Dp): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(measurer, density, texts, style, room) {
        val widest = texts.maxOf { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width }
        val part = with(density) { room.toPx() } / widest
        // By its size on screen: Android makes large text grow less than small text.
        fun smaller(size: TextUnit) = if (size.isSp) with(density) { (size.toPx() * part * 0.98f).toSp() } else size
        if (part >= 1f) return@remember style
        style.copy(fontSize = smaller(style.fontSize), letterSpacing = smaller(style.letterSpacing), lineHeight = smaller(style.lineHeight))
    }
}

/** One line, or as many as [lines], that gets smaller where it would be cut, down to what small print is without large text. */
@Composable
fun Shrinking(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, lines: Int = 1) {
    val least = with(LocalDensity.current) { 10.dp.toSp() }
    Text(
        text,
        modifier,
        color = color,
        style = style,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = least, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}

/** The room that the longest of [texts] takes on one line. */
@Composable
fun rememberWidest(texts: List<String>, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(measurer, density, texts, style) {
        with(density) { texts.maxOf { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width }.toDp() }
    }
}

/** The room for the name of each of [count] things side by side, [apart], across the screen without its [edges] or [most] of it. */
@Composable
fun roomBeside(count: Int, most: Dp = Dp.Infinity, apart: Dp = 4.dp, edges: Dp = ScreenPadding): Dp {
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return minOf(window - edges * 2, most) / count - apart
}

/** Whether text is set large on this phone. */
@Composable
@ReadOnlyComposable
fun largeText(): Boolean = LocalDensity.current.fontScale >= LARGE_TEXT

/** How many lines there are for a name in a list: large text would cut most names after one. */
@Composable
@ReadOnlyComposable
fun nameLines(): Int = if (largeText()) 2 else 1

/** What of [names] side by side has to fit on one line: all of each, or with large text a word, over [nameLines]. */
@Composable
@ReadOnlyComposable
fun linesOf(names: List<String>): List<String> = if (largeText()) names.flatMap { it.split(' ') } else names

/**
 * Whether the screen is too narrow, for the size its text is set to, to have words and a figure beside each other. [roomy] is
 * how wide it has to be for that at the usual text size.
 */
@Composable
@ReadOnlyComposable
fun tightRows(roomy: Dp = ROOMY): Boolean = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() < roomy * (16.sp.toDp() / 16.dp) }

/** The name of what a row in a list is about. */
@Composable
fun RowName(name: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, lines: Int = nameLines()) =
    Text(name, modifier, color = color, style = MaterialTheme.typography.titleMedium, maxLines = lines, overflow = TextOverflow.Ellipsis)

/**
 * The small line under a name in a list, made of [parts] with a dot between them: "Every month · Education payments". Each part
 * stays in one piece and a line ends only after a dot, as long as the longest part fits the room there is. In less room than that
 * the words of a part go over two lines, because a part held in one piece would then be cut in the middle of a word.
 */
@Composable
fun DottedLine(parts: List<String>, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodySmall
    BoxWithConstraints(modifier) {
        val whole = rememberWidest(parts.map { it.unbroken() + CAPTION_DOT.trimEnd() }, style) <= maxWidth
        Text(dotted(parts, whole), style = style, color = AppTheme.colors.muted)
    }
}

/** [parts] with a dot between them. No line begins with the dot, and where each part is [whole] a line ends only after one. */
fun dotted(parts: List<String>, whole: Boolean = true): String = parts.joinToString(CAPTION_DOT) { if (whole) it.unbroken() else it }

/** Between the parts of a caption: a line may end after it. */
const val CAPTION_DOT = "\u00A0· "

/**
 * The [words] of a row in a list, and at its [end] how much: beside each other, or under each other where rows are tight, which
 * is on a screen less than [roomy] wide at the usual text size.
 */
@Composable
fun RowScope.WordsAndEnd(end: @Composable ColumnScope.() -> Unit, roomy: Dp = ROOMY, words: @Composable ColumnScope.() -> Unit) {
    if (tightRows(roomy)) {
        Column(Modifier.weight(1f)) {
            words()
            Spacer(Modifier.height(4.dp))
            end()
        }
    } else {
        Column(Modifier.weight(1f), content = words)
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End, content = end)
    }
}

private const val LARGE_TEXT = 1.25f

/** How wide a screen has to be for words and a figure beside each other, at the usual text size. */
private val ROOMY = 270.dp

/**
 * The same for a row that ends with words of its own ("15,000 RWF to go") beside a [DottedLine] of several parts: on less
 * than this the line is squeezed into a few letters a row, and its words are cut in two.
 */
val ROOMY_FOR_WORDS_AT_THE_END = 340.dp
