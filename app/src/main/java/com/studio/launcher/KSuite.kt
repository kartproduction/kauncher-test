package com.studio.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// K-Suite look: the same calm black / zinc design as the Kauncher website (Kotepad, Kamera, Kord).
// Dark = near-black cards with thin zinc borders. Light = white cards on a light zinc page.
class KPalette(
    val bg: Color, val card: Color, val inner: Color, val line: Color,
    val ink: Color, val mute: Color, val pillBg: Color, val pillInk: Color, val red: Color
)

fun kPalette(dark: Boolean) = if (dark) KPalette(
    bg = Color(0xFF070708), card = Color(0xFF0D0D0F), inner = Color(0xFF050506), line = Color(0xFF27272A),
    ink = Color(0xFFFAFAFA), mute = Color(0xFF71717A), pillBg = Color(0xFFFAFAFA), pillInk = Color(0xFF18181B), red = Color(0xFFEF4444)
) else KPalette(
    bg = Color(0xFFFAFAFA), card = Color(0xFFFFFFFF), inner = Color(0xFFF4F4F5), line = Color(0xFFE4E4E7),
    ink = Color(0xFF18181B), mute = Color(0xFF71717A), pillBg = Color(0xFF18181B), pillInk = Color(0xFFFAFAFA), red = Color(0xFFDC2626)
)

val KMono = FontFamily.Monospace

/** Small mono caps label, e.g. SAVED KORD CLIPS (0). */
@Composable
fun KLabel(text: String, p: KPalette, modifier: Modifier = Modifier) {
    Text(text.uppercase(), color = p.mute, fontSize = 11.sp, fontFamily = KMono, letterSpacing = 1.2.sp, modifier = modifier)
}

/** Rounded card with a thin border, like the website panels. */
@Composable
fun KCard(p: KPalette, modifier: Modifier = Modifier, radius: Dp = 24.dp, inner: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(radius)).background(if (inner) p.inner else p.card)
            .border(1.dp, p.line, RoundedCornerShape(radius)).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally, content = content
    )
}

/** Solid pill button (white on dark, black on light), with an optional coloured dot. */
@Composable
fun KPill(label: String, p: KPalette, dot: Color? = null, solid: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).then(if (solid) Modifier.background(p.pillBg) else Modifier.border(1.dp, p.line, shape))
            .clickable { onClick() }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(dot)); Spacer(Modifier.width(8.dp)) }
        Text(label, color = if (solid) p.pillInk else p.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** Small text action inside a row (Play, Rename, Delete ...). */
@Composable
fun KLink(label: String, p: KPalette, danger: Boolean = false, onClick: () -> Unit) {
    Text(
        label, color = if (danger) p.red else p.mute, fontSize = 12.sp, fontFamily = KMono,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onClick() }.padding(horizontal = 7.dp, vertical = 8.dp)
    )
}

/** Page header: title, one-line subtitle, and a Close pill. */
@Composable
fun KHeader(title: String, subtitle: String, p: KPalette, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = p.mute, fontSize = 12.sp)
        }
        KPill("Close", p, solid = false) { onClose() }
    }
}
