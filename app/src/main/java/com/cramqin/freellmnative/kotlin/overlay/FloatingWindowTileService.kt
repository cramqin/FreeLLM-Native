package com.cramqin.freellmnative.overlay

import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.cramqin.freellmnative.R
import com.cramqin.freellmnative.MainActivity
import com.cramqin.freellmnative.ui.state.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Native Android Quick Settings Tile for the Floating Runtime Monitor.
 *
 * Provides instant 1-tap toggle for the live model HUD overlay over other apps.
 */
@RequiresApi(Build.VERSION_CODES.N)
class FloatingWindowTileService : TileService() {

    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        scope?.cancel()
        val s = CoroutineScope(Dispatchers.Main + Job())
        scope = s

        s.launch {
            FloatingWindowService.isShowingState.collectLatest { isShowing ->
                updateTileState(isShowing)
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

        if (!FloatingWindowService.isOverlayPermitted(context)) {
            FloatingWindowService.requestOverlayPermission(context)
            return
        }

        if (FloatingWindowService.isShowingState.value) {
            FloatingWindowService.hideOverlay(context)
            AppPreferences.setFloatingMonitorEnabled(context, false)
        } else {
            FloatingWindowService.showOverlay(context)
            AppPreferences.setFloatingMonitorEnabled(context, true)
        }
    }

    private fun updateTileState(isShowing: Boolean) {
        val tile = qsTile ?: return
        val context = applicationContext
        val permitted = FloatingWindowService.isOverlayPermitted(context)

        tile.icon = Icon.createWithResource(this, R.drawable.ic_quick_tile_overlay)
        tile.label = "Floating HUD"

        if (!permitted) {
            tile.state = Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Permission Needed"
            }
            tile.updateTile()
            return
        }

        if (isShowing) {
            tile.state = Tile.STATE_ACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Showing Overlay"
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Hidden"
            }
        }

        tile.updateTile()
    }
}
