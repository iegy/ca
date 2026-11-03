package net.iegy.cassette.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import net.iegy.cassette.R

object RetroFonts {
    val vcr = FontFamily(Font(R.font.vt323))
    val marker = FontFamily(Font(R.font.marker))
    val brand = FontFamily(Font(R.font.bebas))
    val arabicHand = FontFamily(Font(R.font.ruqaa))
    val ui = FontFamily(Font(R.font.cairo))
}

fun hasArabic(s: String) = s.any { it in '؀'..'ۿ' || it in 'ݐ'..'ݿ' || it in 'ﭐ'..'﻿' }

/** Handwritten font that matches the script of the label text. */
fun handFont(s: String) = if (hasArabic(s)) RetroFonts.arabicHand else RetroFonts.marker

data class DeckSkin(
    val name: String,
    val model: String,
    val body: Color,
    val bodyDark: Color,
    val panel: Color,
    val panelDark: Color,
    val key: Color,
    val keyText: Color,
    val ink: Color,
    val accent: Color,
    val shell: Color,
    val lcd: Color,
)

val Skins = listOf(
    DeckSkin("Crimson", "CS-1", Color(0xFFB8262F), Color(0xFF7E151C), Color(0xFFC9C7E2), Color(0xFF9C9ABE), Color(0xFFF1F0F8), Color(0xFF2A2A35), Color(0xFFF7E9E1), Color(0xFFF2A93B), Color(0xFFF1EEE8), Color(0xFF9FE870)),
    DeckSkin("Mustard", "CS-2", Color(0xFFE2A72E), Color(0xFFB27A12), Color(0xFF2D2B30), Color(0xFF18171A), Color(0xFF3D3B41), Color(0xFFF4E4C1), Color(0xFF2B1D07), Color(0xFFE5482F), Color(0xFF26252A), Color(0xFFFFC66B)),
    DeckSkin("Hi-Fi Silver", "SX-80", Color(0xFFC7CBD1), Color(0xFF8E939B), Color(0xFF2B2C30), Color(0xFF151518), Color(0xFFDADDE2), Color(0xFF1E1F23), Color(0xFF23252B), Color(0xFF2EA3F2), Color(0xFFE9E4D8), Color(0xFF7DF9FF)),
    DeckSkin("Midnight", "NX-9", Color(0xFF1F2430), Color(0xFF12151C), Color(0xFF39404F), Color(0xFF262B36), Color(0xFF4A5264), Color(0xFFDDE3F0), Color(0xFFDDE3F0), Color(0xFF7FD1B9), Color(0xFF2F3440), Color(0xFF7FD1B9)),
    DeckSkin("Walnut", "W-70", Color(0xFFEFE5CF), Color(0xFFCDBF9E), Color(0xFF6B4A32), Color(0xFF4A3121), Color(0xFFF6EFDF), Color(0xFF3A2A1C), Color(0xFF3A2A1C), Color(0xFFD9572B), Color(0xFFF6F0E2), Color(0xFFFFB347)),
)

fun skin(i: Int) = Skins[i.coerceIn(0, Skins.size - 1)]

/** Spine/label colours for the cassette rack. */
val LabelColors = listOf(
    Color(0xFFF3E9DA), Color(0xFFF2B391), Color(0xFFC8323B), Color(0xFF1E2A55),
    Color(0xFF151518), Color(0xFFF7F4EE), Color(0xFFE9C46A), Color(0xFF2A9D8F), Color(0xFF6D597A), Color(0xFFE76F51),
)

fun labelInk(c: Color): Color = if (c.red * 0.299f + c.green * 0.587f + c.blue * 0.114f > 0.55f) Color(0xFF23202A) else Color(0xFFF6F2EA)

val VcrGreen = Color(0xFF7CFF6B)
val VhsBlack = Color(0xFF141416)
val Paper = Color(0xFFF4EFE6)

@Composable
fun CassetteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFF2A93B),
            onPrimary = Color(0xFF1B1A1F),
            secondary = Color(0xFFC9C7E2),
            background = Color(0xFF1B1A1F),
            surface = Color(0xFF242329),
            surfaceVariant = Color(0xFF2E2D34),
            onSurface = Color(0xFFF1EEE8),
            onBackground = Color(0xFFF1EEE8),
        ),
        content = content,
    )
}
