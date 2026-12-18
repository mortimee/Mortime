package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.VpnService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DeviceNetworkState
import com.example.data.InstalledAppInfo
import com.example.data.InstalledAppsRepository
import com.example.data.NetSwitchDatabase
import com.example.data.NetworkMode
import com.example.data.NetworkMonitor
import com.example.data.RoutingPreset
import com.example.data.RulesRepository
import com.example.data.TrafficEventEntity
import com.example.vpn.AppNetworkVpnService
import com.example.vpn.VpnRuntimeState
import com.example.vpn.VpnStatusManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppFilterTab(val label: String) {
    ALL("All"),
    USER_APPS("User Apps"),
    SYSTEM_APPS("System Apps"),
    DEVICE_SERVICES("Device Services"),
    WIFI_ONLY("Wi-Fi Only"),
    MOBILE_ONLY("Mobile Only"),
    BLOCKED("Blocked"),
    AUTO("Auto"),
}

enum class AppSortOrder(val label: String) {
    RULE_PRIORITY("Active Rules First"),
    MOST_DATA("Highest Data Usage"),
    ALPHABETICAL("A – Z"),
}

data class AppNetworkItem(
    val info: InstalledAppInfo,
    val mode: NetworkMode,
    val effectiveStatusText: String,
)

