package com.example.data

enum class NetworkMode(val storageKey: String) {
    AUTO("AUTO"),
    WIFI_ONLY("WIFI_ONLY"),
    MOBILE_ONLY("MOBILE_ONLY"),
    BLOCKED("BLOCKED");

    companion object {
        fun fromKey(key: String?): NetworkMode {
            return entries.firstOrNull { it.storageKey == key } ?: AUTO
        }
    }
}
