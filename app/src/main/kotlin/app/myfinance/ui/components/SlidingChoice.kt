package app.myfinance.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myfinance.ui.motion.raises
import app.myfinance.ui.motion.rememberSliding

/**
 * A switch between two to four ways to see or do the same thing, side by side. The chosen one is raised, and the
 * raised part slides over to the next. Give it a width: the places share it.
 */
@Composable
fun SlidingChoice(options: List<String>, chosen: Int, onChoose: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(scheme.surfaceContainerHigh)
            .raises(rememberSliding(chosen), options.size, scheme.surfaceBright, inset = 4.dp)
            .selectableGroup(),
    ) {
        options.forEachIndexed { index, option ->
            val here = index == chosen
            val ink by animateColorAsState(if (here) scheme.onSurface else scheme.onSurfaceVariant, tween(180), label = "ink")
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(here, remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton) {
                        if (!here) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onChoose(index)
                        }
                    }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    option,
                    style = MaterialTheme.typography.labelLarge,
                    color = { ink },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize, stepSize = 0.5.sp),
                )
            }
        }
    }
}