data class AppsUiState(
    val isLoading: Boolean = true,
    val apps: List<AppNetworkItem> = emptyList(),
    val totalInstalledCount: Int = 0,
    val userAppsCount: Int = 0,
    val systemAppsCount: Int = 0,
    val deviceServicesCount: Int = 0,
    val customRuleCount: Int = 0,
    val wifiOnlyCount: Int = 0,
    val mobileOnlyCount: Int = 0,
    val blockedCount: Int = 0,
    val searchQuery: String = "",
    val selectedFilter: AppFilterTab = AppFilterTab.ALL,
    val sortOrder: AppSortOrder = AppSortOrder.RULE_PRIORITY,
    val deviceNetworkState: DeviceNetworkState = DeviceNetworkState(),
    val vpnState: VpnRuntimeState = VpnRuntimeState(),
    val statusBannerMessage: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val db = NetSwitchDatabase.getInstance(application)
    val appsRepository = InstalledAppsRepository(application)
    private val rulesRepository = RulesRepository(db.appRuleDao(), db.trafficEventDao())
    private val networkMonitor = NetworkMonitor.getInstance(application)

    private val installedAppsFlow = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingFlow = MutableStateFlow(true)
    private val searchQueryFlow = MutableStateFlow("")
    private val selectedFilterFlow = MutableStateFlow(AppFilterTab.ALL)
    private val sortOrderFlow = MutableStateFlow(AppSortOrder.RULE_PRIORITY)
    private val bannerMessageFlow = MutableStateFlow<String?>(null)

    private data class FilterParams(
        val query: String,
        val filter: AppFilterTab,
        val sort: AppSortOrder,
        val banner: String?,
    )

    private val filterParamsFlow = combine(
        searchQueryFlow,
        selectedFilterFlow,
        sortOrderFlow,
        bannerMessageFlow,
    ) { query, filter, sort, banner ->
        FilterParams(query, filter, sort, banner)
    }

    val uiState: StateFlow<AppsUiState> = combine(
        isLoadingFlow,
        installedAppsFlow,
        rulesRepository.rulesByPackage,
        filterParamsFlow,
        combine(networkMonitor.state, VpnStatusManager.state) { net, vpn -> net to vpn },
    ) { loading, installed, rulesMap, params, (netState, vpnState) ->
        val items = installed.map { app ->
            val mode = rulesMap[app.packageName] ?: NetworkMode.AUTO
            AppNetworkItem(
                info = app,
                mode = mode,
                effectiveStatusText = resolveEffectiveStatus(mode, netState, vpnState.isRunning),
            )
        }

        val userCount = items.count { !it.info.isSystemApp }
        val systemCount = items.count { it.info.isSystemApp }
        val deviceServicesCount = items.count { it.info.isDeviceService }
        val wifiCount = items.count { it.mode == NetworkMode.WIFI_ONLY }
        val mobileCount = items.count { it.mode == NetworkMode.MOBILE_ONLY }
        val blockedCount = items.count { it.mode == NetworkMode.BLOCKED }
        val customCount = wifiCount + mobileCount + blockedCount

        val filtered = items.filter { item ->
            val matchesQuery = params.query.isBlank() ||
                item.info.appName.contains(params.query, ignoreCase = true) ||
                item.info.packageName.contains(params.query, ignoreCase = true)

            val matchesTab = when (params.filter) {
                AppFilterTab.ALL -> true
                AppFilterTab.USER_APPS -> !item.info.isSystemApp
                AppFilterTab.SYSTEM_APPS -> item.info.isSystemApp
                AppFilterTab.DEVICE_SERVICES -> item.info.isDeviceService
                AppFilterTab.WIFI_ONLY -> item.mode == NetworkMode.WIFI_ONLY
                AppFilterTab.MOBILE_ONLY -> item.mode == NetworkMode.MOBILE_ONLY
                AppFilterTab.BLOCKED -> item.mode == NetworkMode.BLOCKED
                AppFilterTab.AUTO -> item.mode == NetworkMode.AUTO
            }
            matchesQuery && matchesTab
        }

        val sorted = when (params.sort) {
            AppSortOrder.RULE_PRIORITY -> filtered.sortedWith(
                compareBy<AppNetworkItem> { it.mode == NetworkMode.AUTO }
                    .thenBy { it.mode.ordinal }
                    .thenBy { it.info.isSystemApp }
                    .thenBy { !it.info.hasLaunchIntent }
                    .thenBy { it.info.appName.lowercase() },
            )
            AppSortOrder.MOST_DATA -> filtered.sortedByDescending { it.info.totalBytes }
            AppSortOrder.ALPHABETICAL -> filtered.sortedBy { it.info.appName.lowercase() }
        }

        AppsUiState(
            isLoading = loading,
            apps = sorted,
            totalInstalledCount = items.size,
            userAppsCount = userCount,
            systemAppsCount = systemCount,
            deviceServicesCount = deviceServicesCount,
            customRuleCount = customCount,
            wifiOnlyCount = wifiCount,
            mobileOnlyCount = mobileCount,
            blockedCount = blockedCount,
            searchQuery = params.query,
            selectedFilter = params.filter,
            sortOrder = params.sort,
            deviceNetworkState = netState,
            vpnState = vpnState,
            statusBannerMessage = params.banner,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppsUiState(),
    )

    val trafficEvents: StateFlow<List<TrafficEventEntity>> =
        rulesRepository.recentTrafficEvents.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    init {
        networkMonitor.start()
        refreshInstalledApps()
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            isLoadingFlow.value = true
            installedAppsFlow.value = appsRepository.loadInstalledApps()
            isLoadingFlow.value = false
        }
    }

    fun onSearchQueryChanged(query: String) {
        searchQueryFlow.value = query
    }

    fun onFilterSelected(tab: AppFilterTab) {
        selectedFilterFlow.value = tab
    }

    fun onSortOrderSelected(order: AppSortOrder) {
        sortOrderFlow.value = order
    }

    fun setAppNetworkMode(app: InstalledAppInfo, mode: NetworkMode) {
        viewModelScope.launch {
            rulesRepository.setAppMode(app.packageName, app.appName, mode)
            if (!VpnStatusManager.state.value.isRunning && mode != NetworkMode.AUTO) {
                bannerMessageFlow.value = "Rule saved for ${app.appName}. Tap Activate to enforce routing."
            }
        }
    }

    fun applyPreset(preset: RoutingPreset) {
        viewModelScope.launch {
            val count = rulesRepository.applyPreset(preset, installedAppsFlow.value)
            bannerMessageFlow.value = when (preset) {
                RoutingPreset.RESET_AUTO -> "All apps restored to Auto system routing."
                else -> "${preset.title} applied to $count apps."
            }
        }
    }

    fun clearBannerMessage() {
        bannerMessageFlow.value = null
    }

    fun clearTrafficLogs() {
        viewModelScope.launch {
            rulesRepository.clearTrafficEvents()
        }
    }

    fun prepareVpnIntent(): Intent? {
        return VpnService.prepare(getApplication())
    }

    fun startVpnRouter() {
        AppNetworkVpnService.startService(getApplication())
        bannerMessageFlow.value = null
    }

    fun stopVpnRouter() {
        AppNetworkVpnService.stopService(getApplication())
    }

    fun launchTargetApp(packageName: String) {
        val intent = appsRepository.getLaunchIntent(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return
        runCatching { getApplication<Application>().startActivity(intent) }
    }

    private fun resolveEffectiveStatus(
        mode: NetworkMode,
        net: DeviceNetworkState,
        vpnRunning: Boolean,
    ): String {
        if (!vpnRunning && mode != NetworkMode.AUTO) {
            return "Rule saved • Shield paused"
        }
        return when (mode) {
            NetworkMode.AUTO -> when {
                net.wifiConnected -> "Using Wi-Fi (Auto)"
                net.mobileConnected -> "Using Mobile Data (Auto)"
                else -> "No active network"
            }
            NetworkMode.WIFI_ONLY -> when {
                net.wifiConnected -> "Active on Wi-Fi"
                else -> "Blocked on Mobile Data"
            }
            NetworkMode.MOBILE_ONLY -> when {
                net.cellularNetworkHandle != null && net.wifiConnected -> "Routed via Mobile Radio"
                net.mobileConnected && !net.wifiConnected -> "Active on Mobile Data"
                else -> "Waiting for Mobile Data (Wi-Fi blocked)"
            }
            NetworkMode.BLOCKED -> "Offline (All traffic blocked)"
        }
    }
}
