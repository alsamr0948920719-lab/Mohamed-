package com.example.core.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.core.model.WifiLinkDetails

/**
 * Zero-location-permission Wi-Fi / Ethernet link inspector.
 * Uses NetworkCapabilities.transportInfo on API 29+ (with safe fallback on older APIs).
 * Detects Wi-Fi 7 (802.11be) only when exposed by the active Android SDK; never crashes on hidden fields.
 */
class WifiLinkInspector(context: Context) {

    private val appContext = context.applicationContext
    private val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)
    private val wifiManager = appContext.getSystemService(WifiManager::class.java)

    fun inspect(): WifiLinkDetails {
        val network = connectivityManager?.activeNetwork ?: return WifiLinkDetails()
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return WifiLinkDetails()
        val isEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)

        if (isEthernet) {
            return WifiLinkDetails(isWifi = false, isEthernet = true)
        }
        if (!isWifi) {
            return WifiLinkDetails(isWifi = false, isEthernet = false)
        }

        val info = readWifiInfo(caps)
        if (info == null) {
            return WifiLinkDetails(
                isWifi = true,
                isEthernet = false,
                locationRestrictedNote = true
            )
        }

        val rawRssi = info.rssi
        val rssi = if (rawRssi in -120..-1) rawRssi else null

        val freq = info.frequency.takeIf { it > 0 }
        val band = freq?.let { frequencyToBand(it) }

        val txSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.txLinkSpeedMbps.takeIf { it > 0 }
        } else {
            info.linkSpeed.takeIf { it > 0 }
        }
        val rxSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.rxLinkSpeedMbps.takeIf { it > 0 }
        } else {
            null
        }

        val generation = readWifiGeneration(info, freq)
        val ssid = runCatching { info.ssid }.getOrNull().orEmpty()
        val locationHidden = ssid.isBlank() || ssid.equals("<unknown ssid>", ignoreCase = true)
        val likelyPcHotspot = detectLikelyHotspot(ssid)

        return WifiLinkDetails(
            isWifi = true,
            isEthernet = false,
            rssiDbm = rssi,
            txLinkSpeedMbps = txSpeed,
            rxLinkSpeedMbps = rxSpeed,
            frequencyMhz = freq,
            bandLabel = band,
            generationLabel = generation,
            locationRestrictedNote = locationHidden,
            isLikelyPcHotspot = likelyPcHotspot
        )
    }

    private fun readWifiInfo(caps: NetworkCapabilities): WifiInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                (caps.transportInfo as? WifiInfo) ?: readLegacyWifiInfo()
            } else {
                readLegacyWifiInfo()
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun readLegacyWifiInfo(): WifiInfo? =
        runCatching { wifiManager?.connectionInfo }.getOrNull()

    private fun readWifiGeneration(info: WifiInfo, freqMhz: Int?): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val std = runCatching { info.wifiStandard }.getOrDefault(ScanResult.WIFI_STANDARD_UNKNOWN)
        return when (std) {
            WIFI_STANDARD_11BE_VALUE -> "Wi-Fi 7 (11be)"
            ScanResult.WIFI_STANDARD_11AX -> if (freqMhz != null && freqMhz >= 5925) "Wi-Fi 6E (11ax)" else "Wi-Fi 6 (11ax)"
            ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (11ac)"
            ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (11n)"
            ScanResult.WIFI_STANDARD_LEGACY -> "802.11 a/b/g"
            else -> null
        }
    }

    private fun frequencyToBand(freqMhz: Int): String? = when (freqMhz) {
        in 2400..2500 -> "2.4 GHz"
        in 4900..5924 -> "5 GHz"
        in 5925..7125 -> "6 GHz"
        else -> null
    }

    private fun detectLikelyHotspot(ssid: String): Boolean {
        if (ssid.isBlank() || ssid.equals("<unknown ssid>", ignoreCase = true)) return false
        val lower = ssid.lowercase()
        return lower.contains("desktop-") ||
            lower.contains("laptop-") ||
            lower.contains("hotspot") ||
            lower.contains("windows") ||
            lower.contains("direct-")
    }

    companion object {
        // ScanResult.WIFI_STANDARD_11BE constant value introduced in API 33
        private const val WIFI_STANDARD_11BE_VALUE = 8
    }
}
