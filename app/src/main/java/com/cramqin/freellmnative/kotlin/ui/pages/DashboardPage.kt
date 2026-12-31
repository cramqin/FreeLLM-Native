package com.cramqin.freellmnative.ui.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.cramqin.freellmnative.server.FallbackBudgetManager
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cramqin.freellmnative.RootHelper
import com.cramqin.freellmnative.runtime.ProotRuntime
import com.cramqin.freellmnative.repo.GitManager
import com.cramqin.freellmnative.repo.ModelCommitEntry
import com.cramqin.freellmnative.repo.ModelCommitHistoryManager
import com.cramqin.freellmnative.repo.RepoValidationResult
import com.cramqin.freellmnative.repo.RepositoryManager
import com.cramqin.freellmnative.runtime.NodeRuntime
import com.cramqin.freellmnative.server.FreeLLMServerService
import com.cramqin.freellmnative.server.NetworkHelper
import com.cramqin.freellmnative.server.ServerStatus
import com.cramqin.freellmnative.ui.state.AppPreferences
import com.cramqin.freellmnative.ui.theme.LocalCardCornerRadius
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.icon.extended.Unlock
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.io.File

@Composable
fun DashboardPage(
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    onOpenAnalytics: () -> Unit = {},
    onOpenModelHistory: () -> Unit = {},
    onOpenProviderDirectory: () -> Unit = {},
    onShowSnackbar: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cornerRadius = LocalCardCornerRadius.current
    val isDark = isSystemInDarkTheme()

    val serverStatus by FreeLLMServerService.serverStatus.collectAsState()
    val isLanMode by FreeLLMServerService.isLanMode.collectAsState()
    val wifiIp by NetworkHelper.wifiIpAddress.collectAsState()
    val serviceInstallingDeps by FreeLLMServerService.isInstallingDeps.collectAsState()
    val serviceUpdatingGit by FreeLLMServerService.isUpdatingGit.collectAsState()

    // The bundled runtime is the primary capability; root is an optional enhancement.
    val runtimeReady = remember { ProotRuntime.status(context).available }
    val isSuPresent = remember { RootHelper.isSuBinaryPresent() }
    val initialCachedRoot = remember { RootHelper.getCachedRootAccess() }
    var isRootGranted by remember { mutableStateOf(initialCachedRoot?.first ?: false) }
    var rootDetails by remember { mutableStateOf(initialCachedRoot?.second ?: "") }
    var isCheckingRoot by remember { mutableStateOf(false) }

    fun verifyRoot(showSnackbar: Boolean = false, forceRefresh: Boolean = false) {
        if (isCheckingRoot || !isSuPresent) return
        isCheckingRoot = true
        scope.launch(Dispatchers.IO) {
            val (granted, output) = RootHelper.checkRootAccess(forceRefresh = forceRefresh)
            withContext(Dispatchers.Main) {
                isRootGranted = granted
                rootDetails = output
                isCheckingRoot = false
                if (showSnackbar) {
                    onShowSnackbar(if (granted) "Root granted: $output" else "Root not granted: $output")
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (RootHelper.getCachedRootAccess() == null && isSuPresent) {
            verifyRoot(showSnackbar = false, forceRefresh = false)
        }
    }

    val heroBgColor = when {
        !runtimeReady -> if (isDark) Color(0xFFFAE5E5) else Color(0xFFFCE8E8)
        else -> if (isDark) Color(0xFFE5F2EA) else Color(0xFFE2F3E8)
    }
    val heroTitleColor = Color(0xFF141916)
    val heroSubColor = Color(0xFF4F6356)
    val heroAccentIconColor = when {
        !runtimeReady -> Color(0xFFE87878)
        else -> Color(0xFF53C478)
    }

    var savedPath by remember { mutableStateOf(RepositoryManager.getSavedRepoPath(context) ?: "") }
    var savedUri by remember { mutableStateOf(RepositoryManager.getSavedRepoUri(context)) }
    // Validation does SAF/FS I/O; keep it off the main thread so first
    // composition stays responsive (repoImported flips once it lands).
    var validationResult by remember { mutableStateOf<RepoValidationResult?>(null) }
    LaunchedEffect(savedPath, savedUri) {
        if (savedPath.isNotEmpty() || savedUri != null) {
            val result = withContext(Dispatchers.IO) {
                RepositoryManager.validateDirectory(context, savedPath, savedUri)
            }
            validationResult = result
        }
    }

    val isInstallingDeps = serviceInstallingDeps
    val isUpdatingGit = serviceUpdatingGit
    val isSyncing by RepositoryManager.isSyncing.collectAsState()
    val isBusy = isInstallingDeps || isUpdatingGit || isSyncing

    var gitBranchInfo by remember { mutableStateOf<String?>(null) }

    var showChangelogDialog by remember { mutableStateOf(false) }
    var showFolderChoiceDialog by remember { mutableStateOf(false) }
    var isCloning by remember { mutableStateOf(false) }
    var cloneDestPath by remember { mutableStateOf("") }
    var cloneProgressMsg by remember { mutableStateOf("") }
    var showClearRepoDialog by remember { mutableStateOf(false) }

    val CLONE_REMOTE = "https://github.com/tashfeenahmed/freellmapi.git"
    val internalWorkspaceDir = RepositoryManager.getInternalWorkspaceDir(context)
    var repoCloned by remember { mutableStateOf(File(internalWorkspaceDir, "package.json").exists()) }
    val repoImported = repoCloned

    fun completeImport(resolvedPath: String, uri: Uri?) {
        savedPath = resolvedPath
        savedUri = uri
        RepositoryManager.saveRepoSelection(context, uri, resolvedPath)
        // Validate off the main thread; the result flips repoImported when it lands.
        scope.launch(Dispatchers.IO) {
            val v = RepositoryManager.validateDirectory(context, resolvedPath, uri)
            withContext(Dispatchers.Main) {
                validationResult = v
                if (v.isValid) {
                    onShowSnackbar("Repository recognized: ${v.name}")
                } else {
                    onShowSnackbar(v.errorMessage ?: "Invalid FreeLLMAPI folder")
                }
            }
            if (v.isValid) {
                RepositoryManager.syncToInternalWorkspace(context, File(resolvedPath)) { msg ->
                    FreeLLMServerService.appendLog("[Sync] $msg")
                }
            }
        }
    }

    fun runClone(destPath: String) {
        isCloning = true
        cloneDestPath = destPath
        cloneProgressMsg = "Cloning…"
        scope.launch(Dispatchers.IO) {
            val res = GitManager.cloneRepository(
                remoteUrl = CLONE_REMOTE,
                destDir = File(destPath),
                context = context,
                onProgress = { msg ->
                    // JGit callback thread: post progress update to the main thread.
                    // cloneProgressMsg is a State delegate, safe to write from Main.
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        cloneProgressMsg = msg
                    }
                }
            )
            isCloning = false
            if (res.success) {
                onShowSnackbar("Cloned: ${res.message}")
                completeImport(destPath, RepositoryManager.getSavedRepoUri(context))
            } else {
                onShowSnackbar("Clone failed: ${res.message}")
            }
        }
    }

    // Folder Picker Launcher (SAF Document Tree)
    var pendingFolderMode by remember { mutableStateOf("import") }
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            if (pendingFolderMode == "clone") {
                // Clone: pick the destination directory for a fresh JGit clone.
                RepositoryManager.takePersistablePermissions(context, uri)
                val resolvedPath = RepositoryManager.resolvePathFromUri(uri)
                runClone(resolvedPath)
            } else {
                // Import existing: pick a folder that already contains the repo.
                RepositoryManager.takePersistablePermissions(context, uri)
                val resolvedPath = RepositoryManager.resolvePathFromUri(uri)
                completeImport(resolvedPath, uri)
            }
        }
    }

    val updateCheckResult by FreeLLMServerService.latestUpdateCheckResult.collectAsState()
    val isCheckingGitUpdate by FreeLLMServerService.isCheckingGit.collectAsState()

    var fallbackBudgetMs by remember { mutableStateOf<Long?>(null) }
    var showCustomBudgetDialog by remember { mutableStateOf(false) }
    var customBudgetInput by remember { mutableStateOf("") }

    LaunchedEffect(serverStatus) {
        if (serverStatus == ServerStatus.RUNNING) {
            fallbackBudgetMs = FallbackBudgetManager.getBudgetMs(context)
        }
    }

    fun checkGitUpdates(userInitiated: Boolean = false) {
        if (savedPath.isNotEmpty() && !isCheckingGitUpdate) {
            FreeLLMServerService.setIsCheckingGit(true)
            FreeLLMServerService.appendLog("[Git] Checking for remote updates...")
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val res = GitManager.checkForUpdates(File(savedPath), context)
                    withContext(Dispatchers.Main) {
                        FreeLLMServerService.setUpdateCheckResult(context, res)
                        if (res.hasUpdate) {
                            val count = res.commits.size
                            val detail = if (count > 0) "$count new ${if (count == 1) "commit" else "commits"}" else "${res.remoteCommit}"
                            FreeLLMServerService.appendLog("[Git] Update found: $detail (${res.localCommit} → ${res.remoteCommit})")
                            if (userInitiated) {
                                onShowSnackbar("Update available: $detail on ${res.branch}")
                            }
                        } else {
                            val commitLabel = res.localCommit ?: "unknown"
                            FreeLLMServerService.appendLog("[Git] ${res.message}")
                            if (userInitiated) {
                                onShowSnackbar(res.message.ifBlank { "Repository is up to date ($commitLabel)" })
                            }
                        }
                    }
                } catch (e: Exception) {
                    FreeLLMServerService.appendLog("[Git Error] ${e.message}")
                } finally {
                    FreeLLMServerService.setIsCheckingGit(false)
                }
            }
        }
    }

    // Gate the git auto-check on sync completion: the .git bridge is created
    // inside syncToInternalWorkspace, so checking before it finishes reports
    // "Not a git repository" even though the bridge is about to land.
    LaunchedEffect(savedPath, isSyncing) {
        if (savedPath.isNotEmpty() && !isSyncing) {
            withContext(Dispatchers.IO) {
                val gitRes = GitManager.getRepoStatus(File(savedPath), context)
                if (gitRes.success) {
                    gitBranchInfo = gitRes.message
                }
            }
            val freqHours = AppPreferences.getAutoCheckUpdateFrequency(context)
            if (freqHours > 0) {
                val intervalMs = freqHours * 3600 * 1000L
                val lastCheck = FreeLLMServerService.lastUpdateCheckTimestamp.value
                val timeSinceLastCheck = System.currentTimeMillis() - lastCheck
                if (lastCheck == 0L || timeSinceLastCheck >= intervalMs) {
                    checkGitUpdates(userInitiated = false)
                }
            }
        }
    }

    fun triggerRepoUpdate() {
        if (isUpdatingGit || !repoCloned) return
        val serviceIntent = Intent(context, FreeLLMServerService::class.java).apply {
            action = FreeLLMServerService.ACTION_UPDATE_REPO
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
        onShowSnackbar("Updating repository in background...")
    }

    val isServerActive = serverStatus == ServerStatus.RUNNING || serverStatus == ServerStatus.STARTING

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .overScrollVertical()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 80.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. HERO DASHBOARD GRID (Left large root privilege card + Right stacked metric cards)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Left Hero Card - Bundled Node Runtime
                Card(
                    modifier = Modifier
                        .weight(1.05f)
                        .fillMaxHeight(),
                    cornerRadius = cornerRadius,
                    colors = CardDefaults.defaultColors(
                        color = heroBgColor,
                        contentColor = heroTitleColor,
                    ),
                    pressFeedbackType = PressFeedbackType.Sink,
                    onClick = { if (isSuPresent && !isBusy) verifyRoot(showSnackbar = true, forceRefresh = true) },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .height(176.dp),
                    ) {
                        Icon(
                            imageVector = if (runtimeReady) MiuixIcons.Unlock else MiuixIcons.Lock,
                            contentDescription = null,
                            tint = heroAccentIconColor.copy(alpha = 0.85f),
                            modifier = Modifier
                                .size(96.dp)
                                .align(Alignment.BottomEnd)
                                .offset(x = 14.dp, y = 18.dp),
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(18.dp),
                        ) {
                            Text(
                                text = when {
                                    !runtimeReady -> "Runtime\nNot Ready"
                                    else -> "Node Runtime\nReady"
                                },
                                style = MiuixTheme.textStyles.title2,
                                fontWeight = FontWeight.Bold,
                                color = heroTitleColor,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = when {
                                    !runtimeReady -> "Reinstall to restore\nthe bundled runtime"
                                    isRootGranted -> "Root enhancement\nactive (uid 0)"
                                    else -> "Bundled Node.js + npm"
                                },
                                style = MiuixTheme.textStyles.body2,
                                color = heroSubColor,
                            )
                        }
                    }
                }

                // Right Column with 2 stacked metric cards
                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        cornerRadius = cornerRadius,
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Text(
                                text = "Server status",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = when (serverStatus) {
                                    ServerStatus.RUNNING -> "Running"
                                    ServerStatus.STARTING -> "Starting"
                                    ServerStatus.ERROR -> "Error"
                                    ServerStatus.STOPPED -> "Stopped"
                                },
                                style = MiuixTheme.textStyles.title2,
                                fontWeight = FontWeight.Bold,
                                color = when (serverStatus) {
                                    ServerStatus.RUNNING -> Color(0xFF34C759)
                                    ServerStatus.STARTING -> Color(0xFFFF9500)
                                    ServerStatus.ERROR -> Color(0xFFFF3B30)
                                    ServerStatus.STOPPED -> MiuixTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        cornerRadius = cornerRadius,
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Text(
                                text = if (isServerActive) {
                                    if (isLanMode) "LAN Mode" else "Local Mode"
                                } else {
                                    "Mode"
                                },
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (serverStatus == ServerStatus.RUNNING) ":3001 • :5173" else "Standby",
                                style = MiuixTheme.textStyles.title2,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        // 2. Server Control Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    // Endpoints with one-tap Copy (Always shows localhost links, plus LAN links when in LAN mode)
                    if (serverStatus == ServerStatus.RUNNING) {
                        val localDash = "http://localhost:5173"
                        val localApi = "http://localhost:3001/v1"
                        val ip = wifiIp ?: "0.0.0.0"
                        val lanDash = "http://$ip:5173"
                        val lanApi = "http://$ip:3001/v1"

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MiuixTheme.colorScheme.surfaceContainer)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EndpointRow(
                                title = "Local Dashboard",
                                url = localDash,
                                enabled = !isBusy,
                                onCopy = {
                                    copyText(context, localDash)
                                    onShowSnackbar("Copied Local Dashboard URL")
                                }
                            )
                            EndpointRow(
                                title = "Local API Endpoint",
                                url = localApi,
                                enabled = !isBusy,
                                onCopy = {
                                    copyText(context, localApi)
                                    onShowSnackbar("Copied Local API URL")
                                }
                            )

                            if (isLanMode) {
                                EndpointRow(
                                    title = "LAN Dashboard",
                                    url = lanDash,
                                    enabled = !isBusy,
                                    onCopy = {
                                        copyText(context, lanDash)
                                        onShowSnackbar("Copied LAN Dashboard URL")
                                    }
                                )
                                EndpointRow(
                                    title = "LAN API Endpoint",
                                    url = lanApi,
                                    enabled = !isBusy,
                                    onCopy = {
                                        copyText(context, lanApi)
                                        onShowSnackbar("Copied LAN API URL")
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val targetBrowserUrl = if (isLanMode && !wifiIp.isNullOrEmpty()) lanDash else localDash
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isBusy && repoImported,
                            onClick = {
                                openInBrowser(context, targetBrowserUrl, onShowSnackbar)
                            },
                            colors = ButtonDefaults.buttonColorsPrimary()
                        ) {
                            Text("Open Web UI (:5173)")
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // Sync Status Indicator Banner
                    if (isSyncing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MiuixTheme.colorScheme.surfaceContainer)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            InfiniteProgressIndicator(modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Restoring workspace dependencies...",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // Action Controls: Start / Stop
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (serverStatus == ServerStatus.STOPPED || serverStatus == ServerStatus.ERROR) {
                            Button(
                                modifier = Modifier.weight(1f),
                                enabled = !isBusy && repoCloned,
                                onClick = {
                                    startServer(context, isLan = false, onShowSnackbar)
                                },
                                colors = ButtonDefaults.buttonColorsPrimary()
                            ) {
                                if (isSyncing) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        InfiniteProgressIndicator(modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Syncing…")
                                    }
                                } else {
                                    Text("Start Local")
                                }
                            }

                            Button(
                                modifier = Modifier.weight(1f),
                                enabled = !isBusy && repoCloned,
                                onClick = {
                                    startServer(context, isLan = true, onShowSnackbar)
                                }
                            ) {
                                if (isSyncing) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        InfiniteProgressIndicator(modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Syncing…")
                                    }
                                } else {
                                    Text("Start LAN")
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    modifier = Modifier.weight(1f),
                                    enabled = !isBusy && repoImported && serverStatus == ServerStatus.RUNNING,
                                    onClick = {
                                        FreeLLMServerService.restartServer(context, isLan = isLanMode)
                                        onShowSnackbar("Restarting FreeLLMAPI server…")
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        color = Color(0xFFFF9500),
                                        contentColor = Color.White
                                    )
                                ) {
                                    Text("Restart Server")
                                }

                                Button(
                                    modifier = Modifier.weight(1f),
                                    enabled = !isBusy && repoImported,
                                    onClick = {
                                        val stopIntent = Intent(context, FreeLLMServerService::class.java).apply {
                                            action = FreeLLMServerService.ACTION_STOP
                                        }
                                        context.startService(stopIntent)
                                        onShowSnackbar("Server stopped")
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        color = Color(0xFFFF3B30),
                                        contentColor = Color.White
                                    )
                                ) {
                                    Text("Stop Server")
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isBusy && repoImported,
                        onClick = {
                            val forceStopIntent = Intent(context, FreeLLMServerService::class.java).apply {
                                action = FreeLLMServerService.ACTION_FORCE_STOP
                            }
                            context.startService(forceStopIntent)
                            onShowSnackbar("Force-stopped all FreeLLMAPI instances")
                        },
                        colors = ButtonDefaults.buttonColors(
                            color = Color(0xFF8E8E93).copy(alpha = 0.22f),
                            contentColor = Color(0xFFFF453A)
                        )
                    ) {
                        Text("Force Stop All Instances")
                    }
                }
            }
        }


        // 4. Repository Location & Inspection Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cornerRadius,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Repository Setup",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )

                        if (!repoCloned) {
                            Button(
                                enabled = !isBusy && serverStatus != ServerStatus.RUNNING && serverStatus != ServerStatus.STARTING,
                                onClick = {
                                    // Clone directly into the internal workspace — no SD card needed.
                                    scope.launch(Dispatchers.IO) {
                                        isCloning = true
                                        val dest = RepositoryManager.getInternalWorkspaceDir(context)
                                        dest.mkdirs()
                                        // Clear any stale contents before cloning.
                                        dest.listFiles()?.forEach { it.deleteRecursively() }
                                        val res = GitManager.cloneRepository(
                                            remoteUrl = "https://github.com/tashfeenahmed/freellmapi.git",
                                            destDir = dest,
                                            context = context,
                                            onProgress = { msg ->
                                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                    cloneProgressMsg = msg
                                                }
                                            }
                                        )
                                        withContext(Dispatchers.Main) {
                                            isCloning = false
                                            if (res.success) {
                                                onShowSnackbar("Repository cloned successfully.")
                                                repoCloned = File(dest, "package.json").exists()
                                                if (repoCloned) {
                                                    // Persist selection so startServer() can locate the workspace on restart.
                                                    RepositoryManager.saveRepoSelection(context, null, dest.absolutePath)
                                                    savedPath = dest.absolutePath
                                                    savedUri = null
                                                }
                                            } else {
                                                onShowSnackbar("Clone failed: ${res.message}")
                                            }
                                        }
                                    }
                                }
                            ) {
                                if (isCloning) {
                                    InfiniteProgressIndicator(modifier = Modifier.size(16.dp))
                                } else {
                                    Text("Clone Repository")
                                }
                            }
                        } else {
                            Button(
                                enabled = !isBusy && serverStatus != ServerStatus.RUNNING && serverStatus != ServerStatus.STARTING,
                                colors = ButtonDefaults.buttonColors(
                                    color = Color(0xFFFF453A).copy(alpha = 0.15f),
                                    contentColor = Color(0xFFFF453A)
                                ),
                                onClick = {
                                    showClearRepoDialog = true
                                }
                            ) {
                                Text("Clear Repository")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = if (repoCloned) "Repository cloned to internal storage." else "No repository cloned yet. Tap 'Clone Repository' to download FreeLLMAPI.",
                        fontSize = 13.sp,
                        color = if (repoCloned) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceSecondary
                    )

                    if (repoCloned) {
                        gitBranchInfo?.let {
                            Text(
                                text = "Git: $it",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                        }
                        updateCheckResult?.let { updateInfo ->
                            if (updateInfo.hasUpdate) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { showChangelogDialog = true }
                                        .padding(vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "⚡ New remote version available (${updateInfo.remoteCommit})",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        textDecoration = TextDecoration.Underline,
                                        color = if (isDark) Color(0xFFFFD591) else Color(0xFFD46B08)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Maintenance actions: Install Dependencies & Git Update
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            modifier = Modifier.weight(1f),
                            enabled = !isBusy && repoCloned,
                            onClick = {
                                val serviceIntent = Intent(context, FreeLLMServerService::class.java).apply {
                                    action = FreeLLMServerService.ACTION_INSTALL_DEPS
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    context.startForegroundService(serviceIntent)
                                } else {
                                    context.startService(serviceIntent)
                                }
                                onShowSnackbar("Installing dependencies in background...")
                            }
                        ) {
                            if (isInstallingDeps) {
                                InfiniteProgressIndicator(modifier = Modifier.size(16.dp))
                            } else {
                                Text("Install Deps")
                            }
                        }

                        val hasUpdate = updateCheckResult?.hasUpdate == true

                        Button(
                            modifier = Modifier.weight(1f),
                            enabled = !isBusy && !isCheckingGitUpdate && repoCloned,
                            onClick = {
                                if (hasUpdate) {
                                    triggerRepoUpdate()
                                } else {
                                    checkGitUpdates(userInitiated = true)
                                }
                            }
                        ) {
                            if (isUpdatingGit || isCheckingGitUpdate) {
                                InfiniteProgressIndicator(modifier = Modifier.size(16.dp))
                            } else {
                                Text(if (hasUpdate) "Update Repo" else "Check Updates", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // 5. Model Commit History Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = repoImported) { onOpenModelHistory() },
                cornerRadius = cornerRadius,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .alpha(if (repoImported) 1f else 0.45f),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "📜 Model Commit History",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tracking of added & removed models across commits",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                    }

                    Button(
                        enabled = repoImported,
                        onClick = { onOpenModelHistory() }
                    ) {
                        Text("Model Commit History")
                    }
                }
            }
        }

        // 5.5 Providers & Models Directory Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = repoImported) { onOpenProviderDirectory() },
                cornerRadius = cornerRadius,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .alpha(if (repoImported) 1f else 0.45f),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "🔑 Providers & Models Directory",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Coverage tracking, key status & full model inventory by provider",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                    }

                    Button(
                        enabled = repoImported,
                        onClick = { onOpenProviderDirectory() }
                    ) {
                        Text("Directory")
                    }
                }
            }
        }

        // 6. Failover & Timeout Budget Card (Strictly visible only when server is actively running)
        if (serverStatus == ServerStatus.RUNNING) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = cornerRadius,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "⏱️ Failover & Timeout Budget",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Total budget across model fallback attempts",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                                )
                            }
                            val currentMs = fallbackBudgetMs ?: FallbackBudgetManager.DEFAULT_BUDGET_MS
                            val displayStr = when {
                                currentMs >= 60_000L && currentMs % 60_000L == 0L -> "${currentMs / 1000}s (${currentMs / 60_000L}m)"
                                currentMs >= 60_000L -> "${currentMs / 1000}s (${String.format(java.util.Locale.US, "%.1fm", currentMs / 60000f)})"
                                else -> "${currentMs / 1000}s"
                            }
                            Text(
                                text = displayStr,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF007AFF)
                            )
                        }

                        val currentMs = fallbackBudgetMs ?: FallbackBudgetManager.DEFAULT_BUDGET_MS
                        val row1 = listOf(45_000L to "45s (Default)", 90_000L to "90s", 120_000L to "2 min")
                        val row2 = listOf(180_000L to "3 min", 300_000L to "5 min")

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row1.forEach { (ms, label) ->
                                val isSelected = currentMs == ms
                                Button(
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        fallbackBudgetMs = ms
                                        scope.launch {
                                            FallbackBudgetManager.setBudgetMs(context, ms)
                                            onShowSnackbar("Failover budget set to $label")
                                        }
                                    },
                                    colors = if (isSelected) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(
                                        color = MiuixTheme.colorScheme.surfaceContainer,
                                        contentColor = MiuixTheme.colorScheme.onSurface
                                    )
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row2.forEach { (ms, label) ->
                                val isSelected = currentMs == ms
                                Button(
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        fallbackBudgetMs = ms
                                        scope.launch {
                                            FallbackBudgetManager.setBudgetMs(context, ms)
                                            onShowSnackbar("Failover budget set to $label")
                                        }
                                    },
                                    colors = if (isSelected) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(
                                        color = MiuixTheme.colorScheme.surfaceContainer,
                                        contentColor = MiuixTheme.colorScheme.onSurface
                                    )
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }

                            val isCustom = (row1 + row2).none { it.first == currentMs }
                            Button(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    customBudgetInput = (currentMs / 1000).toString()
                                    showCustomBudgetDialog = true
                                },
                                colors = if (isCustom) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(
                                    color = MiuixTheme.colorScheme.surfaceContainer,
                                    contentColor = MiuixTheme.colorScheme.onSurface
                                )
                            ) {
                                Text(
                                    text = if (isCustom) "Custom*" else "Custom…",
                                    fontSize = 12.sp,
                                    fontWeight = if (isCustom) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. Server Analytics & Insights Card (Strictly visible only when server is actively running)
        if (serverStatus == ServerStatus.RUNNING) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = repoImported) { onOpenAnalytics() },
                    cornerRadius = cornerRadius,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "📊 Server Analytics & Insights",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Live request stats, tokens, cost savings, and top models",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                            )
                        }

                        Button(
                            enabled = repoImported,
                            onClick = onOpenAnalytics
                        ) {
                            Text("Open Analytics")
                        }
                    }
                }
            }
        }
    }

    updateCheckResult?.let { updateInfo ->
        if (updateInfo.hasUpdate) {
            val commitCount = updateInfo.commits.size
            OverlayDialog(
                show = showChangelogDialog,
                title = if (commitCount > 0) "Changelog ($commitCount new ${if (commitCount == 1) "commit" else "commits"})" else "Repository Update",
                summary = "${updateInfo.localCommit} → ${updateInfo.remoteCommit} on ${updateInfo.branch}",
                onDismissRequest = { showChangelogDialog = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (updateInfo.commits.isNotEmpty()) {
                        Text(
                            text = "Commits to be applied:",
                            style = MiuixTheme.textStyles.headline1,
                            color = MiuixTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            updateInfo.commits.forEach { commit ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val baseUrl = updateInfo.remoteUrl?.trimEnd('/') ?: "https://github.com/tashfeenahmed/freellmapi"
                                            val commitUrl = "$baseUrl/commit/${commit.hash}"
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(commitUrl)).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                                context.startActivity(intent)
                                            } catch (e: Exception) {
                                                onShowSnackbar("Could not open commit: ${e.message}")
                                            }
                                        },
                                    cornerRadius = 10.dp
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${commit.hash} ↗",
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                textDecoration = TextDecoration.Underline,
                                                color = MiuixTheme.colorScheme.primary
                                            )
                                            commit.date?.let { d ->
                                                Text(
                                                    text = d,
                                                    fontSize = 11.sp,
                                                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                                                )
                                            }
                                        }
                                        Text(
                                            text = commit.shortMessage,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                        commit.author?.let { a ->
                                            Text(
                                                text = "by $a",
                                                fontSize = 11.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "A newer commit (${updateInfo.remoteCommit}) is available on ${updateInfo.branch} (current: ${updateInfo.localCommit}).",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val browserUrl = updateInfo.compareUrl ?: updateInfo.remoteUrl
                        if (!browserUrl.isNullOrEmpty()) {
                            TextButton(
                                text = "Open in Browser",
                                onClick = {
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(browserUrl)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        onShowSnackbar("Could not open browser: ${e.message}")
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        TextButton(
                            text = "Update Now",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = {
                                showChangelogDialog = false
                                triggerRepoUpdate()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    TextButton(
                        text = "Close",
                        onClick = { showChangelogDialog = false },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    // Folder Selection Choice Dialog (clone vs import)
    // (Folder-choice dialog removed: repository is now cloned directly into
    //  internal storage, so no SD-card folder selection is needed.)

    // Clear Repository Confirmation Dialog
    if (showClearRepoDialog) {
        OverlayDialog(
            show = showClearRepoDialog,
            title = "Clear Repository?",
            summary = "This will delete the cloned repository from internal storage. The server must be stopped first.",
            onDismissRequest = { showClearRepoDialog = false },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "All repository data in internal storage will be removed. You will need to clone again to use the app.",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            color = Color(0xFFFF453A).copy(alpha = 0.15f),
                            contentColor = Color(0xFFFF453A)
                        ),
                        onClick = {
                            showClearRepoDialog = false
                            scope.launch(Dispatchers.IO) {
                                val dir = RepositoryManager.getInternalWorkspaceDir(context)
                                dir.deleteRecursively()
                                dir.mkdirs()
                                withContext(Dispatchers.Main) {
                                    repoCloned = false
                                    onShowSnackbar("Repository cleared.")
                                }
                            }
                        }
                    ) {
                        Text("Clear")
                    }
                    TextButton(
                        text = "Cancel",
                        onClick = { showClearRepoDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // Clone Progress Dialog
    if (isCloning) {
        OverlayDialog(
            show = isCloning,
            title = "Cloning repository",
            summary = cloneDestPath,
            onDismissRequest = { /* no-op: clone in flight */ },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = cloneProgressMsg.ifEmpty { "Cloning…" },
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurface
                )
            }
        }
    }

    if (showCustomBudgetDialog) {
        OverlayDialog(
            show = showCustomBudgetDialog,
            title = "Custom Failover Budget",
            summary = "Set total fallback timeout before aborting (minimum 10s)",
            onDismissRequest = { showCustomBudgetDialog = false },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextField(
                    value = customBudgetInput,
                    onValueChange = { customBudgetInput = it.filter { ch -> ch.isDigit() } },
                    label = "Timeout (seconds)",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            val sec = customBudgetInput.toLongOrNull() ?: 45L
                            val ms = (sec * 1000L).coerceAtLeast(10_000L)
                            fallbackBudgetMs = ms
                            showCustomBudgetDialog = false
                            scope.launch {
                                FallbackBudgetManager.setBudgetMs(context, ms)
                                onShowSnackbar("Failover budget set to ${ms / 1000}s")
                            }
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "Cancel",
                        onClick = { showCustomBudgetDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "Save",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            val sec = customBudgetInput.toLongOrNull() ?: 45L
                            val ms = (sec * 1000L).coerceAtLeast(10_000L)
                            fallbackBudgetMs = ms
                            showCustomBudgetDialog = false
                            scope.launch {
                                FallbackBudgetManager.setBudgetMs(context, ms)
                                onShowSnackbar("Failover budget set to ${ms / 1000}s")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun EndpointRow(
    title: String,
    url: String,
    enabled: Boolean = true,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceSecondary
            )
            Text(
                text = url,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                color = MiuixTheme.colorScheme.primary
            )
        }

        Button(
            enabled = enabled,
            onClick = onCopy,
            modifier = Modifier.size(36.dp),
            insideMargin = PaddingValues(0.dp),
            minWidth = 36.dp,
            minHeight = 36.dp
        ) {
            Icon(
                imageVector = MiuixIcons.Copy,
                contentDescription = "Copy URL",
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("URL", text))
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

private fun startServer(context: Context, isLan: Boolean, onShowSnackbar: (String) -> Unit) {
    val savedPath = RepositoryManager.getSavedRepoPath(context)
    val savedUri = RepositoryManager.getSavedRepoUri(context)

    if (savedPath == null && savedUri == null) {
        onShowSnackbar("Please select your FreeLLMAPI folder first.")
        return
    }

    val intent = Intent(context, FreeLLMServerService::class.java).apply {
        action = FreeLLMServerService.ACTION_START
        putExtra(FreeLLMServerService.EXTRA_IS_LAN, isLan)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
    onShowSnackbar("Starting ${if (isLan) "LAN" else "Local"} server…")
}
