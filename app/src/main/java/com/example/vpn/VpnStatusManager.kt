package com.example.vpn

import com.example.data.AppRuleEntity
import com.example.data.DeviceNetworkState
import com.example.data.NetworkMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class CaptureDisposition {
    BLOCK_OFFLINE,
    BLOCK_WRONG_NETWORK,
    FORWARD_CELLULAR,
}

data class CapturedAppTarget(
    val packageName: String,
    val appName: String,
    val mode: NetworkMode,
    val disposition: CaptureDisposition,
)

data class VpnRuntimeState(
    val isRunning: Boolean = false,
    val wifiOnlyCount: Int = 0,
    val mobileOnlyCount: Int = 0,
    val blockedCount: Int = 0,
    val capturedAppsCount: Int = 0,
    val packetsBlocked: Long = 0L,
    val bytesRoutedMobile: Long = 0L,
    val cellularBoundAvailable: Boolean = false,
    val lastError: String? = null,
)

object VpnStatusManager {
    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    fun updateServiceRunning(
        running: Boolean,
        error: String? = null,
    ) {
        _state.update {
            it.copy(
                isRunning = running,
                lastError = error,
            )
        }
    }

    fun updateRuleSummary(
        rules: List<AppRuleEntity>,
        capturedCount: Int,
        cellularAvailable: Boolean,
    ) {
        val wifiOnly = rules.count { it.networkMode == NetworkMode.WIFI_ONLY }
        val mobileOnly = rules.count { it.networkMode == NetworkMode.MOBILE_ONLY }
        val blocked = rules.count { it.networkMode == NetworkMode.BLOCKED }
        _state.update {
            it.copy(
                wifiOnlyCount = wifiOnly,
                mobileOnlyCount = mobileOnly,
                blockedCount = blocked,
                capturedAppsCount = capturedCount,
                cellularBoundAvailable = cellularAvailable,
            )
        }
    }

    fun incrementBlockedPacket() {
        _state.update { it.copy(packetsBlocked = it.packetsBlocked + 1L) }
    }

    fun addMobileRoutedBytes(bytes: Long) {
        if (bytes <= 0L) return
        _state.update { it.copy(bytesRoutedMobile = it.bytesRoutedMobile + bytes) }
    }

    fun computeCapturedTargets(
        rules: List<AppRuleEntity>,
        networkState: DeviceNetworkState,
    ): List<CapturedAppTarget> {
        val targets = mutableListOf<CapturedAppTarget>()
        for (rule in rules) {
            when (rule.networkMode) {
                NetworkMode.AUTO -> Unit
                NetworkMode.BLOCKED -> {
                    targets.add(
                        CapturedAppTarget(
                            packageName = rule.packageName,
                            appName = rule.appName,
                            mode = NetworkMode.BLOCKED,
                            disposition = CaptureDisposition.BLOCK_OFFLINE,
                        ),
                    )
                }
                NetworkMode.WIFI_ONLY -> {
                    // When Wi-Fi is disconnected, capture and block so it never drains Mobile Data.
                    if (!networkState.wifiConnected) {
                        targets.add(
                            CapturedAppTarget(
                                packageName = rule.packageName,
                                appName = rule.appName,
                                mode = NetworkMode.WIFI_ONLY,
                                disposition = CaptureDisposition.BLOCK_WRONG_NETWORK,
                            ),
                        )
                    }
                }
                NetworkMode.MOBILE_ONLY -> {
                    when {
                        // Wi-Fi is active and Cellular is available: capture & bind upstream sockets to Cellular
                        networkState.wifiConnected && networkState.cellularNetworkHandle != null -> {
                            targets.add(
                                CapturedAppTarget(
                                    packageName = rule.packageName,
                                    appName = rule.appName,
                                    mode = NetworkMode.MOBILE_ONLY,
                                    disposition = CaptureDisposition.FORWARD_CELLULAR,
                                ),
                            )
                        }
                        // Cellular is unavailable: capture & block so it cannot leak onto Wi-Fi
                        networkState.cellularNetworkHandle == null && !networkState.mobileConnected -> {
                            targets.add(
                                CapturedAppTarget(
                                    packageName = rule.packageName,
                                    appName = rule.appName,
                                    mode = NetworkMode.MOBILE_ONLY,
                                    disposition = CaptureDisposition.BLOCK_WRONG_NETWORK,
                                ),
                            )
                        }
                        // Only Cellular is connected (Wi-Fi is off): let OS route natively at full speed
                        else -> Unit
                    }
                }
            }
        }
        return targets
    }
}
