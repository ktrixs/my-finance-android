package app.myfinance.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.myfinance.data.settings.Appearance
import app.myfinance.ui.components.PageWords
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.land.LEVEL
import app.myfinance.ui.land.drawRays
import app.myfinance.ui.land.drawSun
import app.myfinance.ui.land.lineOf
import app.myfinance.ui.land.ray
import app.myfinance.ui.land.sunPoint
import app.myfinance.ui.land.zigzags
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.Sliding
import app.myfinance.ui.motion.rememberSliding
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.MyFinanceTheme
import app.myfinance.ui.theme.isDark

/** Light, dark or as the phone is: three small pictures of the app to choose from, with a ring around the chosen one. */
@Composable
fun AppearancePart(chosen: Appearance, onChoose: (Appearance) -> Unit) {
    PageWords("Light and dark mode") {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // The longest name has two lines where it doesn't fit on one. Large text gets no larger than leaves it that.
            val room = minOf(maxWidth, WIDEST) / CHOICES.size - RING_ROOM * 2
            val name = rememberFitting(CHOICES.flatMap { it.lines }, MaterialTheme.typography.labelLarge, room)
            Row(
                Modifier
                    .widthIn(max = WIDEST)
                    .ringed(rememberSliding(CHOICES.indexOfFirst { it.appearance == chosen }), CHOICES.size, MaterialTheme.colorScheme.primary)
                    .selectableGroup(),
            ) {
                CHOICES.forEach { choice ->
                    val here = choice.appearance == chosen
                    val press = remember { MutableInteractionSource() }
                    val haptics = LocalHapticFeedback.current
                    Column(
                        Modifier
                            .weight(1f)
                            .indication(press, Sinks)
                            .selectable(here, press, indication = null, role = Role.RadioButton) {
                                if (!here) {
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    onChoose(choice.appearance)
                                }
                            }
                            .padding(RING_ROOM),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            SmallApp(choice.appearance)
                            Chosen(here, Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp))
                        }
                        Text(
                            choice.name,
                            style = name,
                            color = if (here) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        Text(
            when (chosen) {
                Appearance.LIGHT -> "Stays light, also when your phone is dark."
                Appearance.DARK -> "Stays dark, also when your phone is light."
                Appearance.PHONE -> "Follows your phone, which is ${if (chosen.isDark()) "dark" else "light"} now."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private class Choice(val appearance: Appearance, val name: String, val lines: List<String> = listOf(name))

private val CHOICES = listOf(
    Choice(Appearance.LIGHT, "Light"),
    Choice(Appearance.DARK, "Dark"),
    Choice(Appearance.PHONE, "Same as phone", listOf("Same as", "phone")),
)

/** A tick on the chosen one, so that it isn't told by its colour alone. */
@Composable
private fun Chosen(here: Boolean, modifier: Modifier) {
    val there by animateFloatAsState(if (here) 1f else 0f, Motion.lively(), label = "chosen")
    Icon(
        AppIcons.Check,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier
            .graphicsLayer {
                scaleX = there
                scaleY = there
                alpha = there.coerceIn(0f, 1f)
            }
            .size(22.dp)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .padding(4.dp),
    )
}

/** Home as it looks in light or dark, or half in each. */
@Composable
private fun SmallApp(appearance: Appearance) {
    // Sets the light one apart from a light card, and the dark one from a dark card.
    val edge = if (AppTheme.colors.dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f)
    Box(Modifier.fillMaxWidth().aspectRatio(SHAPE).clip(PICTURE).border(1.dp, edge, PICTURE)) {
        if (appearance != Appearance.DARK) MyFinanceTheme(dark = false) { SmallHome(Modifier) }
        if (appearance != Appearance.LIGHT) {
            MyFinanceTheme(dark = true) { SmallHome(if (appearance == Appearance.PHONE) Modifier.clip(OtherHalf) else Modifier) }
        }
    }
}

/** What is right of a slanting line down the middle. */
private val OtherHalf = GenericShape { size, _ ->
    moveTo(size.width * 0.66f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, size.height)
    lineTo(size.width * 0.34f, size.height)
    close()
}

/** A picture of Home about as large as a thumb: the total in the sky, its hills, the accounts' notes and the bar with the tabs. */
@Composable
private fun SmallHome(modifier: Modifier) {
    val colors = AppTheme.colors
    val land = colors.land
    Spacer(
        modifier.fillMaxSize().drawWithCache {
            val w = size.width
            val sun = Offset(0.86f * w, 0.42f * w)
            val ray = ray(w)
            val point = sunPoint()
            val far = zigzags(w, wave = 0.5f * w, rise = 0.13f * w, shift = 0.52f * w, top = 0.41f * w).ground(size.height)
            val ground = lineOf(0f, -0.01f, 0.14f, -0.05f, 0.29f, 0f, 1f, 0f, 1f, 1f, 0f, 1f, scale = w)
            val edge = lineOf(0f, -0.01f, 0.14f, -0.05f, 0.29f, 0f, 1f, 0f, scale = w, closed = false)
            val hills = lineOf(0f, 0.46f, 0.2f, 0.47f, 0.3f, 0.52f, 0.76f, 0.535f, 0.83f, 0.43f, 1f, 0.42f, 1f, 2f, 0f, 2f, scale = w)
            onDrawBehind {
                drawRect(land.sky)
                drawRays(sun, ray, land.ray, turned = LEVEL)
                drawPath(far, land.hills.far)
                drawSun(sun, 0.085f * w, point, land)
                drawPath(hills, colors.page)

                bar(land.ink, 0.09f, 0.1f, 0.22f, 0.035f)
                drawCircle(land.box, 0.05f * w, Offset(0.86f * w, 0.118f * w))
                bar(land.ink, 0.09f, 0.22f, 0.56f, 0.09f)

                // Each lies on the foot of the one before it, as they do on Home.
                listOf(colors.momo, colors.bank, colors.mokash).forEachIndexed { i, note ->
                    val top = 0.6f + i * 0.145f
                    val high = if (i == 2) 0.17f else 0.22f
                    drawRoundRect(note.paper, Offset(0.07f * w, top * w), Size(0.86f * w, high * w), CornerRadius(0.07f * w))
                    val middle = top + 0.075f
                    drawRoundRect(note.ink, Offset(0.13f * w, (middle - 0.035f) * w), Size(0.07f * w, 0.07f * w), CornerRadius(0.02f * w))
                    bar(note.ink, 0.24f, middle - 0.017f, if (i == 1) 0.14f else 0.2f, 0.034f)
                    bar(note.ink, if (i == 1) 0.63f else 0.68f, middle - 0.02f, if (i == 1) 0.24f else 0.19f, 0.04f)
                }

                translate(top = size.height - 0.15f * w) {
                    drawSun(Offset(0.14f * w, 0f), 0.075f * w, point, land)
                    drawPath(ground, colors.bar)
                    drawPath(edge, colors.ink, style = Stroke(0.012f * w))
                    repeat(5) { tab ->
                        drawCircle(if (tab == 0) colors.ink else colors.faint, 0.024f * w, Offset((0.14f + tab * 0.18f) * w, 0.075f * w))
                    }
                }
            }
        },
    )
}

/** A line of text too small to read. Everything in parts of the picture's width. */
private fun DrawScope.bar(color: Color, x: Float, y: Float, long: Float, high: Float) {
    val w = size.width
    drawRoundRect(color, Offset(x * w, y * w), Size(long * w, high * w), CornerRadius(high * w / 2))
}

/** A ring around the picture in one of [count] places side by side, on its way to the next. */
private fun Modifier.ringed(sliding: Sliding, count: Int, color: Color): Modifier = drawBehind {
    val place = size.width / count
    val line = 2.5.dp.toPx()
    val out = RING_ROOM.toPx() - RING_GAP.toPx() - line / 2
    val high = (place - 2 * RING_ROOM.toPx()) / SHAPE + 2 * (RING_ROOM.toPx() - out)
    val before = place * sliding.from + out
    val long = place * (sliding.to - sliding.from) - 2 * out
    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - before - long else before
    drawRoundRect(color, Offset(x, out), Size(long, high), CornerRadius((PICTURE_CORNER + RING_GAP).toPx() + line / 2), style = Stroke(line))
}

/** How wide a picture is for its height: the upper part of a phone. */
private const val SHAPE = 0.76f
private val WIDEST = 420.dp
private val PICTURE_CORNER = 14.dp
private val PICTURE = RoundedCornerShape(PICTURE_CORNER)
private val RING_ROOM = 7.dp
private val RING_GAP = 3.dp
