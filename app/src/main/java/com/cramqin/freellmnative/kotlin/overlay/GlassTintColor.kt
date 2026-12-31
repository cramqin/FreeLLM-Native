package com.cramqin.freellmnative.overlay

import androidx.compose.ui.graphics.Color

enum class GlassTintColor(
    val id: String,
    val displayName: String,
    val bgDark: Color,
    val bgLight: Color,
    val borderDark: Color,
    val borderLight: Color,
    val accentColor: Color
) {
    SLATE(
        id = "SLATE",
        displayName = "Slate Glass (Default)",
        bgDark = Color(0xCC181C24),
        bgLight = Color(0xDDEAEFF5),
        borderDark = Color(0x33FFFFFF),
        borderLight = Color(0x44FFFFFF),
        accentColor = Color(0xFF3B82F6)
    ),
    OBSIDIAN(
        id = "OBSIDIAN",
        displayName = "Obsidian Black",
        bgDark = Color(0xDD0D0E11),
        bgLight = Color(0xEE1E2024),
        borderDark = Color(0x2AFFFFFF),
        borderLight = Color(0x38FFFFFF),
        accentColor = Color(0xFF60A5FA)
    ),
    AZURE(
        id = "AZURE",
        displayName = "Azure Blue",
        bgDark = Color(0xCC0C1E38),
        bgLight = Color(0xDDE0F2FE),
        borderDark = Color(0x4438BDF8),
        borderLight = Color(0x440284C7),
        accentColor = Color(0xFF38BDF8)
    ),
    VIOLET(
        id = "VIOLET",
        displayName = "HyperOS Violet",
        bgDark = Color(0xCC1E1235),
        bgLight = Color(0xDDF3E8FF),
        borderDark = Color(0x44A855F7),
        borderLight = Color(0x449333EA),
        accentColor = Color(0xFFA855F7)
    ),
    EMERALD(
        id = "EMERALD",
        displayName = "Emerald Green",
        bgDark = Color(0xCC0D281E),
        bgLight = Color(0xDDE8F5E9),
        borderDark = Color(0x4434D399),
        borderLight = Color(0x4410B981),
        accentColor = Color(0xFF10B981)
    ),
    AMBER(
        id = "AMBER",
        displayName = "Amber Gold",
        bgDark = Color(0xCC281B0D),
        bgLight = Color(0xDDFEF3C7),
        borderDark = Color(0x44FBBF24),
        borderLight = Color(0x44F59E0B),
        accentColor = Color(0xFFF59E0B)
    );

    companion object {
        fun fromId(id: String?): GlassTintColor {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SLATE
        }
    }
}
