package com.cramqin.freellmnative.ui.theme

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

val LocalCardCornerRadius = compositionLocalOf { 18.dp }

enum class AppColorMode(val label: String, val schemeMode: ColorSchemeMode) {
    System("System", ColorSchemeMode.System),
    Light("Light", ColorSchemeMode.Light),
    Dark("Dark", ColorSchemeMode.Dark),
    MonetSystem("Monet System", ColorSchemeMode.MonetSystem),
    MonetLight("Monet Light", ColorSchemeMode.MonetLight),
    MonetDark("Monet Dark", ColorSchemeMode.MonetDark),
    ;

    val isMonet: Boolean
        get() = this == MonetSystem || this == MonetLight || this == MonetDark
}

val PresetSeedColors: List<Pair<String, Color?>> = listOf(
    "System Dynamic" to null,
    "HyperOS Blue" to Color(0xFF3482FF),
    "Emerald Green" to Color(0xFF36D167),
    "Vibrant Purple" to Color(0xFF7C4DFF),
    "Sunset Orange" to Color(0xFFFF5722),
    "Rose Pink" to Color(0xFFE91E63),
    "Ocean Teal" to Color(0xFF00BCD4),
)

@Composable
fun AppColorMode.isDarkActive(): Boolean = when (this) {
    AppColorMode.Dark, AppColorMode.MonetDark -> true
    AppColorMode.Light, AppColorMode.MonetLight -> false
    AppColorMode.System, AppColorMode.MonetSystem -> isSystemInDarkTheme()
}

@Composable
fun AppTheme(
    colorMode: AppColorMode,
    keyColor: Color?,
    enableSquircle: Boolean,
    cardCornerRadius: Dp,
    enableHaptics: Boolean,
    content: @Composable () -> Unit,
) {
    val controller = remember(colorMode, keyColor) {
        ThemeController(
            colorSchemeMode = colorMode.schemeMode,
            keyColor = if (colorMode.isMonet) keyColor else null,
        )
    }

    val view = LocalView.current
    val platformHaptics = LocalHapticFeedback.current
    val currentEnableHaptics by rememberUpdatedState(enableHaptics)

    // Stable HapticFeedback instance that always reads the live currentEnableHaptics state
    // so Miuix components (Switch, Slider, NumberPicker, ScrollEndHaptic, buttons, cards)
    // immediately respond with crisp tactile vibration.
    val effectiveHaptics = remember(view, platformHaptics) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (!currentEnableHaptics) return
                val feedbackConstant = when (hapticFeedbackType) {
                    HapticFeedbackType.LongPress -> HapticFeedbackConstants.LONG_PRESS
                    HapticFeedbackType.TextHandleMove -> HapticFeedbackConstants.TEXT_HANDLE_MOVE
                    else -> HapticFeedbackConstants.KEYBOARD_TAP
                }
                val performed = view.performHapticFeedback(
                    feedbackConstant,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
                )
                if (!performed) {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    platformHaptics.performHapticFeedback(hapticFeedbackType)
                }
            }
        }
    }

    val hapticIndication = remember(view, currentEnableHaptics) {
        HapticMiuixIndication(
            color = Color.Black,
            view = view,
            isHapticsEnabled = { currentEnableHaptics },
        )
    }

    MiuixTheme(controller = controller) {
        CompositionLocalProvider(
            LocalSquircleEnabled provides enableSquircle,
            LocalCardCornerRadius provides cardCornerRadius,
            LocalHapticFeedback provides effectiveHaptics,
            androidx.compose.foundation.LocalIndication provides hapticIndication,
        ) {
            content()
        }
    }
}
