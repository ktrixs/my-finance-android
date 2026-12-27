package app.myfinance.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.flow.first

/**
 * A number whose digits turn like the wheels of a counter when it changes, and count up from nought the first
 * time it is on screen. [suffix] (the currency), if any, follows it in [suffixStyle]. At rest it is ordinary
 * text, each letter where a Text would put it. One that is set against the right side of its place is [atEnd], so
 * that it gets longer and shorter on the left. One that doesn't [counts] up is simply there the first time. A
 * [quick] one keeps up with what is typed.
 *
 * A [number] without digits stands for a hidden one: the digits are gone at once, and count up again when it is shown.
 */
@Composable
fun RollingNumber(
    number: String,
    suffix: String,
    style: TextStyle,
    suffixStyle: SpanStyle,
    color: Color,
    description: String,
    modifier: Modifier = Modifier,
    atEnd: Boolean = false,
    counts: Boolean = true,
    quick: Boolean = false,
) {
    val still = LocalInspectionMode.current
    val onScreen = LocalOnScreen.current
    val measurer = rememberTextMeasurer(cacheSize = 24)
    val face = remember(measurer, style, suffixStyle, suffix) { Face(measurer, style, suffixStyle, suffix) }
    val seen = rememberSeen()
    val shown = remember { Shown(seen.yet || !counts) }
    val from = remember(number) { shown.changeTo(number) }
    // A new one for each number, so it is at the start of its turn from the very first frame.
    val turn = remember(number) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(turn) {
        if (still) return@LaunchedEffect
        snapshotFlow { onScreen.value }.first { it }
        seen.yet = true
        val ms = if (number.isHidden()) HIDE_MS else if (quick) QUICK_MS else TURN_MS
        if (from != number) turn.animateTo(1f, tween(ms, easing = LinearEasing))
    }
    val before = remember(face, from) { face.layOut(from) }
    val after = remember(face, number) { face.layOut(number) }
    val wheels = remember(from, number) { Wheels.between(from, number) }
    // How wide it may get. A number too long for its place is drawn smaller, not cut.
    var room by remember { mutableIntStateOf(Constraints.Infinity) }

    Spacer(
        modifier
            .semantics { contentDescription = description }
            .layout { measurable, constraints ->
                room = constraints.maxWidth
                val width = after.size.width.coerceIn(constraints.minWidth, constraints.maxWidth)
                val height = after.size.height.coerceIn(constraints.minHeight, constraints.maxHeight)
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(width, height) { placeable.place(0, 0) }
            }
            .drawBehind {
                val turned = turn.value
                when {
                    turned == 1f || from == number -> fitted(after.fit(room), atEnd, after) { x -> drawText(after, color, Offset(x, 0f)) }
                    // Not a trace of the old number: on a busy phone, one that fades would stay up for as long as that takes.
                    number.isHidden() -> fitted(after.fit(room), atEnd, after) { x -> drawText(after, color, Offset(x, 0f), alpha = lerp(0.3f, 1f, turned)) }
                    else -> {
                        val fit = lerp(before.fit(room), after.fit(room), Motion.Landing.transform(turned))
                        fitted(fit, atEnd, after) { x ->
                            val shift = if (atEnd) (after.size.width - before.size.width).toFloat() else 0f
                            translate(left = x) { drawTurning(face, wheels, before, after, shift, turned, color) }
                        }
                    }
                }
            },
    )
}

/** How much smaller this has to be drawn to fit in [room]. */
private fun TextLayoutResult.fit(room: Int): Float = minOf(1f, room.toFloat() / size.width.coerceAtLeast(1))

/** Draws at [fit] of the normal size, and says where [text] then starts so that it stands against its side of the place. */
private inline fun DrawScope.fitted(fit: Float, atEnd: Boolean, text: TextLayoutResult, draw: DrawScope.(x: Float) -> Unit) =
    scale(fit, pivot = Offset(0f, size.height * 0.75f)) { draw(if (atEnd) size.width / fit - text.size.width else 0f) }

/** The number last shown, which the next one turns from. One [seen] before it was scrolled away is just there again. */
private class Shown(private val seen: Boolean) {
    private var last: String? = null

    fun changeTo(number: String): String {
        val before = last
        last = number
        return when {
            before == null -> if (seen) number else nought(number)
            before.isHidden() -> nought(number)
            else -> before
        }
    }

    private fun nought(number: String) = number.map { if (it.isDigit()) '0' else it }.joinToString("")
}

private fun String.isHidden() = none { it.isDigit() }

