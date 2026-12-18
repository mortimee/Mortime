package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppRuleEntity
import com.example.data.DeviceNetworkState
import com.example.data.NetSwitchDatabase
import com.example.data.NetworkMonitor
import com.example.data.RulesRepository
import com.example.tile.NetSwitchTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class AppNetworkVpnService : VpnService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    private var tunInterface: ParcelFileDescriptor? = null
    private var forwarder: TunPacketForwarder? = null
    private var lastSignature: String? = null

    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var rulesRepository: RulesRepository

    override fun onCreate() {
        super.onCreate()
        networkMonitor = NetworkMonitor.getInstance(this)
        networkMonitor.start()
        val db = NetSwitchDatabase.getInstance(this)
        rulesRepository = RulesRepository(db.appRuleDao(), db.trafficEventDao())
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRouter()
            return START_NOT_STICKY
        }

        startForegroundCompat("Starting per-app router...")
        VpnStatusManager.updateServiceRunning(running = true, error = null)
        requestTileRefresh()

        if (monitorJob == null) {
            val db = NetSwitchDatabase.getInstance(this)
            monitorJob = serviceScope.launch {
                combine(
                    db.appRuleDao().observeAllRules(),
                    networkMonitor.state,
                ) { rules, netState ->
                    rules to netState
                }.collectLatest { (rules, netState) ->
                    reconfigureTunnel(rules, netState)
                }
            }
        }
        return START_STICKY
    }

    override fun onRevoke() {
        stopRouter()
        super.onRevoke()
    }

    override fun onDestroy() {
        teardownTunnel()
        monitorJob?.cancel()
        serviceScope.cancel()
        VpnStatusManager.updateServiceRunning(running = false)
        requestTileRefresh()
        super.onDestroy()
    }

    private fun stopRouter() {
        teardownTunnel()
        VpnStatusManager.updateServiceRunning(running = false)
        requestTileRefresh()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun reconfigureTunnel(
        rules: List<AppRuleEntity>,
        netState: DeviceNetworkState,
    ) {
        val capturedTargets = VpnStatusManager.computeCapturedTargets(rules, netState)
        val cellularAvailable = netState.cellularNetworkHandle != null
        VpnStatusManager.updateRuleSummary(
            rules = rules,
            capturedCount = capturedTargets.size,
            cellularAvailable = cellularAvailable,
        )

        val signature = buildString {
            append(netState.wifiConnected).append('|')
            append(netState.cellularNetworkHandle?.toString() ?: "none").append('|')
            capturedTargets.forEach {
                append(it.packageName).append(':').append(it.disposition.name).append(';')
            }
        }
        if (signature == lastSignature && tunInterface != null) {
            return
        }
        lastSignature = signature

        teardownTunnel()

        val builder = Builder()
            .setSession(getString(R.string.app_name))
            .setMtu(1500)
            .addAddress("10.215.173.1", 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("1.1.1.1")
            .addDnsServer("8.8.8.8")
            .allowBypass()

        if (capturedTargets.isEmpty()) {
            // Keep tunnel idle without intercepting any user apps by capturing only NetSwitch itself
            runCatching { builder.addAllowedApplication(packageName) }
        } else {
            for (target in capturedTargets) {
                try {
                    packageManager.getPackageInfo(target.packageName, 0)
                    builder.addAllowedApplication(target.packageName)
                } catch (_: PackageManager.NameNotFoundException) {
                }
            }
        }

        val established = try {
            builder.establish()
        } catch (e: Exception) {
            VpnStatusManager.updateServiceRunning(running = false, error = e.message)
            null
        }

        if (established == null) {
            VpnStatusManager.updateServiceRunning(
                running = false,
                error = "VPN authorization required",
            )
            stopSelf()
            return
        }

        tunInterface = established
        val newForwarder = TunPacketForwarder(
            vpnService = this,
            tunFd = established,
            capturedTargets = capturedTargets,
            cellularNetwork = netState.cellularNetworkHandle,
            onEvent = { event ->
                serviceScope.launch {
                    rulesRepository.recordTrafficEvent(event)
                }
            },
        )
        forwarder = newForwarder
        newForwarder.start()

        val summary = buildNotificationSummary(rules, capturedTargets.size)
        updateNotification(summary)
    }

    private fun teardownTunnel() {
        forwarder?.stop()
        forwarder = null
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun startForegroundCompat(text: String) {
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotificationSummary(
        rules: List<AppRuleEntity>,
        enforcedNow: Int,
    ): String {
        val customCount = rules.size
        return if (customCount == 0) {
            "Ready — all apps on Auto"
        } else {
            "$customCount app rule${if (customCount == 1) "" else "s"} configured • $enforcedNow actively enforced"
        }
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = Intent(this, AppNetworkVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_netswitch)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.vpn_action_stop), stopPending)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.vpn_notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun requestTileRefresh() {
        runCatching {
            TileService.requestListeningState(
                this,
                ComponentName(this, NetSwitchTileService::class.java),
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "netswitch_vpn_channel"
        const val NOTIFICATION_ID = 4201
        const val ACTION_START = "com.example.vpn.ACTION_START"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"

        fun startService(context: Context) {
            val intent = Intent(context, AppNetworkVpnService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, AppNetworkVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
