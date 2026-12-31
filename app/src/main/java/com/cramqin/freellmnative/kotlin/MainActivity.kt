package com.cramqin.freellmnative

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.cramqin.freellmnative.ui.AppScreen
import com.cramqin.freellmnative.ui.state.AppPreferences
import com.cramqin.freellmnative.ui.theme.AppTheme
import com.cramqin.freellmnative.ui.theme.isDarkActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(android.app.NotificationManager::class.java)
            nm?.deleteNotificationChannel("freellmapi_server_channel")
        }

        com.cramqin.freellmnative.server.FreeLLMServerService.initLastCheckTimestamp(this)

        // Restore update check state on app startup
        if (com.cramqin.freellmnative.ui.state.AppPreferences.isUpdateAvailable(this)) {
            val remoteCommit = com.cramqin.freellmnative.ui.state.AppPreferences.getUpdateRemoteCommit(this)
            val localCommit = com.cramqin.freellmnative.ui.state.AppPreferences.getUpdateLocalCommit(this)
            val branch = com.cramqin.freellmnative.ui.state.AppPreferences.getUpdateBranch(this) ?: "main"
            val result = com.cramqin.freellmnative.repo.GitUpdateCheckResult(
                hasUpdate = true,
                remoteCommit = remoteCommit,
                localCommit = localCommit ?: "unknown",
                branch = branch,
                message = "Update available after restart"
            )
            com.cramqin.freellmnative.server.FreeLLMServerService.setUpdateCheckResult(this, result)

            // Older builds never persisted the local commit; re-resolve it live so
            // the restored dialog shows the real hash instead of "unknown".
            if (localCommit == null || localCommit == "unknown") {
                val savedPath = com.cramqin.freellmnative.repo.RepositoryManager.getSavedRepoPath(this)
                if (!savedPath.isNullOrEmpty()) {
                    lifecycleScope.launch {
                        val status = withContext(Dispatchers.IO) {
                            com.cramqin.freellmnative.repo.GitManager.getRepoStatus(java.io.File(savedPath), this@MainActivity)
                        }
                        if (status.success && !status.currentCommit.isNullOrEmpty() && status.currentCommit != "unknown") {
                            com.cramqin.freellmnative.server.FreeLLMServerService.setUpdateCheckResult(
                                this@MainActivity,
                                com.cramqin.freellmnative.repo.GitUpdateCheckResult(
                                    hasUpdate = true,
                                    remoteCommit = remoteCommit,
                                    localCommit = status.currentCommit,
                                    branch = branch,
                                    message = "Update available after restart"
                                )
                            )
                        }
                    }
                }
            }
        }
        setContent {
            val context = this@MainActivity
            var uiState by remember { mutableStateOf(AppPreferences.load(context)) }
            val darkMode = uiState.colorMode.isDarkActive()

            DisposableEffect(darkMode) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkMode },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkMode },
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }

                onDispose {}
            }

            AppTheme(
                colorMode = uiState.colorMode,
                keyColor = uiState.activeKeyColor,
                enableSquircle = uiState.enableSquircle,
                cardCornerRadius = uiState.effectiveCardCornerRadius,
                enableHaptics = uiState.enableScrollEndHaptic,
            ) {
                AppScreen(
                    uiState = uiState,
                    onUpdateState = { transform ->
                        val newState = transform(uiState)
                        uiState = newState
                        AppPreferences.save(context, newState)
                    },
                )
            }
        }
    }
}