package com.cramqin.freellmnative.ui.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cramqin.freellmnative.repo.ModelCommitEntry
import com.cramqin.freellmnative.repo.ModelCommitHistoryManager
import com.cramqin.freellmnative.server.FreeLLMServerService
import com.cramqin.freellmnative.server.ServerStatus
import com.cramqin.freellmnative.ui.state.AppNavigationStyle
import com.cramqin.freellmnative.ui.state.AppPreferences
import com.cramqin.freellmnative.ui.theme.LocalCardCornerRadius
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.net.HttpURLConnection
import java.net.URL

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

enum class EventTypeFilter(val label: String) {
    ALL("All"),
    ADDED("+ Added"),
    UPDATED("⚡ Updated"),
    REMOVED("- Removed"),
    INCOMING("⏳ Incoming")
}

enum class KeyStatusFilter(val label: String) {
    ALL("All Keys"),
    WITH_KEYS("🟢 With Keys"),
    NO_KEYS("⚪ No Keys")
}

@Composable
fun ModelHistoryPage(
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    enableBlur: Boolean = false,
    navStyle: AppNavigationStyle = AppNavigationStyle.HyperOsGlass,
    onBack: () -> Unit,
    onNavigateToDirectory: (modelOrProviderName: String) -> Unit = {},
    onShowSnackbar: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cornerRadius = LocalCardCornerRadius.current
    val isDark = isSystemInDarkTheme()

    val serverStatus by FreeLLMServerService.serverStatus.collectAsState()
    val updateCheckResult by FreeLLMServerService.latestUpdateCheckResult.collectAsState()

    val initialCache = remember { ModelCommitHistoryManager.getCachedEntries() }
    var historyList by remember { mutableStateOf(initialCache ?: emptyList()) }
    var isLoading by remember { mutableStateOf(initialCache == null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var selectedEventFilter by remember {
        mutableStateOf(
            runCatching { EventTypeFilter.valueOf(ModelCommitHistoryManager.savedEventFilterName) }
                .getOrDefault(EventTypeFilter.ALL)
        )
    }
    var selectedKeyFilter by remember {
        mutableStateOf(
            runCatching { KeyStatusFilter.valueOf(ModelCommitHistoryManager.savedKeyFilterName) }
                .getOrDefault(KeyStatusFilter.ALL)
        )
    }
    var currentPage by remember { mutableIntStateOf(ModelCommitHistoryManager.savedCurrentPage) }

    LaunchedEffect(selectedEventFilter) {
        ModelCommitHistoryManager.savedEventFilterName = selectedEventFilter.name
    }
    LaunchedEffect(selectedKeyFilter) {
        ModelCommitHistoryManager.savedKeyFilterName = selectedKeyFilter.name
    }
    LaunchedEffect(currentPage) {
        ModelCommitHistoryManager.savedCurrentPage = currentPage
    }

    fun loadData(forceRefresh: Boolean = false) {
        scope.launch {
            if (forceRefresh || historyList.isEmpty()) {
                isRefreshing = true
            }
            val incoming = updateCheckResult?.commits ?: emptyList()
            val entries = ModelCommitHistoryManager.getModelCommitHistory(
                context = context,
                incomingCommits = incoming,
                forceRefresh = forceRefresh
            )
            historyList = entries
            isLoading = false
            isRefreshing = false
        }
    }

    LaunchedEffect(updateCheckResult) {
        loadData(forceRefresh = false)
    }

    val filteredList = remember(historyList, selectedEventFilter, selectedKeyFilter) {
        historyList.filter { entry ->
            val matchesEvent = when (selectedEventFilter) {
                EventTypeFilter.ALL -> true
                EventTypeFilter.ADDED -> entry.status.equals("Added", ignoreCase = true)
                EventTypeFilter.UPDATED -> entry.status.equals("Updated", ignoreCase = true) || entry.status.equals("Modified", ignoreCase = true)
                EventTypeFilter.REMOVED -> entry.status.equals("Removed", ignoreCase = true)
                EventTypeFilter.INCOMING -> entry.isIncoming
            }
            val matchesKey = when (selectedKeyFilter) {
                KeyStatusFilter.ALL -> true
                KeyStatusFilter.WITH_KEYS -> entry.keyStatus.hasKeys
                KeyStatusFilter.NO_KEYS -> !entry.keyStatus.hasKeys
            }
            matchesEvent && matchesKey
        }
    }

    val pageSize = 5
    val totalPages = maxOf(1, (filteredList.size + pageSize - 1) / pageSize)
    val safePage = currentPage.coerceIn(1, totalPages)
    val pagedList = remember(filteredList, safePage) {
        filteredList.drop((safePage - 1) * pageSize).take(pageSize)
    }

    val addedCount = remember(historyList) { historyList.count { it.status.equals("Added", ignoreCase = true) } }
    val updatedCount = remember(historyList) { historyList.count { it.status.equals("Updated", ignoreCase = true) || it.status.equals("Modified", ignoreCase = true) } }
    val removedCount = remember(historyList) { historyList.count { it.status.equals("Removed", ignoreCase = true) } }
    val incomingCount = remember(historyList) { historyList.count { it.isIncoming } }
    val withKeysCount = remember(historyList) { historyList.count { it.keyStatus.hasKeys } }
    val noKeysCount = remember(historyList) { historyList.count { !it.keyStatus.hasKeys } }

    Box(modifier = Modifier.fillMaxSize()) {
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
        // 1. Navigation Header & Actions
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

                // Refresh Icon button (transparent, no background)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = !isRefreshing && !isLoading,
                            onClick = {
                                ModelCommitHistoryManager.clearAiCache(context)
                                loadData(forceRefresh = true)
                                onShowSnackbar("Refreshed with Git code changes")
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRefreshing) {
                        InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                    } else {
                        Icon(
                            imageVector = RefreshIcon,
                            contentDescription = "Refresh",
                            modifier = Modifier.size(20.dp),
                            tint = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // 2. Status Card
        item {
            SmallTitle(text = "STATUS & TELEMETRY")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isDark) Color(0xFF1E222A) else Color(0xFFF1F5F9))
                            .padding(12.dp)
                    ) {
                        Text("Incoming Delta", fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (incomingCount > 0) "⚡ $incomingCount Pending" else "✓ Up to date",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (incomingCount > 0) Color(0xFFF59E0B) else Color(0xFF22C55E)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isDark) Color(0xFF1E222A) else Color(0xFFF1F5F9))
                            .padding(12.dp)
                    ) {
                        Text("Web UI Key Matches", fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$withKeysCount Configured",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // 3. Two-Way Filter Chips inside a Squircle Card
        item {
            SmallTitle(text = "FILTER COMMITS")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Change Type",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EventTypeFilter.entries.forEach { filter ->
                            val selected = selectedEventFilter == filter
                            val count = when (filter) {
                                EventTypeFilter.ALL -> historyList.size
                                EventTypeFilter.ADDED -> addedCount
                                EventTypeFilter.UPDATED -> updatedCount
                                EventTypeFilter.REMOVED -> removedCount
                                EventTypeFilter.INCOMING -> incomingCount
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) MiuixTheme.colorScheme.primary
                                        else if (isDark) Color(0xFF2C2D30) else Color(0xFFE2E8F0)
                                    )
                                    .clickable {
                                        selectedEventFilter = filter
                                        currentPage = 1
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "${filter.label} ($count)",
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color.White else MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    Text(
                        text = "Web UI Key Status",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        KeyStatusFilter.entries.forEach { filter ->
                            val selected = selectedKeyFilter == filter
                            val count = when (filter) {
                                KeyStatusFilter.ALL -> historyList.size
                                KeyStatusFilter.WITH_KEYS -> withKeysCount
                                KeyStatusFilter.NO_KEYS -> noKeysCount
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) MiuixTheme.colorScheme.primary
                                        else if (isDark) Color(0xFF2C2D30) else Color(0xFFE2E8F0)
                                    )
                                    .clickable {
                                        selectedKeyFilter = filter
                                        currentPage = 1
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "${filter.label} ($count)",
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color.White else MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Loading or Empty State
        if (isLoading && historyList.isEmpty()) {
            item {
                SmallTitle(text = "COMMIT HISTORY")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = cornerRadius
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            InfiniteProgressIndicator(modifier = Modifier.size(32.dp))
                            Text(
                                text = "Loading model commit history...",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                        }
                    }
                }
            }
        } else if (filteredList.isEmpty()) {
            item {
                SmallTitle(text = "COMMIT HISTORY (0)")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = cornerRadius
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No model commits match the selected filter.",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                    }
                }
            }
        } else {
            item {
                SmallTitle(text = "COMMIT HISTORY (${filteredList.size})")
            }
            // 5. Commit Items List (Paginated 5 per page)
            items(pagedList.size) { index ->
                val entry = pagedList[index]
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
                        // Top row: Status badges & Date
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val isAdded = entry.status.equals("Added", ignoreCase = true)
                                val isUpdated = entry.status.equals("Updated", ignoreCase = true) || entry.status.equals("Modified", ignoreCase = true)
                                val badgeBg = when {
                                    isAdded -> Color(0x2222C55E)
                                    isUpdated -> Color(0x2238BDF8)
                                    else -> Color(0x22EF4444)
                                }
                                val badgeText = when {
                                    isAdded -> "+ Added"
                                    isUpdated -> "⚡ Updated"
                                    else -> "- Removed"
                                }
                                val badgeColor = when {
                                    isAdded -> Color(0xFF22C55E)
                                    isUpdated -> Color(0xFF38BDF8)
                                    else -> Color(0xFFEF4444)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(badgeBg)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = badgeText,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeColor
                                    )
                                }

                                if (entry.isIncoming) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0x22F59E0B))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "⚡ Incoming Update",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFF59E0B)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = entry.date,
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                        }

                        // Render all models in this commit (supports multi-model commits!)
                        val modelsToRender = if (entry.models.isNotEmpty()) entry.models else if (entry.model.isNotEmpty()) listOf(entry.model) else emptyList()
                        if (modelsToRender.isNotEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                modelsToRender.forEach { modelName ->
                                    val keyStatus = entry.keyStatuses.firstOrNull { it.first == modelName }?.second
                                        ?: entry.keyStatus

                                    val keyPillBg = when {
                                        keyStatus.healthyCount > 0 -> if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)
                                        keyStatus.invalidCount > 0 -> if (isDark) Color(0xFF7F1D1D) else Color(0xFFFEE2E2)
                                        keyStatus.hasKeys -> if (isDark) Color(0xFF78350F) else Color(0xFFFEF3C7)
                                        else -> if (isDark) Color(0xFF262626) else Color(0xFFE5E7EB)
                                    }
                                    val keyPillText = when {
                                        keyStatus.healthyCount > 0 -> Color(0xFF10B981)
                                        keyStatus.invalidCount > 0 -> Color(0xFFEF4444)
                                        keyStatus.hasKeys -> Color(0xFFF59E0B)
                                        else -> MiuixTheme.colorScheme.onSurfaceSecondary
                                    }

                                    // Model name row: name on the left, key status pill on the right.
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isDark) Color(0x1F38BDF8) else Color(0x100284C7))
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = modelName,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(keyPillBg)
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = keyStatus.label,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = keyPillText
                                            )
                                        }
                                    }

                                    // Action row: Copy and Directory always sit on their own
                                    // line, so they can never be squeezed by a long name.
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (isDark) Color(0xFF2C2D30) else Color(0xFFE2E8F0))
                                                .clickable {
                                                    copyModelText(context, modelName)
                                                    onShowSnackbar("Copied model: $modelName")
                                                }
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "📋 Copy",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MiuixTheme.colorScheme.onSurface,
                                                maxLines = 1
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (isDark) Color(0xFF1E293B) else Color(0xFFE0F2FE))
                                                .clickable {
                                                    val cleanName = modelName.trim()
                                                    val isConfigured = keyStatus.hasKeys || (com.cramqin.freellmnative.directory.ProviderDirectoryRepository.cachedDirectoryData?.configuredProviders?.any { p ->
                                                        p.name.contains(cleanName, ignoreCase = true) ||
                                                        p.platform.contains(cleanName, ignoreCase = true) ||
                                                        p.models.any { it.modelId.contains(cleanName, ignoreCase = true) || it.displayName.contains(cleanName, ignoreCase = true) }
                                                    } == true)
                                                    com.cramqin.freellmnative.directory.ProviderDirectoryRepository.savedTabName = if (isConfigured) "CONFIGURED" else "NOT_CONFIGURED"
                                                    com.cramqin.freellmnative.directory.ProviderDirectoryRepository.savedModelFilterName = "ALL"
                                                    com.cramqin.freellmnative.directory.ProviderDirectoryRepository.savedSearchQuery = cleanName
                                                    com.cramqin.freellmnative.directory.ProviderDirectoryRepository.savedCurrentPage = 1
                                                    onShowSnackbar("Opening $cleanName in Directory...")
                                                    onNavigateToDirectory(cleanName)
                                                }
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "📂 Directory",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Commit Message (Selectable)
                        SelectionContainer {
                            Text(
                                text = entry.message,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                        }

                        // GitHub Commit Link
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                openCommitInBrowser(context, entry.url, onShowSnackbar)
                            }
                        ) {
                            Text(
                                text = "Commit: #${entry.sha} ↗",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = TextDecoration.Underline,
                                color = Color(0xFF3B82F6)
                            )
                        }
                    }
                }
            }

            // Standalone Pagination Card
            if (filteredList.size > pageSize) {
                item {
                    SmallTitle(text = "PAGE NAVIGATION")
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
                                enabled = safePage > 1,
                                onClick = { if (safePage > 1) currentPage = safePage - 1 }
                            ) {
                                Text("◀ Prev", fontSize = 12.sp)
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Page $safePage of $totalPages",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                val startNum = (safePage - 1) * pageSize + 1
                                val endNum = minOf(safePage * pageSize, filteredList.size)
                                Text(
                                    text = "Commits #$startNum – #$endNum of ${filteredList.size}",
                                    fontSize = 10.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                                )
                            }

                            Button(
                                enabled = safePage < totalPages,
                                onClick = { if (safePage < totalPages) currentPage = safePage + 1 }
                            ) {
                                Text("Next ▶", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
}

private fun copyModelText(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("Model ID", text))
}

private fun openCommitInBrowser(context: Context, url: String, onShowSnackbar: (String) -> Unit) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        onShowSnackbar("Could not open browser: ${e.message}")
    }
}
