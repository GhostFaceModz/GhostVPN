package family.ghost.vpn.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import family.ghost.vpn.R
import family.ghost.vpn.util.formatBytes
import java.util.Locale

enum class Tab { Home, Stats, Invite, Settings, Admin }

/** Everything the screens can ask for. Kept separate so screenshots can render without a ViewModel. */
class GhostActions(
    val toggle: () -> Unit = {},
    val leakCheck: () -> Unit = {},
    val speedTest: () -> Unit = {},
    val copyLink: () -> Unit = {},
    val shareLink: () -> Unit = {},
    val setAutoConnect: (Boolean) -> Unit = {},
    val setPublicWifi: (Boolean) -> Unit = {},
    val setKillSwitch: (Boolean) -> Unit = {},
    val setGhostMode: (Boolean) -> Unit = {},
    val setAdBlock: (Boolean) -> Unit = {},
    val setStartOnBoot: (Boolean) -> Unit = {},
    val setDataAlerts: (Boolean) -> Unit = {},
    val setGamingMode: (Boolean) -> Unit = {},
    val unlockAdmin: (String) -> Unit = {},
    val lockAdmin: () -> Unit = {},
    val refreshPeers: () -> Unit = {},
    val kick: (String, Boolean) -> Unit = { _, _ -> },
)

@Composable
fun GhostScaffold(state: UiState, tab: Tab, onTab: (Tab) -> Unit, actions: GhostActions, reducedMotion: Boolean = rememberReducedMotion()) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Ghost.Ink)
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Ghost.Night, Ghost.Ink, Color(0xFF090A12))))
                drawCircle(
                    Brush.radialGradient(listOf(Ghost.Mint.copy(alpha = 0.16f), Color.Transparent), center = Offset(0f, size.height * 0.62f), radius = size.width * 0.9f),
                    radius = size.width * 0.9f,
                    center = Offset(0f, size.height * 0.62f),
                )
                drawCircle(
                    Brush.radialGradient(listOf(Ghost.Violet.copy(alpha = 0.18f), Color.Transparent), center = Offset(size.width, size.height * 0.7f), radius = size.width * 0.9f),
                    radius = size.width * 0.9f,
                    center = Offset(size.width, size.height * 0.7f),
                )
            },
    ) {
        // One phone column at any width. On a wide screen (an unfolded Fold, a tablet) it stays
        // phone-sized in the middle instead of splitting into panes.
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.weight(1f).widthIn(max = 460.dp).fillMaxWidth()) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = { fadeIn(androidx.compose.animation.core.tween(220)) togetherWith fadeOut(androidx.compose.animation.core.tween(160)) },
                    label = "tab",
                ) { current ->
                    when (current) {
                        Tab.Home -> HomeScreen(state, actions, reducedMotion)
                        Tab.Stats -> StatsScreen(state, actions)
                        Tab.Invite -> InviteScreen(state, actions, onAdmin = { onTab(Tab.Admin) })
                        Tab.Settings -> SettingsScreen(state, actions, onAdmin = { onTab(Tab.Admin) })
                        Tab.Admin -> AdminScreen(state, actions)
                    }
                }
            }
            BottomBar(tab, onTab, Modifier.widthIn(max = 460.dp))
        }
    }
}

// ---------------------------------------------------------------- Shared pieces

@Composable
private fun ScreenColumn(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) { content() }
}

@Composable
fun AppHeader(pill: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, Ghost.Mint.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
        ) {
            Image(painterResource(R.drawable.ghost_master), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        T("GhostVPN", 20.sp, Ghost.Cream, FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        if (pill != null) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Ghost.Mint)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) { T(pill, 13.sp, Ghost.Ink, FontWeight.SemiBold) }
        }
    }
}

@Composable
fun T(
    text: String,
    size: TextUnit = 15.sp,
    color: Color = Ghost.Cream,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
) {
    Text(text, modifier = modifier, style = TextStyle(fontFamily = Ghost.font, fontSize = size, color = color, fontWeight = weight, textAlign = align ?: TextAlign.Start))
}

