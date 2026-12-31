package com.cramqin.freellmnative.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.cramqin.freellmnative.R
import com.cramqin.freellmnative.repo.GitManager
import com.cramqin.freellmnative.repo.RepositoryManager
import com.cramqin.freellmnative.runtime.NodeRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class ServerStatus {
    STOPPED,
    STARTING,
    RUNNING,
    ERROR
}

/**
 * Android Foreground Service managing the FreeLLMAPI background server process.
 * Holds a partial wake-lock to prevent CPU sleep when screen is off, and maintains a persistent
 * ongoing notification showing the :5173 Web UI address with browser launch and Stop / Install Deps / Update actions.
 */
data class LiveHopInfo(
    val attempt: Int,
    val platform: String,
    val model: String,
    val outcome: String, // "in_progress", "failed", "ok"
    val error: String? = null,
    val durationMs: Long? = null,
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class LiveRuntimeState(
    val isRunning: Boolean = false,
    val requestId: String? = null,
    val status: String = "IDLE", // "IDLE", "IN_PROGRESS", "HOPPING", "COMPLETED"
    val currentPlatform: String = "",
    val currentModel: String = "",
    val requestedModel: String? = null,
    val attempt: Int = 1,
    val startedAtMs: Long = 0L,
    val hops: List<LiveHopInfo> = emptyList(),
    val latencyMs: Long? = null,
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
    val lastCompletedAtMs: Long = 0L
)

class FreeLLMServerService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile
    private var isIntentionalStop = false
    @Volatile
    private var isRestarting = false
    private val recentCrashTimestamps = mutableListOf<Long>()

    private var liveWatchdogJob: Job? = null

    companion object {
        private val _liveRuntimeState = MutableStateFlow(LiveRuntimeState())
        val liveRuntimeState: StateFlow<LiveRuntimeState> = _liveRuntimeState.asStateFlow()

        @Volatile
        private var lastOutputTimestampMs = 0L

        fun parseLiveRuntimeEvent(line: String) {
            val clean = line.replace("\u001B\\[[;\\d]*m".toRegex(), "")
            lastOutputTimestampMs = System.currentTimeMillis()

            // 1. Detect immediate client cancellations & disconnects across all surfaces (Proxy, Anthropic, Responses, FallbackLoop)
            if (clean.contains("client disconnected", ignoreCase = true) ||
                clean.contains("upstream canceled", ignoreCase = true) ||
                clean.contains("request canceled", ignoreCase = true) ||
                clean.contains("client aborted", ignoreCase = true) ||
                clean.contains("client_abort", ignoreCase = true) ||
                clean.contains("dropping attempt without benching", ignoreCase = true) ||
                clean.contains("stopping without benching", ignoreCase = true) ||
                clean.contains("stream interrupted", ignoreCase = true)) {
                val current = _liveRuntimeState.value
                if (current.isRunning) {
                    val updatedHops = current.hops.map { h ->
                        if (h.outcome == "in_progress") h.copy(outcome = "cancelled", error = "Client stopped") else h
                    }
                    _liveRuntimeState.value = current.copy(
                        isRunning = false,
                        status = "STOPPED",
                        hops = updatedHops,
                        lastCompletedAtMs = System.currentTimeMillis()
                    )
                    android.util.Log.d("FreeLLMAPI_Live", "Live prompt cancelled/stopped by client")
                }
                return
            }

            // 2. Detect routing exhaustion or all models exhausted
            if (clean.contains("routing exhausted", ignoreCase = true) ||
                clean.contains("breaker tripped", ignoreCase = true) ||
                clean.contains("all models failed", ignoreCase = true) ||
                clean.contains("stopping failover", ignoreCase = true)) {
                val current = _liveRuntimeState.value
                if (current.isRunning) {
                    val updatedHops = current.hops.map { h ->
                        if (h.outcome == "in_progress") h.copy(outcome = "failed", error = "Exhausted") else h
                    }
                    _liveRuntimeState.value = current.copy(
                        isRunning = false,
                        status = "FAILED",
                        hops = updatedHops,
                        lastCompletedAtMs = System.currentTimeMillis()
                    )
                    android.util.Log.d("FreeLLMAPI_Live", "Live prompt routing exhausted/failed")
                }
                return
            }

            // 3. Match structured telemetry lines from [Proxy], [Responses], [Anthropic], or general [API]
            val proxyIdx = listOf("[Proxy]", "[Responses]", "[Anthropic]").firstNotNullOfOrNull { tag ->
                clean.indexOf(tag, ignoreCase = true).takeIf { it >= 0 }
            } ?: return
            val relevant = clean.substring(proxyIdx).trim()
            try {
                val parts = relevant.split("\\s+".toRegex())
                if (parts.size < 6) return
                val event = parts[2].lowercase() // start | next | fail | ok
                val reqId = parts[3]
                val attemptStr = parts[4].removePrefix("a")
                val attemptNum = (attemptStr.toIntOrNull() ?: 0) + 1
                val platform = parts[5]
                val model = if (parts.size > 7 && parts[6] == "-") parts[7] else parts.getOrElse(6) { "unknown" }
                val optStartIndex = if (parts.size > 7 && parts[6] == "-") 8 else 7

                var requestedModel: String? = null
                var errorMsg: String? = null
                var latMs: Long? = null
                var inTokens: Int? = null
                var outTokens: Int? = null

                for (i in optStartIndex until parts.size) {
                    val p = parts[i]
                    if (p.startsWith("req=")) {
                        requestedModel = p.removePrefix("req=")
                    } else if (p.startsWith("lat=")) {
                        latMs = p.removePrefix("lat=").removeSuffix("ms").toLongOrNull()
                    } else if (p.startsWith("in=")) {
                        inTokens = p.removePrefix("in=").toIntOrNull()
                    } else if (p.startsWith("out=")) {
                        outTokens = p.removePrefix("out=").toIntOrNull()
                    } else if (p.startsWith("err=")) {
                        errorMsg = parts.subList(i, parts.size).joinToString(" ").removePrefix("err=").trim('"')
                        break
                    }
                }

                val current = _liveRuntimeState.value
                when (event) {
                    "start" -> {
                        val hop = LiveHopInfo(attempt = attemptNum, platform = platform, model = model, outcome = "in_progress", inputTokens = inTokens)
                        _liveRuntimeState.value = LiveRuntimeState(
                            isRunning = true,
                            requestId = reqId,
                            status = "IN_PROGRESS",
                            currentPlatform = platform,
                            currentModel = model,
                            requestedModel = requestedModel ?: model,
                            attempt = attemptNum,
                            startedAtMs = System.currentTimeMillis(),
                            hops = listOf(hop),
                            inputTokens = inTokens,
                            outputTokens = null
                        )
                    }
                    "next" -> {
                        val updatedHops = current.hops.toMutableList()
                        if (updatedHops.isNotEmpty() && updatedHops.last().outcome == "in_progress") {
                            val lastIdx = updatedHops.size - 1
                            updatedHops[lastIdx] = updatedHops[lastIdx].copy(
                                outcome = "failed",
                                error = updatedHops[lastIdx].error ?: errorMsg ?: "Failover"
                            )
                        }
                        updatedHops.add(LiveHopInfo(attempt = attemptNum, platform = platform, model = model, outcome = "in_progress", inputTokens = inTokens))
                        _liveRuntimeState.value = current.copy(
                            isRunning = true,
                            requestId = reqId,
                            status = "HOPPING",
                            currentPlatform = platform,
                            currentModel = model,
                            attempt = attemptNum,
                            hops = updatedHops,
                            inputTokens = inTokens ?: current.inputTokens
                        )
                    }
                    "fail" -> {
                        val updatedHops = if (current.hops.any { it.attempt == attemptNum }) {
                            current.hops.map { h ->
                                if (h.attempt == attemptNum) h.copy(outcome = "failed", error = errorMsg) else h
                            }
                        } else {
                            current.hops + LiveHopInfo(attempt = attemptNum, platform = platform, model = model, outcome = "failed", error = errorMsg)
                        }
                        _liveRuntimeState.value = current.copy(
                            status = "HOPPING",
                            hops = updatedHops,
                            lastCompletedAtMs = System.currentTimeMillis()
                        )
                    }
                    "ok" -> {
                        val updatedHops = if (current.hops.any { it.attempt == attemptNum }) {
                            current.hops.map { h ->
                                if (h.attempt == attemptNum) h.copy(
                                    outcome = "ok",
                                    durationMs = latMs,
                                    inputTokens = inTokens,
                                    outputTokens = outTokens
                                ) else h
                            }
                        } else {
                            current.hops + LiveHopInfo(
                                attempt = attemptNum,
                                platform = platform,
                                model = model,
                                outcome = "ok",
                                durationMs = latMs,
                                inputTokens = inTokens,
                                outputTokens = outTokens
                            )
                        }
                        _liveRuntimeState.value = current.copy(
                            isRunning = false,
                            status = "COMPLETED",
                            currentPlatform = platform,
                            currentModel = model,
                            hops = updatedHops,
                            latencyMs = latMs,
                            inputTokens = inTokens ?: current.inputTokens,
                            outputTokens = outTokens ?: current.outputTokens,
                            lastCompletedAtMs = System.currentTimeMillis()
                        )
                    }
                }
                android.util.Log.d("FreeLLMAPI_Live", "Live event: $event a$attemptNum $platform:$model in=${_liveRuntimeState.value.inputTokens} out=${_liveRuntimeState.value.outputTokens} status=${_liveRuntimeState.value.status}")
            } catch (e: Exception) {
                android.util.Log.e("FreeLLMAPI_Live", "Error parsing live event", e)
            }
        }

        fun initLastCompletedFromDatabase(context: Context) {
            if (_liveRuntimeState.value.isRunning || _liveRuntimeState.value.lastCompletedAtMs > 0L) return
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val dbFile = FallbackBudgetManager.getDatabaseFile(context) ?: return@launch
                    if (!dbFile.exists()) return@launch
                    val db = android.database.sqlite.SQLiteDatabase.openDatabase(
                        dbFile.absolutePath,
                        null,
                        android.database.sqlite.SQLiteDatabase.OPEN_READONLY
                    )
                    val cursor = db.rawQuery(
                        "SELECT platform, model, latency_ms, input_tokens, output_tokens, status FROM requests ORDER BY id DESC LIMIT 1",
                        null
                    )
                    if (cursor.moveToFirst()) {
                        val platform = cursor.getString(0) ?: ""
                        val model = cursor.getString(1) ?: ""
                        val latency = cursor.getLong(2)
                        val inTok = cursor.getInt(3)
                        val outTok = cursor.getInt(4)
                        val statusStr = cursor.getString(5) ?: "success"

                        if (!_liveRuntimeState.value.isRunning && _liveRuntimeState.value.lastCompletedAtMs == 0L) {
                            _liveRuntimeState.value = LiveRuntimeState(
                                isRunning = false,
                                status = if (statusStr == "success") "COMPLETED" else "FAILED",
                                currentPlatform = platform,
                                currentModel = model,
                                latencyMs = latency,
                                inputTokens = inTok,
                                outputTokens = outTok,
                                lastCompletedAtMs = System.currentTimeMillis()
                            )
                            android.util.Log.d("FreeLLMAPI_Live", "Seeded latest request from DB: $platform:$model in=$inTok out=$outTok")
                        }
                    }
                    cursor.close()
                    db.close()
                } catch (e: Exception) {
                    android.util.Log.w("FreeLLMAPI_Live", "Could not seed latest request from DB: ${e.message}")
                }
            }
        }

        fun forceNextModel(context: Context, onResult: ((Boolean, String) -> Unit)? = null) {
            val scope = CoroutineScope(Dispatchers.IO)
            scope.launch {
                try {
                    val url = java.net.URL("http://127.0.0.1:3001/api/runtime/force-next")
                    val conn = url.openConnection() as java.net.HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 3000
                    conn.readTimeout = 3000
                    conn.doOutput = true
                    val code = conn.responseCode
                    val resp = if (code in 200..299) {
                        conn.inputStream.bufferedReader().readText()
                    } else {
                        conn.errorStream?.bufferedReader()?.readText() ?: "HTTP $code"
                    }
                    val json = org.json.JSONObject(resp)
                    val success = json.optBoolean("success", false)
                    val msg = json.optString("message", if (success) "Skipping to next model..." else "No active model")
                    withContext(Dispatchers.Main) {
                        onResult?.invoke(success, msg)
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        onResult?.invoke(false, e.message ?: "Failed to connect")
                    }
                }
            }
        }

        const val ACTION_START = "com.cramqin.freellmnative.action.START_SERVER"
        const val ACTION_STOP = "com.cramqin.freellmnative.action.STOP_SERVER"
        const val ACTION_RESTART = "com.cramqin.freellmnative.action.RESTART_SERVER"
        const val ACTION_FORCE_STOP = "com.cramqin.freellmnative.action.FORCE_STOP"
        const val ACTION_INSTALL_DEPS = "com.cramqin.freellmnative.action.INSTALL_DEPS"
        const val ACTION_UPDATE_REPO = "com.cramqin.freellmnative.action.UPDATE_REPO"

        const val EXTRA_IS_LAN = "extra_is_lan"
        private const val NOTIFICATION_ID = 4515
        const val NOTIFICATION_ID_UPDATE = 4516
        private const val CHANNEL_ID = "freellmapi_server_live"
        const val CHANNEL_ID_UPDATES = "freellmapi_updates"

        private val _serverStatus = MutableStateFlow(ServerStatus.STOPPED)
        val serverStatus: StateFlow<ServerStatus> = _serverStatus.asStateFlow()

        /** Public setter so UI flows (e.g. rollback before/after) can mirror status changes. */
        fun setServerStatus(status: ServerStatus) {
            _serverStatus.value = status
        }

        private val _isLanMode = MutableStateFlow(false)
        val isLanMode: StateFlow<Boolean> = _isLanMode.asStateFlow()

        private val _isInstallingDeps = MutableStateFlow(false)
        val isInstallingDeps: StateFlow<Boolean> = _isInstallingDeps.asStateFlow()

        private val _isUpdatingGit = MutableStateFlow(false)
        val isUpdatingGit: StateFlow<Boolean> = _isUpdatingGit.asStateFlow()

        private val _isCheckingGit = MutableStateFlow(false)
        val isCheckingGit: StateFlow<Boolean> = _isCheckingGit.asStateFlow()

        fun setIsCheckingGit(checking: Boolean) {
            _isCheckingGit.value = checking
        }

        private val _recentLogs = MutableStateFlow<List<String>>(emptyList())
        val recentLogs: StateFlow<List<String>> = _recentLogs.asStateFlow()

        private val _latestUpdateCommit = MutableStateFlow<String?>(null)
        val latestUpdateCommit: StateFlow<String?> = _latestUpdateCommit.asStateFlow()

        private val _latestUpdateCheckResult = MutableStateFlow<com.cramqin.freellmnative.repo.GitUpdateCheckResult?>(null)
        val latestUpdateCheckResult: StateFlow<com.cramqin.freellmnative.repo.GitUpdateCheckResult?> = _latestUpdateCheckResult.asStateFlow()

        private val _lastUpdateCheckTimestamp = MutableStateFlow(0L)
        val lastUpdateCheckTimestamp: StateFlow<Long> = _lastUpdateCheckTimestamp.asStateFlow()

        fun initLastCheckTimestamp(context: Context) {
            val saved = com.cramqin.freellmnative.ui.state.AppPreferences.getLastUpdateCheckTimestamp(context)
            if (saved > 0L) {
                _lastUpdateCheckTimestamp.value = saved
            }
        }

        @Volatile
        var currentServiceInstance: FreeLLMServerService? = null

        fun setUpdateAvailable(commit: String?) {
            _latestUpdateCommit.value = commit
            if (commit == null) {
                if (_latestUpdateCheckResult.value?.hasUpdate == true) {
                    val current = _latestUpdateCheckResult.value
                    if (current != null) {
                        _latestUpdateCheckResult.value = current.copy(hasUpdate = false)
                    }
                }
                currentServiceInstance?.let { cancelUpdateNotification(it.applicationContext) }
            }
            currentServiceInstance?.updateRunningNotification()
        }

        fun ensureUpdateChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java)
                val channel = NotificationChannel(
                    CHANNEL_ID_UPDATES,
                    "Repository Updates",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Notifications when new FreeLLMAPI repository updates are available"
                    setShowBadge(true)
                }
                manager?.createNotificationChannel(channel)
            }
        }

        fun showUpdateNotification(context: Context, result: com.cramqin.freellmnative.repo.GitUpdateCheckResult) {
            if (!result.hasUpdate || result.remoteCommit.isNullOrEmpty()) return
            ensureUpdateChannel(context)

            val managerIntent = Intent(context, com.cramqin.freellmnative.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pManagerIntent = PendingIntent.getActivity(
                context,
                30,
                managerIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val count = result.commits.size
            val title = "Update Available • FreeLLMAPI"
            val collapsedText = if (count > 0) {
                "$count new ${if (count == 1) "commit" else "commits"} on ${result.branch}"
            } else {
                "New commit ${result.remoteCommit} available on ${result.branch}"
            }

            val commitsPreview = if (result.commits.isNotEmpty()) {
                result.commits.take(4).joinToString("\n") { "• ${it.hash.take(7)}: ${it.shortMessage}" }
            } else {
                "Commit: ${result.remoteCommit}"
            }
            val expandedText = "New commits on ${result.branch}:\n$commitsPreview\n\nTap to open FreeLLMAPI Manager"

            val notification = NotificationCompat.Builder(context, CHANNEL_ID_UPDATES)
                .setContentTitle(title)
                .setContentText(collapsedText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
                .setSmallIcon(R.drawable.ic_quick_tile)
                .setContentIntent(pManagerIntent)
                .setOngoing(false)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()

            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(NOTIFICATION_ID_UPDATE, notification)
        }

        fun cancelUpdateNotification(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.cancel(NOTIFICATION_ID_UPDATE)
        }

        fun setUpdateCheckResult(context: Context, result: com.cramqin.freellmnative.repo.GitUpdateCheckResult?) {
            val now = System.currentTimeMillis()
            _latestUpdateCheckResult.value = result
            _lastUpdateCheckTimestamp.value = now
            com.cramqin.freellmnative.ui.state.AppPreferences.setLastUpdateCheckTimestamp(context, now)
            val remoteCommit = result?.remoteCommit.takeIf { result?.hasUpdate == true }
            val branch = result?.branch.takeIf { result?.hasUpdate == true }
            val localCommit = result?.localCommit?.takeIf { result?.hasUpdate == true && it != "unknown" }
            setUpdateAvailable(remoteCommit)
            val hasUpdate = result?.hasUpdate == true
            com.cramqin.freellmnative.ui.state.AppPreferences.setUpdateAvailable(context, hasUpdate, remoteCommit, branch, localCommit)
            if (hasUpdate) {
                showUpdateNotification(context, result)
            } else {
                cancelUpdateNotification(context)
            }
        }

        fun setUpdateCheckResult(result: com.cramqin.freellmnative.repo.GitUpdateCheckResult?) {
            currentServiceInstance?.let {
                setUpdateCheckResult(it.applicationContext, result)
            } ?: run {
                val now = System.currentTimeMillis()
                _latestUpdateCheckResult.value = result
                _lastUpdateCheckTimestamp.value = now
                setUpdateAvailable(result?.remoteCommit.takeIf { result?.hasUpdate == true })
            }
        }

        @Volatile
        var maxLogLines: Int = 1000

        fun appendLog(message: String) {
            android.util.Log.i("FreeLLMAPI", message)
            val current = _recentLogs.value.toMutableList()
            if (maxLogLines > 0 && current.size >= maxLogLines) {
                val excess = current.size - maxLogLines + 1
                for (i in 0 until excess) {
                    if (current.isNotEmpty()) current.removeAt(0)
                }
            }
            current.add(message)
            _recentLogs.value = current
        }

        fun clearLogs() {
            _recentLogs.value = emptyList()
        }

        fun getActiveDashboardUrl(isLan: Boolean = _isLanMode.value): String {
            return if (isLan) {
                val ip = NetworkHelper.wifiIpAddress.value
                if (!ip.isNullOrEmpty()) "http://$ip:5173" else "http://localhost:5173"
            } else {
                "http://localhost:5173"
            }
        }

        fun restartServer(context: Context, isLan: Boolean = _isLanMode.value) {
            val intent = Intent(context, FreeLLMServerService::class.java).apply {
                action = ACTION_RESTART
                putExtra(EXTRA_IS_LAN, isLan)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        currentServiceInstance = this
        maxLogLines = com.cramqin.freellmnative.ui.state.AppPreferences.getMaxLogLines(this)
        initLastCheckTimestamp(this)
        initLastCompletedFromDatabase(this)
        createNotificationChannel()
        NetworkHelper.startMonitoring(this)
        // POST_NOTIFICATIONS is granted via the standard system prompt when the
        // server first shows its persistent notification; root is no longer
        // required for the app's core functionality.
        // Listen to floating overlay visibility changes so notification action button label stays synced
        serviceScope.launch {
            com.cramqin.freellmnative.overlay.FloatingWindowService.isShowingState.collect {
                if (_serverStatus.value == ServerStatus.RUNNING || _serverStatus.value == ServerStatus.STARTING) {
                    updateRunningNotification()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val isLan = intent.getBooleanExtra(EXTRA_IS_LAN, false)
                startServer(isLan)
            }
            ACTION_RESTART -> {
                val isLan = intent.getBooleanExtra(EXTRA_IS_LAN, _isLanMode.value)
                restartServer(isLan)
            }
            ACTION_STOP -> {
                stopServer(isForce = false)
            }
            ACTION_FORCE_STOP -> {
                stopServer(isForce = true)
            }
            ACTION_INSTALL_DEPS -> {
                runInstallDepsFromService()
            }
            ACTION_UPDATE_REPO -> {
                runUpdateRepoFromService()
            }
        }
        return START_NOT_STICKY
    }

    private fun restartServer(isLan: Boolean) {
        isIntentionalStop = true
        isRestarting = true
        _serverStatus.value = ServerStatus.STARTING
        _isLanMode.value = isLan

        acquireWakeLockIfNeeded(isLan)
        startForegroundServiceWithNotification(
            collapsedText = "Restarting server…",
            expandedText = "Restarting FreeLLMAPI backend (:3001) and Vite Web UI (:5173)…"
        )

        liveWatchdogJob?.cancel()
        liveWatchdogJob = null
        _liveRuntimeState.value = LiveRuntimeState()
        synchronized(recentCrashTimestamps) {
            recentCrashTimestamps.clear()
        }
        appendLog("[Server] Restarting FreeLLMAPI in ${if (isLan) "LAN" else "Local"} mode...")

        serviceScope.launch(Dispatchers.IO) {
            try {
                NodeRuntime.forceStopAll(applicationContext) { line ->
                    appendLog(line)
                }
            } catch (e: Exception) {
                appendLog("[Server] Stop warning before restart: ${e.message}")
            }

            delay(1000L)

            withContext(Dispatchers.Main) {
                isIntentionalStop = false
                isRestarting = false
                _serverStatus.value = ServerStatus.STOPPED
                startServer(isLan)
            }
        }
    }

    private fun startServer(isLan: Boolean) {
        if (_serverStatus.value == ServerStatus.RUNNING || _serverStatus.value == ServerStatus.STARTING) {
            return
        }

        isIntentionalStop = false
        _serverStatus.value = ServerStatus.STARTING
        _isLanMode.value = isLan

        acquireWakeLockIfNeeded(isLan)
        startForegroundServiceWithNotification(
            collapsedText = getString(R.string.server_starting),
            expandedText = "Starting FreeLLMAPI backend (:3001) and Vite Web UI (:5173)…"
        )

        serviceScope.launch(Dispatchers.IO) {
            val workspace = RepositoryManager.getInternalWorkspaceDir(applicationContext)

            // Wait for workspace sync to complete if running
            if (RepositoryManager.isSyncing.value) {
                appendLog("[Server] Waiting for workspace synchronization to complete...")
                var waited = 0
                while (RepositoryManager.isSyncing.value && waited < 30) {
                    delay(500)
                    waited++
                }
            }

            // Always clean up any orphaned processes holding port 3001 or 5173 before starting
            if (NetworkHelper.isPortInUse(3001) || NetworkHelper.isPortInUse(5173)) {
                appendLog("[Server] Releasing existing processes on ports 3001 / 5173...")
                NodeRuntime.forceStopAll(applicationContext)
                delay(500)
            }

            appendLog("[Server] Starting FreeLLMAPI in ${if (isLan) "LAN" else "Local"} mode...")

            val started = NodeRuntime.startServerProcess(
                context = applicationContext,
                processId = "freellmapi_server",
                workspaceDir = workspace,
                isLan = isLan,
                onOutput = { line ->
                    appendLog(line)
                    parseLiveRuntimeEvent(line)
                    if (line.contains("Server running on") || line.contains("Proxy endpoint:") || line.contains("Local:")) {
                        _serverStatus.value = ServerStatus.RUNNING
                        startLiveRuntimeWatchdog()
                        updateRunningNotification()
                        serviceScope.launch(Dispatchers.IO) {
                            val savedPath = RepositoryManager.getSavedRepoPath(applicationContext) ?: ""
                            if (savedPath.isNotEmpty()) {
                                val check = com.cramqin.freellmnative.repo.GitManager.checkForUpdates(File(savedPath), applicationContext)
                                setUpdateCheckResult(applicationContext, check)
                                if (check.hasUpdate && !check.remoteCommit.isNullOrEmpty()) {
                                    updateRunningNotification()
                                }
                            }
                        }
                    }
                },
                onProcessExit = { pid, exitCode ->
                    handleProcessExit(pid, exitCode)
                }
            )

            if (!started) {
                _serverStatus.value = ServerStatus.ERROR
                updateNotification(
                    collapsedText = "Failed to start server",
                    expandedText = "Failed to start FreeLLMAPI server. Check Server Logs in the app."
                )
                releaseWakeLock()
            }
        }
    }

    private fun handleProcessExit(processId: String, exitCode: Int) {
        if (isIntentionalStop || isRestarting) return
        if (processId.endsWith("_backend")) {
            val watchdogEnabled = com.cramqin.freellmnative.ui.state.AppPreferences.getEnableWatchdog(applicationContext)
            if (!watchdogEnabled) {
                appendLog("[Server] Backend process exited unexpectedly (code $exitCode). ErrorProtect is disabled.")
                _serverStatus.value = ServerStatus.STOPPED
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }

            val now = System.currentTimeMillis()
            var loopDetected = false
            synchronized(recentCrashTimestamps) {
                recentCrashTimestamps.removeAll { now - it > 60_000L }
                recentCrashTimestamps.add(now)
                if (recentCrashTimestamps.size >= 3) {
                    loopDetected = true
                }
            }

            if (loopDetected) {
                appendLog("[Watchdog] ErrorProtect: Repeated crashes detected (3 in 60s). Stopping auto-restart to prevent crash loop. Check Server Logs.")
                _serverStatus.value = ServerStatus.ERROR
                updateNotification(
                    collapsedText = "Server crashed repeatedly • Check logs",
                    expandedText = "ErrorProtect detected repeated backend crashes (3 in 60s). Auto-restart halted to protect device. Inspect Server Logs in Manager."
                )
                releaseWakeLock()
            } else {
                appendLog("[Watchdog] ErrorProtect: Backend process exited (code $exitCode). Auto-restarting in 2s...")
                _serverStatus.value = ServerStatus.STARTING
                updateNotification(
                    collapsedText = "Backend crashed • Restarting…",
                    expandedText = "ErrorProtect detected backend exit (code $exitCode). Automatically restarting FreeLLMAPI backend..."
                )
                serviceScope.launch(Dispatchers.IO) {
                    delay(2000L)
                    if (!isIntentionalStop) {
                        NodeRuntime.forceStopAll(applicationContext)
                        delay(500L)
                        startServer(_isLanMode.value)
                    }
                }
            }
        }
    }

    private fun startLiveRuntimeWatchdog() {
        liveWatchdogJob?.cancel()
        liveWatchdogJob = serviceScope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(2000L)
                val current = _liveRuntimeState.value
                if (current.isRunning) {
                    val now = System.currentTimeMillis()
                    val totalDuration = if (current.startedAtMs > 0L) now - current.startedAtMs else 0L
                    val timeSinceOutput = if (lastOutputTimestampMs > 0L) now - lastOutputTimestampMs else totalDuration
                    val isStuckHopping = current.status == "HOPPING" && (now - current.lastCompletedAtMs > 12_000L)
                    val isSilentDisconnect = timeSinceOutput > 30_000L
                    val isHardTimeout = totalDuration > 120_000L

                    if (isStuckHopping || isSilentDisconnect || isHardTimeout) {
                        val outcome = if (isStuckHopping) "failed" else if (isSilentDisconnect) "disconnected" else "timeout"
                        val updatedHops = current.hops.map { h ->
                            if (h.outcome == "in_progress") h.copy(outcome = outcome, error = "Watchdog: $outcome") else h
                        }
                        _liveRuntimeState.value = current.copy(
                            isRunning = false,
                            status = if (isStuckHopping) "FAILED" else if (isSilentDisconnect) "STOPPED" else "TIMEOUT",
                            hops = updatedHops,
                            lastCompletedAtMs = now
                        )
                        android.util.Log.w("FreeLLMAPI_Live", "LiveRuntime Watchdog cleared stalled state ($outcome)")
                    }
                }
            }
        }
    }

    private fun stopServer(isForce: Boolean = false) {
        isIntentionalStop = true
        isRestarting = false
        liveWatchdogJob?.cancel()
        liveWatchdogJob = null
        _liveRuntimeState.value = LiveRuntimeState()
        synchronized(recentCrashTimestamps) {
            recentCrashTimestamps.clear()
        }
        if (isForce) {
            appendLog("[Server] Force-stopping FreeLLMAPI...")
        } else {
            appendLog("[Server] Stopping FreeLLMAPI...")
        }
        _serverStatus.value = ServerStatus.STOPPED
        serviceScope.launch(Dispatchers.IO) {
            try {
                NodeRuntime.forceStopAll(applicationContext) { line ->
                    appendLog(line)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    releaseWakeLock()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun runInstallDepsFromService() {
        if (_isInstallingDeps.value) return
        _isInstallingDeps.value = true

        val wasRunning = _serverStatus.value == ServerStatus.RUNNING || _serverStatus.value == ServerStatus.STARTING
        val wasLan = _isLanMode.value

        acquireWakeLockIfNeeded(wasLan)
        startForegroundServiceWithNotification(
            collapsedText = "Installing dependencies (npm install)…",
            expandedText = "Running npm install --no-audit --no-fund in internal workspace…"
        )

        serviceScope.launch(Dispatchers.IO) {
            try {
                if (wasRunning || NetworkHelper.isPortInUse(3001) || NetworkHelper.isPortInUse(5173)) {
                    isIntentionalStop = true
                    appendLog("[Server] Stopping FreeLLMAPI before dependency installation...")
                    _serverStatus.value = ServerStatus.STOPPED
                    NodeRuntime.forceStopAll(applicationContext)
                    delay(600)
                }

                val savedPath = RepositoryManager.getSavedRepoPath(applicationContext) ?: ""
                val workspace = RepositoryManager.getInternalWorkspaceDir(applicationContext)
                if (savedPath.isNotEmpty()) {
                    RepositoryManager.syncToInternalWorkspace(applicationContext, File(savedPath)) { msg ->
                        appendLog("[Sync] $msg")
                    }
                }
                appendLog("[npm] Running: npm install --no-audit --no-fund")
                val res = NodeRuntime.installDependencies(applicationContext, workspace) { line ->
                    appendLog(line)
                }
                if (res.exitCode == 0) {
                    appendLog("[npm] Dependencies installed successfully.")
                } else {
                    appendLog("[npm] Dependencies installation finished (code ${res.exitCode})")
                }
            } finally {
                _isInstallingDeps.value = false
                if (wasRunning) {
                    appendLog("[Server] Restarting FreeLLMAPI after dependency installation...")
                    startServer(wasLan)
                } else {
                    releaseWakeLock()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun runUpdateRepoFromService() {
        if (_isUpdatingGit.value) return
        val savedPath = RepositoryManager.getSavedRepoPath(applicationContext) ?: ""
        if (savedPath.isEmpty()) return

        _isUpdatingGit.value = true
        val wasRunning = _serverStatus.value == ServerStatus.RUNNING || _serverStatus.value == ServerStatus.STARTING
        val wasLan = _isLanMode.value

        acquireWakeLockIfNeeded(wasLan)
        startForegroundServiceWithNotification(
            collapsedText = "Updating repository (git pull)…",
            expandedText = "Pulling latest commits and updating dependencies…"
        )

        serviceScope.launch(Dispatchers.IO) {
            try {
                if (wasRunning || NetworkHelper.isPortInUse(3001) || NetworkHelper.isPortInUse(5173)) {
                    isIntentionalStop = true
                    appendLog("[Server] Stopping FreeLLMAPI before updating repository...")
                    _serverStatus.value = ServerStatus.STOPPED
                    NodeRuntime.forceStopAll(applicationContext)
                    delay(600)
                }

                appendLog("[Git] Running git pull --ff-only...")
                val res = GitManager.pullFastForwardOnly(File(savedPath), applicationContext) { line ->
                    appendLog(line)
                }
                if (res.success) {
                    if (NodeRuntime.findSuBinary() != null) {
                        // Root: the pull reset the external tree, so re-sync it into the workspace.
                        RepositoryManager.syncToInternalWorkspace(applicationContext, File(savedPath)) { msg ->
                            appendLog("[Sync] $msg")
                        }
                    } else {
                        // The JGit pull already moved the internal worktree to the new
                        // commit; re-patching it is enough (the external clone is stale, so we
                        // must NOT re-sync source from it or the update would be reverted).
                        RepositoryManager.refreshInternalWorkspaceAfterUpdate(applicationContext) { msg ->
                            appendLog("[Sync] $msg")
                        }
                    }
                    appendLog("[Git] Updating dependencies after pull...")
                    val workspace = RepositoryManager.getInternalWorkspaceDir(applicationContext)
                    val resDeps = NodeRuntime.installDependencies(applicationContext, workspace) { line ->
                        appendLog(line)
                    }
                    if (resDeps.exitCode == 0) {
                        appendLog("[npm] Dependencies installed successfully.")
                    }
                    val currentHead = GitManager.getHeadCommit(File(savedPath), applicationContext) ?: res.currentCommit
                    setUpdateCheckResult(
                        applicationContext,
                        com.cramqin.freellmnative.repo.GitUpdateCheckResult(
                            hasUpdate = false,
                            localCommit = currentHead,
                            remoteCommit = currentHead,
                            branch = res.branch,
                            message = "Up to date (${currentHead ?: ""})"
                        )
                    )
                } else {
                    appendLog("[Git Error] ${res.message}")
                }
            } finally {
                _isUpdatingGit.value = false
                if (wasRunning) {
                    appendLog("[Server] Restarting FreeLLMAPI after repository update...")
                    startServer(wasLan)
                } else {
                    releaseWakeLock()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun updateRunningNotification() {
        val activeUrl = getActiveDashboardUrl(_isLanMode.value)
        val updateCommit = _latestUpdateCommit.value
        val collapsed = if (!updateCommit.isNullOrEmpty()) {
            "⚡ Update $updateCommit available • Tap to open :5173"
        } else {
            "Web UI: $activeUrl (Tap to open)"
        }
        val updateLine = if (!updateCommit.isNullOrEmpty()) {
            "\n⚡ New repository update available: $updateCommit (Open Manager to apply)"
        } else ""
        val expanded = if (_isLanMode.value) {
            val ip = NetworkHelper.wifiIpAddress.value ?: "0.0.0.0"
            "LAN Web UI: http://$ip:5173\nLocal Web UI: http://localhost:5173\nLAN API: http://$ip:3001/v1$updateLine\nTap notification to open Web UI in browser"
        } else {
            "Local Web UI: http://localhost:5173\nLocal API: http://localhost:3001/v1$updateLine\nTap notification to open Web UI in browser"
        }
        updateNotification(collapsed, expanded)
    }

    private fun acquireWakeLockIfNeeded(isLan: Boolean) {
        val shouldAcquire = isLan && com.cramqin.freellmnative.ui.state.AppPreferences.isLanWakeLockEnabled(applicationContext)
        if (shouldAcquire) {
            acquireWakeLock()
        } else {
            releaseWakeLock()
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "FreeLLMAPIManager:ServerWakeLock"
            )?.apply {
                acquire(12 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
            }
            wakeLock = null
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.deleteNotificationChannel("freellmapi_server_channel")

            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            manager?.createNotificationChannel(channel)
            ensureUpdateChannel(this)
        }
    }

    private fun buildNotification(collapsedText: String, expandedText: String): Notification {
        val activeDashboardUrl = getActiveDashboardUrl(_isLanMode.value)
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(activeDashboardUrl)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pBrowserIntent = PendingIntent.getActivity(
            this,
            if (_isLanMode.value) 10 else 0,
            browserIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val managerIntent = Intent(this, com.cramqin.freellmnative.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pManagerIntent = PendingIntent.getActivity(
            this,
            20,
            managerIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, FreeLLMServerService::class.java).apply {
            action = ACTION_STOP
        }
        val pStopIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val updateCommit = _latestUpdateCommit.value
        val updateBadge = if (!updateCommit.isNullOrEmpty()) " ⚡ Update" else ""
        val title = when (_serverStatus.value) {
            ServerStatus.RUNNING -> if (_isLanMode.value) "FreeLLMAPI • LAN (:5173)$updateBadge" else "FreeLLMAPI • Local (:5173)$updateBadge"
            ServerStatus.STARTING -> "FreeLLMAPI • Starting…"
            else -> getString(R.string.app_name)
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(collapsedText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setSmallIcon(R.drawable.ic_quick_tile)
            .setContentIntent(pBrowserIntent)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.action_open_manager), pManagerIntent)
            .addAction(0, getString(R.string.action_stop_server), pStopIntent)

        if (com.cramqin.freellmnative.ui.state.AppPreferences.isFloatingShowInNotification(this) &&
            com.cramqin.freellmnative.overlay.FloatingWindowService.isOverlayPermitted(this)) {
            val toggleOverlayIntent = Intent(this, com.cramqin.freellmnative.overlay.FloatingWindowService::class.java).apply {
                action = com.cramqin.freellmnative.overlay.FloatingWindowService.ACTION_TOGGLE
            }
            val pToggleOverlay = PendingIntent.getService(
                this,
                30,
                toggleOverlayIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val overlayLabel = if (com.cramqin.freellmnative.overlay.FloatingWindowService.isShowingState.value) "Close Pop-up" else "Open Pop-up"
            builder.addAction(0, overlayLabel, pToggleOverlay)
        }

        return builder
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    private fun startForegroundServiceWithNotification(collapsedText: String, expandedText: String) {
        val notification = buildNotification(collapsedText, expandedText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(collapsedText: String, expandedText: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(NOTIFICATION_ID, buildNotification(collapsedText, expandedText))
    }

    override fun onDestroy() {
        super.onDestroy()
        liveWatchdogJob?.cancel()
        liveWatchdogJob = null
        _liveRuntimeState.value = LiveRuntimeState()
        if (currentServiceInstance == this) {
            currentServiceInstance = null
        }
        releaseWakeLock()
        NetworkHelper.stopMonitoring(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
