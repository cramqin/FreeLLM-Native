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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cramqin.freellmnative.directory.DirectoryData
import com.cramqin.freellmnative.directory.DirectoryModel
import com.cramqin.freellmnative.directory.ProviderDirectoryItem
import com.cramqin.freellmnative.directory.ProviderDirectoryRepository
import com.cramqin.freellmnative.ui.theme.LocalCardCornerRadius
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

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

enum class ProviderDirectoryTab {
    CONFIGURED,
    NOT_CONFIGURED
}

enum class ProviderModelFilter {
    ALL,
    HAS_ACTIVE_MODELS,
    HAS_INACTIVE_MODELS,
    ZERO_MODELS
}

@Composable
fun ProviderDirectoryPage(
    scrollBehavior: ScrollBehavior,
    padding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val scope = rememberCoroutineScope()
    val cornerRadius = LocalCardCornerRadius.current

    val initialCache = remember { ProviderDirectoryRepository.cachedDirectoryData }
    var directoryData by remember { mutableStateOf(initialCache ?: DirectoryData(isLoading = true)) }
    var selectedTab by remember {
        mutableStateOf(
            runCatching { ProviderDirectoryTab.valueOf(ProviderDirectoryRepository.savedTabName) }
                .getOrDefault(ProviderDirectoryTab.CONFIGURED)
        )
    }
    var modelFilter by remember {
        mutableStateOf(
            runCatching { ProviderModelFilter.valueOf(ProviderDirectoryRepository.savedModelFilterName) }
                .getOrDefault(ProviderModelFilter.ALL)
        )
    }
    var searchQuery by remember { mutableStateOf(ProviderDirectoryRepository.savedSearchQuery) }
    var selectedProviderIndex by remember { mutableStateOf<Int?>(null) }
    var currentPage by remember { mutableStateOf(ProviderDirectoryRepository.savedCurrentPage) }

    fun refreshData() {
        scope.launch {
            directoryData = directoryData.copy(isLoading = true)
            directoryData = ProviderDirectoryRepository.fetchDirectory(context)
        }
    }

    LaunchedEffect(Unit) {
        selectedTab = runCatching { ProviderDirectoryTab.valueOf(ProviderDirectoryRepository.savedTabName) }
            .getOrDefault(ProviderDirectoryTab.CONFIGURED)
        modelFilter = runCatching { ProviderModelFilter.valueOf(ProviderDirectoryRepository.savedModelFilterName) }
            .getOrDefault(ProviderModelFilter.ALL)
        searchQuery = ProviderDirectoryRepository.savedSearchQuery
        currentPage = ProviderDirectoryRepository.savedCurrentPage
        if (ProviderDirectoryRepository.cachedDirectoryData == null) {
            refreshData()
        }
    }

    LaunchedEffect(selectedTab, modelFilter, searchQuery) {
        val changed = ProviderDirectoryRepository.savedTabName != selectedTab.name ||
            ProviderDirectoryRepository.savedModelFilterName != modelFilter.name ||
            ProviderDirectoryRepository.savedSearchQuery != searchQuery
        ProviderDirectoryRepository.savedTabName = selectedTab.name
        ProviderDirectoryRepository.savedModelFilterName = modelFilter.name
        ProviderDirectoryRepository.savedSearchQuery = searchQuery
        if (changed) {
            currentPage = 1
        }
    }

    LaunchedEffect(currentPage) {
        ProviderDirectoryRepository.savedCurrentPage = currentPage
    }

    // Filter providers based on current tab, search query, and modelFilter
    val baseList = when (selectedTab) {
        ProviderDirectoryTab.CONFIGURED -> directoryData.configuredProviders
        ProviderDirectoryTab.NOT_CONFIGURED -> directoryData.unconfiguredProviders
    }

    val filteredList = remember(baseList, searchQuery, modelFilter, selectedTab) {
        var list = baseList

        // Search query filter
        if (searchQuery.isNotBlank()) {
            val q = searchQuery.trim().lowercase()
            list = list.filter { provider ->
                provider.name.lowercase().contains(q) ||
                provider.platform.lowercase().contains(q) ||
                provider.models.any { model ->
                    model.modelId.lowercase().contains(q) ||
                    model.displayName.lowercase().contains(q)
                }
            }
        }

        // Model availability filter (4 filters: All, Has Active, Has Inactive, 0 Models)
        list = when (modelFilter) {
            ProviderModelFilter.ALL -> list
            ProviderModelFilter.HAS_ACTIVE_MODELS -> list.filter { it.activeModelCount > 0 }
            ProviderModelFilter.HAS_INACTIVE_MODELS -> list.filter { it.activeModelCount == 0 && it.modelCount > 0 }
            ProviderModelFilter.ZERO_MODELS -> list.filter { it.modelCount == 0 }
        }

        // Sorting: Providers with active models first, then total models, then alphabetically
        list.sortedWith(
            compareByDescending<ProviderDirectoryItem> { it.activeModelCount }
                .thenByDescending { it.modelCount }
                .thenBy { it.name.lowercase() }
        )
    }

    val pageSize = 8
    val totalPages = maxOf(1, (filteredList.size + pageSize - 1) / pageSize)
    val safePage = currentPage.coerceIn(1, totalPages)
    val pagedProviders = remember(filteredList, safePage) {
        filteredList.drop((safePage - 1) * pageSize).take(pageSize)
    }

    val configuredActiveModels = directoryData.configuredProviders.sumOf { it.activeModelCount }
    val unconfiguredActiveModels = directoryData.unconfiguredProviders.sumOf { it.activeModelCount }
    val totalActiveModels = directoryData.providers.sumOf { it.activeModelCount }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 80.dp,
            start = 12.dp,
            end = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0. Navigation Header Back Button & Refresh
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

                // Refresh Icon button (transparent, no background, identical to analytics)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = !directoryData.isLoading,
                            onClick = {
                                refreshData()
                                onShowSnackbar("Refreshed provider & model directory")
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (directoryData.isLoading) {
                        InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                    } else {
                        Icon(
                            imageVector = RefreshIcon,
                            contentDescription = "Refresh Directory",
                            modifier = Modifier.size(20.dp),
                            tint = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // 1. Overview Summary Card
        item {
            SmallTitle(text = "OVERVIEW & COVERAGE")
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Provider & Key Directory",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${directoryData.configuredCount} of ${directoryData.totalProviders} providers configured",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        DirectoryStatPill(
                            label = "Configured",
                            value = "${directoryData.configuredCount}",
                            sublabel = "$configuredActiveModels active models",
                            color = Color(0xFF22C55E),
                            isDark = isDark
                        )
                        DirectoryStatPill(
                            label = "Missing Keys",
                            value = "${directoryData.unconfiguredCount}",
                            sublabel = "$unconfiguredActiveModels to unlock",
                            color = Color(0xFFF59E0B),
                            isDark = isDark
                        )
                        DirectoryStatPill(
                            label = "Active / Catalog",
                            value = "$totalActiveModels / ${directoryData.totalCatalogModels}",
                            sublabel = "models in database",
                            color = Color(0xFF6366F1),
                            isDark = isDark
                        )
                    }
                }
            }
        }

        // 2. Search & Filter Bar
        item {
            SmallTitle(text = "SEARCH & FILTER")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = "Search providers or models..."
                    )

                    // Two Primary Section Tabs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DirectoryTabButton(
                            title = "Configured (${directoryData.configuredCount})",
                            isSelected = selectedTab == ProviderDirectoryTab.CONFIGURED,
                            badgeColor = Color(0xFF22C55E),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selectedTab = ProviderDirectoryTab.CONFIGURED
                                selectedProviderIndex = null
                            }
                        )

                        DirectoryTabButton(
                            title = "Not Configured (${directoryData.unconfiguredCount})",
                            isSelected = selectedTab == ProviderDirectoryTab.NOT_CONFIGURED,
                            badgeColor = Color(0xFFF59E0B),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selectedTab = ProviderDirectoryTab.NOT_CONFIGURED
                                selectedProviderIndex = null
                            }
                        )
                    }

                    // 4 Sub-filter Chips: All, Has Active, Has Inactive, 0 Models
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val currentBaseList = if (selectedTab == ProviderDirectoryTab.CONFIGURED) directoryData.configuredProviders else directoryData.unconfiguredProviders
                        val hasActiveCount = currentBaseList.count { it.activeModelCount > 0 }
                        val hasInactiveCount = currentBaseList.count { it.activeModelCount == 0 && it.modelCount > 0 }
                        val zeroModelsCount = currentBaseList.count { it.modelCount == 0 }

                        FilterChipItem(
                            label = "All (${currentBaseList.size})",
                            selected = modelFilter == ProviderModelFilter.ALL,
                            onClick = { modelFilter = ProviderModelFilter.ALL }
                        )

                        FilterChipItem(
                            label = "⚡ Has Active Models ($hasActiveCount)",
                            selected = modelFilter == ProviderModelFilter.HAS_ACTIVE_MODELS,
                            onClick = { modelFilter = ProviderModelFilter.HAS_ACTIVE_MODELS }
                        )

                        FilterChipItem(
                            label = "⚠️ Has Inactive Models ($hasInactiveCount)",
                            selected = modelFilter == ProviderModelFilter.HAS_INACTIVE_MODELS,
                            onClick = { modelFilter = ProviderModelFilter.HAS_INACTIVE_MODELS }
                        )

                        FilterChipItem(
                            label = "⚪ 0 Models ($zeroModelsCount)",
                            selected = modelFilter == ProviderModelFilter.ZERO_MODELS,
                            onClick = { modelFilter = ProviderModelFilter.ZERO_MODELS }
                        )
                    }
                }
            }
        }

        // 3. Provider List
        if (directoryData.isLoading) {
            item {
                SmallTitle(text = "PROVIDERS")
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
                            text = "Loading providers and models...",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                    }
                }
            }
        } else if (filteredList.isEmpty()) {
            item {
                SmallTitle(text = "PROVIDERS (0)")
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
                            text = if (searchQuery.isNotBlank()) "No providers found matching \"$searchQuery\"" else "No providers in this category",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                    }
                }
            }
        } else {
            item {
                SmallTitle(text = "PROVIDERS (${filteredList.size})")
            }
            itemsIndexed(pagedProviders) { pageIndex, provider ->
                val actualIndex = (safePage - 1) * pageSize + pageIndex
                ProviderCardRow(
                    provider = provider,
                    isDark = isDark,
                    onClick = { selectedProviderIndex = actualIndex }
                )
            }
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
                                    text = "Providers #$startNum – #$endNum of ${filteredList.size}",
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

    // 4. Interactive Provider Model Detail Dialog
    selectedProviderIndex?.let { index ->
        val provider = filteredList.getOrNull(index)
        if (provider != null) {
            val hasPrev = index > 0
            val hasNext = index < filteredList.size - 1
            var modelPage by remember(provider.platform) { mutableStateOf(1) }
            val sortedModels = remember(provider.models) {
                provider.models.sortedByDescending { it.isEnabled }
            }
            val modelPageSize = 5
            val totalModelPages = maxOf(1, (sortedModels.size + modelPageSize - 1) / modelPageSize)
            val safeModelPage = modelPage.coerceIn(1, totalModelPages)
            val pagedModels = remember(sortedModels, safeModelPage) {
                sortedModels.drop((safeModelPage - 1) * modelPageSize).take(modelPageSize)
            }

            OverlayDialog(
                show = true,
                title = provider.name,
                summary = "${provider.platform.uppercase()} • ${provider.activeModelCount} Active / ${provider.modelCount} Total • ${if (provider.isConfigured) "Configured" else "Missing Key"}",
                onDismissRequest = { selectedProviderIndex = null }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Key & Status Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Key Configuration:",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                        Text(
                            text = when {
                                provider.isConfigured -> "🟢 ${provider.totalKeys} ${if (provider.totalKeys == 1) "Key" else "Keys"} (${provider.healthyKeys} Active)"
                                provider.isKeyless -> "🔓 Keyless Provider"
                                else -> "🟡 No Key Configured"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (provider.isConfigured) Color(0xFF22C55E) else Color(0xFFF59E0B)
                        )
                    }

                    if (provider.modelCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Active in Fallback Pool:",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                            Text(
                                text = "${provider.activeModelCount} of ${provider.modelCount} active",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (provider.activeModelCount > 0) Color(0xFF22C55E) else Color(0xFFEF4444)
                            )
                        }
                    }

                    // Inactive Models Warning Banner
                    if (provider.modelCount > 0 && provider.activeModelCount == 0) {
                        val warningMsg = if (!provider.isConfigured && !provider.isKeyless) {
                            "⚠️ No enabled API keys configured for this provider in FreeLLMAPI. Its ${provider.modelCount} models cannot be routed or invoked until an API key is added."
                        } else {
                            "⚠️ All ${provider.modelCount} models for this provider are currently marked disabled (enabled = 0) in the FreeLLMAPI catalog. They cannot be routed or called even though an API key is configured."
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = if (isDark) Color(0x33EF4444) else Color(0x1AEF4444),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(12.dp)
                        ) {
                            Text(
                                text = warningMsg,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isDark) Color(0xFFF87171) else Color(0xFFDC2626),
                                lineHeight = 16.sp
                            )
                        }
                    }

                    HorizontalDivider()

                    // Models List (Paginated)
                    if (provider.models.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(14.dp)
                        ) {
                            Text(
                                text = "⚪ No chat models are registered for this provider in the catalog. This provider serves specialized capabilities (such as web search, text-to-speech, or web scraping).",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                                lineHeight = 18.sp
                            )
                        }
                    } else {
                        Text(
                            text = "Available Models (${provider.activeModelCount} active, ${provider.modelCount - provider.activeModelCount} inactive):",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSurface
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pagedModels.forEach { model ->
                                ModelDetailCard(
                                    model = model,
                                    isProviderUsable = provider.isConfigured || provider.isKeyless,
                                    isDark = isDark
                                )
                            }
                        }

                        if (sortedModels.size > modelPageSize) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    enabled = safeModelPage > 1,
                                    onClick = { if (safeModelPage > 1) modelPage = safeModelPage - 1 }
                                ) {
                                    Text("◀ Prev", fontSize = 11.sp)
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Models Page $safeModelPage of $totalModelPages",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    val mStart = (safeModelPage - 1) * modelPageSize + 1
                                    val mEnd = minOf(safeModelPage * modelPageSize, sortedModels.size)
                                    Text(
                                        text = "#$mStart – #$mEnd of ${sortedModels.size}",
                                        fontSize = 10.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                                    )
                                }

                                Button(
                                    enabled = safeModelPage < totalModelPages,
                                    onClick = { if (safeModelPage < totalModelPages) modelPage = safeModelPage + 1 }
                                ) {
                                    Text("Next ▶", fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    // Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Platform", provider.platform))
                                onShowSnackbar("Copied platform: ${provider.platform}")
                            }
                        ) {
                            Text("📋 Copy ID", fontSize = 12.sp)
                        }

                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://localhost:5173/keys"))
                                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    onShowSnackbar("Could not open browser")
                                }
                            }
                        ) {
                            Text("🌐 Open Web UI", fontSize = 12.sp)
                        }
                    }

                    // Navigation Prev / Next at bottom
                    if (filteredList.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                enabled = hasPrev,
                                onClick = {
                                    if (hasPrev) selectedProviderIndex = index - 1
                                }
                            ) {
                                Text("◀ Prev", fontSize = 12.sp)
                            }

                            Text(
                                text = "#${index + 1} of ${filteredList.size}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )

                            Button(
                                enabled = hasNext,
                                onClick = {
                                    if (hasNext) selectedProviderIndex = index + 1
                                }
                            ) {
                                Text("Next ▶", fontSize = 12.sp)
                            }
                        }
                    }

                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        onClick = { selectedProviderIndex = null }
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderCardRow(
    provider: ProviderDirectoryItem,
    isDark: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = LocalCardCornerRadius.current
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = provider.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = provider.platform,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary
                    )
                }

                // Model Count Badge
                if (provider.activeModelCount > 0) {
                    Box(
                        modifier = Modifier
                            .background(
                                color = if (provider.isConfigured) Color(0x1A22C55E) else Color(0x1AF59E0B),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (provider.modelCount > provider.activeModelCount) {
                                "⚡ ${provider.activeModelCount} Active (${provider.modelCount} Total)"
                            } else {
                                "⚡ ${provider.activeModelCount} Active ${if (provider.activeModelCount == 1) "model" else "models"}"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (provider.isConfigured) Color(0xFF22C55E) else Color(0xFFF59E0B)
                        )
                    }
                } else if (provider.modelCount > 0) {
                    val badgeText = if (!provider.isConfigured && !provider.isKeyless) {
                        "⚠️ Inactive (${provider.modelCount} No Key)"
                    } else {
                        "⚠️ Inactive (${provider.modelCount} Disabled)"
                    }
                    Box(
                        modifier = Modifier
                            .background(
                                color = if (isDark) Color(0x33EF4444) else Color(0x1AEF4444),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEF4444)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .background(
                                color = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "⚪ 0 models",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Key Status
                Text(
                    text = when {
                        provider.isConfigured -> "🟢 ${provider.totalKeys} ${if (provider.totalKeys == 1) "Key" else "Keys"} configured"
                        provider.isKeyless -> "🔓 Keyless (Open Access)"
                        else -> "🔑 Key Not Configured"
                    },
                    fontSize = 11.sp,
                    color = if (provider.isConfigured) Color(0xFF22C55E) else MiuixTheme.colorScheme.onSurfaceSecondary
                )

                // Subtitle: Active model count or kind
                Text(
                    text = when {
                        provider.activeModelCount > 0 -> "${provider.activeModelCount} active in fallback pool"
                        provider.modelCount > 0 -> "All ${provider.modelCount} models disabled in catalog"
                        else -> "${provider.kind.uppercase()} utility (no chat models)"
                    },
                    fontSize = 11.sp,
                    color = if (provider.activeModelCount > 0) Color(0xFF22C55E) else MiuixTheme.colorScheme.onSurfaceSecondary
                )
            }
        }
    }
}

