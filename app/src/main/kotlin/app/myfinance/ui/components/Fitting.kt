package app.myfinance.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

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

/** The room for the name of each of [count] things side by side, [apart], across the whole screen or [most] of it. */
@Composable
fun roomBeside(count: Int, most: Dp = Dp.Infinity, apart: Dp = 4.dp): Dp {
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return minOf(window - ScreenPadding * 2, most) / count - apart
}