@Composable
private fun Title(title: String, subtitle: String) {
    Spacer(Modifier.height(14.dp))
    T(title, 34.sp, Ghost.Cream, FontWeight.SemiBold)
    T(subtitle, 15.sp, Ghost.Mute)
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Chip(text: String, lit: Boolean) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (lit) Ghost.Mint else Color(0x1FFFFFFF))
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) { T(text, 13.sp, if (lit) Ghost.Ink else Ghost.Mute, FontWeight.Medium) }
}

@Composable
fun UkFlag(size: androidx.compose.ui.unit.Dp = 24.dp) {
    Canvas(Modifier.size(size).clip(CircleShape)) {
        val w = this.size.width
        val h = this.size.height
        drawRect(Color(0xFF012169))
        val white = Color.White
        val red = Color(0xFFC8102E)
        drawLine(white, Offset(0f, 0f), Offset(w, h), strokeWidth = w * 0.2f)
        drawLine(white, Offset(w, 0f), Offset(0f, h), strokeWidth = w * 0.2f)
        drawLine(red, Offset(0f, 0f), Offset(w, h), strokeWidth = w * 0.07f)
        drawLine(red, Offset(w, 0f), Offset(0f, h), strokeWidth = w * 0.07f)
        drawRect(white, Offset(w * 0.4f, 0f), Size(w * 0.2f, h))
        drawRect(white, Offset(0f, h * 0.4f), Size(w, h * 0.2f))
        drawRect(red, Offset(w * 0.44f, 0f), Size(w * 0.12f, h))
        drawRect(red, Offset(0f, h * 0.44f), Size(w, h * 0.12f))
    }
}

