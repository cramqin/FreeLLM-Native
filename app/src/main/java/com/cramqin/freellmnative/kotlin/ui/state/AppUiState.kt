package com.cramqin.freellmnative.ui.state

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cramqin.freellmnative.ui.theme.AppColorMode
import com.cramqin.freellmnative.ui.theme.PresetSeedColors
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode

enum class AppNavigationStyle(val label: String, val summary: String) {
    Standard("Standard Dock", "Classic full-width Miuix bottom navigation bar"),
    Floating("Floating Capsule", "Detached squircle floating bar"),
    HyperOsGlass("HyperOS Glass", "Floating pill with frosted glass and live refractive backdrop blur"),
}

@Immutable
data class AppUiState(
    val colorMode: AppColorMode = AppColorMode.System,
    val seedColorIndex: Int = 0,
    val useCustomSeedColor: Boolean = false,
    val customSeedColor: Color = Color(0xFF3482FF),
    val enableSquircle: Boolean = true,
    val cardCornerRadiusDp: Float = 18f,
    val enableScrollEndHaptic: Boolean = true,
    val navStyle: AppNavigationStyle = AppNavigationStyle.HyperOsGlass,
    val enableBlur: Boolean = true,
    val navBarDisplayMode: NavigationBarDisplayMode = NavigationBarDisplayMode.IconAndText,
) {
    val activeKeyColor: Color?
        get() = if (useCustomSeedColor) {
            customSeedColor
        } else {
            PresetSeedColors.getOrNull(seedColorIndex)?.second
        }

    val effectiveCardCornerRadius: Dp
        get() = if (enableSquircle) cardCornerRadiusDp.dp else 4.dp
}
