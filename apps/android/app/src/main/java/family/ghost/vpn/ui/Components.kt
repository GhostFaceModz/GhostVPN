package family.ghost.vpn.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.util.Locale

@Composable
fun T(
    text: String,
    size: TextUnit = 15.sp,
    color: Color = Ghost.Cream,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text, modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontFamily = Ghost.font, fontSize = size, color = color, fontWeight = weight, textAlign = align ?: TextAlign.Start),
    )
}

@Composable
fun Title(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp)) {
        T(title, 34.sp, Ghost.Cream, FontWeight.SemiBold)
        T(subtitle, 15.sp, Ghost.Mute)
    }
}

@Composable
fun SectionLabel(text: String) {
    T(text.uppercase(Locale.UK), 12.sp, Ghost.Faint, FontWeight.SemiBold, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp))
}

@Composable
fun Chip(text: String, lit: Boolean) {
    val bg by animateColorAsState(if (lit) Ghost.Mint.copy(alpha = 0.18f) else Color(0x14FFFFFF), tween(400), label = "chip")
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(bg)
            .border(1.dp, if (lit) Ghost.Mint.copy(alpha = 0.45f) else Color(0x1FFFFFFF), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) { T(text, 13.sp, if (lit) Ghost.Mint else Ghost.Mute, FontWeight.Medium) }
}

@Composable
fun UkFlag(size: Dp = 24.dp) {
    Canvas(Modifier.size(size).clip(CircleShape)) {
        drawRect(Color(0xFF012169))
        val w = this.size.width
        val h = this.size.height
        drawLine(Color.White, Offset(0f, 0f), Offset(w, h), strokeWidth = w * 0.2f)
        drawLine(Color.White, Offset(w, 0f), Offset(0f, h), strokeWidth = w * 0.2f)
        drawLine(Color(0xFFC8102E), Offset(0f, 0f), Offset(w, h), strokeWidth = w * 0.08f)
        drawLine(Color(0xFFC8102E), Offset(w, 0f), Offset(0f, h), strokeWidth = w * 0.08f)
        drawLine(Color.White, Offset(w / 2, 0f), Offset(w / 2, h), strokeWidth = w * 0.3f)
        drawLine(Color.White, Offset(0f, h / 2), Offset(w, h / 2), strokeWidth = w * 0.3f)
        drawLine(Color(0xFFC8102E), Offset(w / 2, 0f), Offset(w / 2, h), strokeWidth = w * 0.17f)
        drawLine(Color(0xFFC8102E), Offset(0f, h / 2), Offset(w, h / 2), strokeWidth = w * 0.17f)
    }
}

@Composable
fun Sparkline(values: List<Float>, modifier: Modifier, fill: Boolean = false) {
    val mint = Ghost.Mint
    val violet = Ghost.Violet
    Canvas(modifier) {
        if (values.size < 2) {
            drawLine(Color(0x2EFFFFFF), Offset(0f, size.height - 2), Offset(size.width, size.height - 2), strokeWidth = 3f)
            return@Canvas
        }
        val max = values.maxOrNull()?.coerceAtLeast(0.1f) ?: 1f
        val step = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * step
            val y = size.height - (v / max) * (size.height * 0.85f) - 2
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        if (fill) {
            val area = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            drawPath(area, Brush.verticalGradient(listOf(violet.copy(alpha = 0.55f), mint.copy(alpha = 0.05f))))
        }
        drawPath(path, Brush.horizontalGradient(listOf(mint, violet)), style = Stroke(width = 5f, cap = StrokeCap.Round))
    }
}

