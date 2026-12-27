package app.myfinance.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.myfinance.parser.Wallet
import app.myfinance.ui.theme.NoteColors
import kotlin.math.ceil
import kotlin.math.sqrt

// What stands for money is printed like a banknote, with patterns after imigongo, Rwanda's art of zigzags, diamonds
// and spirals in raised bands (https://en.wikipedia.org/wiki/Imigongo). Every band is as wide as the gap to the next.

/** What is printed on a note, one shade away from its paper, so that words on it read as well as beside it. */
enum class Pattern {
    ZIGZAG,
    DIAMONDS,
    SPIRAL,
    CHEVRONS,
    ;

    companion object {
        /** Each account's note has its own, to be told apart by without its colour. */
        fun of(account: Wallet): Pattern = when (account) {
            Wallet.MOMO, Wallet.MOMO_ADVANCE -> ZIGZAG
            Wallet.IM_BANK -> DIAMONDS
            Wallet.MOKASH -> SPIRAL
            Wallet.BINANCE -> CHEVRONS
        }
    }
}

/**
 * Prints this on the paper of a [note]: all over on one that stands by itself ([whole]), and otherwise only towards its
 * right side, clear of the name. The print is kept as a picture, so that a page of notes scrolls without drawing it again.
 */
fun Modifier.printed(note: NoteColors, pattern: Pattern, whole: Boolean = false): Modifier = drawWithCache {
    val bands = bands(pattern, whole)
    val ink = if (whole) Brush.linearGradient(listOf(note.pattern, note.pattern)) else fadingIn(note.pattern, size)
    val print = obtainGraphicsLayer().apply { compositingStrategy = CompositingStrategy.Offscreen }
    print.record {
        drawRect(note.paper)
        drawPath(bands, ink)
    }
    onDrawBehind { drawLayer(print) }
}

/** Large diamonds behind the top of a page, around a point [below] its top, fading into the page further down. */
fun Modifier.diamondsBehind(color: Color, below: Density.() -> Float, gone: Density.() -> Float): Modifier = drawWithCache {
    val bands = diamonds(Offset(size.width / 2, below()), step = 22.dp.toPx(), rings = 20, flat = 1.35f)
    val end = gone()
    val ink = Brush.verticalGradient(0f to color, 0.6f to color, 1f to color.copy(alpha = 0f), startY = 0f, endY = end)
    val print = obtainGraphicsLayer().apply { compositingStrategy = CompositingStrategy.Offscreen }
    // The picture is only as high as they show, not as high as the page: it is the first thing the app draws.
    print.record(size = IntSize(ceil(size.width).toInt(), ceil(minOf(end, size.height)).toInt())) { drawPath(bands, ink) }
    onDrawBehind { drawLayer(print) }
}

private fun fadingIn(color: Color, size: Size): Brush =
    Brush.horizontalGradient(0f to color.copy(alpha = 0f), 0.16f to color.copy(alpha = 0f), 0.55f to color, startX = 0f, endX = size.width)

private fun CacheDrawScope.bands(pattern: Pattern, whole: Boolean): Path = when (pattern) {
    Pattern.ZIGZAG -> if (whole) zigzag(step = 14.dp.toPx(), rise = 46.dp.toPx(), width = 126.dp.toPx()) else zigzag(step = 11.dp.toPx(), rise = 34.dp.toPx(), width = 92.dp.toPx())
    Pattern.DIAMONDS -> diamonds(Offset(size.width * 0.75f, 36.dp.toPx()), step = 11.dp.toPx(), rings = 34, flat = 1.5f)
    Pattern.SPIRAL -> spiral(Offset(size.width * 0.72f, if (whole) size.height * 0.5f else 36.dp.toPx()), step = 11.dp.toPx(), turns = if (whole) 9 else 5)
    Pattern.CHEVRONS -> chevrons(step = 14.dp.toPx())
}

/** Bands that go up by [rise] and down again every [width], from one side to the other. */
private fun CacheDrawScope.zigzag(step: Float, rise: Float, width: Float) = Path().apply {
    val turns = ceil(size.width / width * 2).toInt() + 3
    fun x(turn: Int) = (turn - 1) * width / 2
    fun drop(turn: Int) = if (turn % 2 == 0) 0f else rise
    var top = -rise - 2 * step
    while (top < size.height) {
        for (turn in 0..turns) if (turn == 0) moveTo(x(turn), top + drop(turn)) else lineTo(x(turn), top + drop(turn))
        for (turn in turns downTo 0) lineTo(x(turn), top + drop(turn) + step)
        close()
        top += 2 * step
    }
}

/** One diamond in the next, [flat] times as wide as they are high. */
private fun diamonds(middle: Offset, step: Float, rings: Int, flat: Float) = Path().apply {
    // Where two lie over each other, the one cancels the other out, which leaves every second ring.
    fillType = PathFillType.EvenOdd
    for (ring in 1..rings) {
        val high = ring * step
        val wide = high * flat
        moveTo(middle.x - wide, middle.y)
        lineTo(middle.x, middle.y - high)
        lineTo(middle.x + wide, middle.y)
        lineTo(middle.x, middle.y + high)
        close()
    }
}

/** A square spiral that stands on its corner. */
private fun spiral(middle: Offset, step: Float, turns: Int) = Path().apply {
    // Its corners, laid out along the axes first: right, down, left, up, each second side longer by two bands.
    val corners = mutableListOf(Offset.Zero)
    var side = 2 * step
    for (i in 0 until turns * 4) {
        val from = corners.last()
        corners += when (i % 4) {
            0 -> from + Offset(side, 0f)
            1 -> from + Offset(0f, side)
            2 -> from - Offset(side, 0f)
            else -> from - Offset(0f, side)
        }
        if (i % 2 == 1) side += 2 * step
    }
    val half = step / 2
    val turned = 1 / sqrt(2f)
    fun place(at: Offset) = Offset(middle.x + (at.x - at.y) * turned, middle.y + (at.x + at.y) * turned)
    for ((from, to) in corners.zipWithNext()) {
        val left = minOf(from.x, to.x) - half
        val right = maxOf(from.x, to.x) + half
        val top = minOf(from.y, to.y) - half
        val bottom = maxOf(from.y, to.y) + half
        listOf(Offset(left, top), Offset(right, top), Offset(right, bottom), Offset(left, bottom)).map(::place).forEachIndexed { i, at ->
            if (i == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y)
        }
        close()
    }
}

/** Arrows that all point to the right, the way money goes. */
private fun CacheDrawScope.chevrons(step: Float) = Path().apply {
    val reach = size.height * 0.62f
    var left = -reach
    while (left < size.width) {
        moveTo(left, 0f)
        lineTo(left + reach, size.height / 2)
        lineTo(left, size.height)
        lineTo(left + step, size.height)
        lineTo(left + step + reach, size.height / 2)
        lineTo(left + step, 0f)
        close()
        left += 2 * step
    }
}
