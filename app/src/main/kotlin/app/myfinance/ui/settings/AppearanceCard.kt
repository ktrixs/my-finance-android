package app.myfinance.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.myfinance.data.settings.Appearance
import app.myfinance.insights.Hue
import app.myfinance.ui.components.SectionCard
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.Sliding
import app.myfinance.ui.motion.rememberSliding
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.MyFinanceTheme
import app.myfinance.ui.theme.isDark

/** Light, dark or as the phone is: three small pictures of the app to choose from, with a ring around the chosen one. */
@Composable
fun AppearanceCard(chosen: Appearance, onChoose: (Appearance) -> Unit) {
    SectionCard("Light and dark mode") {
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

/** A picture of Home about as large as a thumb: the greeting, the card with the total, a list and the bar with the tabs. */
@Composable
private fun SmallHome(modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val colors = AppTheme.colors
    val dots = listOf(colors.hue(Hue.YELLOW), colors.hue(Hue.BLUE))
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        drawRect(scheme.background)
        bar(scheme.onBackground.copy(alpha = 0.8f), 0.09f, 0.115f, 0.34f, 0.05f)
        drawCircle(scheme.surfaceContainerHighest, 0.045f * w, Offset(0.865f * w, 0.14f * w))

        val card = Size(0.84f * w, 0.36f * w)
        val at = Offset(0.08f * w, 0.24f * w)
        val fill = Brush.linearGradient(listOf(colors.hero.start, colors.hero.end), at, at + Offset(card.width, card.height))
        drawRoundRect(fill, at, card, CornerRadius(0.07f * w))
        bar(colors.onHeroMuted, 0.15f, 0.31f, 0.2f, 0.035f)
        bar(colors.onHero, 0.15f, 0.39f, 0.46f, 0.075f)
        bar(colors.onHeroMuted, 0.15f, 0.52f, 0.3f, 0.03f)

        drawRoundRect(colors.card, Offset(0.08f * w, 0.67f * w), Size(0.84f * w, 0.4f * w), CornerRadius(0.07f * w))
        dots.forEachIndexed { row, hue ->
            val y = 0.78f + row * 0.18f
            drawCircle(hue.content, 0.045f * w, Offset(0.18f * w, y * w))
            bar(scheme.onSurface.copy(alpha = 0.75f), 0.27f, y - 0.02f, if (row == 0) 0.26f else 0.32f, 0.04f)
            bar(if (row == 0) colors.moneyIn else scheme.onSurface.copy(alpha = 0.75f), 0.69f, y - 0.02f, 0.16f, 0.04f)
        }

        val high = 0.13f * w
        val bottom = Offset(0.17f * w, size.height - high - 0.06f * w)
        drawRoundRect(scheme.surfaceBright, bottom, Size(0.66f * w, high), CornerRadius(high / 2))
        drawRoundRect(scheme.outlineVariant, bottom, Size(0.66f * w, high), CornerRadius(high / 2), style = Stroke(0.008f * w))
        repeat(5) { tab ->
            drawCircle(if (tab == 0) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.55f), 0.022f * w, Offset((0.26f + tab * 0.12f) * w, bottom.y + high / 2))
        }
    }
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
