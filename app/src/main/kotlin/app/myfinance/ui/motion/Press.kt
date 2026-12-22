package app.myfinance.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** A card that gives a little under the finger and springs back when let go. */
object Sinks : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = SinksNode(interactionSource)

    override fun hashCode(): Int = -1

    override fun equals(other: Any?): Boolean = other === this
}

private class SinksNode(private val presses: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val down = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            presses.interactions.collectLatest { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> down.animateTo(1f, Motion.settle())
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        // A quick tap still shows: it goes most of the way down before it comes back.
                        if (down.value < 0.6f) down.animateTo(0.6f, Motion.lively(stiffness = 2_000f))
                        down.animateTo(0f, Motion.lively())
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val sunk = down.value
        if (sunk == 0f) drawContent() else scale(1f - DEPTH * sunk) { this@draw.drawContent() }
    }

    private companion object {
        const val DEPTH = 0.03f
    }
}
