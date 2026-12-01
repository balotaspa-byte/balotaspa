package com.byrios.balotaspa.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Colores del tema web (src/index.css) y de la paleta Tailwind usada por las pantallas. */
object Brand {
    val primary = Color(0xFFA855F7)
    val strong = Color(0xFFC084FC)
    val dark = Color(0xFF581C87)
    val glow = Color(0xFFE9D5FF)
    val darkBg = Color(0xFF170D2C)
    val cardBg = Color(0xFF25173F)
    val buttonDark = Color(0xFF33254A)
    val scrollbar = Color(0xFF4C326B)
    val appTop = Color(0xFF24123A)
    val appBottom = Color(0xFF100B1E)
    val profit = Color(0xFF22C55E)
    val separator = Color(0xFF33254A)
}

object Tw {
    val white = Color.White
    val black = Color.Black
    val slate200 = Color(0xFFE2E8F0)
    val slate300 = Color(0xFFCBD5E1)
    val slate400 = Color(0xFF94A3B8)
    val slate500 = Color(0xFF64748B)
    val slate600 = Color(0xFF475569)
    val slate700 = Color(0xFF334155)
    val slate800 = Color(0xFF1E293B)
    val slate900 = Color(0xFF0F172A)
    val red300 = Color(0xFFFCA5A5)
    val red400 = Color(0xFFF87171)
    val red500 = Color(0xFFEF4444)
    val rose300 = Color(0xFFFDA4AF)
    val rose400 = Color(0xFFFB7185)
    val rose500 = Color(0xFFF43F5E)
    val orange300 = Color(0xFFFDBA74)
    val orange400 = Color(0xFFFB923C)
    val orange500 = Color(0xFFF97316)
    val amber300 = Color(0xFFFCD34D)
    val amber400 = Color(0xFFFBBF24)
    val amber500 = Color(0xFFF59E0B)
    val yellow400 = Color(0xFFFACC15)
    val green400 = Color(0xFF4ADE80)
    val green500 = Color(0xFF22C55E)
    val emerald300 = Color(0xFF6EE7B7)
    val emerald400 = Color(0xFF34D399)
    val emerald500 = Color(0xFF10B981)
    val teal300 = Color(0xFF5EEAD4)
    val teal400 = Color(0xFF2DD4BF)
    val teal500 = Color(0xFF14B8A6)
    val cyan300 = Color(0xFF67E8F9)
    val cyan400 = Color(0xFF22D3EE)
    val sky300 = Color(0xFF7DD3FC)
    val sky400 = Color(0xFF38BDF8)
    val blue300 = Color(0xFF93C5FD)
    val blue400 = Color(0xFF60A5FA)
    val blue500 = Color(0xFF3B82F6)
    val indigo400 = Color(0xFF818CF8)
    val violet200 = Color(0xFFDDD6FE)
    val violet300 = Color(0xFFC4B5FD)
    val violet400 = Color(0xFFA78BFA)
    val violet500 = Color(0xFF8B5CF6)
    val violet600 = Color(0xFF7C3AED)
    val violet950 = Color(0xFF2E1065)
    val purple300 = Color(0xFFD8B4FE)
    val purple400 = Color(0xFFC084FC)
    val purple500 = Color(0xFFA855F7)
    val purple600 = Color(0xFF9333EA)
    val fuchsia400 = Color(0xFFE879F9)
    val pink400 = Color(0xFFF472B6)
}

/** Fondo de la app: linear-gradient(180deg, #24123a 0%, #170d2c 45%, #100b1e 100%). */
val AppBackground: Brush = Brush.verticalGradient(
    0f to Brand.appTop,
    0.45f to Brand.darkBg,
    1f to Brand.appBottom,
)

/** .glass-card: linear-gradient(160deg, rgba(37,23,63,.82), rgba(23,13,44,.92)). */
val GlassBrush: Brush = Brush.linearGradient(
    listOf(Color(0xD125173F), Color(0xEB170D2C)),
)

/** .keypad-button: linear-gradient(180deg, rgba(51,37,74,.85), rgba(37,23,63,.95)). */
val KeypadBrush: Brush = Brush.verticalGradient(listOf(Color(0xD933254A), Color(0xF225173F)))
val KeypadActive = Color(0xF24C326B)

/** Tamaños Tailwind. */
object TwSize {
    val xxs = 8.sp
    val x9 = 9.sp
    val x10 = 10.sp
    val x11 = 11.sp
    val xs = 12.sp
    val sm = 14.sp
    val base = 16.sp
    val lg = 18.sp
    val xl = 20.sp
    val x2l = 24.sp
    val x3l = 30.sp
    val x4l = 36.sp
}

object Tracking {
    val tighter = (-0.05).em
    val tight = (-0.025).em
    val normal = 0.em
    val wide = 0.025.em
    val wider = 0.05.em
    val widest = 0.1.em
}

fun webText(
    size: TextUnit = TwSize.sm,
    weight: FontWeight = FontWeight.Normal,
    color: Color = Color.White,
    tracking: TextUnit = Tracking.normal,
): TextStyle = TextStyle(
    fontSize = size,
    fontWeight = weight,
    color = color,
    letterSpacing = tracking,
    lineHeight = size * 1.35f,
)

/** Estilo de etiqueta repetido en la web: text-[10px] font-black uppercase tracking-widest. */
fun labelText(color: Color = Tw.slate400, size: TextUnit = TwSize.x10): TextStyle =
    webText(size, FontWeight.Black, color, Tracking.widest)
