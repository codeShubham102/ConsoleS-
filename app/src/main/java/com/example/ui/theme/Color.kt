package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.model.ConsoleThemeId

@Immutable
data class ConsolePalette(
    val bgDeep: Color,
    val bgMid: Color,
    val wavePrimary: Color,
    val waveSecondary: Color,
    val waveGlow: Color,
    val accent: Color,
    val focusBorder: Color,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val potatoAmber: Color = Color(0xFFFFB830),
    val potatoLime: Color = Color(0xFFB8FF3B),
    val dangerCoral: Color = Color(0xFFFF4D6D),
    val successMint: Color = Color(0xFF2EE59D)
)

fun paletteForTheme(
    themeId: ConsoleThemeId,
    darkModeEnabled: Boolean = true
): ConsolePalette {
    val base = when (themeId) {
        ConsoleThemeId.FLOW_BLUE -> ConsolePalette(
            bgDeep = Color(0xFF030712),
            bgMid = Color(0xFF071B3E),
            wavePrimary = Color(0xFF003791),
            waveSecondary = Color(0xFF0070D1),
            waveGlow = Color(0xFF38BDF8),
            accent = Color(0xFF00A8FF),
            focusBorder = Color(0xFF00A8FF),
            glassSurface = Color(0xB80A152B),
            glassSurfaceElevated = Color(0xD90E1E3D),
            glassBorder = Color(0x4D60A5FA),
            textPrimary = Color(0xFFF4F8FF),
            textSecondary = Color(0xFFA7C0E8)
        )
        ConsoleThemeId.ANNIVERSARY_GREY -> ConsolePalette(
            bgDeep = Color(0xFF14171C),
            bgMid = Color(0xFF252B34),
            wavePrimary = Color(0xFF475569),
            waveSecondary = Color(0xFF7B8798),
            waveGlow = Color(0xFFCBD5E1),
            accent = Color(0xFF38A1FF),
            focusBorder = Color(0xFF60C5FF),
            glassSurface = Color(0xBD1E242D),
            glassSurfaceElevated = Color(0xDE28303C),
            glassBorder = Color(0x52CBD5E1),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFFB6C2D2)
        )
        ConsoleThemeId.MIDNIGHT_GOLD -> ConsolePalette(
            bgDeep = Color(0xFF09080D),
            bgMid = Color(0xFF1D1710),
            wavePrimary = Color(0xFF8C6214),
            waveSecondary = Color(0xFFD4A017),
            waveGlow = Color(0xFFFFD166),
            accent = Color(0xFFFFCA4B),
            focusBorder = Color(0xFFFFD166),
            glassSurface = Color(0xC2171310),
            glassSurfaceElevated = Color(0xE0231C14),
            glassBorder = Color(0x52FFD166),
            textPrimary = Color(0xFFFFFBF0),
            textSecondary = Color(0xFFD9C59A)
        )
        ConsoleThemeId.CYBERPUNK_CRIMSON -> ConsolePalette(
            bgDeep = Color(0xFF0D050D),
            bgMid = Color(0xFF26091B),
            wavePrimary = Color(0xFF9E1239),
            waveSecondary = Color(0xFFE11D48),
            waveGlow = Color(0xFFFF4D8D),
            accent = Color(0xFFFF2E63),
            focusBorder = Color(0xFFFF4D8D),
            glassSurface = Color(0xC21C0A18),
            glassSurfaceElevated = Color(0xE02A0F22),
            glassBorder = Color(0x52FF4D8D),
            textPrimary = Color(0xFFFFF4F8),
            textSecondary = Color(0xFFE2AEC2)
        )
    }

    if (!darkModeEnabled) return base

    return base.copy(
        bgDeep = Color(0xFF000000),
        bgMid = Color(0xFF04060A),
        wavePrimary = base.wavePrimary.copy(alpha = 0.28f),
        waveSecondary = base.waveSecondary.copy(alpha = 0.20f),
        waveGlow = base.waveGlow.copy(alpha = 0.24f),
        glassSurface = Color(0xD905070B),
        glassSurfaceElevated = Color(0xEB0A0D14),
        glassBorder = base.accent.copy(alpha = 0.34f),
        textPrimary = Color(0xFFF1F5F9),
        textSecondary = Color(0xFF94A3B8)
    )
}
