package com.cramqin.freellmnative.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import com.cramqin.freellmnative.server.FreeLLMServerService
import com.cramqin.freellmnative.server.ServerStatus
import com.cramqin.freellmnative.ui.pages.AnalyticsPage
import com.cramqin.freellmnative.ui.pages.DashboardPage
import com.cramqin.freellmnative.ui.pages.LogsPage
import com.cramqin.freellmnative.ui.pages.ModelHistoryPage
import com.cramqin.freellmnative.ui.pages.ProviderDirectoryPage
import com.cramqin.freellmnative.ui.pages.SettingsPage
import com.cramqin.freellmnative.ui.state.AppNavigationStyle
import com.cramqin.freellmnative.ui.state.AppUiState
import com.cramqin.freellmnative.ui.theme.AppColorMode
import com.cramqin.freellmnative.ui.theme.isDarkActive
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BadgedBox
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingToolbarDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun AppScreen(
    uiState: AppUiState,
    onUpdateState: ((AppUiState) -> AppUiState) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var isViewingAnalytics by remember { mutableStateOf(false) }
    var isViewingModelHistory by remember { mutableStateOf(false) }
    var isViewingProviderDirectory by remember { mutableStateOf(false) }
    val serverStatus by FreeLLMServerService.serverStatus.collectAsState()

    LaunchedEffect(serverStatus) {
        if (serverStatus != ServerStatus.RUNNING && isViewingAnalytics) {
            isViewingAnalytics = false
        }
    }

    val isDark = uiState.colorMode.isDarkActive()
    val surfaceColor = MiuixTheme.colorScheme.surface
    val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val blurActive = uiState.enableBlur && blurSupported
    val backdrop = rememberLayerBackdrop {
        drawRect(surfaceColor)
        drawContent()
    }

    val dashboardListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val analyticsListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val modelHistoryListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val providerDirectoryListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val dashboardScrollBehavior = MiuixScrollBehavior()
    val analyticsScrollBehavior = MiuixScrollBehavior()
    val modelHistoryScrollBehavior = MiuixScrollBehavior()
    val providerDirectoryScrollBehavior = MiuixScrollBehavior()
    val logsScrollBehavior = MiuixScrollBehavior()
    val settingsScrollBehavior = MiuixScrollBehavior()

    val currentScrollBehavior = when {
        isViewingAnalytics -> analyticsScrollBehavior
        isViewingModelHistory -> modelHistoryScrollBehavior
        isViewingProviderDirectory -> providerDirectoryScrollBehavior
        selectedTab == 0 -> dashboardScrollBehavior
        selectedTab == 1 -> logsScrollBehavior
        else -> settingsScrollBehavior
    }

    val currentTitle = when {
        isViewingAnalytics -> "Analytics & Insights"
        isViewingModelHistory -> "Model Commit History"
        isViewingProviderDirectory -> "Providers & Models"
        selectedTab == 0 -> "Dashboard"
        selectedTab == 1 -> "Server Logs"
        else -> "Settings"
    }

    val currentSubtitle = when {
        isViewingAnalytics -> "Model Performance & Traffic Telemetry"
        isViewingModelHistory -> "Model Additions & Removals Tracking"
        isViewingProviderDirectory -> "Coverage Tracking & Model Inventory"
        selectedTab == 0 -> "FreeLLMAPI Native Server & Status"
        selectedTab == 1 -> "Real-time Node.js Console Output"
        else -> "Preferences & Quick Settings"
    }

    val navItems = remember {
        listOf(
            NavigationItem("Dashboard", MiuixIcons.Home),
            NavigationItem("Logs", MiuixIcons.Layers),
            NavigationItem("Settings", MiuixIcons.Settings),
        )
    }

    val topBarColor = if (blurActive) Color.Transparent else MiuixTheme.colorScheme.surface

    val isViewingSubpage = isViewingAnalytics || isViewingModelHistory || isViewingProviderDirectory

    Scaffold(
        topBar = {
            Box {
                if (blurActive) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .textureBlur(
                                backdrop = backdrop,
                                shape = RectangleShape,
                                blurRadius = 25f,
                                colors = BlurDefaults.blurColors(
                                    blendColors = listOf(
                                        BlendColorEntry(color = MiuixTheme.colorScheme.surface.copy(alpha = 0.78f)),
                                    ),
                                ),
                            ),
                    )
                }
                TopAppBar(
                    title = currentTitle,
                    subtitle = currentSubtitle,
                    color = topBarColor,
                    scrollBehavior = currentScrollBehavior,
                )
            }
        },
        bottomBar = {
            if (!isViewingSubpage) {
                when (uiState.navStyle) {
                    AppNavigationStyle.Standard -> {
                        val barColor = if (blurActive) Color.Transparent else MiuixTheme.colorScheme.surface
                        Box(
                        modifier = Modifier
                            .then(
                                if (blurActive) {
                                    Modifier.textureBlur(
                                        backdrop = backdrop,
                                        shape = RectangleShape,
                                        blurRadius = 25f,
                                        colors = BlurDefaults.blurColors(
                                            blendColors = listOf(
                                                BlendColorEntry(color = MiuixTheme.colorScheme.surface.copy(alpha = 0.8f)),
                                            ),
                                        ),
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .background(barColor),
                    ) {
                        NavigationBar(
                            color = barColor,
                            mode = uiState.navBarDisplayMode,
                        ) {
                            navItems.forEachIndexed { index, item ->
                                NavigationBarItem(
                                    selected = !isViewingSubpage && selectedTab == index,
                                    onClick = {
                                        selectedTab = index
                                        isViewingAnalytics = false
                                        isViewingModelHistory = false
                                        isViewingProviderDirectory = false
                                    },
                                    icon = item.icon,
                                    label = item.label,
                                )
                            }
                        }
                    }
                }

                AppNavigationStyle.Floating -> {
                    val floatingShape = RoundedCornerShape(FloatingToolbarDefaults.CornerRadius)
                    val strokeColor = if (isDark) Color(0x33FFFFFF) else Color(0x1F000000)

                    FloatingNavigationBar(
                        modifier = Modifier.border(0.75.dp, strokeColor, floatingShape),
                        color = MiuixTheme.colorScheme.surfaceContainer,
                    ) {
                        navItems.forEachIndexed { index, item ->
                            val showLabel = when (uiState.navBarDisplayMode) {
                                NavigationBarDisplayMode.IconOnly -> false
                                NavigationBarDisplayMode.IconWithSelectedLabel -> !isViewingSubpage && selectedTab == index
                                NavigationBarDisplayMode.IconAndText -> true
                            }
                            FloatingDockItem(
                                selected = !isViewingSubpage && selectedTab == index,
                                onClick = {
                                    selectedTab = index
                                    isViewingAnalytics = false
                                    isViewingModelHistory = false
                                    isViewingProviderDirectory = false
                                },
                                icon = item.icon,
                                label = item.label,
                                showLabel = showLabel,
                            )
                        }
                    }
                }

                AppNavigationStyle.HyperOsGlass -> {
                    val pillShape = CircleShape
                    val glassTint = if (isDark) {
                        Color(0xFF1E1E20).copy(alpha = if (blurActive) 0.38f else 0.94f)
                    } else {
                        Color(0xFFFFFFFF).copy(alpha = if (blurActive) 0.45f else 0.95f)
                    }
                    val specularStroke = if (isDark) Color(0x38FFFFFF) else Color(0x40FFFFFF)
                    val ambientStroke = if (isDark) Color(0x1FFFFFFF) else Color(0x14000000)

                    FloatingNavigationBar(
                        modifier = if (blurActive) {
                            Modifier
                                .textureBlur(
                                    backdrop = backdrop,
                                    shape = pillShape,
                                    blurRadius = 40f,
                                    colors = BlurDefaults.blurColors(
                                        blendColors = listOf(
                                            BlendColorEntry(color = glassTint),
                                        ),
                                    ),
                                )
                                .border(1.dp, specularStroke, pillShape)
                                .border(0.5.dp, ambientStroke, pillShape)
                        } else {
                            Modifier.border(1.dp, ambientStroke, pillShape)
                        },
                        cornerRadius = 32.dp,
                        color = glassTint,
                    ) {
                        navItems.forEachIndexed { index, item ->
                            val showLabel = when (uiState.navBarDisplayMode) {
                                NavigationBarDisplayMode.IconOnly -> false
                                NavigationBarDisplayMode.IconWithSelectedLabel -> !isViewingSubpage && selectedTab == index
                                NavigationBarDisplayMode.IconAndText -> true
                            }
                            FloatingDockItem(
                                selected = !isViewingSubpage && selectedTab == index,
                                onClick = {
                                    selectedTab = index
                                    isViewingAnalytics = false
                                    isViewingModelHistory = false
                                    isViewingProviderDirectory = false
                                },
                                icon = item.icon,
                                label = item.label,
                                showLabel = showLabel,
                            )
                        }
                    }
                }
            }
        }
    },
        snackbarHost = {
            SnackbarHost(state = snackbarHostState)
        },
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop),
        ) {
            if (isViewingAnalytics) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surface)
                ) {
                    AnalyticsPage(
                        scrollBehavior = analyticsScrollBehavior,
                        contentPadding = contentPadding,
                        listState = analyticsListState,
                        onBack = { isViewingAnalytics = false },
                        onShowSnackbar = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )
                }
            } else if (isViewingModelHistory) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surface)
                ) {
                    ModelHistoryPage(
                        scrollBehavior = modelHistoryScrollBehavior,
                        contentPadding = contentPadding,
                        listState = modelHistoryListState,
                        enableBlur = blurActive,
                        navStyle = uiState.navStyle,
                        onBack = { isViewingModelHistory = false },
                        onNavigateToDirectory = {
                            isViewingModelHistory = false
                            isViewingProviderDirectory = true
                        },
                        onShowSnackbar = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )
                }
            } else if (isViewingProviderDirectory) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surface)
                ) {
                    ProviderDirectoryPage(
                        scrollBehavior = providerDirectoryScrollBehavior,
                        padding = contentPadding,
                        listState = providerDirectoryListState,
                        onBack = { isViewingProviderDirectory = false },
                        onShowSnackbar = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )
                }
            } else {
                when (selectedTab) {
                    0 -> DashboardPage(
                        scrollBehavior = dashboardScrollBehavior,
                        contentPadding = contentPadding,
                        listState = dashboardListState,
                        onOpenAnalytics = { isViewingAnalytics = true },
                        onOpenModelHistory = { isViewingModelHistory = true },
                        onOpenProviderDirectory = { isViewingProviderDirectory = true },
                        onShowSnackbar = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )

                    1 -> LogsPage(
                        scrollBehavior = logsScrollBehavior,
                        contentPadding = contentPadding,
                        onShowSnackbar = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )

                    else -> SettingsPage(
                        uiState = uiState,
                        contentPadding = contentPadding,
                        scrollBehavior = settingsScrollBehavior,
                        onShowSnackbar = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        onColorModeChange = { mode: AppColorMode ->
                            onUpdateState { it.copy(colorMode = mode) }
                        },
                        onSeedColorIndexChange = { index: Int ->
                            onUpdateState { it.copy(seedColorIndex = index) }
                        },
                        onUseCustomSeedColorChange = { enabled: Boolean ->
                            onUpdateState { it.copy(useCustomSeedColor = enabled) }
                        },
                        onCustomSeedColorChange = { color: Color ->
                            onUpdateState { it.copy(customSeedColor = color) }
                        },
                        onEnableSquircleChange = { enabled: Boolean ->
                            onUpdateState { it.copy(enableSquircle = enabled) }
                            scope.launch {
                                val msg = if (enabled) {
                                    "Smooth Squircle Corners ON (${uiState.cardCornerRadiusDp.roundToInt()}dp)"
                                } else {
                                    "Smooth Squircle Corners OFF (Sharp 4dp corners)"
                                }
                                snackbarHostState.showSnackbar(msg)
                            }
                        },
                        onCardCornerRadiusChange = { radiusDp: Float ->
                            onUpdateState { it.copy(cardCornerRadiusDp = radiusDp) }
                        },
                        onEnableScrollEndHapticChange = { enabled: Boolean ->
                            onUpdateState { it.copy(enableScrollEndHaptic = enabled) }
                            if (enabled) {
                                view.performHapticFeedback(
                                    HapticFeedbackConstants.CLOCK_TICK,
                                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
                                )
                            }
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (enabled) "Haptic Feedback ON" else "Haptic Feedback OFF (All haptics muted)",
                                )
                            }
                        },
                        onNavStyleChange = { style: AppNavigationStyle ->
                            onUpdateState { it.copy(navStyle = style) }
                        },
                        onEnableBlurChange = { enabled: Boolean ->
                            onUpdateState { it.copy(enableBlur = enabled) }
                        },
                        onNavBarDisplayModeChange = { mode: NavigationBarDisplayMode ->
                            onUpdateState { it.copy(navBarDisplayMode = mode) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingDockItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    showLabel: Boolean,
    badge: (@Composable () -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val contentColor = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }

    Column(
        modifier = Modifier
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = null,
            )
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BadgedBox(
            badge = { badge?.invoke() },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(24.dp),
            )
        }
        if (showLabel) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MiuixTheme.textStyles.body2,
                color = contentColor,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}
