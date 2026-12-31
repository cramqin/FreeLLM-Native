package com.cramqin.freellmnative.ui.pages

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cramqin.freellmnative.BuildConfig
import com.cramqin.freellmnative.AppQuickTileService
import com.cramqin.freellmnative.RootHelper
import com.cramqin.freellmnative.runtime.NodeRuntime
import com.cramqin.freellmnative.ui.state.AppNavigationStyle
import com.cramqin.freellmnative.ui.state.AppUiState
import com.cramqin.freellmnative.ui.theme.AppColorMode
import com.cramqin.freellmnative.ui.theme.LocalCardCornerRadius
import com.cramqin.freellmnative.ui.theme.PresetSeedColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import com.cramqin.freellmnative.overlay.FloatingWindowService
import com.cramqin.freellmnative.overlay.GlassTintColor
import com.cramqin.freellmnative.repo.GitManager
import com.cramqin.freellmnative.repo.RepositoryManager
import com.cramqin.freellmnative.server.FreeLLMServerService
import com.cramqin.freellmnative.server.ServerStatus
import com.cramqin.freellmnative.ui.state.AppPreferences
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ColorPicker
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import kotlin.math.roundToInt

@Composable
fun SettingsPage(
    uiState: AppUiState,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    onShowSnackbar: (String) -> Unit = {},
    onColorModeChange: (AppColorMode) -> Unit,
    onSeedColorIndexChange: (Int) -> Unit,
    onUseCustomSeedColorChange: (Boolean) -> Unit,
    onCustomSeedColorChange: (Color) -> Unit,
    onEnableSquircleChange: (Boolean) -> Unit,
    onCardCornerRadiusChange: (Float) -> Unit,
    onEnableScrollEndHapticChange: (Boolean) -> Unit,
    onNavStyleChange: (AppNavigationStyle) -> Unit,
    onEnableBlurChange: (Boolean) -> Unit,
    onNavBarDisplayModeChange: (NavigationBarDisplayMode) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAboutDialog by remember { mutableStateOf(false) }
    val cornerRadius = LocalCardCornerRadius.current
    val shaderSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val appVersionLabel = remember {
        runCatching {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pInfo.longVersionCode else pInfo.versionCode.toLong()
            "v${pInfo.versionName} ($vCode)"
        }.getOrDefault("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    }

    val kotlinVer = remember { KotlinVersion.CURRENT.toString() }
    val arch = remember { Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a" }
    var nodeStatus by remember { mutableStateOf("Probing Node.js runtime...") }
    val isSuPresent = remember { RootHelper.isSuBinaryPresent() }
    var rootStatus by remember { mutableStateOf("Checking...") }

    LaunchedEffect(Unit) {
        nodeStatus = withContext(Dispatchers.IO) {
            val (ok, msg) = NodeRuntime.verifyNodeSqlite(context)
            if (ok) "Node.js (node:sqlite ready)" else "Node.js: $msg"
        }
        rootStatus = withContext(Dispatchers.IO) {
            val (granted, out) = RootHelper.checkRootAccess()
            if (granted) "Root Granted (uid=0 via su)" else if (isSuPresent) "su binary detected (tap to verify)" else "Standard sandbox"
        }
    }

    val colorModeItems = remember { AppColorMode.entries.map { it.label } }
    val seedColorItems = remember { PresetSeedColors.map { it.first } }
    val navStyleItems = remember { AppNavigationStyle.entries.map { it.label } }
    val navBarModeItems = remember { listOf("Icon & Text", "Icon Only", "Selected Label") }

    var maxLogLines by remember { mutableStateOf(AppPreferences.getMaxLogLines(context)) }
    var showLogLinesDialog by remember { mutableStateOf(false) }
    var customLogInput by remember { mutableStateOf("") }

    val updateFrequencyOptions = remember {
        listOf(
            Pair("Never (Manual only)", 0),
            Pair("Hourly (Every 1 hour)", 1),
            Pair("Every 4 hours", 4),
            Pair("Every 6 hours", 6),
            Pair("Every 12 hours", 12),
            Pair("Every 24 hours", 24),
        )
    }
    val updateFrequencyLabels = remember { updateFrequencyOptions.map { it.first } }
    var autoCheckFrequencyHours by remember { mutableStateOf(AppPreferences.getAutoCheckUpdateFrequency(context)) }
    val lastCheckTimestamp by FreeLLMServerService.lastUpdateCheckTimestamp.collectAsState()
    var currentTimestamp by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleResumed by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isLifecycleResumed = (event == Lifecycle.Event.ON_RESUME)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Battery-saver ticker: Only runs while actively on SettingsPage and lifecycle is resumed
    LaunchedEffect(isLifecycleResumed, autoCheckFrequencyHours, lastCheckTimestamp) {
        if (isLifecycleResumed && autoCheckFrequencyHours > 0) {
            while (isActive) {
                currentTimestamp = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    var showDowngradeDialog by remember { mutableStateOf(false) }
    var selectedRollbackCount by remember { mutableStateOf(1) }
    var isRollingBack by remember { mutableStateOf(false) }



    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(if (uiState.enableScrollEndHaptic) Modifier.scrollEndHaptic() else Modifier)
            .overScrollVertical()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 80.dp,
            start = 12.dp,
            end = 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SmallTitle(text = "QUICK SETTINGS TILE")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius,
            ) {
                var defaultLan by remember { mutableStateOf(AppQuickTileService.isDefaultLanMode(context)) }

                SwitchPreference(
                    title = "Default to LAN Server",
                    summary = if (defaultLan) "Tile starts server accessible on local Wi-Fi (0.0.0.0)" else "Tile starts localhost-only server (127.0.0.1)",
                    checked = defaultLan,
                    onCheckedChange = {
                        defaultLan = it
                        AppQuickTileService.setDefaultLanMode(context, it)
                    }
                )
            }
        }

        item {
            SmallTitle(text = "FLOATING RUNTIME MONITOR (OVERLAY)")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius,
            ) {
                var isFloatingEnabled by remember { mutableStateOf(AppPreferences.isFloatingMonitorEnabled(context)) }
                val isOverlayPermitted = FloatingWindowService.isOverlayPermitted(context)
                val isMonitorShowing by FloatingWindowService.isShowingState.collectAsState()
                var showInNotif by remember { mutableStateOf(AppPreferences.isFloatingShowInNotification(context)) }
                var windowScale by remember { mutableStateOf(AppPreferences.getFloatingWindowScale(context)) }
                var selectedTintId by remember { mutableStateOf(AppPreferences.getFloatingGlassTint(context)) }

                val tintEntries = remember { GlassTintColor.entries }
                val tintIndex = remember(selectedTintId) {
                    val idx = tintEntries.indexOfFirst { it.id == selectedTintId }
                    if (idx >= 0) idx else 0
                }

                SwitchPreference(
                    title = "Floating Runtime Monitor",
                    summary = if (isOverlayPermitted) {
                        if (isFloatingEnabled) "Feature enabled • quick tile & notification shortcuts active" else "Allow live model & failover HUD over other apps"
                    } else {
                        "Requires 'Display over other apps' permission"
                    },
                    checked = isFloatingEnabled && isOverlayPermitted,
                    onCheckedChange = { checked ->
                        if (checked) {
                            if (!FloatingWindowService.isOverlayPermitted(context)) {
                                FloatingWindowService.requestOverlayPermission(context)
                                onShowSnackbar("Grant 'Display over other apps' to enable floating HUD")
                            } else {
                                isFloatingEnabled = true
                                AppPreferences.setFloatingMonitorEnabled(context, true)
                                onShowSnackbar("Floating Runtime Monitor enabled")
                            }
                        } else {
                            isFloatingEnabled = false
                            AppPreferences.setFloatingMonitorEnabled(context, false)
                            if (isMonitorShowing) {
                                FloatingWindowService.hideOverlay(context)
                            }
                            onShowSnackbar("Floating Runtime Monitor disabled")
                        }
                    }
                )

                if (isOverlayPermitted && isFloatingEnabled) {
                    HorizontalDivider()

                    ArrowPreference(
                        title = if (isMonitorShowing) "Hide Monitor Now" else "Show Monitor Now",
                        summary = if (isMonitorShowing) "Monitor HUD is currently showing over apps. Tap to hide." else "Open floating monitor HUD over current screen",
                        onClick = {
                            FloatingWindowService.toggleOverlay(context)
                            onShowSnackbar(if (isMonitorShowing) "Floating Runtime Monitor hidden" else "Floating Runtime Monitor displayed")
                        }
                    )
                    HorizontalDivider()

                    SwitchPreference(
                        title = "Show Pop-up Button in Server Notification",
                        summary = "Adds an Open / Close Pop-up action inside the persistent server notification for quick 1-tap access",
                        checked = showInNotif,
                        onCheckedChange = { checked ->
                            showInNotif = checked
                            AppPreferences.setFloatingShowInNotification(context, checked)
                        }
                    )

                    HorizontalDivider()

                    SliderPreference(
                        title = "Window Scale",
                        value = windowScale,
                        valueRange = 0.50f..1.20f,
                        steps = 13,
                        valueText = "${(windowScale * 100).roundToInt()}%",
                        onValueChange = { scale ->
                            windowScale = scale
                            AppPreferences.setFloatingWindowScale(context, scale)
                        }
                    )

                    HorizontalDivider()

                    OverlayDropdownPreference(
                        items = tintEntries.map { it.displayName },
                        selectedIndex = tintIndex,
                        title = "HyperOS Glass Tint",
                        summary = tintEntries[tintIndex].displayName,
                        onSelectedIndexChange = { idx ->
                            val chosen = tintEntries[idx]
                            selectedTintId = chosen.id
                            AppPreferences.setFloatingGlassTint(context, chosen.id)
                        }
                    )
                }
            }
        }

        item {
            SmallTitle(text = "APPEARANCE")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius,
            ) {
                OverlayDropdownPreference(
                    items = colorModeItems,
                    selectedIndex = uiState.colorMode.ordinal,
                    title = "Color Scheme Mode",
                    summary = "Choose HyperOS default or Monet dynamic theme",
                    onSelectedIndexChange = { index ->
                        onColorModeChange(AppColorMode.entries[index])
                    },
                )

                if (uiState.colorMode.isMonet) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    OverlayDropdownPreference(
                        items = seedColorItems,
                        selectedIndex = uiState.seedColorIndex,
                        title = "Monet Key Color",
                        summary = "Preset seed color for Monet palette generation",
                        enabled = !uiState.useCustomSeedColor,
                        onSelectedIndexChange = onSeedColorIndexChange,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        checked = uiState.useCustomSeedColor,
                        onCheckedChange = onUseCustomSeedColorChange,
                        title = "Custom Accent Picker",
                        summary = "Pick any HSV color for live Monet theming",
                    )
                    if (uiState.useCustomSeedColor) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            ColorPicker(
                                color = uiState.customSeedColor,
                                onColorChanged = onCustomSeedColorChange,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    checked = uiState.enableSquircle,
                    onCheckedChange = onEnableSquircleChange,
                    title = "Smooth Squircle Corners",
                    summary = if (uiState.enableSquircle) {
                        "Active: HyperOS continuous squircle (${uiState.cardCornerRadiusDp.roundToInt()}dp)"
                    } else {
                        "Disabled: Sharp 4dp circular corners"
                    },
                )

                if (uiState.enableSquircle) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SliderPreference(
                        value = uiState.cardCornerRadiusDp,
                        onValueChange = onCardCornerRadiusChange,
                        valueRange = 8f..36f,
                        title = "Squircle Corner Radius",
                        summary = "Adjust card corner curvature across all screens",
                        valueText = "${uiState.cardCornerRadiusDp.roundToInt()} dp",
                    )
                }
            }
        }

        item {
            SmallTitle(text = "INTERACTION & NAVIGATION")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius,
            ) {
                SwitchPreference(
                    checked = uiState.enableScrollEndHaptic,
                    onCheckedChange = onEnableScrollEndHapticChange,
                    title = "Haptic Feedback",
                    summary = if (uiState.enableScrollEndHaptic) {
                        "Active: Immediate tactile vibration on switches, sliders & pickers"
                    } else {
                        "Muted: All app haptics disabled immediately"
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                OverlayDropdownPreference(
                    items = navStyleItems,
                    selectedIndex = uiState.navStyle.ordinal,
                    title = "Navigation Bar Architecture",
                    summary = uiState.navStyle.summary,
                    onSelectedIndexChange = { index ->
                        onNavStyleChange(AppNavigationStyle.entries[index])
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    checked = uiState.enableBlur && shaderSupported,
                    onCheckedChange = onEnableBlurChange,
                    enabled = shaderSupported,
                    title = "HyperOS Glass & Backdrop Blur",
                    summary = if (!shaderSupported) {
                        "Requires Android 13+ (RuntimeShader)"
                    } else if (uiState.enableBlur) {
                        "Active: Live frosted glass & refractive backdrop blur on TopBar & NavBar"
                    } else {
                        "Disabled: Solid surface containers"
                    },
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                OverlayDropdownPreference(
                    items = navBarModeItems,
                    selectedIndex = uiState.navBarDisplayMode.ordinal,
                    title = "Dock Label Mode",
                    summary = "Customize navigation item label display (Icon & Text, Icon Only, Text Only)",
                    onSelectedIndexChange = { index ->
                        onNavBarDisplayModeChange(NavigationBarDisplayMode.entries[index])
                    },
                )
            }
        }

        item {
            SmallTitle(text = "UPDATES & REPOSITORY TESTING")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius,
            ) {
                OverlayDropdownPreference(
                    items = updateFrequencyLabels,
                    selectedIndex = updateFrequencyOptions.indexOfFirst { it.second == autoCheckFrequencyHours }.coerceAtLeast(0),
                    title = "Auto-Check Update Frequency",
                    summary = when (autoCheckFrequencyHours) {
                        0 -> "Never check for updates automatically (manual only)"
                        1 -> "Automatically check repository updates every hour"
                        else -> "Automatically check repository updates every $autoCheckFrequencyHours hours"
                    },
                    onSelectedIndexChange = { index ->
                        val chosen = updateFrequencyOptions[index].second
                        autoCheckFrequencyHours = chosen
                        AppPreferences.setAutoCheckUpdateFrequency(context, chosen)
                        onShowSnackbar("Update check frequency set to ${updateFrequencyLabels[index]}")
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                StatusInfoRow(
                    label = "Auto-Check Status & Countdown",
                    value = formatAutoCheckStatus(lastCheckTimestamp, autoCheckFrequencyHours, currentTimestamp),
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "Downgrade Repository Commit",
                    summary = "Reset local repo back by 1 to 5 commits to test updates & changelog",
                    onClick = { showDowngradeDialog = true },
                )
            }
        }

        item {
            SmallTitle(text = "SERVER LOGGING")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius,
            ) {
                ArrowPreference(
                    title = "Log Buffer Capacity",
                    summary = if (maxLogLines <= 0) "Unlimited log retention" else "Keep latest $maxLogLines lines",
                    onClick = {
                        customLogInput = if (maxLogLines > 0) maxLogLines.toString() else ""
                        showLogLinesDialog = true
                    },
                )
            }
        }



        item {
            SmallTitle(text = "SERVER RELIABILITY & POWER MANAGEMENT")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius,
            ) {
                var watchdogEnabled by remember { mutableStateOf(AppPreferences.getEnableWatchdog(context)) }
                var lanWakeLockEnabled by remember { mutableStateOf(AppPreferences.isLanWakeLockEnabled(context)) }

                SwitchPreference(
                    checked = watchdogEnabled,
                    onCheckedChange = {
                        watchdogEnabled = it
                        AppPreferences.setEnableWatchdog(context, it)
                        onShowSnackbar(if (it) "ErrorProtect (Watchdog) enabled" else "ErrorProtect (Watchdog) disabled")
                    },
                    title = "ErrorProtect (Watchdog)",
                    summary = if (watchdogEnabled) {
                        "Reactively monitor service health. Automatically restarts FreeLLMAPI if issues or crashes are detected"
                    } else {
                        "Disabled: Server will not automatically restart on crash"
                    },
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                SwitchPreference(
                    checked = lanWakeLockEnabled,
                    onCheckedChange = {
                        lanWakeLockEnabled = it
                        AppPreferences.setLanWakeLockEnabled(context, it)
                        onShowSnackbar(if (it) "LAN CPU WakeLock enabled" else "LAN CPU WakeLock disabled (0m Keep Awake)")
                    },
                    title = "Keep CPU Awake in LAN Mode",
                    summary = if (lanWakeLockEnabled) {
                        "Active: Holds CPU WakeLock only when LAN Mode is running to prevent Wi-Fi Doze sleep"
                    } else {
                        "Disabled: 0m Keep Awake. CPU sleeps deeply when screen is off (Localhost never uses WakeLock)"
                    },
                )
            }
        }


        item {
            SmallTitle(text = "SYSTEM & ENGINE TELEMETRY")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius,
                insideMargin = PaddingValues(vertical = 8.dp),
            ) {
                ArrowPreference(
                    title = "FreeLLMAPI Manager",
                    summary = "$appVersionLabel • Miuix ${BuildConfig.MIUIX_VERSION} • Tap for details",
                    onClick = { showAboutDialog = true },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                TelemetryInfoRow(
                    label = "System version",
                    value = Build.DISPLAY,
                )
                TelemetryInfoRow(
                    label = "App version",
                    value = appVersionLabel,
                )
                TelemetryInfoRow(
                    label = "Android version",
                    value = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                )
                TelemetryInfoRow(
                    label = "Root privilege status",
                    value = rootStatus,
                )
                TelemetryInfoRow(
                    label = "Node.js engine",
                    value = nodeStatus,
                )
                TelemetryInfoRow(
                    label = "Architecture baseline",
                    value = arch,
                )
                TelemetryInfoRow(
                    label = "Device model",
                    value = "${Build.MANUFACTURER} ${Build.MODEL}",
                )
            }
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current

    OverlayDialog(
        show = showLogLinesDialog,
        title = "Log Buffer Capacity",
        summary = "Choose log buffer size to prevent memory bloat",
        onDismissRequest = {
            keyboardController?.hide()
            showLogLinesDialog = false
        },
    ) {
        val dialogScrollState = rememberScrollState()

        fun applyLimit(count: Int, label: String) {
            AppPreferences.setMaxLogLines(context, count)
            maxLogLines = count
            keyboardController?.hide()
            showLogLinesDialog = false
            onShowSnackbar("Log buffer capacity set to $label")
        }

        fun applyCustom() {
            val count = customLogInput.toIntOrNull() ?: 1000
            applyLimit(count, if (count <= 0) "Unlimited" else "$count lines")
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(dialogScrollState),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Preset Limits:",
                style = MiuixTheme.textStyles.headline1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(
                    text = "500",
                    colors = if (maxLogLines == 500) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                    onClick = { applyLimit(500, "500 lines") },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "1,000 (Def)",
                    colors = if (maxLogLines == 1000) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                    onClick = { applyLimit(1000, "1,000 lines (Default)") },
                    modifier = Modifier.weight(1.3f)
                )
                TextButton(
                    text = "2,500",
                    colors = if (maxLogLines == 2500) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                    onClick = { applyLimit(2500, "2,500 lines") },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(
                    text = "5,000 lines",
                    colors = if (maxLogLines == 5000) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                    onClick = { applyLimit(5000, "5,000 lines") },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "Unlimited (0)",
                    colors = if (maxLogLines <= 0) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                    onClick = { applyLimit(0, "Unlimited") },
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Text(
                text = "Custom Limit:",
                style = MiuixTheme.textStyles.headline1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )

            TextField(
                value = customLogInput,
                onValueChange = { customLogInput = it.filter { ch -> ch.isDigit() } },
                label = "Lines (0 for unlimited)",
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (customLogInput.isNotEmpty()) {
                            applyCustom()
                        }
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    text = "Apply Custom",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    enabled = customLogInput.isNotEmpty(),
                    onClick = { applyCustom() },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "Cancel",
                    onClick = {
                        keyboardController?.hide()
                        showLogLinesDialog = false
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    OverlayDialog(
        show = showDowngradeDialog,
        title = "Downgrade Repository Commit",
        summary = "Reset local Git branch backwards to test update detection",
        onDismissRequest = { if (!isRollingBack) showDowngradeDialog = false },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Select number of commits to roll back:",
                style = MiuixTheme.textStyles.headline1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (i in 1..5) {
                    val isSelected = selectedRollbackCount == i
                    Button(
                        onClick = { selectedRollbackCount = i },
                        colors = if (isSelected) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "-$i",
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            Text(
                text = "Will reset HEAD to HEAD~$selectedRollbackCount. Once rolled back, Dashboard will detect new commits available on remote, allowing full changelog & update testing.",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    enabled = !isRollingBack,
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            isRollingBack = true
                            val savedPath = RepositoryManager.getSavedRepoPath(context) ?: ""
                            if (savedPath.isNotEmpty()) {
                                val wasRunning = FreeLLMServerService.serverStatus.value == ServerStatus.RUNNING ||
                                FreeLLMServerService.serverStatus.value == ServerStatus.STARTING
                                if (wasRunning) {
                                    FreeLLMServerService.appendLog("[Server] Stopping server before repository rollback...")
                                    FreeLLMServerService.setServerStatus(ServerStatus.STOPPED)
                                    NodeRuntime.forceStopAll(context)
                                    kotlinx.coroutines.delay(600)
                                }
                                FreeLLMServerService.appendLog("[Git] Rolling back $selectedRollbackCount commit(s)...")
                                val res = GitManager.rollbackCommits(File(savedPath), selectedRollbackCount, context)
                                if (res.success) {
                                    RepositoryManager.syncToInternalWorkspace(context, File(savedPath)) { msg ->
                                        FreeLLMServerService.appendLog("[Sync] $msg")
                                    }
                                    FreeLLMServerService.appendLog("[Git] ${res.message}")
                                    FreeLLMServerService.appendLog("[Git] Automatically checking for updates after rollback...")
                                    val checkRes = GitManager.checkForUpdates(File(savedPath), context)
                                    FreeLLMServerService.setUpdateCheckResult(context, checkRes)
                                    if (checkRes.hasUpdate) {
                                        val count = checkRes.commits.size
                                        val detail = if (count > 0) "$count new commit(s)" else "${checkRes.remoteCommit}"
                                        FreeLLMServerService.appendLog("[Git] Update detected after rollback: $detail (${checkRes.localCommit} → ${checkRes.remoteCommit})")
                                    }
                                    // Mirror the update flow: if the server was running, bring it
                                    // back up on the rolled-back code.
                                    if (wasRunning) {
                                        FreeLLMServerService.appendLog("[Server] Restarting server after rollback...")
                                        context.startService(
                                            Intent(context, FreeLLMServerService::class.java).apply {
                                                action = FreeLLMServerService.ACTION_RESTART
                                            }
                                        )
                                    }
                                    withContext(Dispatchers.Main) {
                                        isRollingBack = false
                                        showDowngradeDialog = false
                                        onShowSnackbar("Rolled back $selectedRollbackCount commit(s) to ${res.currentCommit}! Updates detected.")
                                    }
                                } else {
                                    FreeLLMServerService.appendLog("[Git Error] ${res.message}")
                                    withContext(Dispatchers.Main) {
                                        isRollingBack = false
                                        onShowSnackbar("Rollback failed: ${res.message}")
                                    }
                                }
                            } else {
                                withContext(Dispatchers.Main) {
                                    isRollingBack = false
                                    onShowSnackbar("No FreeLLMAPI repository selected.")
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    if (isRollingBack) {
                        InfiniteProgressIndicator(modifier = Modifier.size(14.dp))
                    } else {
                        Text("Downgrade (-$selectedRollbackCount)")
                    }
                }

                TextButton(
                    text = "Cancel",
                    enabled = !isRollingBack,
                    onClick = { showDowngradeDialog = false },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    OverlayDialog(
        show = showAboutDialog,
        title = "FreeLLMAPI Manager",
        summary = "$appVersionLabel • Pure Miuix HyperOS Native Manager",
        onDismissRequest = { showAboutDialog = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = buildString {
                    appendLine("• Standalone Node.js server engine (Zero Termux dependency)")
                    appendLine("• Native node:sqlite database runtime support")
                    appendLine("• Embedded JGit git operations client")
                    appendLine("• Android Foreground Service with Partial WakeLock")
                    appendLine("• 1-Tap Quick Settings Tile server control")
                    appendLine("• UI: Miuix ${BuildConfig.MIUIX_VERSION} Compose")
                    appendLine("• Architecture: $arch")
                    appendLine()
                    appendLine("What's New in v1.0.1:")
                    appendLine("• Auto-check update frequency setting (Never, Hourly, 4h, 6h, 12h, 24h)")
                    appendLine("• Commit rollback & downgrade testing tool with auto update check")
                    appendLine("• Interactive multi-commit changelog with GitHub compare link")
                    appendLine("• Root & update check result caching (zero tab switch flicker)")
                    appendLine("• Dynamic top bar title centering on scroll")
                    appendLine("• Configurable log buffer capacity")
                    appendLine("• Automatic legacy notification channel cleanup")
                },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            TextButton(
                text = "Got It",
                onClick = { showAboutDialog = false },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }


}

@Composable
private fun TelemetryInfoRow(
    label: String,
    value: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.headline1,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun StatusInfoRow(
    label: String,
    value: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.headline1,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

private fun formatAutoCheckStatus(
    lastCheckTimestamp: Long,
    freqHours: Int,
    currentTimestamp: Long
): String {
    if (lastCheckTimestamp == 0L) {
        return if (freqHours == 0) {
            "Never checked • Auto-check disabled (Manual only)"
        } else {
            "Not checked yet • Will check when Dashboard is opened"
        }
    }

    val lastCheckedStr = formatTimeFriendly(lastCheckTimestamp)

    if (freqHours <= 0) {
        return "Last checked: $lastCheckedStr • Auto-check disabled"
    }

    val intervalMs = freqHours * 3600 * 1000L
    val elapsedMs = currentTimestamp - lastCheckTimestamp
    val remainingMs = intervalMs - elapsedMs

    if (remainingMs <= 0L) {
        return "Last checked: $lastCheckedStr • Due now (checks on Dashboard)"
    }

    val totalSecs = (remainingMs / 1000L).coerceAtLeast(0L)
    val h = totalSecs / 3600L
    val m = (totalSecs % 3600L) / 60L
    val s = totalSecs % 60L

    val countdownStr = when {
        h > 0L -> String.format(Locale.getDefault(), "%dh %02dm %02ds", h, m, s)
        m > 0L -> String.format(Locale.getDefault(), "%dm %02ds", m, s)
        else -> String.format(Locale.getDefault(), "%ds", s)
    }

    return "Last checked: $lastCheckedStr • Next check in: $countdownStr"
}

private fun formatTimeFriendly(timestamp: Long): String {
    val date = Date(timestamp)
    val now = Date()
    val sameDayFormat = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
    val isToday = sameDayFormat.format(date) == sameDayFormat.format(now)
    val isYesterday = runCatching {
        val calNow = java.util.Calendar.getInstance()
        calNow.add(java.util.Calendar.DAY_OF_YEAR, -1)
        sameDayFormat.format(date) == sameDayFormat.format(calNow.time)
    }.getOrDefault(false)

    val timeOnly = SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
    return when {
        isToday -> "Today at $timeOnly"
        isYesterday -> "Yesterday at $timeOnly"
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(date)
    }
}
