package com.cramqin.freellmnative.ui.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cramqin.freellmnative.analytics.AnalyticsData
import com.cramqin.freellmnative.analytics.AnalyticsRepository
import com.cramqin.freellmnative.analytics.FullRequestDetail
import com.cramqin.freellmnative.analytics.ModelPerformanceScore
import com.cramqin.freellmnative.analytics.RecentCall
import com.cramqin.freellmnative.analytics.RecentError
import com.cramqin.freellmnative.analytics.RequestAttemptInfo
import com.cramqin.freellmnative.server.FreeLLMServerService
import com.cramqin.freellmnative.server.LiveHopInfo
import com.cramqin.freellmnative.server.LiveRuntimeState
import com.cramqin.freellmnative.ui.theme.LocalCardCornerRadius
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val RefreshIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Refresh",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.White),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Miter,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero
        ) {
            moveTo(17.65f, 6.35f)
            curveTo(16.2f, 4.9f, 14.21f, 4.0f, 12.0f, 4.0f)
            curveTo(7.58f, 4.0f, 4.01f, 7.58f, 4.01f, 12.0f)
            reflectiveCurveTo(7.58f, 20.0f, 12.0f, 20.0f)
            curveTo(15.73f, 20.0f, 18.84f, 17.45f, 19.73f, 14.0f)
            horizontalLineTo(17.65f)
            curveTo(16.83f, 16.33f, 14.61f, 18.0f, 12.0f, 18.0f)
            curveTo(8.69f, 18.0f, 6.0f, 15.31f, 6.0f, 12.0f)
            reflectiveCurveTo(8.69f, 6.0f, 12.0f, 6.0f)
            curveTo(13.66f, 6.0f, 15.14f, 6.69f, 16.22f, 7.78f)
            lineTo(13.0f, 11.0f)
            horizontalLineTo(20.0f)
            verticalLineTo(4.0f)
            lineTo(17.65f, 6.35f)
            close()
        }
    }.build()
}

enum class LeaderboardSortMetric(val label: String, val icon: String, val defaultAsc: Boolean) {
    SCORE("Score", "🏆", false),
    SMART("Smart", "🧠", false),
    RELIABLE("Reliable", "🛡️", false),
    SPEED("Speed", "⚡", false),
    CALLS("Calls", "📞", false),
    CONTEXT("Context", "📏", false)
}

data class BottomFilterState(
    val metric: LeaderboardSortMetric,
    val isAscending: Boolean = false
)

