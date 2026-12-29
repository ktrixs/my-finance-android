package app.myfinance.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.data.Money
import app.myfinance.insights.Category
import app.myfinance.insights.CategoryTotal
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Figures
import app.myfinance.ui.theme.HueColors
import kotlin.math.max
import kotlin.math.roundToInt

/** One field of the map: a category, or what is left of the smallest ones together. */
internal class MapPart(val key: String, val minor: Long, val percent: Int, val total: CategoryTotal?, val others: Int)

/**
 * The categories of a month to draw as a map, largest first. Those too small for a finger go together in one field,
 * with as many more as make that large enough to tap itself.
 */
internal fun mapParts(categories: List<CategoryTotal>): List<MapPart> {
    val sorted = categories.filter { it.amountMinor > 0 }.sortedByDescending { it.amountMinor }
    val sum = sorted.sumOf { it.amountMinor }.toDouble()
    var shown = sorted.takeWhile { it.amountMinor / sum >= SMALLEST }.take(MOST)
    if (shown.size < sorted.size) {
        while (shown.size > 1 && sorted.drop(shown.size).sumOf { it.amountMinor } / sum < SMALLEST) shown = shown.dropLast(1)
    }
    val rest = sorted.drop(shown.size)
    val parts = shown.map { MapPart(it.category.key, it.amountMinor, it.percent, it, 0) }
    if (rest.isEmpty()) return parts
    val others = MapPart(OTHERS, rest.sumOf { it.amountMinor }, 100 - shown.sumOf { it.percent }, null, rest.size)
    return (parts + others).sortedByDescending { it.minor }
}

/**
 * Divides a [width] by [height] among [values], largest first, so that each gets its share of the room and none is
 * longer and thinner than it has to be (a squarified treemap: Bruls, Huizing and Van Wijk, 2000).
 */
internal fun squares(values: List<Double>, width: Float, height: Float): List<Rect> {
    val sum = values.sum()
    if (sum <= 0 || width <= 0 || height <= 0) return values.map { Rect.Zero }
    val areas = values.map { it / sum * width * height }
    val rects = mutableListOf<Rect>()
    var left = 0.0
    var top = 0.0
    var wide = width.toDouble()
    var high = height.toDouble()
    var from = 0
    while (from < areas.size) {
        val side = minOf(wide, high)
        // How far from square the worst one of a row is, laid along the shorter side.
        fun worst(to: Int): Double {
            val row = areas.subList(from, to)
            val depth = row.sum() / side
            return row.maxOf { max(it / depth / depth, depth * depth / it) }
        }
        var to = from + 1
        while (to < areas.size && worst(to + 1) <= worst(to)) to++
        val row = areas.subList(from, to)
        val depth = row.sum() / side
        var along = 0.0
        for (area in row) {
            val long = area / depth
            rects += if (wide >= high) {
                Rect(left.toFloat(), (top + along).toFloat(), (left + depth).toFloat(), (top + along + long).toFloat())
            } else {
                Rect((left + along).toFloat(), top.toFloat(), (left + along + long).toFloat(), (top + depth).toFloat())
            }
            along += long
        }
        if (wide >= high) {
            left += depth
            wide -= depth
        } else {
            top += depth
            high -= depth
        }
        from = to
    }
    return rects
}

/**
 * Where a month's money went, as a map: every category a field in its colour, as large as its share. The same colours
 * mark it everywhere else. A tap opens it; the smallest ones together lead to the [onOthers] list of them all.
 */
@Composable
fun CategoryMap(
    categories: List<CategoryTotal>,
    currency: String,
    onOpen: (CategoryTotal) -> Unit,
    onOthers: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 248.dp,
) {
    val parts = remember(categories) { mapParts(categories) }
    BoxWithConstraints(modifier.fillMaxWidth().height(height).arrives()) {
        val density = LocalDensity.current
        val places = remember(parts, maxWidth, height, density) {
            with(density) { squares(parts.map { it.minor.toDouble() }, maxWidth.toPx(), height.toPx()) }
        }
        parts.forEachIndexed { i, part ->
            key(part.key) {
                Field(part, places[i], currency, onClick = { part.total?.let(onOpen) ?: onOthers() })
            }
        }
    }
}

