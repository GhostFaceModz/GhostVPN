package family.ghost.vpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import family.ghost.vpn.R
import kotlin.math.cos
import kotlin.math.sin

/** Reaper colour styles. [hue] rotates the reaper art so its glow matches the accent. */
enum class GhostTheme(val id: String, val label: String, val accent: Color, val second: Color, val hue: Float) {
    Violet("violet", "Violet", Color(0xFF8CF5D2), Color(0xFFA78BFA), 0f),
    Ember("ember", "Ember", Color(0xFFFFB25C), Color(0xFFFF5D7A), -155f),
    Ice("ice", "Ice", Color(0xFF8FE9FF), Color(0xFF8CA8FF), 22f);

    companion object {
        fun of(id: String?): GhostTheme = entries.firstOrNull { it.id == id } ?: Violet
    }
}

object Ghost {
    val Ink = Color(0xFF07080D)
    val Night = Color(0xFF0D1020)
    val Cream = Color(0xFFF4F2EE)
    val Mute = Color(0xFF9EA0B4)
    val Faint = Color(0xFF6C6E82)
    val Glass = Color(0x1AFFFFFF)
    val GlassHi = Color(0x26FFFFFF)
    val Edge = Color(0x24FFFFFF)
    val Warn = Color(0xFFFFC46B)
    val Good = Color(0xFF34D399)

    /** The active theme. Reading these from a composable recomposes it when the theme changes. */
    var theme by mutableStateOf(GhostTheme.Violet)
    val Mint: Color get() = theme.accent
    val Violet: Color get() = theme.second
    val Ember: Color get() = theme.accent

    val font = FontFamily(
        Font(R.font.outfit, FontWeight.Normal),
        Font(R.font.outfit, FontWeight.Medium),
        Font(R.font.outfit, FontWeight.SemiBold),
        Font(R.font.outfit, FontWeight.Bold),
    )

    val mintViolet: Brush get() = Brush.horizontalGradient(listOf(Mint, Violet))
}

/** Hue rotation matrix (degrees), used to tint the reaper art per theme. */
fun hueMatrix(degrees: Float, saturation: Float = 1f): ColorMatrix {
    val matrix = ColorMatrix()
    if (degrees == 0f && saturation == 1f) return matrix
    val rad = Math.toRadians(degrees.toDouble())
    val c = cos(rad).toFloat()
    val s = sin(rad).toFloat()
    val lr = 0.213f
    val lg = 0.715f
    val lb = 0.072f
    val hue = floatArrayOf(
        lr + c * (1 - lr) + s * (-lr), lg + c * (-lg) + s * (-lg), lb + c * (-lb) + s * (1 - lb), 0f, 0f,
        lr + c * (-lr) + s * 0.143f, lg + c * (1 - lg) + s * 0.140f, lb + c * (-lb) + s * (-0.283f), 0f, 0f,
        lr + c * (-lr) + s * (-(1 - lr)), lg + c * (-lg) + s * lg, lb + c * (1 - lb) + s * lb, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
    matrix.set(ColorMatrix(hue))
    if (saturation != 1f) matrix.timesAssign(ColorMatrix().apply { setToSaturation(saturation) })
    return matrix
}

/**
 * Frosted glass card with depth: a soft tinted drop shadow, a diagonal sheen over the
 * translucent fill, a bright top-left rim that fades to a faint bottom-right edge, and a
 * hairline highlight just inside the top. Cheap to draw (gradients only, no blur pass).
 */
fun Modifier.glass(radius: Dp = 18.dp, strong: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius)
    return this
        .shadow(if (strong) 14.dp else 8.dp, shape, ambientColor = Color(0x66000000), spotColor = Color(0x80060712))
        .clip(shape)
        .background(
            Brush.linearGradient(
                listOf(
                    if (strong) Color(0x3DFFFFFF) else Color(0x28FFFFFF),
                    if (strong) Color(0x16FFFFFF) else Color(0x0DFFFFFF),
                    if (strong) Color(0x24FFFFFF) else Color(0x12FFFFFF),
                ),
            ),
        )
        .drawBehind {
            // Inner top highlight: the lit edge of a glass pane.
            drawRect(
                Brush.verticalGradient(listOf(Color(0x1FFFFFFF), Color.Transparent), endY = size.height * 0.45f),
                size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.45f),
            )
        }
        .border(1.dp, Brush.linearGradient(listOf(Color(0x59FFFFFF), Color(0x14FFFFFF), Color(0x2EFFFFFF))), shape)
}
