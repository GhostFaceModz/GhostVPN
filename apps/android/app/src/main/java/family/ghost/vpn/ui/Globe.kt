package family.ghost.vpn.ui

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

const val SERVER_LAT = 51.5072
const val SERVER_LON = -0.1276

private var cachedDots: FloatArray? = null

/** Land as ~1,900 dots (Natural Earth 110m, public domain), as lat,lon pairs. */
fun globeDots(context: Context): FloatArray {
    cachedDots?.let { return it }
    val text = try { context.assets.open("globe_dots.txt").bufferedReader().readText() } catch (_: Exception) { "" }
    val values = text.split(';').flatMap { it.split(',') }.mapNotNull { it.toFloatOrNull() }
    return values.toFloatArray().also { cachedDots = it }
}

fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Int {
    val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
    val dl = Math.toRadians(lon2 - lon1)
    val c = sin(p1) * sin(p2) + cos(p1) * cos(p2) * cos(dl)
    return (6371.0 * acos(c.coerceIn(-1.0, 1.0))).roundToInt()
}

private data class V3(val x: Double, val y: Double, val z: Double)

private fun toV(lat: Double, lon: Double): V3 {
    val a = Math.toRadians(lat); val b = Math.toRadians(lon)
    return V3(cos(a) * cos(b), cos(a) * sin(b), sin(a))
}

private fun slerp(a: V3, b: V3, t: Double): V3 {
    val dot = (a.x * b.x + a.y * b.y + a.z * b.z).coerceIn(-1.0, 1.0)
    val w = acos(dot)
    if (w < 1e-6) return a
    val s = sin(w)
    val k1 = sin((1 - t) * w) / s; val k2 = sin(t * w) / s
    return V3(a.x * k1 + b.x * k2, a.y * k1 + b.y * k2, a.z * k1 + b.z * k2)
}

private fun latLon(v: V3): Pair<Double, Double> {
    val r = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
    return Math.toDegrees(asin(v.z / r)) to Math.toDegrees(atan2(v.y, v.x))
}

/**
 * Live map: a dotted, slowly turning globe with the route from you to the London server.
 * Connected: an animated arc with a travelling packet and a pulsing server. Off: the globe idles.
 */
