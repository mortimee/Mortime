package com.example

import com.example.data.AppRuleEntity
import com.example.data.DeviceNetworkState
import com.example.data.InstalledAppsRepository
import com.example.data.NetworkMode
import com.example.vpn.CaptureDisposition
import com.example.vpn.IpPacketParser
import com.example.vpn.VpnStatusManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetSwitchRoutingTest {

    @Test
    fun wifiOnlyApp_isBypassedWhenWifiConnected_andBlockedWhenOnMobile() {
        val rules = listOf(
            AppRuleEntity(
                packageName = "com.google.android.youtube",
                appName = "YouTube",
                mode = NetworkMode.WIFI_ONLY.storageKey,
            ),
        )

        val wifiOnState = DeviceNetworkState(wifiConnected = true, mobileConnected = true)
        val capturedOnWifi = VpnStatusManager.computeCapturedTargets(rules, wifiOnState)
        assertTrue(capturedOnWifi.isEmpty())

        val wifiOffState = DeviceNetworkState(wifiConnected = false, mobileConnected = true)
        val capturedOnMobile = VpnStatusManager.computeCapturedTargets(rules, wifiOffState)
        assertEquals(1, capturedOnMobile.size)
        assertEquals(CaptureDisposition.BLOCK_WRONG_NETWORK, capturedOnMobile.first().disposition)
    }

    @Test
    fun blockedApp_isAlwaysCaptured() {
        val rules = listOf(
            AppRuleEntity(
                packageName = "com.zhiliaoapp.musically",
                appName = "TikTok",
                mode = NetworkMode.BLOCKED.storageKey,
            ),
        )

        val wifiOnState = DeviceNetworkState(wifiConnected = true, mobileConnected = false)
        val captured = VpnStatusManager.computeCapturedTargets(rules, wifiOnState)
        assertEquals(1, captured.size)
        assertEquals(CaptureDisposition.BLOCK_OFFLINE, captured.first().disposition)
    }

    @Test
    fun deviceServicesApp_isRecognizedAndRoutable() {
        assertTrue(
            InstalledAppsRepository.isDeviceServiceApp(
                pkg = "com.qualcomm.qti.services.systemhelper",
                label = "Device Services",
                isSystem = true,
                hasLauncher = false,
                isPersistent = false,
            ),
        )
        assertTrue(
            InstalledAppsRepository.isDeviceServiceApp(
                pkg = "com.google.android.apps.turbo",
                label = "Device Health Services",
                isSystem = true,
                hasLauncher = false,
                isPersistent = false,
            ),
        )
        assertFalse(
            InstalledAppsRepository.isDeviceServiceApp(
                pkg = "com.example.userapp",
                label = "Notes",
                isSystem = false,
                hasLauncher = true,
                isPersistent = false,
            ),
        )
        assertTrue(InstalledAppsRepository.isOverlayPackage("com.android.theme.icon.rounded.overlay"))
        assertFalse(InstalledAppsRepository.isOverlayPackage("com.samsung.android.scs"))

        val rules = listOf(
            AppRuleEntity(
                packageName = "com.qualcomm.qti.services.systemhelper",
                appName = "Device Services",
                mode = NetworkMode.WIFI_ONLY.storageKey,
            ),
        )
        val mobileOnlyNet = DeviceNetworkState(wifiConnected = false, mobileConnected = true)
        val captured = VpnStatusManager.computeCapturedTargets(rules, mobileOnlyNet)
        assertEquals(1, captured.size)
        assertEquals("com.qualcomm.qti.services.systemhelper", captured.first().packageName)
    }

    @Test
    fun udpPacketBuildAndParse_roundTripsCleanly() {
        val srcIp = byteArrayOf(10, 215.toByte(), 173.toByte(), 1)
        val dstIp = byteArrayOf(1, 1, 1, 1)
        val payload = "dns-query".encodeToByteArray()

        val rawPacket = IpPacketParser.buildUdpResponse(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = 54321,
            dstPort = 53,
            payload = payload,
            payloadLength = payload.size,
        )

        val parsed = IpPacketParser.parse(rawPacket, rawPacket.size)
        assertNotNull(parsed)
        assertEquals(IpPacketParser.PROTO_UDP, parsed!!.protocol)
        assertEquals(54321, parsed.srcPort)
        assertEquals(53, parsed.dstPort)
        assertEquals("1.1.1.1", parsed.dstIpString)
        assertEquals(payload.size, parsed.payloadLength)
    }
}