@Composable
private fun ModelDetailCard(
    model: DirectoryModel,
    isProviderUsable: Boolean,
    isDark: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = model.modelId,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )

                val isUsable = isProviderUsable && model.isEnabled
                val statusText = when {
                    isUsable -> "🟢 Active & Enabled"
                    !isProviderUsable -> "⚠️ No API Key"
                    else -> "⛔ Disabled (Catalog)"
                }
                val statusColor = when {
                    isUsable -> Color(0xFF22C55E)
                    !isProviderUsable -> Color(0xFFF59E0B)
                    else -> Color(0xFFEF4444)
                }

                Text(
                    text = statusText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor
                )
            }

            if (model.displayName != model.modelId) {
                Text(
                    text = model.displayName,
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (model.contextWindow > 0) "${model.contextWindow / 1024}k context" else "Standard context",
                    fontSize = 10.sp,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (model.supportsVision) {
                        CapabilityTag(label = "👁️ Vision", isDark = isDark)
                    }
                    if (model.supportsTools) {
                        CapabilityTag(label = "🛠️ Tools", isDark = isDark)
                    }
                }
            }
        }
    }
}

@Composable
private fun CapabilityTag(label: String, isDark: Boolean) {
    Box(
        modifier = Modifier
            .background(
                color = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0),
                shape = RoundedCornerShape(4.dp)
            )
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Text(text = label, fontSize = 9.sp, color = MiuixTheme.colorScheme.onSurface)
    }
}

@Composable
private fun DirectoryStatPill(
    label: String,
    value: String,
    sublabel: String,
    color: Color,
    isDark: Boolean
) {
    Column(
        modifier = Modifier
            .background(
                color = color.copy(alpha = if (isDark) 0.15f else 0.08f),
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color)
        Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface)
        Text(text = sublabel, fontSize = 9.sp, color = MiuixTheme.colorScheme.onSurfaceSecondary)
    }
}

@Composable
private fun DirectoryTabButton(
    title: String,
    isSelected: Boolean,
    badgeColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (isSelected) badgeColor.copy(alpha = 0.2f) else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) badgeColor else MiuixTheme.colorScheme.onSurfaceSecondary
        )
    }
}

@Composable
private fun FilterChipItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceSecondary
        )
    }
}