@Composable
fun LiveGlobe(
    userLat: Double?,
    userLon: Double?,
    connected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
    reducedMotion: Boolean = false,
    phase: Float? = null,
) {
    val context = LocalContext.current
    val dots = remember { globeDots(context) }
    val mint = Ghost.Mint
    val violet = Ghost.Violet
    val transition = rememberInfiniteTransition(label = "globe")
    val spin by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(60_000, easing = LinearEasing)), label = "spin")
    val flow by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "flow")
    val pulse by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "pulse")
    val t = phase ?: if (reducedMotion) 0.6f else flow
    val p = phase ?: if (reducedMotion) 0.3f else pulse
    val hasUser = userLat != null && userLon != null && !userLat.isNaN() && !userLon.isNaN()
    // Look at the middle of the route (or London), drifting gently so it feels alive.
    val mid = if (hasUser) latLon(slerp(toV(userLat!!, userLon!!), toV(SERVER_LAT, SERVER_LON), 0.5)) else SERVER_LAT to SERVER_LON
    val drift = if (reducedMotion || phase != null) 0.0 else sin((phase ?: spin) * 2 * PI) * 18.0
    val lat0 = Math.toRadians((mid.first - 12).coerceIn(-60.0, 60.0))
    val idleSpin = if (!connected && phase == null && !reducedMotion) spin * 360.0 else 0.0
    val lon0 = Math.toRadians(mid.second + (if (connected) drift * 0.4 else idleSpin))
    Canvas(modifier.semantics { contentDescription = if (connected) "Map: your route to London" else "Map: London server" }) {
        val r = min(this.size.width, this.size.height) / 2f * 0.92f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        fun project(lat: Double, lon: Double, lift: Double = 1.0): Triple<Float, Float, Double> {
            val la = Math.toRadians(lat); val lo = Math.toRadians(lon) - lon0
            val x = cos(la) * sin(lo)
            val y = cos(lat0) * sin(la) - sin(lat0) * cos(la) * cos(lo)
            val z = sin(lat0) * sin(la) + cos(lat0) * cos(la) * cos(lo)
            return Triple((c.x + x * r * lift).toFloat(), (c.y - y * r * lift).toFloat(), z)
        }
        // Atmosphere and sphere.
        drawCircle(Brush.radialGradient(listOf(mint.copy(alpha = 0.22f), Color.Transparent), c, r * 1.25f), r * 1.25f, c)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF1A2040), Color(0xFF0A0C18)), Offset(c.x - r * 0.3f, c.y - r * 0.35f), r * 1.4f), r, c)
        drawCircle(mint.copy(alpha = 0.35f), r, c, style = Stroke(1.2f))
        // Land dots, brighter towards the viewer.
        val dotR = r / 95f
        var i = 0
        while (i + 1 < dots.size) {
            val (x, y, z) = project(dots[i].toDouble(), dots[i + 1].toDouble())
            if (z > 0) drawCircle(Color(0xFFCFD3FF).copy(alpha = (0.15 + 0.6 * z).toFloat()), dotR * (0.7f + 0.5f * z.toFloat()), Offset(x, y))
            i += 2
        }
        val (sx, sy, sz) = project(SERVER_LAT, SERVER_LON)
        if (hasUser && connected) {
            val a = toV(userLat!!, userLon!!); val b = toV(SERVER_LAT, SERVER_LON)
            val km = distanceKm(userLat, userLon, SERVER_LAT, SERVER_LON)
            val height = 0.06 + min(0.3, km / 20000.0)
            val path = Path()
            val steps = 48
            val pts = (0..steps).map { k ->
                val f = k / steps.toDouble()
                val (la, lo) = latLon(slerp(a, b, f))
                project(la, lo, 1.0 + height * sin(PI * f))
            }
            pts.forEachIndexed { k, pt -> if (k == 0) path.moveTo(pt.first, pt.second) else path.lineTo(pt.first, pt.second) }
            drawPath(path, Brush.linearGradient(listOf(violet, mint), Offset(pts.first().first, pts.first().second), Offset(sx, sy)), style = Stroke(r / 55f, cap = StrokeCap.Round))
            drawPath(path, mint.copy(alpha = 0.18f), style = Stroke(r / 18f, cap = StrokeCap.Round))
            // A packet running along the route, with a short tail.
            for (tail in 0 until 6) {
                val f = ((t - tail * 0.025f).coerceIn(0f, 1f) * steps).toInt()
                val pt = pts[f]
                drawCircle(Color.White.copy(alpha = 0.9f - tail * 0.14f), r / 38f * (1f - tail * 0.12f), Offset(pt.first, pt.second))
            }
            val (ux, uy, uz) = pts.first()
            if (uz > -0.1) {
                drawCircle(violet, r / 30f, Offset(ux, uy))
                drawCircle(Color.White, r / 70f, Offset(ux, uy))
            }
        }
        if (sz > 0) {
            val ring = r / 16f + r / 6f * p
            drawCircle((if (connected) mint else Color(0xFF9EA0B4)).copy(alpha = (1f - p) * 0.7f), ring, Offset(sx, sy), style = Stroke(2.5f))
            drawCircle(if (connected) mint else Color(0xFF9EA0B4), r / 24f, Offset(sx, sy))
            drawCircle(Color.White, r / 60f, Offset(sx, sy))
        }
    }
}

/** Home card: globe plus "You → London · 320 km". */
@Composable
fun MapCard(state: UiState, reducedMotion: Boolean, modifier: Modifier = Modifier, phase: Float? = null) {
    val layout = LocalLayout.current
    val km = if (state.homeLat != null && state.homeLon != null) distanceKm(state.homeLat, state.homeLon, SERVER_LAT, SERVER_LON) else null
    Column(modifier.fillMaxWidth().glass(18.dp).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Live map", 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
            T(if (state.connected) "Route live" else "Standing by", 13.sp, if (state.connected) Ghost.Mint else Ghost.Mute)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            LiveGlobe(state.homeLat, state.homeLon, state.connected, Modifier.fillMaxWidth().height(if (layout.wide) 240.dp else 200.dp).padding(vertical = 6.dp), reducedMotion = reducedMotion, phase = phase)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(state.homeCity.ifBlank { "You" }, 14.sp, Ghost.Cream, FontWeight.Medium)
            T("  →  ", 14.sp, Ghost.Mint)
            T("London", 14.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
            T(listOfNotNull(km?.let { "$it km" }, state.pingMs?.takeIf { state.connected }?.let { "$it ms" }).joinToString(" · ").ifBlank { "—" }, 13.sp, Ghost.Mute)
        }
        Spacer(Modifier.width(1.dp))
    }
}