/** Draws a number [turned] (0 to 1) of the way from [before], which starts at [shift], to [after]. */
private fun DrawScope.drawTurning(face: Face, wheels: List<Wheel>, before: TextLayoutResult, after: TextLayoutResult, shift: Float, turned: Float, color: Color) {
    val slide = Motion.Landing.transform(turned)
    val line = after.size.height.toFloat()
    val fromLength = wheels.count { it.from != null }
    val toLength = wheels.count { it.to != null }

    fun draw(char: Char, center: Float, offset: Float, strength: Float) {
        // A little fainter away from the middle, so the wheel seems to turn away.
        val alpha = strength * (1f - abs(offset) * 0.6f)
        if (alpha <= 0f || abs(offset) >= 1f) return
        val glyph = face.glyph(char)
        drawText(glyph, color, Offset(center - glyph.getBoundingBox(0).center.x, offset * line * 0.8f), alpha = alpha)
    }

    // Counted from the right: the units stay the units when a number gets longer.
    fun centerOf(i: Int, wheel: Wheel): Float {
        val was = if (wheel.from != null) shift + before.getBoundingBox(fromLength - 1 - i).center.x else null
        val will = if (wheel.to != null) after.getBoundingBox(toLength - 1 - i).center.x else null
        return lerp(was ?: will ?: 0f, will ?: was ?: 0f, slide)
    }

    fun turnOf(i: Int): Float = Motion.Landing.transform(Wheels.turnOf(i, wheels.size, turned))

    val left = minOf(shift, 0f)
    val right = maxOf(shift + before.size.width, after.size.width.toFloat())
    behindWindow(left, right, line, after.firstBaseline, face.digitHeight(this)) {
        wheels.forEachIndexed { i, wheel ->
            if (!wheel.turns) return@forEachIndexed
            val t = turnOf(i)
            val center = centerOf(i, wheel)
            val at = wheel.at(t)
            val digit = floor(at)
            val strength = if (wheel.from == null) t else if (wheel.to == null) 1f - t else 1f
            draw(digitAt(digit.toInt()), center, digit - at, strength)
            draw(digitAt(digit.toInt() + 1), center, digit + 1 - at, strength)
        }
    }
    wheels.forEachIndexed { i, wheel ->
        if (wheel.turns) return@forEachIndexed
        val center = centerOf(i, wheel)
        if (wheel.from == wheel.to) {
            wheel.to?.let { draw(it, center, 0f, 1f) }
        } else {
            val t = turnOf(i)
            wheel.from?.let { draw(it, center, 0f, 1f - t) }
            wheel.to?.let { draw(it, center, 0f, t) }
        }
    }
    face.suffix?.let { suffix ->
        val x = lerp(shift + before.getBoundingBox(fromLength).left, after.getBoundingBox(toLength).left, slide)
        drawText(suffix, color, Offset(x, after.firstBaseline - suffix.firstBaseline))
    }
}

/**
 * Draws [digits] as if behind a window as high as the line: whole where digits stand, fading out above and below
 * that, so turning ones never run over the text around them.
 */
private inline fun DrawScope.behindWindow(left: Float, right: Float, line: Float, baseline: Float, digitHeight: Float, digits: () -> Unit) {
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(left, 0f, right, line), Paint())
    digits()
    val window = Brush.verticalGradient(
        0f to Color.Transparent,
        ((baseline - digitHeight) / line).coerceIn(0f, 1f) to Color.Black,
        (baseline / line).coerceIn(0f, 1f) to Color.Black,
        1f to Color.Transparent,
        endY = line,
    )
    drawRect(window, Offset(left, 0f), Size(right - left, line), blendMode = BlendMode.DstIn)
    canvas.restore()
}

private fun digitAt(position: Int): Char = '0' + position.mod(10)

/** Lays out numbers in one style: whole ones, and each character by itself for while it turns. */
private class Face(private val measurer: TextMeasurer, private val style: TextStyle, private val suffixStyle: SpanStyle, private val suffixText: String) {
    private val glyphs = HashMap<Char, TextLayoutResult>()

    val suffix: TextLayoutResult? by lazy {
        if (suffixText.isEmpty()) null else measurer.measure(buildAnnotatedString { withStyle(suffixStyle) { append(suffixText) } }, style, maxLines = 1, softWrap = false)
    }

    /** How high a digit stands over the baseline, with a hair to spare for the round ones. */
    fun digitHeight(density: Density): Float = with(density) { style.fontSize.toPx() } * 0.75f

    fun glyph(char: Char): TextLayoutResult = glyphs.getOrPut(char) { measurer.measure(char.toString(), style, maxLines = 1, softWrap = false) }

    /** The dots of a hidden number go by the size of what follows them: as large as digits they would outshine it. */
    private val dots = suffixStyle.fontSize.let { SpanStyle(fontSize = if (it.isSpecified) it * 1.25f else it) }

    fun layOut(number: String): TextLayoutResult = measurer.measure(
        buildAnnotatedString {
            if (number.isHidden()) withStyle(dots) { append(number) } else append(number)
            withStyle(suffixStyle) { append(suffixText) }
        },
        style,
        maxLines = 1,
        softWrap = false,
    )
}

/** One place in a number that changes, counted from the right: what stood there and what will. */
internal data class Wheel(val from: Char?, val to: Char?, private val up: Boolean) {
    /** Whether this place turns from digit to digit. Commas and signs, or a digit where one of those was, fade instead. */
    val turns: Boolean = (from ?: '0').isDigit() && (to ?: '0').isDigit()

    /** Where the wheel stands, [t] of the way there: it turns up through the digits for more, down for less. */
    fun at(t: Float): Float {
        val first = (from ?: '0') - '0'
        val last = (to ?: '0') - '0'
        val steps = if (up) (last - first).mod(10) else -(first - last).mod(10)
        return first + steps * t
    }
}

internal object Wheels {
    /** The places of [from] and [to] side by side, from the units up. More money out turns up just like more money in. */
    fun between(from: String, to: String): List<Wheel> {
        val up = sizeOf(to) >= sizeOf(from)
        return List(maxOf(from.length, to.length)) { i -> Wheel(from.getOrNull(from.length - 1 - i), to.getOrNull(to.length - 1 - i), up) }
    }

    /** How far place [i] of [count] has turned when the whole is at [turned]: the largest places settle first, the units last. */
    fun turnOf(i: Int, count: Int, turned: Float): Float {
        val wait = if (count <= 1) 0f else (count - 1 - i).toFloat() / (count - 1) * LAST_STARTS
        return ((turned - wait) / (1f - LAST_STARTS)).coerceIn(0f, 1f)
    }

    /** How large a number is, whichever way the money went. */
    private fun sizeOf(number: String): Double = number.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0

    private const val LAST_STARTS = 0.35f
}

private const val TURN_MS = 1_000
private const val QUICK_MS = 360
private const val HIDE_MS = 200
