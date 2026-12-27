package app.myfinance.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.myfinance.ui.motion.raises
import app.myfinance.ui.motion.rememberSliding
import app.myfinance.ui.theme.AppTheme

/**
 * A switch between two to four ways to see or do the same thing, side by side. The chosen one is in ink, which slides
 * over to the next. Give it a width: the places share it.
 */
@Composable
fun SlidingChoice(options: List<String>, chosen: Int, onChoose: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(
        modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(softColor())
            .raises(rememberSliding(chosen), options.size, colors.ink, inset = 4.dp),
    ) {
        // Long names, or large text, make all of them smaller alike.
        val style = rememberFitting(options, MaterialTheme.typography.labelLarge, maxWidth / options.size - 14.dp)
        Row(Modifier.fillMaxSize().selectableGroup()) {
            options.forEachIndexed { index, option ->
                val here = index == chosen
                val ink by animateColorAsState(if (here) colors.onInk else colors.ink, tween(180), label = "ink")
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(here, remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton) {
                            if (!here) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onChoose(index)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(option, style = style, color = { ink }, maxLines = 1)
                }
            }
        }
    }
}
