package com.cramqin.freellmnative

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.cramqin.freellmnative.R
import com.cramqin.freellmnative.repo.RepositoryManager
import com.cramqin.freellmnative.server.FreeLLMServerService
import com.cramqin.freellmnative.server.NetworkHelper
import com.cramqin.freellmnative.server.ServerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Native Android Quick Settings Tile for FreeLLMAPI.
 *
 * Provides instant 1-tap ON / OFF toggle directly from the Android notification shade:
 * - When OFF (INACTIVE): Tapping starts FreeLLMServerService in the configured mode (Local or LAN).
 * - When ON (ACTIVE): Tapping terminates FreeLLMServerService and child processes.
 * - When Setup Incomplete (UNAVAILABLE): Tapping launches MainActivity to prompt repository selection.
 */
@RequiresApi(Build.VERSION_CODES.N)
class AppQuickTileService : TileService() {

    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        scope?.cancel()
        val s = CoroutineScope(Dispatchers.Main + Job())
        scope = s

        s.launch {
            FreeLLMServerService.serverStatus.collectLatest { status ->
                updateTileForStatus(status)
            }
        }
    }

    override fun onStopListening() {
        super.onStopListening()
        scope?.cancel()
        scope = null
    }

    override fun onClick() {
        super.onClick()
        val context = applicationContext
        val savedPath = RepositoryManager.getSavedRepoPath(context)
        val savedUri = RepositoryManager.getSavedRepoUri(context)

        if (savedPath == null && savedUri == null) {
            launchMainActivity()
            return
        }

        val validation = RepositoryManager.validateDirectory(
            context = context,
            dirPath = savedPath ?: "",
            uri = savedUri
        )

        if (!validation.isValid) {
            launchMainActivity()
            return
        }

        when (FreeLLMServerService.serverStatus.value) {
            ServerStatus.STOPPED, ServerStatus.ERROR -> {
                val isLan = isDefaultLanMode(context)
                val intent = Intent(context, FreeLLMServerService::class.java).apply {
                    action = FreeLLMServerService.ACTION_START
                    putExtra(FreeLLMServerService.EXTRA_IS_LAN, isLan)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
            ServerStatus.RUNNING, ServerStatus.STARTING -> {
                val intent = Intent(context, FreeLLMServerService::class.java).apply {
                    action = FreeLLMServerService.ACTION_STOP
                }
                context.startService(intent)
            }
        }
    }

    private fun updateTileForStatus(status: ServerStatus) {
        val tile = qsTile ?: return
        val context = applicationContext
        val hasRepo = RepositoryManager.getSavedRepoPath(context) != null ||
                RepositoryManager.getSavedRepoUri(context) != null

        tile.icon = Icon.createWithResource(this, R.drawable.ic_quick_tile)
        tile.label = getString(R.string.quick_tile_label)

        if (!hasRepo) {
            tile.state = Tile.STATE_UNAVAILABLE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = getString(R.string.quick_tile_setup_needed)
            }
            tile.updateTile()
            return
        }

        when (status) {
            ServerStatus.RUNNING -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val isLan = FreeLLMServerService.isLanMode.value
                    val ip = NetworkHelper.wifiIpAddress.value
                    tile.subtitle = if (isLan && !ip.isNullOrEmpty()) "$ip:5173" else "127.0.0.1:5173"
                }
            }
            ServerStatus.STARTING -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.server_starting)
                }
            }
            ServerStatus.STOPPED, ServerStatus.ERROR -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.quick_tile_inactive)
                }
            }
        }

        tile.updateTile()
    }

    private fun launchMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivityAndCollapse(intent)
    }

    companion object {
        private const val PREFS_NAME = "quick_tile_prefs"
        private const val KEY_DEFAULT_LAN = "key_default_lan_mode"

        fun isDefaultLanMode(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getBoolean(KEY_DEFAULT_LAN, false)
        }

        fun setDefaultLanMode(context: Context, isLan: Boolean) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putBoolean(KEY_DEFAULT_LAN, isLan).apply()
        }
    }
}
