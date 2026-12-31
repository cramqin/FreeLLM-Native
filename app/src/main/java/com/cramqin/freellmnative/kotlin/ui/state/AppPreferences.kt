package com.cramqin.freellmnative.ui.state

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.cramqin.freellmnative.ui.theme.AppColorMode
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode

/**
 * Persists and restores [AppUiState] preferences across app restarts.
 */
object AppPreferences {
    private const val PREFS_NAME = "freellmapi_app_preferences"

    private const val KEY_COLOR_MODE = "color_mode"
    private const val KEY_SEED_COLOR_INDEX = "seed_color_index"
    private const val KEY_USE_CUSTOM_SEED_COLOR = "use_custom_seed_color"
    private const val KEY_CUSTOM_SEED_COLOR = "custom_seed_color"
    private const val KEY_ENABLE_SQUIRCLE = "enable_squircle"
    private const val KEY_CARD_CORNER_RADIUS = "card_corner_radius"
    private const val KEY_ENABLE_HAPTIC = "enable_haptic"
    private const val KEY_NAV_STYLE = "nav_style"
    private const val KEY_ENABLE_BLUR = "enable_blur"
    private const val KEY_NAV_BAR_MODE = "nav_bar_mode"

    fun load(context: Context): AppUiState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        val colorModeStr = prefs.getString(KEY_COLOR_MODE, AppColorMode.System.name) ?: AppColorMode.System.name
        val colorMode = runCatching { AppColorMode.valueOf(colorModeStr) }.getOrDefault(AppColorMode.System)

        val seedColorIndex = prefs.getInt(KEY_SEED_COLOR_INDEX, 0)
        val useCustomSeedColor = prefs.getBoolean(KEY_USE_CUSTOM_SEED_COLOR, false)
        val customSeedColorArgb = prefs.getInt(KEY_CUSTOM_SEED_COLOR, 0xFF3482FF.toInt())
        val enableSquircle = prefs.getBoolean(KEY_ENABLE_SQUIRCLE, true)
        val cardCornerRadiusDp = prefs.getFloat(KEY_CARD_CORNER_RADIUS, 18f)
        val enableHaptic = prefs.getBoolean(KEY_ENABLE_HAPTIC, true)

        val navStyleStr = prefs.getString(KEY_NAV_STYLE, AppNavigationStyle.HyperOsGlass.name) ?: AppNavigationStyle.HyperOsGlass.name
        val navStyle = runCatching { AppNavigationStyle.valueOf(navStyleStr) }.getOrDefault(AppNavigationStyle.HyperOsGlass)

        val enableBlur = prefs.getBoolean(KEY_ENABLE_BLUR, true)

        val navBarModeStr = prefs.getString(KEY_NAV_BAR_MODE, NavigationBarDisplayMode.IconAndText.name) ?: NavigationBarDisplayMode.IconAndText.name
        val navBarMode = runCatching { NavigationBarDisplayMode.valueOf(navBarModeStr) }.getOrDefault(NavigationBarDisplayMode.IconAndText)

