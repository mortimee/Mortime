package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class RoutingPreset(
    val id: String,
    val title: String,
    val subtitle: String,
) {
    DATA_SAVER(
        id = "data_saver",
        title = "Data Saver Shield",
        subtitle = "Restricts streaming, social, and app stores to Wi-Fi Only while keeping messaging & maps on Auto.",
    ),
    PUBLIC_WIFI_GUARD(
        id = "public_wifi_guard",
        title = "Public Wi-Fi Guard",
        subtitle = "Routes banking, finance, and messaging apps exclusively over Mobile Data to avoid untrusted Wi-Fi.",
    ),
    FOCUS_OFFLINE(
        id = "focus_offline",
        title = "Focus Offline",
        subtitle = "Blocks social & streaming apps from all networks while keeping essential work and messaging connected.",
    ),
    RESET_AUTO(
        id = "reset_auto",
        title = "Reset All to Auto",
        subtitle = "Restores every installed app back to default system network switching.",
    ),
}

class RulesRepository(
    private val appRuleDao: AppRuleDao,
    private val trafficEventDao: TrafficEventDao,
) {
    val rulesByPackage: Flow<Map<String, NetworkMode>> =
        appRuleDao.observeAllRules().map { list ->
            list.associate { it.packageName to it.networkMode }
        }

    val recentTrafficEvents: Flow<List<TrafficEventEntity>> =
        trafficEventDao.observeRecentEvents()

    suspend fun setAppMode(
        packageName: String,
        appName: String,
        mode: NetworkMode,
    ) {
        if (mode == NetworkMode.AUTO) {
            appRuleDao.deleteRule(packageName)
        } else {
            appRuleDao.upsertRule(
                AppRuleEntity(
                    packageName = packageName,
                    appName = appName,
                    mode = mode.storageKey,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    suspend fun applyPreset(
        preset: RoutingPreset,
        apps: List<InstalledAppInfo>,
    ): Int {
        if (preset == RoutingPreset.RESET_AUTO) {
            appRuleDao.clearAllRules()
            return apps.size
        }

        val now = System.currentTimeMillis()
        val updatedRules = mutableListOf<AppRuleEntity>()

        for (app in apps) {
            val targetMode = when (preset) {
                RoutingPreset.DATA_SAVER -> when (app.category) {
                    AppCategory.STREAMING, AppCategory.SOCIAL -> NetworkMode.WIFI_ONLY
                    else -> null
                }
                RoutingPreset.PUBLIC_WIFI_GUARD -> when (app.category) {
                    AppCategory.FINANCE, AppCategory.MESSAGING -> NetworkMode.MOBILE_ONLY
                    else -> null
                }
                RoutingPreset.FOCUS_OFFLINE -> when (app.category) {
                    AppCategory.STREAMING, AppCategory.SOCIAL -> NetworkMode.BLOCKED
                    else -> null
                }
                RoutingPreset.RESET_AUTO -> null
            }

            if (targetMode != null) {
                updatedRules.add(
                    AppRuleEntity(
                        packageName = app.packageName,
                        appName = app.appName,
                        mode = targetMode.storageKey,
                        updatedAt = now,
                    ),
                )
            }
        }

        if (updatedRules.isNotEmpty()) {
            appRuleDao.upsertRules(updatedRules)
        }
        return updatedRules.size
    }

    suspend fun recordTrafficEvent(event: TrafficEventEntity) {
        trafficEventDao.insertEvent(event)
        trafficEventDao.trimOldEvents()
    }

    suspend fun clearTrafficEvents() {
        trafficEventDao.clearEvents()
    }
}
