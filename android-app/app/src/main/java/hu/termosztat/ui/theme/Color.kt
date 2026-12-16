package hu.termosztat.ui.theme

import androidx.compose.ui.graphics.Color

// Dark palette (#0F1419 background, #1A2129 cards)
val DarkBackground = Color(0xFF0F1419)
val DarkSurface = Color(0xFF1A2129)
val DarkSurfaceVariant = Color(0xFF242D38)
val DarkOnSurface = Color(0xFFECEFF1)
val DarkOnSurfaceVariant = Color(0xFFB0BEC5)
val DarkPrimary = Color(0xFFFF9800)
val DarkOnPrimary = Color(0xFF1A2129)
val DarkOutline = Color(0xFF37474F)

// Light palette (#F2F4F7 background, #FFFFFF cards)
val LightBackground = Color(0xFFF2F4F7)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFE9ECEF)
val LightOnSurface = Color(0xFF1F2937)
val LightOnSurfaceVariant = Color(0xFF6B7280)
val LightPrimary = Color(0xFFF57C00)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightOutline = Color(0xFFE5E7EB)

// Temperature color gradient helper
fun tempColor(temp: Double): Color {
    val t = temp.coerceIn(10.0, 30.0)
    val ratio = ((t - 10.0) / 20.0).toFloat()
    
    // Gradient from Blue (10°C) -> Teal (16°C) -> Orange (22°C) -> Red/Orange (30°C)
    return when {
        ratio < 0.3f -> { // 10..16 °C (Blue -> Cyan)
            val factor = ratio / 0.3f
            Color(
                red = (0x21 + (0x00 - 0x21) * factor).toInt(),
                green = (0x96 + (0xBC - 0x96) * factor).toInt(),
                blue = (0xF3 + (0xD4 - 0xF3) * factor).toInt()
            )
        }
        ratio < 0.6f -> { // 16..22 °C (Cyan -> Amber/Orange)
            val factor = (ratio - 0.3f) / 0.3f
            Color(
                red = (0x00 + (0xFF - 0x00) * factor).toInt(),
                green = (0xBC + (0x98 - 0xBC) * factor).toInt(),
                blue = (0xD4 + (0x00 - 0xD4) * factor).toInt()
            )
        }
        else -> { // 22..30 °C (Orange -> Red-Orange)
            val factor = (ratio - 0.6f) / 0.4f
            Color(
                red = (0xFF + (0xE5 - 0xFF) * factor).toInt(),
                green = (0x98 + (0x39 - 0x98) * factor).toInt(),
                blue = (0x00 + (0x35 - 0x00) * factor).toInt()
            )
        }
    }
}
