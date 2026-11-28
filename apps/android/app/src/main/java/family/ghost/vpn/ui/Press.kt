package family.ghost.vpn.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Press feedback used across the app: the surface squeezes down on a spring and
 * bounces back, a soft glow spreads from the touch point, and Android gives a light
 * haptic tick on the tap. Put this first in the chain (before glass or background)
 * so the whole card moves, not just its content. Reduced motion keeps only the tick.
 */
fun Modifier.pressable(
    radius: Dp = 16.dp,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    haptic: Int = HapticFeedbackConstants.CLOCK_TICK,
    glow: Color = Ghost.Mint,
    pressedScale: Float = 0.965f,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val down = pressed && enabled
    val scale by animateFloatAsState(
        if (down && !reduced) pressedScale else 1f,
        if (reduced) tween(0) else spring(dampingRatio = 0.42f, stiffness = 560f),
        label = "press-scale",
    )
    val glowAlpha by animateFloatAsState(if (down && !reduced) 1f else 0f, tween(if (down) 90 else 380), label = "press-glow")
    val spread by animateFloatAsState(if (down) 1f else 0.3f, tween(420, easing = FastOutSlowInEasing), label = "press-spread")
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    LaunchedEffect(source) {
        source.interactions.collect { if (it is PressInteraction.Press) origin = it.pressPosition }
    }
    val view = LocalView.current
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            if (glowAlpha > 0.01f) {
                val center = if (origin != Offset.Unspecified) origin else Offset(size.width / 2f, size.height / 2f)
                val reach = maxOf(size.width, size.height) * (0.35f + 0.65f * spread)
                val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius.toPx()))) }
                clipPath(clip) {
                    drawCircle(
                        Brush.radialGradient(listOf(glow.copy(alpha = 0.26f * glowAlpha), Color.Transparent), center = center, radius = reach),
                        radius = reach,
                        center = center,
                    )
                }
            }
        }
        .tapTarget(source, enabled, role) {
            if (haptic >= 0) view.performHapticFeedback(haptic)
            onClick()
        }
}

private fun Modifier.tapTarget(source: MutableInteractionSource, enabled: Boolean, role: Role?, onClick: () -> Unit): Modifier =
    this.clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)

/** A glass card that presses, glows and ticks. Drop-in for `glass(radius).clickable(...)`. */
fun Modifier.pressGlass(
    radius: Dp = 16.dp,
    strong: Boolean = false,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClick: () -> Unit,
): Modifier = this.pressable(radius, enabled, role, onClick = onClick).glass(radius, strong)
