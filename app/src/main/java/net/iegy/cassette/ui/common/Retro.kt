package net.iegy.cassette.ui.common

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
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
    DeckSkin("Walkman Blue", "WM-2", Color(0xFF2F5D9E), Color(0xFF1C3C6E), Color(0xFFD9DCE2), Color(0xFFA9AEB8), Color(0xFFF4F5F8), Color(0xFF1C2A44), Color(0xFFEAF0FA), Color(0xFFF2A93B), Color(0xFFF1EEE8), Color(0xFF9FD8FF)),
    DeckSkin("Boombox", "BX-85", Color(0xFF2A2A2E), Color(0xFF111113), Color(0xFFB9BEC6), Color(0xFF7E848E), Color(0xFFE6E8EC), Color(0xFF1A1A1E), Color(0xFFE6E8EC), Color(0xFFE5482F), Color(0xFF1C1C20), Color(0xFFFF5E3A)),
    DeckSkin("Pastel", "PX-1", Color(0xFFF4B6C2), Color(0xFFD98CA0), Color(0xFFFFF6EC), Color(0xFFE8D9C8), Color(0xFFFFFFFF), Color(0xFF5A3B49), Color(0xFF4A2B39), Color(0xFF7FC8A9), Color(0xFFFFFBF5), Color(0xFF7FC8A9)),
)

fun skin(i: Int) = Skins[i.coerceIn(0, Skins.size - 1)]

/** Spine/label colours for the cassette rack. */
val LabelColors = listOf(
    Color(0xFFC8323B), Color(0xFF2F5D8C), Color(0xFFE2A72E), Color(0xFF2A8C82), Color(0xFFE76F51),
    Color(0xFF7A5C99), Color(0xFF3F7D3A), Color(0xFFB5651D), Color(0xFF1F6F8B), Color(0xFFD1495B),
)

fun labelInk(c: Color): Color = if (c.red * 0.299f + c.green * 0.587f + c.blue * 0.114f > 0.55f) Color(0xFF23202A) else Color(0xFFF6F2EA)

val VcrGreen = Color(0xFF7CFF6B)
val VhsBlack = Color(0xFF141416)
val Paper = Color(0xFFF4EFE6)

/** App chrome colours (the deck itself is coloured by its skin). */
data class Palette(
    val dark: Boolean,
    val bg: Color,        // screen background
    val bg2: Color,       // secondary background / gradients
    val surface: Color,   // fields, shelves, cards
    val chip: Color,      // unselected chips / buttons
    val line: Color,      // borders
    val text: Color,
    val muted: Color,
    val faint: Color,
    val accent: Color,    // amber
    val onAccent: Color,
    val vcr: Color,       // VCR green (readable on bg)
    val sheet: Color,
)

val DarkPalette = Palette(
    true, Color(0xFF1B1A1F), Color(0xFF131217), Color(0xFF1F1E25), Color(0xFF2E2D34), Color(0xFF3A3842),
    Color(0xFFF1EEE8), Color(0xFFBDB9C8), Color(0xFF8B8796), Color(0xFFF2A93B), Color(0xFF1B1A1F), Color(0xFF7CFF6B), Color(0xFF1F1E24),
)

val LightPalette = Palette(
    false, Color(0xFFF4EFE6), Color(0xFFEAE3D6), Color(0xFFFFFCF6), Color(0xFFE3DACB), Color(0xFFCFC4B2),
    Color(0xFF26222B), Color(0xFF5E5766), Color(0xFF8D8578), Color(0xFFD98A16), Color(0xFFFFFFFF), Color(0xFF1E7A2C), Color(0xFFFBF7F0),
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

/** Shorthand: `P.text`, `P.bg` … inside composables. */
val P: Palette
    @Composable @ReadOnlyComposable get() = LocalPalette.current

@Composable
fun CassetteTheme(content: @Composable () -> Unit) {
    val ver by net.iegy.cassette.core.Prefs.version.collectAsState()
    val system = isSystemInDarkTheme()
    val dark = remember(ver, system) {
        when (net.iegy.cassette.core.Prefs.theme) { 1 -> true; 2 -> false; else -> system }
    }
    val pal = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) darkColorScheme(
        primary = pal.accent, onPrimary = pal.onAccent, secondary = Color(0xFFC9C7E2),
        background = pal.bg, surface = pal.surface, surfaceVariant = pal.chip,
        onSurface = pal.text, onBackground = pal.text, onSurfaceVariant = pal.muted,
    ) else lightColorScheme(
        primary = pal.accent, onPrimary = pal.onAccent, secondary = Color(0xFF6B4A32),
        background = pal.bg, surface = pal.surface, surfaceVariant = pal.chip,
        onSurface = pal.text, onBackground = pal.text, onSurfaceVariant = pal.muted,
    )
    CompositionLocalProvider(LocalPalette provides pal) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Physical controls (counters, transport, seek bars) keep left-to-right order in Arabic too. */
@Composable
fun Ltr(content: @Composable () -> Unit) =
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr, content = content)
