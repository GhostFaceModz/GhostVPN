package family.ghost.vpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import family.ghost.vpn.R

object Ghost {
    val Ink = Color(0xFF07080D)
    val Night = Color(0xFF0D1020)
    val Cream = Color(0xFFF4F2EE)
    val Mute = Color(0xFF9EA0B4)
    val Faint = Color(0xFF6C6E82)
    val Mint = Color(0xFF8CF5D2)
    val MintDeep = Color(0xFF3DDBB0)
    val Violet = Color(0xFFA78BFA)
    val VioletDeep = Color(0xFF6D4AFF)
    val Ember = Color(0xFF7CF2FF)
    val Glass = Color(0x1AFFFFFF)
    val GlassHi = Color(0x26FFFFFF)
    val Edge = Color(0x24FFFFFF)
    val Warn = Color(0xFFFFC46B)

    val font = FontFamily(
        Font(R.font.outfit, FontWeight.Normal),
        Font(R.font.outfit, FontWeight.Medium),
        Font(R.font.outfit, FontWeight.SemiBold),
        Font(R.font.outfit, FontWeight.Bold),
    )

    val mintViolet = Brush.horizontalGradient(listOf(Mint, Violet))
}

/** Frosted glass card: translucent fill, top highlight and a hairline edge. */
fun Modifier.glass(radius: Dp = 18.dp, strong: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius)
    return this
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    if (strong) Color(0x33FFFFFF) else Color(0x22FFFFFF),
                    if (strong) Color(0x14FFFFFF) else Color(0x0DFFFFFF),
                ),
            ),
        )
        .border(1.dp, Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x12FFFFFF))), shape)
}