@Composable
private fun Sparkline(values: List<Float>, modifier: Modifier, fill: Boolean = false) {
    Canvas(modifier) {
        val data = if (values.size < 2) List(24) { 0f } else values
        val max = (data.maxOrNull() ?: 0f).coerceAtLeast(0.5f)
        val step = size.width / (data.size - 1)
        val path = Path()
        data.forEachIndexed { i, v ->
            val x = i * step
            val y = size.height - (v / max) * size.height * 0.85f - size.height * 0.05f
            if (i == 0) path.moveTo(x, y) else {
                val px = (i - 1) * step
                val py = size.height - (data[i - 1] / max) * size.height * 0.85f - size.height * 0.05f
                path.cubicTo(px + step / 2, py, x - step / 2, y, x, y)
            }
        }
        if (fill) {
            val area = Path().apply {
                addPath(path)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(Ghost.Mint.copy(alpha = 0.55f), Ghost.Violet.copy(alpha = 0.25f), Color.Transparent)))
        }
        drawPath(path, Brush.horizontalGradient(listOf(Ghost.Mint, Ghost.Violet)), style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

fun mbps(bytesPerSecond: Long): String {
    val value = bytesPerSecond * 8 / 1_000_000.0
    return if (value >= 10) String.format(Locale.UK, "%.0f", value) else String.format(Locale.UK, "%.1f", value)
}

fun session(connectedAt: Long, now: Long = System.currentTimeMillis()): String {
    if (connectedAt <= 0) return "00:00:00"
    val s = ((now - connectedAt) / 1000).coerceAtLeast(0)
    return String.format(Locale.UK, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
}

private fun bytesPair(value: Long): Pair<String, String> {
    val parts = formatBytes(value).split(" ")
    return (parts.getOrNull(0) ?: "0") to (parts.getOrNull(1) ?: "")
}

// ---------------------------------------------------------------- Home

@Composable
fun HomeScreen(state: UiState, actions: GhostActions, reducedMotion: Boolean) {
    val connected = state.connected
    val busy = state.phase == Phase.Connecting || state.enrolling
    ScreenColumn {
        AppHeader(pill = "LONDON")
        Spacer(Modifier.height(10.dp))
        val title = when {
            connected -> "You're in"
            state.enrolling -> "Setting up"
            state.phase == Phase.Connecting -> "Connecting"
            state.phase == Phase.Disconnecting -> "Going quiet"
            state.setupError != null -> "Couldn't connect"
            else -> "Standing by"
        }
        val subtitle = when {
            connected && state.autoConnect -> "Connected automatically"
            connected -> "Connected"
            state.enrolling -> "Linking this phone to GhostVPN London"
            state.phase == Phase.Connecting -> "Opening the tunnel"
            state.setupError != null -> state.setupError
            !state.serverReady && !state.hasProfile -> "This build isn't linked to the server yet"
            else -> "Tap the reaper to connect"
        }
        AnimatedContent(targetState = title, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "title", modifier = Modifier.fillMaxWidth()) {
            T(it, 40.sp, Ghost.Cream, FontWeight.SemiBold, Modifier.fillMaxWidth(), TextAlign.Center)
        }
        T(subtitle, 15.sp, if (state.setupError != null && !connected) Ghost.Warn else Ghost.Mint, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ReaperOrb(on = connected, busy = busy, onClick = actions.toggle, reducedMotion = reducedMotion)
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .then(if (connected) Modifier.glass(16.dp, strong = true) else Modifier.clip(RoundedCornerShape(16.dp)).background(Ghost.mintViolet))
                .clickable(onClick = actions.toggle),
            contentAlignment = Alignment.Center,
        ) {
            T(
                when {
                    busy -> "Connecting…"
                    state.phase == Phase.Disconnecting -> "Disconnecting…"
                    connected -> "Disconnect"
                    state.setupError != null -> "Try again"
                    else -> "Connect"
                },
                17.sp,
                if (connected) Ghost.Cream else Ghost.Ink,
                FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().glass(16.dp).padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            UkFlag()
            Spacer(Modifier.width(10.dp))
            T(state.location, 16.sp, Ghost.Cream, modifier = Modifier.weight(1f))
            T(if (connected && state.pingMs != null) "${state.pingMs} ms" else "—", 16.sp, Ghost.Mint, FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(if (connected && state.ipHidden != false) "IP Hidden" else "IP Visible", connected && state.ipHidden != false)
            Chip(if (state.ghostMode) "Ghost Mode On" else "Ghost Mode Off", state.ghostMode)
            Chip(if (state.killSwitch) "Kill switch On" else "Kill switch Off", state.killSwitch)
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().glass(16.dp).clickable(onClick = actions.leakCheck).padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            T("Leak check", 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
            if (state.leakChecking) {
                T("Checking…", 14.sp, Ghost.Mute)
            } else {
                Tick(state.ipHidden, "IP hidden")
                Spacer(Modifier.width(12.dp))
                Tick(state.dnsHidden, "DNS hidden")
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().glass(16.dp).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Live speed", 16.sp, Ghost.Cream, FontWeight.Medium)
                Spacer(Modifier.width(14.dp))
                Sparkline(state.history, Modifier.weight(1f).height(28.dp))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                MiniStat("SESSION", session(state.connectedAt), "", Modifier.weight(1.25f))
                val (amount, unit) = bytesPair(state.sessionBytes)
                MiniStat("DATA", amount, unit, Modifier.weight(1f))
                MiniStat("DOWN", if (connected) mbps(state.downBps) else "—", if (connected) "Mbps" else "", Modifier.weight(1f))
                MiniStat("PING", state.pingMs?.toString() ?: "—", if (state.pingMs != null) "ms" else "", Modifier.weight(0.8f))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            T(state.blocked?.let { String.format(Locale.UK, "%,d", it) } ?: "—", 14.sp, Ghost.Cream, FontWeight.SemiBold)
            T(" ads & trackers blocked   ", 14.sp, Ghost.Mute)
            T(state.queries?.let { String.format(Locale.UK, "%,d", it) } ?: "—", 14.sp, Ghost.Cream, FontWeight.SemiBold)
            T(" lookups", 14.sp, Ghost.Mute)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Tick(ok: Boolean?, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(16.dp).clip(CircleShape).background(
                when (ok) {
                    true -> Color(0xFF34D399)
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
private fun MiniStat(label: String, value: String, unit: String, modifier: Modifier) {
    Column(modifier) {
        T(label, 11.sp, Ghost.Faint, FontWeight.Medium)
        Row(verticalAlignment = Alignment.Bottom) {
            T(value, 17.sp, Ghost.Cream, FontWeight.SemiBold)
            if (unit.isNotBlank()) T(" $unit", 12.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 2.dp))
        }
    }
}

// ---------------------------------------------------------------- Stats

@Composable
fun StatsScreen(state: UiState, actions: GhostActions) {
    ScreenColumn {
        AppHeader()
        Title("Usage", "This session")
        val alertBytes = state.dataAlertGb * 1_000_000_000L
        val fraction = (state.monthBytes.toFloat() / alertBytes).coerceIn(0f, 1f)
        if (state.dataAlerts) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x1AFFFFFF))
                    .border(1.dp, Brush.horizontalGradient(listOf(Ghost.Mint, Ghost.Violet)), RoundedCornerShape(14.dp)),
            ) {
                Box(Modifier.fillMaxWidth(fraction.coerceAtLeast(0.04f)).height(40.dp).background(Brush.horizontalGradient(listOf(Ghost.Mint.copy(alpha = 0.85f), Ghost.Mint.copy(alpha = 0.35f)))))
                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, tint = Ghost.Ink, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    T("Data alert", 15.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
                    T("${formatBytes(state.monthBytes)} of ${state.dataAlertGb} GB", 14.sp, Ghost.Cream)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Column(Modifier.fillMaxWidth().glass(20.dp, strong = true).padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                val (amount, unit) = bytesPair(state.sessionBytes)
                T("$amount $unit", 30.sp, Ghost.Cream, FontWeight.SemiBold)
                T(" used", 15.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 4.dp))
                Spacer(Modifier.weight(1f))
                T(session(state.connectedAt), 26.sp, Ghost.Cream, FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            Sparkline(state.history, Modifier.fillMaxWidth().height(130.dp), fill = true)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile("DOWN", formatBytes(state.rx), Modifier.weight(1f))
            Tile("UP", formatBytes(state.tx), Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile("PING", state.pingMs?.let { "$it ms" } ?: "—", Modifier.weight(1f))
            Tile("BLOCKED", state.blocked?.let { String.format(Locale.UK, "%,d", it) } ?: "—", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().glass(16.dp).padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            T(state.queries?.let { String.format(Locale.UK, "%,d", it) } ?: "—", 20.sp, Ghost.Cream, FontWeight.SemiBold)
            T("  DNS lookups checked", 15.sp, Ghost.Mute, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.KeyboardArrowRight, null, tint = Ghost.Mute)
        }
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.fillMaxWidth().glass(16.dp).border(1.dp, Ghost.Mint.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).clickable(onClick = actions.speedTest).padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Gauge()
                Spacer(Modifier.width(8.dp))
                T(if (state.speedRunning) "Speed test · running" else "Speed test", 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
                if (state.gamingMode) T("Gaming mode", 12.sp, Ghost.Mint, FontWeight.Medium)
                Icon(Icons.Filled.KeyboardArrowRight, null, tint = Ghost.Mute)
            }
            Spacer(Modifier.height(6.dp))
            if (state.speedDown == null && !state.speedRunning) {
                T("Tap to test through the tunnel", 14.sp, Ghost.Mute)
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    T(state.speedDown?.let { String.format(Locale.UK, "%.1f", it) } ?: "…", 24.sp, Ghost.Cream, FontWeight.SemiBold)
                    T(" Mbps down  ", 13.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 3.dp))
                    T(state.speedUp?.let { String.format(Locale.UK, "%.1f", it) } ?: "…", 24.sp, Ghost.Cream, FontWeight.SemiBold)
                    T(" Mbps up  ", 13.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 3.dp))
                    T(state.speedPing?.let { "$it" } ?: "…", 24.sp, Ghost.Cream, FontWeight.SemiBold)
                    T(" ms", 13.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 3.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().glass(16.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            UkFlag(28.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                T(state.location, 15.sp, Ghost.Cream)
                T(state.pingMs?.let { "$it ms" } ?: "—", 13.sp, Ghost.Mute)
            }
            Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0x26FFFFFF)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                T(if (state.connected) "IP Hidden" else "Offline", 13.sp, Ghost.Cream, FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Gauge() {
    Canvas(Modifier.size(18.dp)) {
        drawArc(Ghost.Mint, 150f, 240f, false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        drawLine(Ghost.Mint, center, Offset(size.width * 0.8f, size.height * 0.3f), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    Column(modifier.glass(16.dp, strong = true).padding(14.dp)) {
        T(label, 12.sp, Ghost.Mute, FontWeight.Medium)
        T(value, 24.sp, Ghost.Cream, FontWeight.SemiBold)
    }
}

// ---------------------------------------------------------------- Invite

fun qrBitmap(text: String, size: Int = 512): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    val pixels = IntArray(size * size) { i -> if (matrix[i % size, i / size]) 0xFF0B0C14.toInt() else 0xFFF4F7FB.toInt() }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

@Composable
fun InviteScreen(state: UiState, actions: GhostActions, onAdmin: () -> Unit) {
    val qr = remember { qrBitmap(DOWNLOAD_LINK).asImageBitmap() }
    ScreenColumn {
        AppHeader()
        Title("Invite friends", "A private tunnel for you and a few friends.")
        Column(Modifier.fillMaxWidth().glass(22.dp, strong = true).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(220.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFFF4F7FB)).padding(12.dp)) {
                Image(qr, "Download link QR code", modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1FFFFFFF)).padding(horizontal = 12.dp, vertical = 12.dp)) {
                T(DOWNLOAD_LINK.removePrefix("https://"), 13.sp, Ghost.Cream)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(50)).border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(50)).clickable(onClick = actions.copyLink), contentAlignment = Alignment.Center) {
                    T("Copy link", 16.sp, Ghost.Cream, FontWeight.Medium)
                }
                Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(50)).background(Ghost.Mint).clickable(onClick = actions.shareLink), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Icon(Icons.Filled.Share, null, tint = Ghost.Ink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    T("Share", 16.sp, Ghost.Ink, FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Ghost.Mint))
            Spacer(Modifier.width(8.dp))
            val n = state.online
            T(if (n == null) "Friends online: —" else if (n == 1) "1 device online" else "$n devices online", 15.sp, Ghost.Mute)
        }
        Spacer(Modifier.height(14.dp))
        T("They scan it, install GhostVPN and open it. It links itself to London and connects. Nothing else to set up.", 14.sp, Ghost.Faint, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().glass(16.dp).clickable(onClick = onAdmin).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Person, null, tint = Ghost.Mint)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                T("Manage friends", 16.sp, Ghost.Cream, FontWeight.Medium)
                T("See who's online, kick or block a device", 13.sp, Ghost.Mute)
            }
            Icon(Icons.Filled.KeyboardArrowRight, null, tint = Ghost.Mute)
        }
    }
}

// ---------------------------------------------------------------- Settings

@Composable
fun SettingsScreen(state: UiState, actions: GhostActions, onAdmin: () -> Unit) {
    ScreenColumn {
        AppHeader()
        Title("Settings", "Protection that starts itself")
        Toggle("Auto-connect", "Connect as soon as you open the app.", state.autoConnect, actions.setAutoConnect)
        Toggle("Public Wi-Fi", "Auto-connect when you join a Wi-Fi network.", state.publicWifi, actions.setPublicWifi)
        Toggle("Kill switch", "Block all traffic if the connection drops.", state.killSwitch, actions.setKillSwitch)
        Toggle("Ghost Mode", "Ad blocking, leak check and kill switch together.", state.ghostMode, actions.setGhostMode)
        Toggle("Block ads and trackers", "Keep ads and trackers on the doorstep.", state.adBlock, actions.setAdBlock)
        Toggle("Start on boot", "Open GhostVPN when this device starts.", state.startOnBoot, actions.setStartOnBoot)
        Toggle("Data alerts", "Notify me at ${state.dataAlertGb} GB a month.", state.dataAlerts, actions.setDataAlerts)
        Toggle("Gaming mode", "Smaller packets for steadier game ping.", state.gamingMode, actions.setGamingMode)
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).glass(16.dp).clickable(onClick = onAdmin).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, null, tint = Ghost.Mint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            T("Admin", 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
            T(if (state.adminUnlocked) "Unlocked" else "Locked", 13.sp, Ghost.Mute)
            Icon(Icons.Filled.KeyboardArrowRight, null, tint = Ghost.Mute)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x14FFFFFF)).padding(14.dp)) {
            T(if (state.connected) "IP Hidden" else "Not connected", 15.sp, Ghost.Cream, FontWeight.SemiBold, Modifier.weight(1f))
            T(state.location, 15.sp, Ghost.Mute)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Toggle(title: String, body: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).glass(16.dp).clickable { onChange(!on) }.padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            T(title, 16.sp, Ghost.Cream, FontWeight.Medium)
            T(body, 13.sp, Ghost.Mute)
        }
        GhostSwitch(on)
    }
}

@Composable
private fun GhostSwitch(on: Boolean) {
    val knob by androidx.compose.animation.core.animateDpAsState(if (on) 28.dp else 2.dp, label = "knob")
    Box(
        Modifier
            .width(56.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(50))
            .background(if (on) Ghost.Mint else Color(0x33FFFFFF)),
    ) {
        T(if (on) "ON" else "OFF", 11.sp, if (on) Ghost.Ink else Ghost.Mute, FontWeight.SemiBold, Modifier.align(if (on) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 8.dp))
        Box(Modifier.padding(start = knob, top = 2.dp).size(24.dp).clip(CircleShape).background(if (on) Ghost.Ink else Ghost.Cream))
    }
}

// ---------------------------------------------------------------- Admin

@Composable
fun AdminScreen(state: UiState, actions: GhostActions) {
    var token by rememberSaveable { mutableStateOf("") }
    ScreenColumn {
        AppHeader()
        Title("Admin", "Your private network")
        if (!state.adminUnlocked) {
            Column(Modifier.fillMaxWidth().glass(18.dp).padding(16.dp)) {
                T("Paste the admin token from your server's credentials file to manage devices.", 14.sp, Ghost.Mute)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    placeholder = { T("Admin token", 15.sp, Ghost.Faint) },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ghost.Cream, unfocusedTextColor = Ghost.Cream, focusedBorderColor = Ghost.Mint, unfocusedBorderColor = Color(0x40FFFFFF), cursorColor = Ghost.Mint),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(Ghost.Mint).clickable { actions.unlockAdmin(token); token = "" }, contentAlignment = Alignment.Center) {
                    T("Unlock", 16.sp, Ghost.Ink, FontWeight.SemiBold)
                }
            }
            return@ScreenColumn
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val online = state.peers.count { it.online }
            Pill("$online", "online", Modifier.weight(1f))
            val (amount, unit) = bytesPair(state.peers.sumOf { it.bytes })
            Pill("$amount $unit", "total", Modifier.weight(1.2f))
            Pill("London", "", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().glass(18.dp)) {
            if (state.peers.isEmpty()) {
                T(if (state.adminBusy) "Loading…" else state.adminError ?: "No devices yet.", 14.sp, Ghost.Mute, modifier = Modifier.padding(16.dp))
            }
            state.peers.forEachIndexed { index, peer ->
                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x14FFFFFF)))
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Person, null, tint = Ghost.Mute, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        T(peer.name, 15.sp, Ghost.Cream, FontWeight.Medium)
                        T(
                            "${formatBytes(peer.bytes)} · " + when {
                                peer.blocked -> "Blocked"
                                peer.online -> "Connected"
                                else -> "Offline"
                            },
                            12.sp,
                            if (peer.online) Ghost.Mint else Ghost.Mute,
                        )
                    }
                    if (!peer.blocked && peer.clientId.isNotBlank()) {
                        SmallButton("Kick") { actions.kick(peer.clientId, false) }
                        Spacer(Modifier.width(6.dp))
                        SmallButton("Block") { actions.kick(peer.clientId, true) }
                    }
                }
            }
        }
        state.adminError?.takeIf { state.peers.isNotEmpty() }?.let {
            Spacer(Modifier.height(8.dp))
            T(it, 13.sp, Ghost.Warn)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(50)).background(Ghost.Mint).clickable(onClick = actions.shareLink), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                T("Invite friends", 15.sp, Ghost.Ink, FontWeight.SemiBold)
            }
            Row(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(50)).border(1.dp, Ghost.Mint, RoundedCornerShape(50)).clickable(onClick = actions.refreshPeers), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(Icons.Filled.Refresh, null, tint = Ghost.Mint, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                T("Refresh", 15.sp, Ghost.Mint, FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().glass(16.dp).padding(14.dp)) {
            T("Data alerts", 15.sp, Ghost.Cream, FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            val fraction = (state.monthBytes.toFloat() / (state.dataAlertGb * 1_000_000_000f)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color(0x26FFFFFF))) {
                Box(Modifier.fillMaxWidth(fraction.coerceAtLeast(0.02f)).height(6.dp).background(Ghost.mintViolet))
            }
            Spacer(Modifier.height(6.dp))
            T("${formatBytes(state.monthBytes)} of ${state.dataAlertGb} GB used this month", 12.sp, Ghost.Mute)
        }
        Spacer(Modifier.height(10.dp))
        T("Lock admin", 13.sp, Ghost.Faint, modifier = Modifier.clickable(onClick = actions.lockAdmin).padding(6.dp))
    }
}

@Composable
private fun Pill(value: String, label: String, modifier: Modifier) {
    Row(modifier.glass(14.dp, strong = true).padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
        T(value, 19.sp, Ghost.Cream, FontWeight.SemiBold)
        if (label.isNotBlank()) T(" $label", 14.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 1.dp))
    }
}

@Composable
private fun SmallButton(label: String, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x26FFFFFF)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp)) {
        T(label, 13.sp, Ghost.Cream, FontWeight.Medium)
    }
}