/** Simple bar chart for usage history. [labels] shows every nth label under the bars. */
@Composable
fun BarChart(values: List<Long>, labels: List<String>, modifier: Modifier, labelEvery: Int = 1) {
    val mint = Ghost.Mint
    val violet = Ghost.Violet
    val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val n = values.size.coerceAtLeast(1)
            val slot = size.width / n
            val barW = slot * 0.62f
            values.forEachIndexed { i, v ->
                val h = if (v <= 0) 4f else (v.toFloat() / max) * (size.height - 6f) + 4f
                drawRoundRect(
                    Brush.verticalGradient(listOf(mint, violet.copy(alpha = 0.7f)), startY = size.height - h, endY = size.height),
                    topLeft = Offset(i * slot + (slot - barW) / 2, size.height - h),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 3, barW / 3),
                    alpha = if (v <= 0) 0.25f else 1f,
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            labels.forEachIndexed { i, label ->
                T(if (i % labelEvery == 0) label else "", 10.sp, Ghost.Faint, modifier = Modifier.weight(1f), align = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

@Composable
fun QualityBars(bars: Int, modifier: Modifier = Modifier) {
    val mint = Ghost.Mint
    Canvas(modifier.size(18.dp, 14.dp)) {
        val w = size.width / 7
        for (i in 0 until 4) {
            val h = size.height * (0.35f + 0.65f * i / 3f)
            drawRoundRect(
                if (i < bars) mint else Color(0x33FFFFFF),
                topLeft = Offset(i * w * 2, size.height - h), size = Size(w * 1.3f, h), cornerRadius = CornerRadius(2f, 2f),
            )
        }
    }
}

@Composable
fun Tick(ok: Boolean?, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(16.dp).clip(CircleShape).background(
                when (ok) {
                    true -> Ghost.Good
                    false -> Ghost.Warn
                    null -> Color(0x33FFFFFF)
                },
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (ok == false) Icons.Filled.Warning else Icons.Filled.Check, null, tint = Ghost.Ink, modifier = Modifier.size(11.dp))
        }
        Spacer(Modifier.width(5.dp))
        T(label, 13.sp, Ghost.Mute)
    }
}

@Composable
fun MiniStat(label: String, value: String, unit: String, modifier: Modifier) {
    Column(modifier) {
        T(label, 11.sp, Ghost.Faint, FontWeight.Medium)
        Row(verticalAlignment = Alignment.Bottom) {
            T(value, 17.sp, Ghost.Cream, FontWeight.SemiBold, maxLines = 1)
            if (unit.isNotBlank()) T(" $unit", 12.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 2.dp), maxLines = 1)
        }
    }
}

@Composable
fun Tile(label: String, value: String, modifier: Modifier) {
    Column(modifier.glass(16.dp).padding(14.dp)) {
        T(label, 11.sp, Ghost.Faint, FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        T(value, 22.sp, Ghost.Cream, FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun GhostSwitch(on: Boolean) {
    val knob by animateDpAsState(if (on) 24.dp else 2.dp, spring(dampingRatio = 0.6f, stiffness = 500f), label = "knob")
    val track by animateColorAsState(if (on) Ghost.Mint else Color(0x33FFFFFF), label = "track")
    Box(Modifier.width(50.dp).height(28.dp).clip(RoundedCornerShape(50)).background(track)) {
        Box(Modifier.padding(start = knob, top = 2.dp).size(24.dp).clip(CircleShape).background(if (on) Ghost.Ink else Ghost.Cream))
    }
}

@Composable
fun Toggle(title: String, body: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(16.dp)
            .clickable(role = Role.Switch) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onChange(!on) }
            .semantics { stateDescription = if (on) "On" else "Off" }
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            T(title, 16.sp, Ghost.Cream, FontWeight.Medium)
            T(body, 13.sp, Ghost.Mute)
        }
        GhostSwitch(on)
    }
}

@Composable
fun NavRow(title: String, value: String, modifier: Modifier = Modifier, leading: @Composable (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp).glass(16.dp).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        T(title, 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
        T(value, 14.sp, Ghost.Mute, maxLines = 1)
        Icon(Icons.Filled.KeyboardArrowRight, null, tint = Ghost.Mute)
    }
}

@Composable
fun SmallButton(label: String, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.clip(shape)
            .then(if (primary) Modifier.background(Ghost.mintViolet) else Modifier.background(Color(0x14FFFFFF)).border(1.dp, Color(0x2EFFFFFF), shape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, 14.sp, if (primary) Ghost.Ink else if (enabled) Ghost.Cream else Ghost.Faint, FontWeight.SemiBold, maxLines = 1) }
}

val AVATARS = listOf(
    "ghost" to "👻", "reaper" to "💀", "skull" to "☠️", "bat" to "🦇", "moon" to "🌙", "flame" to "🔥",
    "bolt" to "⚡", "star" to "⭐", "crown" to "👑", "gem" to "💎", "cat" to "🐱", "fox" to "🦊",
)

fun avatarEmoji(id: String): String = AVATARS.firstOrNull { it.first == id }?.second ?: "👻"

@Composable
fun Avatar(id: String, size: Dp = 36.dp, ring: Boolean = false) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Ghost.Mint.copy(alpha = 0.28f), Ghost.Violet.copy(alpha = 0.28f))))
            .then(if (ring) Modifier.border(2.dp, Ghost.Mint, CircleShape) else Modifier.border(1.dp, Color(0x33FFFFFF), CircleShape))
            .semantics { contentDescription = "Avatar $id" },
        contentAlignment = Alignment.Center,
    ) { Text(avatarEmoji(id), fontSize = (size.value * 0.5f).sp) }
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x14FFFFFF)).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (on) Ghost.Mint.copy(alpha = 0.2f) else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(i) }.padding(horizontal = 14.dp, vertical = 6.dp),
            ) { T(label, 13.sp, if (on) Ghost.Mint else Ghost.Mute, FontWeight.Medium) }
        }
    }
}

fun mbps(bytesPerSecond: Long): String {
    val value = bytesPerSecond * 8 / 1_000_000.0
    return if (value >= 100) String.format(Locale.UK, "%.0f", value) else String.format(Locale.UK, "%.1f", value)
}

fun session(connectedAt: Long, now: Long = System.currentTimeMillis()): String {
    if (connectedAt <= 0) return "00:00:00"
    val s = ((now - connectedAt) / 1000).coerceAtLeast(0)
    return String.format(Locale.UK, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
}

fun bytesPair(value: Long): Pair<String, String> = when {
    value >= 1_000_000_000 -> String.format(Locale.UK, "%.1f", value / 1e9) to "GB"
    value >= 1_000_000 -> String.format(Locale.UK, "%.0f", value / 1e6) to "MB"
    value >= 1_000 -> String.format(Locale.UK, "%.0f", value / 1e3) to "KB"
    else -> "$value" to "B"
}

fun count(value: Long?): String = value?.let { String.format(Locale.UK, "%,d", it) } ?: "—"

fun qrBitmap(text: String, size: Int = 512): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    for (x in 0 until size) for (y in 0 until size) bitmap.setPixel(x, y, if (matrix[x, y]) 0xFF0B0D16.toInt() else 0xFFFFFFFF.toInt())
    return bitmap
}
