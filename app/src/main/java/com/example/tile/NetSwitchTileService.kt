package com.example.tile

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MainActivity
import com.example.R
import com.example.vpn.AppNetworkVpnService
import com.example.vpn.VpnStatusManager

class NetSwitchTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val isRunning = VpnStatusManager.state.value.isRunning
        if (isRunning) {
            AppNetworkVpnService.stopService(this)
            syncTileState(overrideRunning = false)
        } else {
            val prepareIntent = VpnService.prepare(this)
            if (prepareIntent == null) {
                AppNetworkVpnService.startService(this)
                syncTileState(overrideRunning = true)
            } else {
                val launchIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(MainActivity.EXTRA_AUTO_REQUEST_VPN, true)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val pendingIntent = android.app.PendingIntent.getActivity(
                        this,
                        201,
                        launchIntent,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                    )
                    startActivityAndCollapse(pendingIntent)
                } else {
                    @Suppress("DEPRECATION")
                    startActivityAndCollapse(launchIntent)
                }
            }
        }
    }

    private fun syncTileState(overrideRunning: Boolean? = null) {
        val tile = qsTile ?: return
        val runtime = VpnStatusManager.state.value
        val active = overrideRunning ?: runtime.isRunning
        val ruleCount = runtime.wifiOnlyCount + runtime.mobileOnlyCount + runtime.blockedCount

        tile.label = getString(R.string.tile_label)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                active && ruleCount > 0 -> "$ruleCount rules active"
                active -> "Shield active"
                else -> "Paused"
            }
        }
        tile.updateTile()
    }
}
