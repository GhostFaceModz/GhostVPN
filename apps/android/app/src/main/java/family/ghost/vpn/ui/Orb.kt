package family.ghost.vpn.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import family.ghost.vpn.R
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** True when the user turned animations off (Settings > Accessibility > Remove animations). */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * The obsidian reaper orb.
 *  - Standby: dim, desaturated reaper with a slow breathing glow.
 *  - Connecting: a comet ring sweeps round while the glow shimmers.
 *  - Connect: the reaper ignites. Ember pulse, one ring sweep, crossfade to the lit art, embers drift.
 *  - Disconnect: the glow collapses inward and the art fades back to standby.
 * With reduced motion every change is a plain fade and nothing loops.
 */
@Composable
fun ReaperOrb(
    on: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 232.dp,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val ignite by animateFloatAsState(
        targetValue = if (on) 1f else 0f,
        animationSpec = if (reducedMotion) tween(150) else if (on) tween(950, easing = FastOutSlowInEasing) else tween(750, easing = LinearOutSlowInEasing),
        label = "ignite",
    )
    val pulse = remember { Animatable(1f) }
    val sweep = remember { Animatable(0f) }
    val collapse = remember { Animatable(0f) }
    var wasOn by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (reducedMotion) {
            wasOn = on
            return@LaunchedEffect
        }
        if (on && !wasOn) {
            pulse.snapTo(0f)
            sweep.snapTo(0f)
            kotlinx.coroutines.coroutineScope {
                launch { pulse.animateTo(1f, tween(1300, easing = LinearOutSlowInEasing)) }
                launch { sweep.animateTo(360f, tween(900, easing = FastOutSlowInEasing)) }
            }
        } else if (!on && wasOn) {
            collapse.snapTo(1f)
            collapse.animateTo(0f, tween(800, easing = FastOutSlowInEasing))
        }
        wasOn = on
    }

    val loop = rememberInfiniteTransition(label = "orb-loop")
    val spin by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "spin")
    val shimmer by loop.animateFloat(0.25f, 0.85f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "shimmer")
    val breathe by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3200), RepeatMode.Reverse), label = "breathe")
    val drift by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "drift")

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.94f else 1f, if (reducedMotion) tween(0) else androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 380f), label = "press")

    val showBusy = busy && !on
    val breatheAmt = if (reducedMotion || on || showBusy) 0f else breathe

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = press * (0.97f + 0.03f * ignite)
                scaleY = press * (0.97f + 0.03f * ignite)
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val r = this.size.minDimension / 2f * 0.80f
            // Outer aura: mint/violet when lit, faint when standby, shimmering while connecting.
            val auraStrength = 0.10f + 0.06f * breatheAmt + 0.34f * ignite + (if (showBusy) 0.25f * (if (reducedMotion) 0.5f else shimmer) else 0f) + 0.5f * collapse.value * 0.4f
            drawCircle(
                Brush.radialGradient(
                    listOf(Ghost.Mint.copy(alpha = auraStrength), Ghost.Violet.copy(alpha = auraStrength * 0.45f), Color.Transparent),
                    center = c,
                    radius = r * 1.32f,
                ),
                radius = r * 1.32f,
                center = c,
            )
            // Ember pulse ring on ignite.
            if (pulse.value < 1f) {
                val p = pulse.value
                drawCircle(
                    Ghost.Ember.copy(alpha = (1f - p) * 0.85f),
                    radius = r * (1.0f + 0.32f * p),
                    center = c,
                    style = Stroke(width = (10f * (1f - p)).coerceAtLeast(1f)),
                )
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = (1f - p) * 0.35f), Color.Transparent), center = c, radius = r),
                    radius = r,
                    center = c,
                )
            }
            // Power-down: the ring collapses inward.
            if (collapse.value > 0f) {
                val k = collapse.value
                drawCircle(
                    Ghost.Mint.copy(alpha = k * 0.6f),
                    radius = r * (0.55f + 0.45f * k),
                    center = c,
                    style = Stroke(width = 3f + 5f * k),
                )
            }
            // Base ring.
            drawCircle(
                lerp(Color(0x33FFFFFF), Ghost.Mint.copy(alpha = 0.75f), ignite),
                radius = r,
                center = c,
                style = Stroke(width = 1.5.dp.toPx()),
            )
            val ringSize = Size(r * 2, r * 2)
            val topLeft = Offset(c.x - r, c.y - r)
            // One sweep round the ring as it ignites.
            if (on && sweep.value in 0.1f..359.9f) {
                drawArc(
                    Brush.sweepGradient(listOf(Ghost.Violet, Ghost.Mint, Ghost.Ember, Ghost.Violet), center = c),
                    startAngle = -90f,
                    sweepAngle = sweep.value,
                    useCenter = false,
                    topLeft = topLeft,
                    size = ringSize,
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            // Connecting: comet ring.
            if (showBusy) {
                rotate(if (reducedMotion) 0f else spin, c) {
                    drawArc(
                        Brush.sweepGradient(listOf(Color.Transparent, Ghost.Violet.copy(alpha = 0.6f), Ghost.Mint), center = c),
                        startAngle = 0f,
                        sweepAngle = if (reducedMotion) 360f else 220f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = ringSize,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
            // Embers drifting off the lit orb.
            if (on && !reducedMotion) {
                for (i in 0 until 12) {
                    val t = (drift + i / 12f) % 1f
                    val angle = (i * 137.5f) * (PI / 180f).toFloat()
                    val dist = r * (0.95f + 0.38f * t)
                    val x = c.x + cos(angle) * dist
                    val y = c.y + sin(angle) * dist - r * 0.18f * t
                    drawCircle(
                        (if (i % 3 == 0) Ghost.Violet else Ghost.Mint).copy(alpha = (1f - t) * 0.75f * ignite),
                        radius = (1.4f + 2.2f * (1f - t)).dp.toPx(),
                        center = Offset(x, y),
                    )
                }
            }
        }
        // Glass sphere with the reaper inside.
        val inner = size * 0.78f
        Box(
            Modifier
                .size(inner)
                .clip(CircleShape),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Brush.radialGradient(listOf(Color(0xFF1A1830), Color(0xFF07080D)), center = center, radius = this.size.minDimension / 2))
            }
            val standby = remember { ColorMatrix().apply { setToSaturation(0.35f) } }
            Image(
                painter = painterResource(R.drawable.ghost_disconnected),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = ColorFilter.colorMatrix(standby),
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = (1f - ignite) * 0.85f + 0.15f * breatheAmt * (1f - ignite) },
            )
            val theme = Ghost.theme
            val tint = remember(theme) { if (theme.hue == 0f) null else ColorFilter.colorMatrix(hueMatrix(theme.hue)) }
            Image(
                painter = painterResource(R.drawable.ghost_connected),
                contentDescription = if (on) "Connected. Tap to disconnect." else "Tap to connect.",
                contentScale = ContentScale.Crop,
                colorFilter = tint,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    alpha = ignite
                    scaleX = 0.94f + 0.06f * ignite
                    scaleY = 0.94f + 0.06f * ignite
                },
            )
            // Specular highlight so it reads as glass.
            Canvas(Modifier.fillMaxSize()) {
                drawOval(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), startY = 0f, endY = this.size.height * 0.45f),
                    topLeft = Offset(this.size.width * 0.18f, this.size.height * 0.04f),
                    size = Size(this.size.width * 0.64f, this.size.height * 0.36f),
                )
            }
        }
    }
}