        return AppUiState(
            colorMode = colorMode,
            seedColorIndex = seedColorIndex,
            useCustomSeedColor = useCustomSeedColor,
            customSeedColor = Color(customSeedColorArgb),
            enableSquircle = enableSquircle,
            cardCornerRadiusDp = cardCornerRadiusDp,
            enableScrollEndHaptic = enableHaptic,
            navStyle = navStyle,
            enableBlur = enableBlur,
            navBarDisplayMode = navBarMode,
        )
    }

    fun save(context: Context, state: AppUiState) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putString(KEY_COLOR_MODE, state.colorMode.name)
            putInt(KEY_SEED_COLOR_INDEX, state.seedColorIndex)
            putBoolean(KEY_USE_CUSTOM_SEED_COLOR, state.useCustomSeedColor)
            putInt(KEY_CUSTOM_SEED_COLOR, state.customSeedColor.toArgb())
            putBoolean(KEY_ENABLE_SQUIRCLE, state.enableSquircle)
            putFloat(KEY_CARD_CORNER_RADIUS, state.cardCornerRadiusDp)
            putBoolean(KEY_ENABLE_HAPTIC, state.enableScrollEndHaptic)
            putString(KEY_NAV_STYLE, state.navStyle.name)
            putBoolean(KEY_ENABLE_BLUR, state.enableBlur)
            putString(KEY_NAV_BAR_MODE, state.navBarDisplayMode.name)
            apply()
        }
    }

    fun getMaxLogLines(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt("max_log_lines", 1000)
    }

    fun setMaxLogLines(context: Context, lines: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt("max_log_lines", lines).apply()
        com.cramqin.freellmnative.server.FreeLLMServerService.maxLogLines = lines
    }

    private const val KEY_AUTO_CHECK_UPDATE_FREQUENCY = "auto_check_update_frequency"

    fun getAutoCheckUpdateFrequency(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_AUTO_CHECK_UPDATE_FREQUENCY, 4) // Default: 4 hours
    }

    fun setAutoCheckUpdateFrequency(context: Context, hours: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_AUTO_CHECK_UPDATE_FREQUENCY, hours).apply()
    }

    private const val KEY_ENABLE_WATCHDOG = "enable_watchdog"

    fun getEnableWatchdog(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ENABLE_WATCHDOG, true) // Default: true (enabled)
    }

    fun setEnableWatchdog(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_ENABLE_WATCHDOG, enabled).apply()
    }

    private const val KEY_LAST_UPDATE_CHECK_TIMESTAMP = "last_update_check_timestamp"

    fun getLastUpdateCheckTimestamp(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_LAST_UPDATE_CHECK_TIMESTAMP, 0L)
    }

    fun setLastUpdateCheckTimestamp(context: Context, timestamp: Long) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK_TIMESTAMP, timestamp).apply()
    }

    private const val KEY_UPDATE_AVAILABLE = "update_available"
    private const val KEY_UPDATE_REMOTE_COMMIT = "update_remote_commit"
    private const val KEY_UPDATE_BRANCH = "update_branch"
    private const val KEY_UPDATE_LOCAL_COMMIT = "update_local_commit"

    fun isUpdateAvailable(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_UPDATE_AVAILABLE, false)
    }

    fun getUpdateRemoteCommit(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_UPDATE_REMOTE_COMMIT, null)
    }

    fun getUpdateBranch(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_UPDATE_BRANCH, null)
    }

    fun getUpdateLocalCommit(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_UPDATE_LOCAL_COMMIT, null)
    }

    fun setUpdateAvailable(context: Context, available: Boolean, remoteCommit: String?, branch: String? = null, localCommit: String? = null) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        try {
            val editor = prefs.edit()
            editor.putBoolean(KEY_UPDATE_AVAILABLE, available)
            if (remoteCommit != null) editor.putString(KEY_UPDATE_REMOTE_COMMIT, remoteCommit) else editor.remove(KEY_UPDATE_REMOTE_COMMIT)
            if (branch != null) editor.putString(KEY_UPDATE_BRANCH, branch) else editor.remove(KEY_UPDATE_BRANCH)
            if (localCommit != null) editor.putString(KEY_UPDATE_LOCAL_COMMIT, localCommit) else editor.remove(KEY_UPDATE_LOCAL_COMMIT)
            editor.apply()
        } catch (e: Exception) {
            android.util.Log.e("FreeLLMAPI", "AppPreferences.setUpdateAvailable failed: ${e.message}")
            // Don't throw - best effort persistence
        }
    }

    private const val KEY_ANALYTICS_LIVE_POLLING = "analytics_live_polling"

    fun isAnalyticsLivePolling(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ANALYTICS_LIVE_POLLING, true)
    }

    fun setAnalyticsLivePolling(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_ANALYTICS_LIVE_POLLING, enabled).apply()
    }

    private const val KEY_ENABLE_LAN_WAKELOCK = "enable_lan_wakelock"

    fun isLanWakeLockEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ENABLE_LAN_WAKELOCK, false)
    }

    fun setLanWakeLockEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_ENABLE_LAN_WAKELOCK, enabled).apply()
    }

    // Floating Runtime Monitor (Overlay) preferences
    private const val KEY_FLOATING_MONITOR_ENABLED = "floating_monitor_enabled"
    private const val KEY_FLOATING_SHOW_IN_NOTIFICATION = "floating_show_in_notification"
    private const val KEY_FLOATING_WINDOW_SCALE = "floating_window_scale"
    private const val KEY_FLOATING_GLASS_TINT = "floating_glass_tint"
    private const val KEY_FLOATING_IS_COMPACT = "floating_is_compact"
    private const val KEY_FLOATING_IS_PINNED = "floating_is_pinned"
    private const val KEY_FLOATING_POS_X = "floating_pos_x"
    private const val KEY_FLOATING_POS_Y = "floating_pos_y"

    fun isFloatingMonitorEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_FLOATING_MONITOR_ENABLED, false)
    }

    fun setFloatingMonitorEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_FLOATING_MONITOR_ENABLED, enabled).apply()
    }

    fun isFloatingShowInNotification(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_FLOATING_SHOW_IN_NOTIFICATION, true)
    }

    fun setFloatingShowInNotification(context: Context, show: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_FLOATING_SHOW_IN_NOTIFICATION, show).apply()
    }

    fun getFloatingWindowScale(context: Context): Float {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getFloat(KEY_FLOATING_WINDOW_SCALE, 0.80f)
    }

    fun setFloatingWindowScale(context: Context, scale: Float) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putFloat(KEY_FLOATING_WINDOW_SCALE, scale).apply()
        com.cramqin.freellmnative.overlay.FloatingWindowService.updateScale(scale)
    }

    fun getFloatingGlassTint(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_FLOATING_GLASS_TINT, "SLATE") ?: "SLATE"
    }

    fun setFloatingGlassTint(context: Context, tint: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_FLOATING_GLASS_TINT, tint).apply()
        com.cramqin.freellmnative.overlay.FloatingWindowService.updateTint(tint)
    }

    fun isFloatingCompact(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_FLOATING_IS_COMPACT, true)
    }

    fun setFloatingCompact(context: Context, compact: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_FLOATING_IS_COMPACT, compact).apply()
    }

    fun isFloatingPinned(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_FLOATING_IS_PINNED, false)
    }

    fun setFloatingPinned(context: Context, pinned: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_FLOATING_IS_PINNED, pinned).apply()
    }

    fun getFloatingPosX(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_FLOATING_POS_X, 60)
    }

    fun setFloatingPosX(context: Context, x: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_FLOATING_POS_X, x).apply()
    }

    fun getFloatingPosY(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_FLOATING_POS_Y, 200)
    }

    fun setFloatingPosY(context: Context, y: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_FLOATING_POS_Y, y).apply()
    }
}