@Composable
fun AnalyticsPage(
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cornerRadius = LocalCardCornerRadius.current
    val isDark = isSystemInDarkTheme()

    var selectedRange by remember { mutableStateOf(AnalyticsRepository.savedSelectedRange) }
    var sortMetric by remember {
        mutableStateOf(
            runCatching { LeaderboardSortMetric.valueOf(AnalyticsRepository.savedSortMetricName) }
                .getOrDefault(LeaderboardSortMetric.SCORE)
        )
    }
    var sortAscending by remember { mutableStateOf(AnalyticsRepository.savedSortAscending) }
    val initialCached = remember { AnalyticsRepository.cachedAnalyticsData }
    var analyticsData by remember { mutableStateOf(initialCached ?: AnalyticsData(isLoading = true)) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isLivePolling by remember {
        mutableStateOf(com.cramqin.freellmnative.ui.state.AppPreferences.isAnalyticsLivePolling(context))
    }
    var selectedModelIndex by remember { mutableStateOf<Int?>(null) }
    var selectedCallIndex by remember { mutableStateOf<Int?>(null) }
    var showLiveInspectDialog by remember { mutableStateOf(false) }
    var activeBottomFilters by remember { mutableStateOf(listOf<BottomFilterState>()) }

    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var lastSyncTimestamp by remember { mutableStateOf(System.currentTimeMillis()) }
    val liveRuntime by FreeLLMServerService.liveRuntimeState.collectAsState()

    // Live 1-second ticker for dynamically ticking elapsed runtime timers
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(1000)
            nowMs = System.currentTimeMillis()
        }
    }

    // Live breathing heartbeat pulse for live polling indicator and active model dot
    val infiniteTransition = rememberInfiniteTransition(label = "livePulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    var currentPage by remember { mutableIntStateOf(AnalyticsRepository.savedCurrentPage) }
    var currentProviderPage by remember { mutableIntStateOf(AnalyticsRepository.savedCurrentProviderPage) }
    var currentCallsPage by remember { mutableIntStateOf(AnalyticsRepository.savedCurrentCallsPage) }
    var currentErrorsPage by remember { mutableIntStateOf(AnalyticsRepository.savedCurrentErrorsPage) }

    LaunchedEffect(sortMetric) {
        AnalyticsRepository.savedSortMetricName = sortMetric.name
    }
    LaunchedEffect(sortAscending) {
        AnalyticsRepository.savedSortAscending = sortAscending
    }
    LaunchedEffect(currentPage) {
        AnalyticsRepository.savedCurrentPage = currentPage
    }
    LaunchedEffect(currentProviderPage) {
        AnalyticsRepository.savedCurrentProviderPage = currentProviderPage
    }
    LaunchedEffect(currentCallsPage) {
        AnalyticsRepository.savedCurrentCallsPage = currentCallsPage
    }
    LaunchedEffect(currentErrorsPage) {
        AnalyticsRepository.savedCurrentErrorsPage = currentErrorsPage
    }

    fun refreshData() {
        scope.launch {
            isRefreshing = true
            val updated = AnalyticsRepository.fetchAnalytics(context, selectedRange)
            if (updated.isServerRunning) {
                analyticsData = updated
                lastSyncTimestamp = System.currentTimeMillis()
            }
            isRefreshing = false
        }
    }

    LaunchedEffect(selectedRange) {
        val rangeChanged = AnalyticsRepository.savedSelectedRange != selectedRange
        AnalyticsRepository.savedSelectedRange = selectedRange
        if (rangeChanged || AnalyticsRepository.cachedAnalyticsData == null) {
            if (AnalyticsRepository.cachedAnalyticsData == null) {
                analyticsData = analyticsData.copy(isLoading = true)
            } else {
                isRefreshing = true
            }
            val updated = AnalyticsRepository.fetchAnalytics(context, selectedRange)
            if (updated.isServerRunning) {
                analyticsData = updated
                lastSyncTimestamp = System.currentTimeMillis()
            }
            isRefreshing = false
            if (rangeChanged) {
                currentPage = 1
                currentProviderPage = 1
                currentCallsPage = 1
                currentErrorsPage = 1
                selectedModelIndex = null
                selectedCallIndex = null
                activeBottomFilters = emptyList()
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    // Battery-saver real-time silent live polling:
    // Strictly runs while user is actively inside AnalyticsPage, app is in foreground (STARTED/RESUMED),
    // Live mode is enabled, and no modal dialog is open (pauses during model and recent call card inspection).
    LaunchedEffect(isLivePolling, selectedRange, selectedModelIndex, selectedCallIndex, showLiveInspectDialog) {
        while (isActive && isLivePolling && selectedModelIndex == null && selectedCallIndex == null && !showLiveInspectDialog) {
            delay(3000)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                try {
                    val updated = AnalyticsRepository.fetchAnalytics(context, selectedRange)
                    if (updated.isServerRunning) {
                        analyticsData = updated
                        lastSyncTimestamp = System.currentTimeMillis()
                    }
                } catch (_: Exception) {}
            }
        }
    }

    val ranges = listOf("24h" to "24h", "7d" to "7d", "30d" to "30d", "90d" to "90d", "all" to "All")

    val activeModels = remember(analyticsData.topModels) {
        analyticsData.topModels.filter { it.totalRequests >= 1 }
    }

    val allTopModels = remember(activeModels, sortMetric, sortAscending, activeBottomFilters) {
        val primaryComp: Comparator<ModelPerformanceScore> = when (sortMetric) {
            LeaderboardSortMetric.SCORE -> if (sortAscending) compareBy { it.score } else compareByDescending { it.score }
            LeaderboardSortMetric.SMART -> if (sortAscending) compareBy { it.intelligence } else compareByDescending { it.intelligence }
            LeaderboardSortMetric.RELIABLE -> if (sortAscending) compareBy { it.successRatePercent ?: (it.reliability * 100.0) } else compareByDescending { it.successRatePercent ?: (it.reliability * 100.0) }
            LeaderboardSortMetric.SPEED -> if (sortAscending) compareByDescending { it.avgLatencyMs ?: 0.0 } else compareBy { it.avgLatencyMs ?: Double.MAX_VALUE }
            LeaderboardSortMetric.CALLS -> if (sortAscending) compareBy { it.totalRequests } else compareByDescending { it.totalRequests }
            LeaderboardSortMetric.CONTEXT -> if (sortAscending) compareBy { it.maxContext } else compareByDescending { it.maxContext }
        }

        if (activeBottomFilters.isNotEmpty()) {
            var comparator: Comparator<ModelPerformanceScore>? = null
            for (bf in activeBottomFilters) {
                val comp: Comparator<ModelPerformanceScore> = when (bf.metric) {
                    LeaderboardSortMetric.SPEED -> if (!bf.isAscending) compareBy { it.avgLatencyMs ?: Double.MAX_VALUE } else compareByDescending { it.avgLatencyMs ?: 0.0 }
                    LeaderboardSortMetric.CALLS -> if (!bf.isAscending) compareByDescending { it.totalRequests } else compareBy { it.totalRequests }
                    LeaderboardSortMetric.CONTEXT -> if (!bf.isAscending) compareByDescending { it.maxContext } else compareBy { it.maxContext }
                    else -> compareByDescending { it.score }
                }
                comparator = if (comparator == null) comp else comparator.then(comp)
            }
            val finalComp = if (comparator != null) comparator.then(primaryComp) else primaryComp
            activeModels.sortedWith(finalComp)
        } else {
            activeModels.sortedWith(primaryComp)
        }
    }

    val pageSize = 5
    val totalPages = maxOf(1, (allTopModels.size + pageSize - 1) / pageSize)
    val safePage = currentPage.coerceIn(1, totalPages)
    val pagedModels = remember(allTopModels, safePage) {
        allTopModels.drop((safePage - 1) * pageSize).take(pageSize)
    }

    val providerPageSize = 5
    val totalProviderPages = maxOf(1, (analyticsData.providerTraffic.size + providerPageSize - 1) / providerPageSize)
    val safeProviderPage = currentProviderPage.coerceIn(1, totalProviderPages)
    val pagedProviders = remember(analyticsData.providerTraffic, safeProviderPage) {
        analyticsData.providerTraffic.drop((safeProviderPage - 1) * providerPageSize).take(providerPageSize)
    }

    val callsPageSize = 5
    val totalCallsPages = maxOf(1, (analyticsData.recentCalls.size + callsPageSize - 1) / callsPageSize)
    val safeCallsPage = currentCallsPage.coerceIn(1, totalCallsPages)
    val pagedCalls = remember(analyticsData.recentCalls, safeCallsPage) {
        analyticsData.recentCalls.drop((safeCallsPage - 1) * callsPageSize).take(callsPageSize)
    }

    val errorsPageSize = 5
    val totalErrorsPages = maxOf(1, (analyticsData.recentErrors.size + errorsPageSize - 1) / errorsPageSize)
    val safeErrorsPage = currentErrorsPage.coerceIn(1, totalErrorsPages)
    val pagedErrors = remember(analyticsData.recentErrors, safeErrorsPage) {
        analyticsData.recentErrors.drop((safeErrorsPage - 1) * errorsPageSize).take(errorsPageSize)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .overScrollVertical()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 80.dp,
            start = 12.dp,
            end = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Navigation Header & Refresh & Live Toggle
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    text = "← Dashboard",
                    onClick = onBack,
                    modifier = Modifier.padding(end = 6.dp)
                )

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Live auto-refresh indicator pill
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isLivePolling) Color(0x2222C55E) else Color(0x1F888888))
                            .clickable {
                                isLivePolling = !isLivePolling
                                com.cramqin.freellmnative.ui.state.AppPreferences.setAnalyticsLivePolling(context, isLivePolling)
                                onShowSnackbar(if (isLivePolling) "Live auto-refresh enabled (3s)" else "Live auto-refresh paused")
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .graphicsLayer {
                                        if (isLivePolling) {
                                            scaleX = pulseScale
                                            scaleY = pulseScale
                                            alpha = pulseAlpha
                                        }
                                    }
                                    .clip(CircleShape)
                                    .background(if (isLivePolling) Color(0xFF22C55E) else Color(0xFF888888))
                            )
                            val syncTimeFormatted = remember(lastSyncTimestamp) {
                                SimpleDateFormat("hh:mm:ss.SSS a", Locale.US).format(Date(lastSyncTimestamp))
                            }
                            Text(
                                text = if (isLivePolling) "Live • $syncTimeFormatted" else "Paused",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isLivePolling) Color(0xFF22C55E) else MiuixTheme.colorScheme.onSurfaceSecondary,
                                maxLines = 1
                            )
                        }
                    }

                    // Refresh Icon button (transparent, no background)
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = { refreshData() }),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isRefreshing) {
                            InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                        } else {
                            Icon(
                                imageVector = RefreshIcon,
                                contentDescription = "Refresh Analytics",
                                modifier = Modifier.size(20.dp),
                                tint = MiuixTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Real-Time Current Runtime Model Card
        item {
            SmallTitle(text = "CURRENT RUNTIME MODEL")
            CurrentRuntimeModelCard(
                liveRuntime = liveRuntime,
                latestCall = analyticsData.recentCalls.firstOrNull(),
                nowMs = nowMs,
                pulseScale = pulseScale,
                pulseAlpha = pulseAlpha,
                isDark = isDark,
                cornerRadius = cornerRadius,
                onClick = {
                    if (liveRuntime.isRunning || (liveRuntime.currentModel.isNotEmpty() && (nowMs - liveRuntime.lastCompletedAtMs < 45_000L && (analyticsData.recentCalls.isEmpty() || analyticsData.recentCalls.firstOrNull()?.modelId != liveRuntime.currentModel)))) {
                        showLiveInspectDialog = true
                    } else if (analyticsData.recentCalls.isNotEmpty()) {
                        selectedCallIndex = 0
                    }
                }
            )
        }

        // 2. Time Range Selector
        item {
            SmallTitle(text = "TIME RANGE")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ranges.forEach { (key, label) ->
                        val isSelected = selectedRange == key
                        Button(
                            modifier = Modifier.weight(1f),
                            colors = if (isSelected) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
                            onClick = { selectedRange = key }
                        ) {
                            Text(
                                text = label,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 3. Server Offline State
        if (!analyticsData.isServerRunning && !analyticsData.isLoading) {
            item {
                SmallTitle(text = "SERVER STATUS")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = cornerRadius
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "FreeLLMAPI Backend Offline",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Live analytics and routing scores require the backend (:3001) to be running. Start the server on the Dashboard to view live telemetry.",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                        Button(
                            onClick = onBack,
                            colors = ButtonDefaults.buttonColorsPrimary()
                        ) {
                            Text("Go to Dashboard")
                        }
                    }
                }
            }
        } else if (analyticsData.isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    InfiniteProgressIndicator(modifier = Modifier.size(36.dp))
                }
            }
        } else {
            // 4. Hero KPI Metric Cards (8 cards matching Web UI 1:1)
            val summary = analyticsData.summary
            item {
                SmallTitle(text = "KEY PERFORMANCE INDICATORS")
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Row 1: Requests & Success Rate
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Requests",
                            value = "${summary.totalRequests}",
                            subtitle = if (summary.lifetimeTotalRequests > 0) "${summary.lifetimeTotalRequests} lifetime" else "Total calls",
                            valueColor = MiuixTheme.colorScheme.onSurface
                        )

                        KpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Success Rate",
                            value = "${String.format(Locale.US, "%.1f", summary.successRate)}%",
                            subtitle = "${summary.totalRequests} total calls",
                            valueColor = if (summary.successRate >= 90.0) Color(0xFF22C55E) else if (summary.successRate >= 70.0) Color(0xFFF59E0B) else Color(0xFFEF4444)
                        )
                    }

                    // Row 2: Input Tokens & Output Tokens
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Input Tokens",
                            value = formatTokens(summary.totalInputTokens),
                            subtitle = "Prompt tokens",
                            valueColor = Color(0xFF3B82F6)
                        )

                        KpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Output Tokens",
                            value = formatTokens(summary.totalOutputTokens),
                            subtitle = "Completion tokens",
                            valueColor = Color(0xFFA855F7)
                        )
                    }

                    // Row 3: Avg Latency & P95 Latency
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Avg Latency",
                            value = "${summary.avgLatencyMs.toInt()} ms",
                            subtitle = "Response speed",
                            valueColor = Color(0xFF06B6D4)
                        )

                        KpiCard(
                            modifier = Modifier.weight(1f),
                            title = "P95 Latency",
                            value = summary.p95LatencyMs?.let { "${it.toInt()} ms" } ?: "—",
                            subtitle = "95th percentile",
                            valueColor = Color(0xFFEC4899)
                        )
                    }

                    // Row 4: Avg TTFT & Projected Est. Savings
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Avg TTFT",
                            value = summary.avgTtfbMs?.let { "${it.toInt()} ms" } ?: "—",
                            subtitle = "Time to first token",
                            valueColor = Color(0xFFF97316)
                        )

                        KpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Est. Savings",
                            value = "\$${String.format(Locale.US, "%.2f", summary.projectedSavings30d)}",
                            subtitle = "30-day projection",
                            valueColor = Color(0xFF10B981)
                        )
                    }

                    // Optional Row 5: Cache Hit Rate
                    if (analyticsData.cache.totalHits > 0 || analyticsData.cache.hitRate > 0.0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KpiCard(
                                modifier = Modifier.weight(1f),
                                title = "Cache Hit Rate",
                                value = "${(analyticsData.cache.hitRate * 100).toInt()}%",
                                subtitle = "Saved ${formatTokens(analyticsData.cache.savedTokens)} tokens",
                                valueColor = Color(0xFF8B5CF6)
                            )
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // 5. Requests Over Time (Timeline Chart)
            if (analyticsData.timeline.isNotEmpty()) {
                item {
                    SmallTitle(text = "REQUESTS OVER TIME")
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = cornerRadius
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            analyticsData.timeline.forEach { entry ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = entry.timestamp,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${entry.requests} calls (✓ ${entry.successCount}  ✗ ${entry.failureCount})",
                                            fontSize = 11.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                                        )
                                    }

                                    val successPct = if (entry.requests > 0) entry.successCount.toDouble() / entry.requests else 0.0
                                    MetricBar(
                                        value = successPct,
                                        color = if (successPct >= 0.9) Color(0xFF22C55E) else Color(0xFFEF4444),
                                        isDark = isDark
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "In: ${formatTokens(entry.inputTokens)} • Out: ${formatTokens(entry.outputTokens)}",
                                            fontSize = 10.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                                        )
                                        Text(
                                            text = "${String.format(Locale.US, "%.1f", successPct * 100)}% success",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (successPct >= 0.9) Color(0xFF22C55E) else Color(0xFFEF4444)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Best Performing Models Leaderboard (Any model with >= 1 call)
            item {
                SmallTitle(text = "MODEL LEADERBOARD")

                // Two-way Model Leaderboard Filter
                val topMetrics = listOf(
                    LeaderboardSortMetric.SCORE,
                    LeaderboardSortMetric.SMART,
                    LeaderboardSortMetric.RELIABLE
                )
                val bottomMetrics = listOf(
                    LeaderboardSortMetric.SPEED,
                    LeaderboardSortMetric.CALLS,
                    LeaderboardSortMetric.CONTEXT
                )
                // 1. Top Filter Row: Score, Smart, Reliable (coincides with bottom filters)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    topMetrics.forEach { metric ->
                        val isSelected = sortMetric == metric
                        val arrow = if (isSelected) (if (sortAscending) " ↑" else " ↓") else ""
                        Button(
                            modifier = Modifier.weight(1f),
                            colors = if (isSelected) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
                            onClick = {
                                if (isSelected) {
                                    sortAscending = !sortAscending
                                } else {
                                    sortMetric = metric
                                    sortAscending = metric.defaultAsc
                                }
                                currentPage = 1
                            }
                        ) {
                            Text(
                                text = "${metric.icon} ${metric.label}$arrow",
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                // 2. Bottom Filter Row: Speed, Calls, Context (coexisting multi-select with ↑ and ↓) + Clear button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    bottomMetrics.forEach { metric ->
                        val activeFilter = activeBottomFilters.find { it.metric == metric }
                        val isSelected = activeFilter != null
                        val arrow = if (activeFilter != null) (if (activeFilter.isAscending) " ↑" else " ↓") else ""
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelected) MiuixTheme.colorScheme.primary
                                    else if (isDark) Color(0xFF262626) else Color(0xFFE5E7EB)
                                )
                                .clickable {
                                    activeBottomFilters = if (activeFilter == null) {
                                        activeBottomFilters + BottomFilterState(metric, isAscending = false)
                                    } else if (!activeFilter.isAscending) {
                                        activeBottomFilters.map { if (it.metric == metric) it.copy(isAscending = true) else it }
                                    } else {
                                        activeBottomFilters.filterNot { it.metric == metric }
                                    }
                                    currentPage = 1
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${metric.icon} ${metric.label}$arrow",
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else MiuixTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }

                    if (activeBottomFilters.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDark) Color(0xFF333333) else Color(0xFFD1D5DB))
                                .clickable {
                                    activeBottomFilters = emptyList()
                                    currentPage = 1
                                }
                                .padding(horizontal = 9.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "✕ Clear",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (allTopModels.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = cornerRadius
                    ) {
                        Text(
                            text = "No models with recorded routing calls in this time window. As requests pass through FreeLLMAPI, active models will populate the leaderboard.",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(pagedModels, key = { _, model -> "${model.platform}/${model.modelId}" }) { index, model ->
                    val rank = (safePage - 1) * pageSize + index + 1
                    val globalIndex = (safePage - 1) * pageSize + index
                    ModelLeaderboardCard(
                        rank = rank,
                        model = model,
                        isDark = isDark,
                        cornerRadius = cornerRadius,
                        onClick = { selectedModelIndex = globalIndex }
                    )
                }

                // Standalone Pagination Controls Card
                if (allTopModels.size > pageSize) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = cornerRadius
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    enabled = currentPage > 1,
                                    onClick = { if (currentPage > 1) currentPage-- }
                                ) {
                                    Text("◀ Prev", fontSize = 12.sp)
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Page $currentPage of $totalPages",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    val startNum = (currentPage - 1) * pageSize + 1
                                    val endNum = minOf(currentPage * pageSize, allTopModels.size)
                                    Text(
                                        text = "Models #$startNum – #$endNum of ${allTopModels.size}",
                                        fontSize = 10.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                                    )
                                }

                                Button(
                                    enabled = currentPage < totalPages,
                                    onClick = { if (currentPage < totalPages) currentPage++ }
                                ) {
                                    Text("Next ▶", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // 5b. Recent Request Calls (Paginated, 5 per page)
            item {
                SmallTitle(text = "RECENT REQUEST CALLS")
            }
            if (analyticsData.recentCalls.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = cornerRadius
                    ) {
                        Text(
                            text = "No request calls recorded in this time window. As requests pass through FreeLLMAPI, recent calls will appear here.",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(pagedCalls, key = { index, call -> "call_${call.id}_$index" }) { index, call ->
                    val globalIndex = (safeCallsPage - 1) * callsPageSize + index
                    RecentCallCard(
                        call = call,
                        isDark = isDark,
                        cornerRadius = cornerRadius,
                        onClick = { selectedCallIndex = globalIndex }
                    )
                }

                if (analyticsData.recentCalls.size > callsPageSize) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = cornerRadius
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    enabled = safeCallsPage > 1,
                                    onClick = { if (currentCallsPage > 1) currentCallsPage-- }
                                ) {
                                    Text("◀ Prev", fontSize = 12.sp)
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Page $safeCallsPage of $totalCallsPages",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    val startNum = (safeCallsPage - 1) * callsPageSize + 1
                                    val endNum = minOf(safeCallsPage * callsPageSize, analyticsData.recentCalls.size)
                                    Text(
                                        text = "Calls #$startNum – #$endNum of ${analyticsData.recentCalls.size}",
                                        fontSize = 10.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                                    )
                                }

                                Button(
                                    enabled = safeCallsPage < totalCallsPages,
                                    onClick = { if (currentCallsPage < totalCallsPages) currentCallsPage++ }
                                ) {
                                    Text("Next ▶", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // 5c. Recent Gateway Errors (Paginated, 5 per page)
            item {
                SmallTitle(text = "RECENT GATEWAY ERRORS")
            }
            if (analyticsData.recentErrors.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = cornerRadius
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("🛡️", fontSize = 20.sp)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Zero Gateway Errors",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF10B981)
                                )
                                Text(
                                    text = "All upstream model providers and relays operating without error in this time window.",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                                )
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(pagedErrors, key = { index, err -> "err_${err.id}_$index" }) { _, err ->
                    RecentErrorCard(
                        error = err,
                        isDark = isDark,
                        cornerRadius = cornerRadius
                    )
                }

                if (analyticsData.recentErrors.size > errorsPageSize) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = cornerRadius
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    enabled = safeErrorsPage > 1,
                                    onClick = { if (currentErrorsPage > 1) currentErrorsPage-- }
                                ) {
                                    Text("◀ Prev", fontSize = 12.sp)
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Page $safeErrorsPage of $totalErrorsPages",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    val startNum = (safeErrorsPage - 1) * errorsPageSize + 1
                                    val endNum = minOf(safeErrorsPage * errorsPageSize, analyticsData.recentErrors.size)
                                    Text(
                                        text = "Errors #$startNum – #$endNum of ${analyticsData.recentErrors.size}",
                                        fontSize = 10.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                                    )
                                }

                                Button(
                                    enabled = safeErrorsPage < totalErrorsPages,
                                    onClick = { if (currentErrorsPage < totalErrorsPages) currentErrorsPage++ }
                                ) {
                                    Text("Next ▶", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // 6. Gateway Error Distribution
            if (analyticsData.errorCategories.isNotEmpty()) {
                item {
                    SmallTitle(text = "GATEWAY HEALTH & ERROR DISTRIBUTION")
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = cornerRadius
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val totalErrors = analyticsData.errorCategories.sumOf { it.count }
                            analyticsData.errorCategories.forEach { err ->
                                val pct = if (totalErrors > 0) (err.count.toDouble() / totalErrors) else 0.0
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = err.category,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${err.count} (${(pct * 100).toInt()}%)",
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                                        )
                                    }
                                    val errColor = when {
                                        err.category.contains("429") -> Color(0xFFF59E0B)
                                        err.category.contains("500") -> Color(0xFFEF4444)
                                        err.category.contains("Timeout") -> Color(0xFF3B82F6)
                                        else -> Color(0xFF8B5CF6)
                                    }
                                    MetricBar(
                                        value = pct,
                                        color = errColor,
                                        isDark = isDark
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. Traffic by Provider (Paginated, 5 per page - Individual Cards)
            if (analyticsData.providerTraffic.isNotEmpty()) {
                item {
                    SmallTitle(text = "TRAFFIC BY PROVIDER")
                }

                itemsIndexed(pagedProviders, key = { _, p -> p.platform }) { _, p ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = cornerRadius
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = p.platform.replaceFirstChar { it.uppercase() },
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isDark) Color(0xFF1E2024) else Color(0xFFF3F4F6))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "${p.requests} calls • ${String.format(Locale.US, "%.1f", p.percentage)}%",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFF6366F1)
                                    )
                                }
                            }
                            MetricBar(
                                value = p.percentage / 100.0,
                                color = Color(0xFF6366F1),
                                isDark = isDark
                            )
                        }
                    }
                }

                if (analyticsData.providerTraffic.size > providerPageSize) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = cornerRadius
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    enabled = safeProviderPage > 1,
                                    onClick = { if (currentProviderPage > 1) currentProviderPage-- }
                                ) {
                                    Text("◀ Prev", fontSize = 12.sp)
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Page $safeProviderPage of $totalProviderPages",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    val startNum = (safeProviderPage - 1) * providerPageSize + 1
                                    val endNum = minOf(safeProviderPage * providerPageSize, analyticsData.providerTraffic.size)
                                    Text(
                                        text = "Providers #$startNum – #$endNum of ${analyticsData.providerTraffic.size}",
                                        fontSize = 10.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                                    )
                                }

                                Button(
                                    enabled = safeProviderPage < totalProviderPages,
                                    onClick = { if (currentProviderPage < totalProviderPages) currentProviderPage++ }
                                ) {
                                    Text("Next ▶", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // 8. Cache Efficiency
            if (analyticsData.cache.enabled) {
                item {
                    SmallTitle(text = "RESPONSE CACHE HEALTH")
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = cornerRadius
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "In-Memory Cache",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Saved ${analyticsData.cache.totalHits} calls • ${formatTokens(analyticsData.cache.savedTokens)} tokens",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                                )
                            }
                            Text(
                                text = "${(analyticsData.cache.hitRate * 100).toInt()}% Hit Rate",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF22C55E)
                            )
                        }
                    }
                }
            }

            // 9. Quick Actions & Deep Diagnostics Link
            item {
                SmallTitle(text = "DESKTOP WEB UI DIAGNOSTICS")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = cornerRadius
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                openInBrowser(context, "http://localhost:5173/analytics", onShowSnackbar)
                            }
                        ) {
                            Text("🌐 Open Web Analytics (:5173/analytics)")
                        }

                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                openInBrowser(context, "http://localhost:5173/models/chat", onShowSnackbar)
                            }
                        ) {
                            Text("📋 View All Models in Web UI (:5173/models/chat)")
                        }
                    }
                }
            }
        }
    }

    // Interactive Model Detail Dialog Modal
    selectedModelIndex?.let { index ->
        val model = allTopModels.getOrNull(index)
        if (model != null) {
            val hasPrev = index > 0
            val hasNext = index < allTopModels.size - 1

            OverlayDialog(
                show = true,
                title = model.displayName,
                summary = "${model.platform.uppercase()} • ${model.modelId}",
                onDismissRequest = { selectedModelIndex = null }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Bandit Score Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Composite Multi-Armed Bandit Score",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                        Text(
                            text = String.format(Locale.US, "%.3f", model.score),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF6366F1)
                        )
                    }

                HorizontalDivider()

                // 3 Axis Details
                MetricDetailRow(
                    icon = "🟢",
                    name = "Reliability Score",
                    percent = (model.reliability * 100).toInt(),
                    desc = "Success rate vs errors (429/500/timeout)",
                    color = Color(0xFF22C55E),
                    isDark = isDark
                )

                MetricDetailRow(
                    icon = "⚡",
                    name = "Speed Rating",
                    percent = (model.speed * 100).toInt(),
                    desc = "Response latency & generation speed",
                    color = Color(0xFF3B82F6),
                    isDark = isDark
                )

                MetricDetailRow(
                    icon = "🧠",
                    name = "Intelligence Rating",
                    percent = (model.intelligence * 100).toInt(),
                    desc = "Reasoning capability & complexity handling",
                    color = Color(0xFFA855F7),
                    isDark = isDark
                )

                HorizontalDivider()

                // Routing Stats & Telemetry
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Routing Calls:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                    Text(text = "${model.totalRequests} calls", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Observed Success Rate:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                    Text(
                        text = model.successRatePercent?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "${(model.reliability * 100).toInt()}% (Bayesian)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if ((model.successRatePercent ?: (model.reliability * 100)) >= 85.0) Color(0xFF22C55E) else Color(0xFFF59E0B)
                    )
                }

                if (model.avgLatencyMs != null && model.avgLatencyMs > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Average Latency:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(
                            text = "${model.avgLatencyMs.toInt()} ms",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }

                if (model.maxContext > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Max Context Window:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(
                            text = "${formatContext(model.maxContext)} (${model.maxContext} tokens)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF3B82F6)
                        )
                    }
                }

                if (model.inputTokens > 0 || model.outputTokens > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Token Volume:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(
                            text = "${formatTokens(model.inputTokens)} in / ${formatTokens(model.outputTokens)} out",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }

                if (model.pinnedRequests > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Pinned Direct Calls:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(
                            text = "${model.pinnedRequests} calls (${(model.pinnedRequests * 100 / maxOf(1, model.totalRequests))}% direct)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }

                if (model.estimatedCost > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Estimated Cost Saved:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(
                            text = "\$${String.format(Locale.US, "%.4f", model.estimatedCost)}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF22C55E)
                        )
                    }
                }

                if (model.headroom != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Quota Headroom:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(
                            text = "${(model.headroom * 100).toInt()}% capacity remaining",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (model.headroom > 0.5) Color(0xFF22C55E) else Color(0xFFF59E0B)
                        )
                    }
                }

                if (model.rateLimit != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Rate Limit Health:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(
                            text = if (model.rateLimit >= 0.99) "100% Healthy (No 429 backoff)" else "${(model.rateLimit * 100).toInt()}% (Throttling)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (model.rateLimit >= 0.99) Color(0xFF22C55E) else Color(0xFFEF4444)
                        )
                    }
                }

                if (!model.endpoint.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Serving Endpoint:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(
                            text = model.endpoint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Fallback Pool Status:", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                    Text(
                        text = if (model.isEnabled) "Active in Fallback Pool" else "Disabled",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (model.isEnabled) Color(0xFF22C55E) else Color(0xFFEF4444)
                    )
                }

                // Copy Model ID Button
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Model ID", model.modelId))
                        onShowSnackbar("Copied: ${model.modelId}")
                    }
                ) {
                    Text("📋 Copy Model ID")
                }

                // Interactive In-Modal Model Navigation (Previous / Next) at the bottom
                if (allTopModels.size > 1) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            enabled = hasPrev,
                            onClick = {
                                if (hasPrev) {
                                    selectedModelIndex = index - 1
                                }
                            }
                        ) {
                            Text("◀ Prev", fontSize = 12.sp)
                        }

                        Text(
                            text = "#${index + 1} of ${allTopModels.size}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )

                        Button(
                            enabled = hasNext,
                            onClick = {
                                if (hasNext) {
                                    selectedModelIndex = index + 1
                                }
                            }
                        ) {
                            Text("Next ▶", fontSize = 12.sp)
                        }
                    }
                }

                Button(
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    onClick = { selectedModelIndex = null }
                ) {
                    Text("Close")
                }
            }
        }
    }
}

    // Interactive Live Request In-Flight Inspection Dialog Modal
    if (showLiveInspectDialog) {
        val isHopping = liveRuntime.isRunning && liveRuntime.status == "HOPPING"
        val isInProgress = liveRuntime.isRunning && !isHopping
        val elapsedSec = if (liveRuntime.startedAtMs > 0L) maxOf(0L, (nowMs - liveRuntime.startedAtMs) / 1000L) else 0L

        OverlayDialog(
            show = true,
            title = if (liveRuntime.isRunning) "Live In-Flight Request" else "Recent Live Runtime",
            summary = "${liveRuntime.currentPlatform.uppercase()} • ${liveRuntime.currentModel}",
            onDismissRequest = { showLiveInspectDialog = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Status badge & Request ID
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statusText = when {
                        isHopping -> "🔀 HOPPING (Attempt ${liveRuntime.attempt}) • ${elapsedSec}s"
                        isInProgress -> "⏳ IN PROGRESS • ${elapsedSec}s"
                        liveRuntime.status == "COMPLETED" -> "✅ 200 OK (${liveRuntime.latencyMs ?: 0} ms)"
                        else -> liveRuntime.status
                    }
                    val statusColor = when {
                        isHopping -> Color(0xFFF59E0B)
                        isInProgress -> Color(0xFF06B6D4)
                        else -> Color(0xFF10B981)
                    }
                    Text(
                        text = statusText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                    Text(
                        text = "ID: #${liveRuntime.requestId ?: "live"}",
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                }

                // If routed from another model
                if (!liveRuntime.requestedModel.isNullOrBlank() && liveRuntime.requestedModel != liveRuntime.currentModel) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x1FF59E0B))
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "🔀 Requested Model: ${liveRuntime.requestedModel}\nFailover routed to: ${liveRuntime.currentModel}",
                            fontSize = 11.sp,
                            color = Color(0xFFF59E0B)
                        )
                    }
                }

                // Full Hop Ladder details
                if (liveRuntime.hops.isNotEmpty()) {
                    Text(
                        text = "HOP LADDER & ATTEMPT TRACE (${liveRuntime.hops.size})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDark) Color(0xFF1E2126) else Color(0xFFF3F4F6))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        liveRuntime.hops.forEach { hop ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val (badgeBg, badgeTextColor, badgeText) = when (hop.outcome) {
                                            "in_progress" -> Triple(Color(0x3306B6D4), Color(0xFF06B6D4), "⏳ Attempt ${hop.attempt}")
                                            "failed" -> Triple(Color(0x33EF4444), Color(0xFFEF4444), "❌ Attempt ${hop.attempt}")
                                            else -> Triple(Color(0x3310B981), Color(0xFF10B981), "✅ Attempt ${hop.attempt}")
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(badgeBg)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = badgeText,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = badgeTextColor
                                            )
                                        }
                                        Text(
                                            text = "${hop.model} (${hop.platform.uppercase()})",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (!hop.error.isNullOrBlank()) {
                                        Text(
                                            text = "Reason: ${hop.error}",
                                            fontSize = 10.sp,
                                            color = Color(0xFFEF4444),
                                            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                                        )
                                    }
                                }
                                if (hop.durationMs != null) {
                                    Text(
                                        text = "${hop.durationMs} ms",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF10B981)
                                    )
                                } else if (hop.outcome == "in_progress") {
                                    Text(
                                        text = "connecting...",
                                        fontSize = 10.sp,
                                        color = Color(0xFF06B6D4)
                                    )
                                }
                            }
                        }
                    }
                }

                if (liveRuntime.isRunning) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDark) Color(0xFF172033) else Color(0xFFEFF6FF))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "ℹ️ This request is actively streaming from upstream. Full token counts and HTTP headers will be saved to analytics history once completed.",
                            fontSize = 11.sp,
                            color = if (isDark) Color(0xFF93C5FD) else Color(0xFF1E40AF)
                        )
                    }
                }

                Button(
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    onClick = { showLiveInspectDialog = false }
                ) {
                    Text("Close")
                }
            }
        }
    }

    // Interactive Recent Call Detail Dialog Modal
    selectedCallIndex?.let { index ->
        val call = analyticsData.recentCalls.getOrNull(index)
        if (call != null) {
            val hasPrev = index > 0
            val hasNext = index < analyticsData.recentCalls.size - 1

            val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            var fullDetail by remember(call.id) { mutableStateOf<FullRequestDetail?>(null) }
            var isLoadingDetail by remember(call.id) { mutableStateOf(true) }

            LaunchedEffect(call.id) {
                isLoadingDetail = true
                fullDetail = AnalyticsRepository.fetchRequestDetail(call.id, context)
                isLoadingDetail = false
            }

            OverlayDialog(
                show = true,
                title = "Request #${call.id}",
                summary = "${call.platform.uppercase()} • ${call.modelId}",
                onDismissRequest = { selectedCallIndex = null }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Status", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(
                            text = call.status.uppercase(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (call.status == "success") Color(0xFF10B981) else Color(0xFFEF4444)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Time (Local)", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(text = formatDisplayTimestamp(call.createdAt), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Latency / TTFB", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        val ttfbText = fullDetail?.ttfbMs?.let { "${it}ms TTFB" } ?: if (isLoadingDetail) "…" else "—"
                        Text(text = "${call.latencyMs} ms ($ttfbText)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Input / Output Tokens", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(text = "${formatTokens(call.inputTokens)} ↑ / ${formatTokens(call.outputTokens)} ↓", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (!call.requestedModel.isNullOrBlank() && call.requestedModel != call.modelId) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Requested Model", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                            Text(text = call.requestedModel, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (!call.clientIp.isNullOrBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Client IP", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                            Text(text = call.clientIp, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (!call.keyLabel.isNullOrBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Key Label", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                            Text(text = call.keyLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    // Failover Ladder Trace matching Web UI
                    val attempts = fullDetail?.attempts ?: emptyList()
                    if (attempts.isNotEmpty()) {
                        HorizontalDivider()
                        Text(
                            text = "🔀 Failover Ladder (${attempts.size} ${if (attempts.size == 1) "attempt" else "attempts"}):",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            attempts.forEach { a ->
                                val isHopOk = a.outcome == "ok" || a.outcome == "committed"
                                val hopOutcomeColor = if (isHopOk) Color(0xFF10B981) else Color(0xFFEF4444)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isDark) Color(0xFF262A30) else Color(0xFFF1F3F5))
                                        .padding(8.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "#${a.ordinal + 1} · ${a.platform.uppercase()} · ${a.modelId}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = a.outcome.uppercase(),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = hopOutcomeColor
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            val keyInfo = a.keyLabel?.let { "Key: $it" } ?: "Key #${a.keyOrdinal}"
                                            Text(text = keyInfo, fontSize = 10.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                                            Text(text = "+${a.startOffsetMs}ms · ${a.durationMs}ms", fontSize = 10.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                                        }
                                        if (!a.errorSummary.isNullOrBlank()) {
                                            Text(
                                                text = a.errorSummary,
                                                fontSize = 10.sp,
                                                color = Color(0xFFEF4444)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else if (call.attemptCount > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Failover Hops", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                            Text(text = "${call.attemptCount} hops", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (!call.error.isNullOrBlank()) {
                        HorizontalDivider()
                        Text(text = "Error Message:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFEF4444))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDark) Color(0x2EEF4444) else Color(0x1FEF4444))
                                .padding(8.dp)
                        ) {
                            Text(
                                text = call.error,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFEF4444)
                            )
                        }
                    }

                    // Next & Previous Pagination Controls (matching Leaderboard)
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            enabled = hasPrev,
                            onClick = {
                                if (hasPrev) {
                                    selectedCallIndex = index - 1
                                }
                            }
                        ) {
                            Text("◀ Prev", fontSize = 12.sp)
                        }

                        Text(
                            text = "#${index + 1} of ${analyticsData.recentCalls.size}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )

                        Button(
                            enabled = hasNext,
                            onClick = {
                                if (hasNext) {
                                    selectedCallIndex = index + 1
                                }
                            }
                        ) {
                            Text("Next ▶", fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val clip = ClipData.newPlainText(
                                "Request Details",
                                "ID: ${call.id}\nModel: ${call.modelId}\nPlatform: ${call.platform}\nTime: ${formatDisplayTimestamp(call.createdAt)}\nStatus: ${call.status}\nLatency: ${call.latencyMs}ms\nError: ${call.error ?: "none"}"
                            )
                            clipboardManager?.setPrimaryClip(clip)
                            onShowSnackbar("Copied request details to clipboard")
                        }
                    ) {
                        Text("📋 Copy Call Details")
                    }

                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        onClick = { selectedCallIndex = null }
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricDetailRow(
    icon: String,
    name: String,
    percent: Int,
    desc: String,
    color: Color,
    isDark: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$icon $name",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = "$percent%",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
        MetricBar(
            value = percent / 100.0,
            color = color,
            isDark = isDark
        )
        Text(
            text = desc,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceSecondary
        )
    }
}

@Composable
private fun KpiCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    subtitle: String,
    valueColor: Color
) {
    val cornerRadius = LocalCardCornerRadius.current
    Card(
        modifier = modifier,
        cornerRadius = cornerRadius
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurfaceSecondary
            )
            Text(
                text = value,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ModelLeaderboardCard(
    rank: Int,
    model: ModelPerformanceScore,
    isDark: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = cornerRadius
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header Row: Rank + Title/Platform + Bandit Composite Score
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val rankBg = when (rank) {
                        1 -> Color(0xFFF59E0B) // Gold
                        2 -> Color(0xFF94A3B8) // Silver
                        3 -> Color(0xFFB45309) // Bronze
                        else -> if (isDark) Color(0xFF333333) else Color(0xFFE5E7EB)
                    }
                    val rankColor = if (rank <= 3) Color.White else MiuixTheme.colorScheme.onSurface

                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(rankBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "#$rank",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = rankColor
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = model.displayName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = "${model.platform.uppercase()} • ${model.modelId}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary,
                            maxLines = 1
                        )
                    }
                }

                // Bandit Composite Score Badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x1A6366F1))
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "Score: ${String.format(Locale.US, "%.3f", model.score)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF6366F1)
                    )
                }
            }

            // Dedicated Spacious Telemetry Pill Strip (Calls, Latency, Success Rate, Context)
            val stripBg = if (isDark) Color(0xFF1E2024) else Color(0xFFF3F4F6)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(stripBg)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Calls
                Text(
                    text = "📞 ${formatCalls(model.totalRequests)}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    color = MiuixTheme.colorScheme.onSurface
                )

                // Latency
                val latencyMs = model.avgLatencyMs
                if (latencyMs != null && latencyMs > 0) {
                    Text(
                        text = "⚡ ${formatLatency(latencyMs)}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = when {
                            latencyMs < 1000.0 -> Color(0xFF22C55E)
                            latencyMs < 2500.0 -> Color(0xFFF59E0B)
                            else -> Color(0xFF3B82F6)
                        }
                    )
                }

                // Observed Success Rate (Prominently exposed outside on the card)
                val successPct = model.successRatePercent ?: (model.reliability * 100.0)
                Text(
                    text = "✓ ${String.format(Locale.US, "%.1f", successPct)}%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = if (successPct >= 90.0) Color(0xFF22C55E) else if (successPct >= 75.0) Color(0xFFF59E0B) else Color(0xFFEF4444)
                )

                // Context Window
                Text(
                    text = if (model.maxContext > 0) "📏 ${formatContext(model.maxContext)}" else "📏 — ctx",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    color = if (model.maxContext > 0) Color(0xFF3B82F6) else MiuixTheme.colorScheme.onSurfaceSecondary
                )
            }

            // 3 Progress Bars: Reliability, Speed, Intelligence
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MetricBarRow(
                    label = "🟢 Reliability",
                    value = model.reliability,
                    color = Color(0xFF22C55E),
                    isDark = isDark
                )
                MetricBarRow(
                    label = "⚡ Speed",
                    value = model.speed,
                    color = Color(0xFF3B82F6),
                    isDark = isDark
                )
                MetricBarRow(
                    label = "🧠 Intelligence",
                    value = model.intelligence,
                    color = Color(0xFFA855F7),
                    isDark = isDark
                )
            }
        }
    }
}

private fun formatCalls(calls: Int): String {
    return when {
        calls >= 1_000_000 -> String.format(Locale.US, "%.1fM", calls / 1_000_000.0)
        calls >= 1_000 -> String.format(Locale.US, "%.1fK", calls / 1_000.0)
        else -> "$calls"
    }
}

private fun formatLatency(ms: Double): String {
    return if (ms >= 1000.0) {
        String.format(Locale.US, "%.2fs", ms / 1000.0)
    } else {
        "${ms.toInt()}ms"
    }
}

@Composable
private fun MetricBarRow(
    label: String,
    value: Double,
    color: Color,
    isDark: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            modifier = Modifier.width(90.dp)
        )
        Box(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
            MetricBar(value = value, color = color, isDark = isDark)
        }
        Text(
            text = "${(value * 100).toInt()}%",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            color = MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun MetricBar(
    value: Double,
    color: Color,
    isDark: Boolean
) {
    val trackBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(trackBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction = value.toFloat().coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
    }
}

private fun formatTokens(tokens: Long): String {
    return when {
        tokens >= 1_000_000 -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
        tokens >= 1_000 -> String.format(Locale.US, "%.1fK", tokens / 1_000.0)
        else -> tokens.toString()
    }
}

private fun formatExactOrCompactTokens(tokens: Long): String {
    return if (tokens >= 100_000L) {
        if (tokens >= 1_000_000L) String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
        else String.format(Locale.US, "%.1fK", tokens / 1_000.0)
    } else {
        java.text.NumberFormat.getInstance(Locale.US).format(tokens)
    }
}

private fun formatContext(tokens: Int): String {
    return when {
        tokens <= 0 -> ""
        tokens >= 1_000_000 -> {
            val m = tokens / 1_000_000.0
            if (m == m.toInt().toDouble()) "${m.toInt()}M" else String.format(Locale.US, "%.1fM", m)
        }
        tokens >= 1_000 -> {
            val k = if (tokens % 1024 == 0) tokens / 1024 else (tokens + 500) / 1000
            "${k}k"
        }
        else -> tokens.toString()
    }
}

private fun openInBrowser(context: Context, url: String, onShowSnackbar: (String) -> Unit) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        onShowSnackbar("Could not open browser: ${e.message}")
    }
}

private fun formatDisplayTimestamp(raw: String): String {
    if (raw.isBlank()) return ""
    return try {
        val clean = raw.trim().replace('T', ' ').removeSuffix("Z")
        val utcFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val date = utcFormat.parse(clean.take(19)) ?: return clean
        val localFormat = SimpleDateFormat("MMM dd, hh:mm:ss a", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        localFormat.format(date)
    } catch (_: Exception) {
        raw.replace('T', ' ').removeSuffix("Z").take(19)
    }
}

private fun getCallEpochMs(raw: String): Long {
    if (raw.isBlank()) return 0L
    return try {
        val clean = raw.trim().replace('T', ' ').removeSuffix("Z")
        val utcFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        utcFormat.parse(clean.take(19))?.time ?: 0L
    } catch (_: Exception) {
        0L
    }
}

private fun formatElapsedFriendly(seconds: Long): String {
    return when {
        seconds < 60 -> "${seconds}s ago"
        seconds < 3600 -> "${seconds / 60}m ago"
        seconds < 86400 -> "${seconds / 3600}h ago"
        else -> "${seconds / 86400}d ago"
    }
}

@Composable
private fun CurrentRuntimeModelCard(
    liveRuntime: LiveRuntimeState,
    latestCall: RecentCall?,
    nowMs: Long,
    pulseScale: Float,
    pulseAlpha: Float,
    isDark: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val isLiveRunning = liveRuntime.isRunning && liveRuntime.currentModel.isNotEmpty()
    val isLiveJustCompleted = !liveRuntime.isRunning && liveRuntime.lastCompletedAtMs > 0L && (nowMs - liveRuntime.lastCompletedAtMs) < 45_000L && liveRuntime.currentModel.isNotEmpty()
    val hasActiveLive = isLiveRunning || isLiveJustCompleted

    if (!hasActiveLive && latestCall == null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = cornerRadius
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color(0xFF6B7280) else Color(0xFF9CA3AF))
                    )
                    Text(
                        text = "IDLE • NO REQUESTS YET",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                }
                Text(
                    text = "FreeLLMAPI is waiting for client requests. Send a prompt to see runtime activity.",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                )
            }
        }
        return
    }

    val isHopping = isLiveRunning && liveRuntime.status == "HOPPING"
    val isInProgress = isLiveRunning && !isHopping

    val callEpochMs = remember(latestCall?.createdAt) {
        latestCall?.let { getCallEpochMs(it.createdAt) } ?: 0L
    }
    val elapsedSec = if (isLiveRunning) {
        if (liveRuntime.startedAtMs > 0L) maxOf(0L, (nowMs - liveRuntime.startedAtMs) / 1000L) else 0L
    } else if (isLiveJustCompleted) {
        maxOf(0L, (nowMs - liveRuntime.lastCompletedAtMs) / 1000L)
    } else if (callEpochMs > 0L) {
        maxOf(0L, (nowMs - callEpochMs) / 1000L)
    } else {
        Long.MAX_VALUE
    }

    val isStopped = !isLiveRunning && isLiveJustCompleted && liveRuntime.status == "STOPPED"
    val isFailed = !isLiveRunning && isLiveJustCompleted && (liveRuntime.status == "FAILED" || liveRuntime.status == "TIMEOUT")
    val isRecent = isLiveRunning || (isLiveJustCompleted && !isStopped && !isFailed) || elapsedSec <= 45

    val statusBg = when {
        isHopping -> if (isDark) Color(0x33F59E0B) else Color(0x22F59E0B)
        isInProgress -> if (isDark) Color(0x3306B6D4) else Color(0x2206B6D4)
        isStopped -> if (isDark) Color(0x33F59E0B) else Color(0x22F59E0B)
        isFailed -> if (isDark) Color(0x33EF4444) else Color(0x22EF4444)
        isRecent -> if (isDark) Color(0x3310B981) else Color(0x2210B981)
        else -> if (isDark) Color(0x266B7280) else Color(0x1F9CA3AF)
    }

    val statusDotColor = when {
        isHopping -> Color(0xFFF59E0B)
        isInProgress -> Color(0xFF06B6D4)
        isStopped -> Color(0xFFF59E0B)
        isFailed -> Color(0xFFEF4444)
        isRecent -> Color(0xFF10B981)
        else -> if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    }

    val statusLabel = when {
        isHopping -> "🔀 HOPPING (Attempt ${liveRuntime.attempt}) • ${elapsedSec}s"
        isInProgress -> "⏳ IN PROGRESS • ${elapsedSec}s"
        isStopped -> "⏹️ STOPPED • ${elapsedSec}s AGO"
        isFailed -> "❌ FAILED • ${elapsedSec}s AGO"
        isRecent -> "ACTIVE RUNTIME • ${elapsedSec}s AGO"
        else -> "LAST ACCESSED • ${formatElapsedFriendly(elapsedSec)}"
    }

    val displayModel = if (hasActiveLive) liveRuntime.currentModel else latestCall!!.modelId
    val displayPlatform = if (hasActiveLive) liveRuntime.currentPlatform else latestCall!!.platform
    val displayRequestedModel = if (hasActiveLive) liveRuntime.requestedModel else latestCall?.requestedModel

    val isSuccess = if (isLiveRunning) false else (latestCall?.status == "success" || liveRuntime.status == "COMPLETED")
    val isError = !isLiveRunning && (latestCall?.status == "error")

    val hopsToDisplay = if (hasActiveLive) liveRuntime.hops else emptyList()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = cornerRadius
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Row: Status badge & Request Type / ID
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(statusBg)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .graphicsLayer {
                                    if (isLiveRunning || isRecent) {
                                        scaleX = pulseScale
                                        scaleY = pulseScale
                                        alpha = pulseAlpha
                                    }
                                }
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = statusLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusDotColor
                        )
                    }
                }

                val reqLabel = if (isLiveRunning) {
                    "STREAMING • #${liveRuntime.requestId ?: "live"}"
                } else if (latestCall != null) {
                    "${latestCall.requestType.uppercase()} • #${latestCall.id}"
                } else {
                    "REQUEST • #${liveRuntime.requestId ?: "live"}"
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isLiveRunning) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isDark) Color(0x33F59E0B) else Color(0x22F59E0B))
                                .clickable {
                                    FreeLLMServerService.forceNextModel(context) { _, msg ->
                                        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "⏭️ Next",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF59E0B)
                            )
                        }
                    }
                    Text(
                        text = reqLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                }
            }

            // Model Name & Provider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayModel,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    if (displayRequestedModel != null && displayRequestedModel != displayModel) {
                        Text(
                            text = "🔀 Routed from: $displayRequestedModel",
                            fontSize = 11.sp,
                            color = Color(0xFFF59E0B),
                            maxLines = 1
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isDark) Color(0xFF262A30) else Color(0xFFF1F3F5))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = displayPlatform.uppercase(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary
                    )
                }
            }

            // Live Hop Trail Box (if multiple hops, hopping in progress, or attempt in progress)
            if (hopsToDisplay.isNotEmpty() && (hopsToDisplay.size > 1 || isHopping || isInProgress)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isDark) Color(0xFF1E2126) else Color(0xFFF3F4F6))
                        .padding(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (hopsToDisplay.size > 1 || isHopping) {
                                "FAILOVER & HOP TRAIL (${hopsToDisplay.size} ${if (hopsToDisplay.size == 1) "attempt" else "attempts"})"
                            } else {
                                "LIVE ATTEMPT TRAIL (Attempt 1)"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isHopping) Color(0xFFF59E0B) else if (isInProgress) Color(0xFF06B6D4) else MiuixTheme.colorScheme.onSurfaceSecondary
                        )

                        hopsToDisplay.forEach { hop ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    val (badgeBg, badgeTextColor, badgeText) = when (hop.outcome) {
                                        "in_progress" -> Triple(
                                            if (isDark) Color(0x3306B6D4) else Color(0x2206B6D4),
                                            Color(0xFF06B6D4),
                                            "⏳ Hop ${hop.attempt}"
                                        )
                                        "failed" -> Triple(
                                            if (isDark) Color(0x33EF4444) else Color(0x22EF4444),
                                            Color(0xFFEF4444),
                                            "❌ Hop ${hop.attempt}"
                                        )
                                        else -> Triple(
                                            if (isDark) Color(0x3310B981) else Color(0x2210B981),
                                            Color(0xFF10B981),
                                            "✅ Hop ${hop.attempt}"
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(badgeBg)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = badgeText,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeTextColor
                                        )
                                    }

                                    Column {
                                        Text(
                                            text = "${hop.model} (${hop.platform})",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                        if (!hop.error.isNullOrBlank()) {
                                            Text(
                                                text = hop.error.take(45),
                                                fontSize = 9.sp,
                                                color = Color(0xFFEF4444),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    if (hop.durationMs != null) {
                                        Text(
                                            text = "${hop.durationMs} ms",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF10B981)
                                        )
                                    } else if (hop.outcome == "in_progress") {
                                        Text(
                                            text = "connecting...",
                                            fontSize = 10.sp,
                                            color = Color(0xFF06B6D4)
                                        )
                                    }
                                    if (hop.inputTokens != null || hop.outputTokens != null) {
                                        Text(
                                            text = "${formatExactOrCompactTokens(hop.inputTokens?.toLong() ?: 0L)}/${formatExactOrCompactTokens(hop.outputTokens?.toLong() ?: 0L)}",
                                            fontSize = 9.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // Metrics Grid (Latency, Tokens, Status, Hops)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(text = "LATENCY", fontSize = 10.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                    Text(
                        text = if (isLiveRunning) "⚡ ${elapsedSec}s in flight"
                               else "⚡ ${liveRuntime.latencyMs ?: latestCall?.latencyMs ?: 0} ms",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
                Column {
                    Text(text = "TOKENS", fontSize = 10.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                    Text(
                        text = if (isLiveRunning) {
                            val inTok = liveRuntime.inputTokens
                            if (inTok != null) "↓${formatExactOrCompactTokens(inTok.toLong())} •··" else "streaming..."
                        } else {
                            val inTok = liveRuntime.inputTokens?.toLong() ?: latestCall?.inputTokens ?: 0L
                            val outTok = liveRuntime.outputTokens?.toLong() ?: latestCall?.outputTokens ?: 0L
                            "${formatExactOrCompactTokens(inTok)} in / ${formatExactOrCompactTokens(outTok)} out"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
                Column {
                    Text(text = "RESULT", fontSize = 10.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                    Text(
                        text = when {
                            isHopping -> "FAILOVER"
                            isInProgress -> "STREAMING"
                            isSuccess -> "200 OK"
                            isError -> "FAILED"
                            else -> "200 OK"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            isHopping -> Color(0xFFF59E0B)
                            isInProgress -> Color(0xFF06B6D4)
                            isSuccess -> Color(0xFF10B981)
                            else -> Color(0xFFEF4444)
                        }
                    )
                }
                val hopCount = if (hasActiveLive && liveRuntime.hops.isNotEmpty()) liveRuntime.hops.size
                               else latestCall?.attemptCount ?: 1
                if (hopCount > 1 || isHopping) {
                    Column {
                        Text(text = "HOPS", fontSize = 10.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Text(
                            text = "$hopCount ${if (hopCount == 1) "try" else "tries"}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isHopping) Color(0xFFF59E0B) else Color(0xFF3B82F6)
                        )
                    }
                }
            }

            // Extra Details: Client App / Agent, IP, Key Label, Timestamp
            if (latestCall != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isDark) Color(0xFF1E2126) else Color(0xFFF6F8FA))
                        .padding(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Client App:",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                            Text(
                                text = (latestCall.clientUserAgent ?: "Direct API client").take(35),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Client IP:",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                            Text(
                                text = latestCall.clientIp ?: "127.0.0.1",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                        }

                        if (!latestCall.keyLabel.isNullOrBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Key Label:",
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                                )
                                Text(
                                    text = latestCall.keyLabel,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Timestamp:",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                            Text(
                                text = formatDisplayTimestamp(latestCall.createdAt),
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                        }
                    }
                }
            }

            // Tap hint
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tap to inspect full trace & headers ›",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun RecentCallCard(
    call: RecentCall,
    isDark: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val isSuccess = call.status == "success"
    val isError = call.status == "error"

    val statusBg = when {
        isSuccess -> if (isDark) Color(0x2E10B981) else Color(0x1F10B981)
        isError -> if (isDark) Color(0x2EEF4444) else Color(0x1FEF4444)
        else -> if (isDark) Color(0x2EF59E0B) else Color(0x1FF59E0B)
    }
    val statusColor = when {
        isSuccess -> Color(0xFF10B981)
        isError -> Color(0xFFEF4444)
        else -> Color(0xFFF59E0B)
    }
    val statusText = when {
        isSuccess -> "200 OK"
        isError -> "Failed"
        else -> call.status.uppercase()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = cornerRadius
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header Row: Status badge, Platform, and Timestamp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(statusBg)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = statusText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isDark) Color(0xFF262A30) else Color(0xFFF1F3F5))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = call.platform.uppercase(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }

                    if (call.attemptCount > 1) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isDark) Color(0x2E3B82F6) else Color(0x1F3B82F6))
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "🔀 ${call.attemptCount} hops",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF3B82F6)
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDisplayTimestamp(call.createdAt),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                    Text(
                        text = "›",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                }
            }

            // Model ID
            Text(
                text = call.modelId,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1
            )

            if (!call.requestedModel.isNullOrBlank() && call.requestedModel != call.modelId) {
                Text(
                    text = "Routed from: ${call.requestedModel}",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                )
            }

            // Quick Stats Row: Latency, Tokens, Client
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⚡ ${call.latencyMs} ms",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                )

                Text(
                    text = "📊 ↑${formatTokens(call.inputTokens)} / ↓${formatTokens(call.outputTokens)}",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                )

                if (!call.clientIp.isNullOrBlank()) {
                    Text(
                        text = "🌐 ${call.clientIp}",
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary,
                        maxLines = 1
                    )
                }
            }

            // Error summary preview if present
            if (!call.error.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isDark) Color(0x2EEF4444) else Color(0x1FEF4444))
                        .padding(8.dp)
                ) {
                    Text(
                        text = call.error,
                        fontSize = 11.sp,
                        color = Color(0xFFEF4444),
                        maxLines = 2
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentErrorCard(
    error: RecentError,
    isDark: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = cornerRadius
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header Row: Error badge, Platform / Endpoint, and Timestamp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isDark) Color(0x2EEF4444) else Color(0x1FEF4444))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "ERROR",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEF4444)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isDark) Color(0xFF262A30) else Color(0xFFF1F3F5))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = (error.endpoint ?: error.platform).uppercase(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }

                Text(
                    text = formatDisplayTimestamp(error.createdAt),
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                )
            }

            // Model ID & Latency
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = error.modelId,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1
                )

                if (error.latencyMs > 0) {
                    Text(
                        text = "${error.latencyMs} ms",
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                }
            }

            // Error content box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isDark) Color(0x2EEF4444) else Color(0x1FEF4444))
                    .padding(10.dp)
            ) {
                Text(
                    text = error.error,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFFEF4444),
                    maxLines = 3
                )
            }
        }
    }
}

