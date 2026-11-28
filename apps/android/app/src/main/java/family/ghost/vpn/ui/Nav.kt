package family.ghost.vpn.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Floating glass dock, after GhostFlix's mobile footer: a translucent rounded pill
 * with a hairline glow edge. The active tab gets a gradient pill that slides between
 * tabs on a spring, its icon bounces and its label fades in; other tabs are icon-only.
 * A light haptic tick on every change.
 */
@Composable
fun GlassNav(tab: Tab, tabs: List<Tab>, onTab: (Tab) -> Unit, modifier: Modifier = Modifier, reducedMotion: Boolean = false) {
    val view = LocalView.current
    val density = LocalDensity.current
    val bounds = remember { mutableStateMapOf<Tab, Pair<Float, Float>>() }
    val target = bounds[tab]
    val slide = if (reducedMotion) tween<Dp>(0) else spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
    val indicatorX by animateDpAsState(with(density) { (target?.first ?: 0f).toDp() }, slide, label = "x")
    val indicatorW by animateDpAsState(with(density) { (target?.second ?: 0f).toDp() }, slide, label = "w")
    val mint = Ghost.Mint
    val violet = Ghost.Violet
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .height(64.dp)
            .shadow(20.dp, shape, ambientColor = mint.copy(alpha = 0.5f), spotColor = Color.Black)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xCC1A1E30), Color(0xE00A0C16))))
            .border(1.dp, Brush.verticalGradient(listOf(mint.copy(alpha = 0.35f), Color(0x14FFFFFF))), shape)
            .padding(6.dp),
    ) {
        if (target != null) {
            Box(
                Modifier
                    .offset(x = indicatorX)
                    .width(indicatorW)
                    .fillMaxHeight()
                    .shadow(10.dp, shape, ambientColor = mint.copy(alpha = 0.55f), spotColor = violet.copy(alpha = 0.7f))
                    .clip(shape)
                    .background(Brush.horizontalGradient(listOf(mint, violet)))
                    .drawBehind { drawRect(Color.White.copy(alpha = 0.16f), size = Size(size.width, size.height / 2)) },
            )
        }
        Row(Modifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { item ->
                val selected = item == tab
                val weight by animateFloatAsState(if (selected) 1.9f else 1f, if (reducedMotion) tween(0) else spring(dampingRatio = 0.8f), label = "weight")
                val scale by animateFloatAsState(if (selected) 1.12f else 1f, if (reducedMotion) tween(0) else spring(dampingRatio = 0.38f, stiffness = 420f), label = "bounce")
                val itemSource = remember { MutableInteractionSource() }
                val itemPressed by itemSource.collectIsPressedAsState()
                val squeeze by animateFloatAsState(if (itemPressed && !reducedMotion) 0.84f else 1f, if (reducedMotion) tween(0) else spring(dampingRatio = 0.4f, stiffness = 520f), label = "squeeze")
                Row(
                    Modifier
                        .weight(weight)
                        .fillMaxHeight()
                        .clip(shape)
                        .onGloballyPositioned { bounds[item] = it.positionInParent().x to it.size.width.toFloat() }
                        .clickable(interactionSource = itemSource, indication = null, role = Role.Tab) {
                            if (!selected) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onTab(item)
                        }
                        .semantics { this.selected = selected; contentDescription = item.label },
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (selected) Ghost.Ink else Ghost.Cream.copy(alpha = 0.78f)
                    Box(Modifier.size(24.dp).scale(scale * squeeze), contentAlignment = Alignment.Center) { NavIcon(item, selected, tint) }
                    AnimatedVisibility(
                        visible = selected,
                        enter = fadeIn(tween(220, delayMillis = 60)) + expandHorizontally(tween(260)),
                        exit = fadeOut(tween(120)) + shrinkHorizontally(tween(200)),
                    ) {
                        Row {
                            Spacer(Modifier.width(7.dp))
                            T(item.label, 14.sp, Ghost.Ink, FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavIcon(tab: Tab, selected: Boolean, tint: Color) {
    when (tab) {
        Tab.Home -> Icon(if (selected) Icons.Filled.Home else Icons.Outlined.Home, null, tint = tint)
        Tab.Stats -> Bars(tint)
        Tab.Invite -> Icon(if (selected) Icons.Filled.Person else Icons.Outlined.Person, null, tint = tint)
        Tab.Settings -> Icon(if (selected) Icons.Filled.Settings else Icons.Outlined.Settings, null, tint = tint)
        Tab.Tools -> Wrench(tint)
        Tab.Admin -> Crown(tint, selected)
    }
}

@Composable
fun Wrench(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val s = size.minDimension
        drawRoundRect(tint, Offset(s * 0.42f, s * 0.18f), androidx.compose.ui.geometry.Size(s * 0.16f, s * 0.72f), cornerRadius = CornerRadius(s * 0.08f))
        drawCircle(tint, s * 0.22f, Offset(s * 0.5f, s * 0.28f))
        drawCircle(Ghost.Ink, s * 0.10f, Offset(s * 0.5f, s * 0.28f))
    }
}

@Composable
fun Bars(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width / 7
        listOf(0.45f, 0.8f, 0.6f).forEachIndexed { i, h ->
            val x = w * (1 + i * 2)
            drawLine(tint, Offset(x + w / 2, size.height), Offset(x + w / 2, size.height * (1 - h)), strokeWidth = w, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun Crown(tint: Color, filled: Boolean = false) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.1f, h * 0.32f); lineTo(w * 0.32f, h * 0.55f); lineTo(w * 0.5f, h * 0.2f)
            lineTo(w * 0.68f, h * 0.55f); lineTo(w * 0.9f, h * 0.32f); lineTo(w * 0.8f, h * 0.8f); lineTo(w * 0.2f, h * 0.8f); close()
        }
        if (filled) drawPath(path, tint) else drawPath(path, tint, style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.08f))
    }
}
