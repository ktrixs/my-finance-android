package app.myfinance.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.spring
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A percentage picked by dragging a ruler under a mark that stays in the middle, so the finger never lies on what
 * is being read. Each line that passes the mark is felt. [labelEvery] is how far apart the lines with a figure under
 * them are, in percent, and [gap] how far apart the lines are on screen. [onDone] comes once the ruler rests.
 */
@Composable
fun PercentRuler(
    percent: Int,
    onPercent: (Int) -> Unit,
    range: IntRange,
    description: String,
    modifier: Modifier = Modifier,
    step: Int = 1,
    labelEvery: Int = 10,
    gap: Dp = 10.dp,
    onDone: () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val ruler = remember(range, step) { RulerState(range, step, percent) }
    val tell by rememberUpdatedState(onPercent)
    val done by rememberUpdatedState(onDone)
    val width = with(LocalDensity.current) { gap.toPx() }
    val glide = rememberSplineBasedDecay<Float>()
    // Something else on the page can set it too; the ruler then goes there by itself.
    LaunchedEffect(ruler, percent) { ruler.follow(percent) }

    fun passed() = ruler.passed()?.let {
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        tell(it)
    }

    val scheme = MaterialTheme.colorScheme
    val lines = scheme.onSurfaceVariant
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val small = MaterialTheme.typography.labelSmall
    val labels = remember(measurer, small, range, step, labelEvery) {
        (0..ruler.last).filter { ruler.percentAt(it) % labelEvery == 0 }.associateWith { measurer.measure("${ruler.percentAt(it)}", small) }
    }
    val mark = scheme.primary
    Spacer(
        modifier
            .fillMaxWidth()
            .height(RULER_HEIGHT)
            .semantics {
                contentDescription = description
                stateDescription = "$percent%"
                progressBarRangeInfo = ProgressBarRangeInfo(percent.toFloat(), range.first.toFloat()..range.last.toFloat(), (ruler.last - 1).coerceAtLeast(0))
                setProgress { wanted ->
                    val next = ruler.percentAt(ruler.nearest(wanted.roundToInt()))
                    if (next == percent) return@setProgress false
                    tell(next)
                    done()
                    true
                }
            }
            .focusable()
            .pointerInput(ruler, width) {
                detectTapGestures { at ->
                    ruler.settle(scope, ruler.at + (at.x - size.width / 2f) / width, passed = { passed() }, done = { done() })
                }
            }
            .draggable(
                rememberDraggableState { moved ->
                    ruler.drag(-moved / width)
                    passed()
                },
                Orientation.Horizontal,
                startDragImmediately = ruler.moving,
                onDragStarted = { ruler.hold() },
                onDragStopped = { speed ->
                    val rest = glide.calculateTargetValue(ruler.at * width, -speed) / width
                    ruler.settle(scope, rest, -speed / width, passed = { passed() }, done = { done() })
                },
            )
            .clipToBounds()
            .drawBehind {
                val middle = size.width / 2
                val top = MARK_MORE.toPx()
                val tall = TALL.toPx()
                val reach = middle / width
                val first = floor(ruler.at - reach).toInt().coerceAtLeast(0)
                val last = ceil(ruler.at + reach).toInt().coerceAtMost(ruler.last)
                for (line in first..last) {
                    val x = middle + (line - ruler.at) * width
                    val label = labels[line]
                    // The ruler goes on past the card's edges, so its lines fade out towards them.
                    val strength = (1f - abs(x - middle) / middle).coerceIn(0f, 1f).let { minOf(1f, it * 2.2f) }
                    val high = if (label != null) tall else tall * 0.58f
                    drawLine(lines, Offset(x, top + tall - high), Offset(x, top + tall), 1.5.dp.toPx(), StrokeCap.Round, alpha = strength * if (label != null) 0.75f else 0.38f)
                    if (label != null) drawText(label, lines, Offset(x - label.size.width / 2f, top + tall + 6.dp.toPx()), alpha = strength)
                }
                drawLine(mark, Offset(middle, 2.dp.toPx()), Offset(middle, top + tall + 1.dp.toPx()), 3.5.dp.toPx(), StrokeCap.Round)
            },
    )
}

/** Where the ruler is, counted in lines from its first one. */
@Stable
private class RulerState(private val range: IntRange, private val step: Int, percent: Int) {
    val last = (range.last - range.first) / step

    var at by mutableFloatStateOf(nearest(percent).toFloat())
        private set
    private var told = nearest(percent)
    private var settling: Job? = null

    val moving: Boolean get() = settling?.isActive == true

    fun percentAt(line: Int): Int = range.first + line * step

    fun nearest(percent: Int): Int = ((percent - range.first).toFloat() / step).roundToInt().coerceIn(0, last)

    /** The percentage at the mark when another line than before stands there now. */
    fun passed(): Int? {
        val line = at.roundToInt().coerceIn(0, last)
        if (line == told) return null
        told = line
        return percentAt(line)
    }

    fun hold() {
        settling?.cancel()
    }

    fun drag(lines: Float) {
        at = (at + lines).coerceIn(0f, last.toFloat())
    }

    /** Glides on to the line nearest to [rest]. */
    fun settle(scope: CoroutineScope, rest: Float, speed: Float = 0f, passed: () -> Unit, done: () -> Unit) {
        settling?.cancel()
        settling = scope.launch {
            animate(at, rest.coerceIn(0f, last.toFloat()).roundToInt().toFloat(), speed, spring(dampingRatio = 1f, stiffness = 180f, visibilityThreshold = 0.005f)) { now, _ ->
                at = now.coerceIn(0f, last.toFloat())
                passed()
            }
            done()
        }
    }

    /** Goes to a percentage that wasn't picked with the ruler itself. */
    suspend fun follow(percent: Int) {
        val line = nearest(percent)
        if (line == told) return
        settling?.cancel()
        told = line
        animate(at, line.toFloat(), animationSpec = spring(dampingRatio = 1f, stiffness = 260f, visibilityThreshold = 0.005f)) { now, _ -> at = now }
    }
}

private val RULER_HEIGHT = 64.dp
private val TALL = 26.dp
private val MARK_MORE = 8.dp
