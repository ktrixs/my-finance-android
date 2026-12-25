package app.myfinance.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.myfinance.ui.motion.Sinks

/**
 * The one thing to do next on a page, as wide as the page allows, in words that say what it will do. While there is
 * nothing to do yet it is grey and says what it waits for. Its words move on when the [step] changes; a figure in
 * them that only follows what is typed changes in place.
 */
@Composable
fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    step: Any = text,
) {
    val scheme = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            disabledContainerColor = scheme.surfaceContainerHighest,
            disabledContentColor = scheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        interactionSource = press,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).indication(press, Sinks),
    ) {
        AnimatedContent(
            Words(text, icon, step),
            contentKey = { it.step },
            transitionSpec = {
                val comes = fadeIn(tween(200, delayMillis = 60)) + slideInVertically(tween(260, delayMillis = 40)) { it / 2 }
                val goes = fadeOut(tween(90)) + slideOutVertically(tween(140)) { -it / 2 }
                comes togetherWith goes using null
            },
            contentAlignment = Alignment.Center,
            label = "words",
        ) { shown ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(shown.text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                shown.icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

private data class Words(val text: String, val icon: ImageVector?, val step: Any)