@Composable
private fun Field(part: MapPart, place: Rect, currency: String, onClick: () -> Unit) {
    val category = part.total?.category
    val colors = AppTheme.colors
    val paint = category?.let { colors.hue(it.hue) } ?: HueColors(colors.box, colors.muted)
    val name = category?.name ?: "${part.others} more"
    val percent = if (part.percent < 1) "<1%" else "${part.percent}%"
    val amount = moneyText(part.minor, currency)
    val press = remember { MutableInteractionSource() }
    // Another month moves the borders to where they are then.
    val left by animateFloatAsState(place.left, Motion.settle(), label = "left")
    val top by animateFloatAsState(place.top, Motion.settle(), label = "top")
    val right by animateFloatAsState(place.right, Motion.settle(), label = "right")
    val bottom by animateFloatAsState(place.bottom, Motion.settle(), label = "bottom")
    Box(
        Modifier
            .layout { measurable, _ ->
                val half = GAP.toPx() / 2
                val wide = (right - left - 2 * half).roundToInt().coerceAtLeast(0)
                val high = (bottom - top - 2 * half).roundToInt().coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(wide, high))
                layout(wide, high) { placeable.place((left + half).roundToInt(), (top + half).roundToInt()) }
            }
            .indication(press, Sinks)
            .opensNext(FIELD_CORNER)
            .clip(FieldShape)
            .background(paint.field)
            .clickable(press, indication = null, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = "$name, $amount, $percent" },
    ) {
        val room = with(LocalDensity.current) { Room(place.width.toDp() / fontScale, place.height.toDp() / fontScale) }
        // What stands for the category: its icon, or how many the others are.
        val mark = @Composable { Mark(category, part.others, paint.icon) }
        val share = @Composable { Text(percent, style = Figures.row, color = paint.ink, maxLines = 1, softWrap = false) }
        // What the name, the amount and the share take one under the other. Whatever has no room for all of them does without
        // the amount: nothing in a field is ever cut, as half of a figure is another figure.
        val type = MaterialTheme.typography
        fun least(amount: TextStyle) = GAP + FIELD_EDGE * 2 + type.titleSmall.high + amount.high + type.labelMedium.high
        val figure = if (room.wide >= 150.dp && room.high >= least(type.displaySmall)) type.displaySmall else Figures.note
        val nameUnderMark = least(figure) + MARK + 7.dp
        when {
            room.wide >= 124.dp && room.high >= least(figure) -> Column(Modifier.fillMaxSize().padding(FIELD_EDGE)) {
                if (room.high >= nameUnderMark && category != null) {
                    mark()
                    Spacer(Modifier.height(7.dp))
                    Name(name, paint.ink, lines = if (room.high >= nameUnderMark + type.titleSmall.high) 2 else 1)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (category != null) {
                            mark()
                            Spacer(Modifier.width(7.dp))
                        }
                        Name(name, paint.ink)
                    }
                }
                Spacer(Modifier.weight(1f))
                // A long one gets smaller where it would be cut.
                val inside = with(LocalDensity.current) { place.width.toDp() } - GAP - FIELD_EDGE * 2
                AmountText(
                    part.minor,
                    currency,
                    style = rememberFitting(listOf(Money.number(part.minor, currency)), figure, inside),
                    color = paint.ink,
                    showCurrency = false,
                )
                Text(percent, style = MaterialTheme.typography.labelMedium, color = paint.ink.copy(alpha = ON_FIELD))
            }
            room.wide >= 124.dp && room.high >= 60.dp -> Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (category != null) {
                        mark()
                        Spacer(Modifier.width(7.dp))
                    }
                    Name(name, paint.ink)
                }
                Spacer(Modifier.weight(1f))
                share()
            }
            room.wide >= 44.dp && room.high >= 66.dp -> Column(Modifier.fillMaxSize().padding(10.dp)) {
                mark()
                Spacer(Modifier.weight(1f))
                share()
            }
            room.wide >= 76.dp -> Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                mark()
                Spacer(Modifier.width(6.dp))
                share()
            }
            else -> Box(Modifier.align(Alignment.Center)) { mark() }
        }
    }
}

@Composable
private fun Mark(category: Category?, others: Int, ink: Color) {
    if (category != null) {
        Icon(categoryIcon(category), contentDescription = null, tint = ink, modifier = Modifier.size(MARK))
    } else {
        Text("+$others", style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Name(name: String, ink: Color, lines: Int = 1) {
    Text(name, style = MaterialTheme.typography.titleSmall, color = ink, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

/** How large a field is, measured in what fits in it: with larger letters there is less room in the same field. */
private class Room(val wide: Dp, val high: Dp)

private val TextStyle.high: Dp get() = lineHeight.value.dp

private val MARK = 20.dp

/** The smallest share with a field of its own, about as large as a finger, and the most fields a map has besides the others'. */
private const val SMALLEST = 0.034
private const val MOST = 9
private const val OTHERS = "others"

private val GAP = 4.dp
private val FIELD_CORNER = 14.dp
private val FIELD_EDGE = 12.dp
private val FieldShape = RoundedCornerShape(FIELD_CORNER)
