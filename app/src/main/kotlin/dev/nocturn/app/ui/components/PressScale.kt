package dev.nocturn.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch

/**
 * Expressive press feedback: the element sinks to [pressedScale] while a pointer is down and
 * springs back on release or cancellation. It only observes pointer events (never consumes them),
 * so it composes with `clickable`, `Surface(onClick)` and scrolling parents. A press that turns
 * into a scroll releases as soon as the parent consumes the movement.
 *
 * This is purely visual: the tactile pulse comes from the press handler through
 * [NocturnHaptics], which fires on click instead of touch-down so scrolling never buzzes.
 */
fun Modifier.pressScale(pressedScale: Float = 0.96f): Modifier =
    this then PressScaleElement(pressedScale)

private data class PressScaleElement(val pressedScale: Float) : ModifierNodeElement<PressScaleNode>() {
    override fun create() = PressScaleNode(pressedScale)

    override fun update(node: PressScaleNode) {
        node.pressedScale = pressedScale
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pressScale"
        properties["pressedScale"] = pressedScale
    }
}

private class PressScaleNode(var pressedScale: Float) :
    Modifier.Node(), PointerInputModifierNode, LayoutModifierNode {

    private val scale = Animatable(1f)
    private var pressed = false

    private fun setPressed(value: Boolean) {
        if (pressed == value || !isAttached) return
        pressed = value
        coroutineScope.launch {
            scale.animateTo(
                targetValue = if (value) pressedScale else 1f,
                animationSpec = if (value) {
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                } else {
                    spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)
                },
            )
        }
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Final) return
        val changes = pointerEvent.changes
        when {
            pointerEvent.type == PointerEventType.Press -> setPressed(true)
            changes.all { it.changedToUpIgnoreConsumed() || !it.pressed } -> setPressed(false)
            // A scrolling ancestor (or a drag gesture) took over the pointer.
            changes.any { it.isConsumed && it.pressed } -> setPressed(false)
        }
    }

    override fun onCancelPointerInput() = setPressed(false)

    override fun onDetach() {
        pressed = false
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val value = scale.value
                scaleX = value
                scaleY = value
            }
        }
    }
}