// ---------------------------------------------------------------- Bottom bar

@Composable
private fun BottomBar(tab: Tab, onTab: (Tab) -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth().background(Color(0xE60A0B12))) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x14FFFFFF)))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp)) {
            NavItem("Home", tab == Tab.Home, { Icon(if (tab == Tab.Home) Icons.Filled.Home else Icons.Outlined.Home, null, tint = it) }) { onTab(Tab.Home) }
            NavItem("Stats", tab == Tab.Stats, { Bars(it) }) { onTab(Tab.Stats) }
            NavItem("Invite", tab == Tab.Invite || tab == Tab.Admin, { Icon(if (tab == Tab.Invite) Icons.Filled.Person else Icons.Outlined.Person, null, tint = it) }) { onTab(Tab.Invite) }
            NavItem("Settings", tab == Tab.Settings, { Icon(if (tab == Tab.Settings) Icons.Filled.Settings else Icons.Outlined.Settings, null, tint = it) }) { onTab(Tab.Settings) }
        }
    }
}

@Composable
private fun RowScope.NavItem(label: String, selected: Boolean, icon: @Composable (Color) -> Unit, onClick: () -> Unit) {
    val tint = if (selected) Ghost.Mint else Ghost.Mute
    Column(Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { icon(tint) }
        T(label, 12.sp, tint, if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun Bars(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width / 7
        listOf(0.45f, 0.8f, 0.6f).forEachIndexed { i, h ->
            val x = w * (1 + i * 2)
            drawLine(tint, Offset(x + w / 2, size.height), Offset(x + w / 2, size.height * (1 - h)), strokeWidth = w, cap = StrokeCap.Round)
        }
    }
}
