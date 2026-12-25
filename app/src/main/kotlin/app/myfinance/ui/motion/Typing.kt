package app.myfinance.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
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
import androidx.compose.ui.util.lerp

/**
 * A number while it is typed, "12,500", with a [suffix] (the currency) after it. A digit that is typed comes up into
 * its place while those before it make room for the comma, one that is taken back drops out again, and a number from
 * a button takes the place of the whole. While there is none yet, a [faint] nought stands in for it. However fast you
 * type, everything goes on from where it is at that moment.
 *
 * It takes the width it is given, and draws a number that is too long for that smaller.
 */
@Composable
fun TypedNumber(
    number: String,
    suffix: String,
    style: TextStyle,
    suffixStyle: SpanStyle,
    color: Color,
    faint: Color,
    description: String,
    modifier: Modifier = Modifier,
) {
    val still = LocalInspectionMode.current
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val pieces = remember(measurer, style, suffixStyle, suffix, color, faint) { Pieces(Letters(measurer, style, suffixStyle, suffix, color, faint)) }
    val move = remember(pieces, number) { Animatable(if (still || pieces.number == null) 1f else 0f).also { pieces.changeTo(number, it) } }
    LaunchedEffect(move) { move.animateTo(1f, tween(MOVE_MS, easing = LinearEasing)) }

    Spacer(
        modifier
            .semantics {
                contentDescription = description
                liveRegion = LiveRegionMode.Polite
            }
            .layout { measurable, constraints ->
                val whole = pieces.whole.size
                val width = if (constraints.hasBoundedWidth) constraints.maxWidth else whole.width
                val placeable = measurable.measure(Constraints.fixed(width, whole.height.coerceIn(constraints.minHeight, constraints.maxHeight)))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .drawBehind { with(pieces) { draw(move.value) } },
    )
}

/** What a character is known by while the number around it changes. */
internal sealed interface Mark {
    /** The digit in this place from the left. It stays the same one while you type on. */
    data class Digit(val place: Int) : Mark

    /** The comma after this many digits. It never slides across a digit: one goes and another comes. */
    data class Comma(val after: Int) : Mark

    /** What stands in for a number before there is one. */
    data object Nought : Mark

    data object Suffix : Mark

    companion object {
        /** Those of [number], in its order, with the suffix last. */
        fun of(number: String): List<Mark> {
            if (number.isEmpty()) return listOf(Nought, Suffix)
            var digits = 0
            return number.map { if (it.isDigit()) Digit(digits++) else Comma(digits) } + Suffix
        }

        /**
         * Those that stay where they are, or near it, when [before] becomes [next]: what both have, if one is the other
         * with digits typed on or taken back. In another number altogether only the suffix does.
         */
        fun staying(before: String, next: String): Set<Mark> {
            val was = before.filter(Char::isDigit)
            val will = next.filter(Char::isDigit)
            val typed = was.isNotEmpty() && will.isNotEmpty() && (was.startsWith(will) || will.startsWith(was))
            return if (typed) of(before).intersect(of(next).toSet()) else setOf(Suffix)
        }
    }
}

/** Where a character is, and how much there is of it. */
private data class Place(val x: Float, val y: Float, val strength: Float)

/** A character on its way from one place to another. It sets off when [wait] of the move is over. */
private class Piece(val mark: Mark, val letter: TextLayoutResult, val from: Place, val to: Place, val wait: Float = 0f) {
    val leaves: Boolean get() = to.strength == 0f

    fun at(moved: Float): Place {
        val own = Motion.Landing.transform(((moved - wait) / (1f - LONGEST_WAIT)).coerceIn(0f, 1f))
        return Place(lerp(from.x, to.x, own), lerp(from.y, to.y, own), lerp(from.strength, to.strength, own))
    }

    /** From where it is by now to [next]. */
    fun turnsTo(next: Place, moved: Float) = Piece(mark, letter, at(moved), next)
}

/** The characters of a number on their way from what it was to what it is. */
private class Pieces(private val letters: Letters) {
    var number: String? = null
        private set

    /** The number as ordinary text, which it is again once nothing moves. */
    lateinit var whole: TextLayoutResult
        private set
    private var all = emptyList<Piece>()
    private var widthBefore = 0f
    private var move: Animatable<Float, AnimationVector1D>? = null

    fun changeTo(next: String, by: Animatable<Float, AnimationVector1D>) {
        val before = number
        val text = letters.layOut(next)
        if (before == null) {
            all = Mark.of(next).mapIndexed { i, mark -> letters.placeOf(text, next, i).let { Piece(mark, letters.letter(next, i), it, it) } }
            widthBefore = text.size.width.toFloat()
        } else {
            val moved = Snapshot.withoutReadObservation { move?.value } ?: 1f
            widthBefore = widthAt(moved)
            all = moves(before, next, text, moved)
        }
        number = next
        whole = text
        move = by
    }

    private fun moves(before: String, next: String, text: TextLayoutResult, moved: Float): List<Piece> {
        val line = text.size.height
        val marks = Mark.staying(before, next)
        val replaces = marks.size == 1 && before.isNotEmpty() && next.isNotEmpty()
        val (stays, goes) = all.partition { !it.leaves && it.mark in marks }
        val going = goes.filter { it.at(moved).strength > 0.02f }.map { piece ->
            // A digit taken back falls. One of a number that is replaced goes up, out of the way of the next.
            val falls = if (piece.mark !is Mark.Digit || piece.leaves) 0f else if (replaces) -line * 0.3f else line * 0.3f
            piece.turnsTo(if (piece.leaves) piece.to else Place(piece.to.x, falls, 0f), moved)
        }
        val byMark = stays.associateBy { it.mark }
        var new = 0
        return going + Mark.of(next).mapIndexed { i, mark ->
            val place = letters.placeOf(text, next, i)
            byMark[mark]?.turnsTo(place, moved) ?: if (mark is Mark.Digit) {
                Piece(mark, letters.letter(next, i), Place(place.x, line * 0.42f, 0f), place, wait = (new++ * EACH_WAITS).coerceAtMost(LONGEST_WAIT))
            } else {
                Piece(mark, letters.letter(next, i), place.copy(strength = 0f), place)
            }
        }
    }

    private fun widthAt(moved: Float): Float = lerp(widthBefore, whole.size.width.toFloat(), Motion.Landing.transform(moved))

    fun DrawScope.draw(moved: Float) {
        val fit = minOf(1f, size.width / widthAt(moved).coerceAtLeast(1f))
        scale(fit, pivot = Offset(0f, whole.firstBaseline)) {
            if (moved == 1f) {
                drawText(whole)
            } else {
                all.forEach { piece ->
                    val at = piece.at(moved)
                    if (at.strength > 0f) drawText(piece.letter, topLeft = Offset(at.x, whole.firstBaseline - piece.letter.firstBaseline + at.y), alpha = at.strength)
                }
            }
        }
    }
}

/** Lays out numbers in one style: whole ones, and each character by itself for while it moves. */
private class Letters(
    private val measurer: TextMeasurer,
    private val style: TextStyle,
    private val suffixStyle: SpanStyle,
    private val suffixText: String,
    private val color: Color,
    private val faint: Color,
) {
    private val digits = HashMap<Char, TextLayoutResult>()
    private val nought by lazy { measure("0", faint) }
    private val suffix by lazy { measure(suffixText, faint, suffixStyle) }

    /** What stands at [i] in [number], where the end is the suffix. */
    fun letter(number: String, i: Int): TextLayoutResult = when {
        i == maxOf(number.length, 1) -> suffix
        number.isEmpty() -> nought
        else -> digits.getOrPut(number[i]) { measure("${number[i]}", color) }
    }

    /** Where that has to start by itself to stand where [text], the whole [number], has it. */
    fun placeOf(text: TextLayoutResult, number: String, i: Int): Place {
        val there = text.getBoundingBox(i)
        val x = if (i == maxOf(number.length, 1)) there.left else there.center.x - letter(number, i).getBoundingBox(0).center.x
        return Place(x, 0f, 1f)
    }

    fun layOut(number: String): TextLayoutResult = measurer.measure(
        buildAnnotatedString {
            withStyle(SpanStyle(if (number.isEmpty()) faint else color)) { append(number.ifEmpty { "0" }) }
            withStyle(suffixStyle.copy(color = faint)) { append(suffixText) }
        },
        style,
        maxLines = 1,
        softWrap = false,
    )

    private fun measure(text: String, color: Color, span: SpanStyle = SpanStyle()): TextLayoutResult =
        measurer.measure(buildAnnotatedString { withStyle(span) { append(text) } }, style.copy(color = color), maxLines = 1, softWrap = false)
}

private const val MOVE_MS = 300
private const val EACH_WAITS = 0.07f
private const val LONGEST_WAIT = 0.28f
