package com.example.core.model

import androidx.compose.runtime.Immutable

enum class BufferbloatGrade(val label: String) {
    A_PLUS("A+"),
    A("A"),
    B("B"),
    C("C"),
    D("D"),
    UNMEASURED("--")
}

enum class DiagnosticGrade(val label: String) {
    A_PLUS("A+"),
    A("A"),
    B("B"),
    C("C"),
    D("D"),
    F("F")
}

enum class FaultLocation {
    HEALTHY,
    LOCAL_LAN_OR_CABLE,
    PC_HOTSPOT_OR_WIFI,
    ISP_OR_EXTERNAL,
    BOTH_LOCAL_AND_EXTERNAL,
    NO_GATEWAY,
    OFFLINE
}

enum class CompareSlot {
    ETHERNET,
    WIFI7_HOTSPOT
}

enum class FixActionTarget {
    WIRELESS_SETTINGS,
    WIFI_SETTINGS,
    PRIVATE_DNS_SETTINGS,
    BATTERY_OPTIMIZATION,
    APP_DETAILS_PUBG,
    DND_SETTINGS,
    OVERLAY_SETTINGS,
    DISPLAY_SETTINGS
}

@Immutable
data class GatewayIsolationReport(
    val gatewayIp: String? = null,
    val gatewayMinMs: Int? = null,
    val gatewayAvgMs: Int? = null,
    val gatewayP95Ms: Int? = null,
    val gatewayMaxMs: Int? = null,
    val gatewayJitterMs: Double? = null,
    val gatewayLossPct: Int = 0,
    val internetHost: String = "1.1.1.1",
    val internetMinMs: Int? = null,
    val internetAvgMs: Int? = null,
    val internetP95Ms: Int? = null,
    val internetMaxMs: Int? = null,
    val internetJitterMs: Double? = null,
    val internetLossPct: Int = 0,
    val faultLocation: FaultLocation = FaultLocation.NO_GATEWAY,
    val gatewayProbeMethod: String = "TCP",
    val timestampMs: Long = 0L
)

@Immutable
data class BufferbloatReport(
    val idleAvgMs: Int? = null,
    val loadedAvgMs: Int? = null,
    val deltaMs: Int? = null,
    val downloadedBytes: Long = 0L,
    val durationMs: Long = 0L,
    val grade: BufferbloatGrade = BufferbloatGrade.UNMEASURED,
    val targetHost: String = "speed.cloudflare.com",
    val timestampMs: Long = 0L,
    val errorNote: String? = null
)

@Immutable
data class PrivateDnsResult(
    val hostname: String,
    val label: String,
    val portUsed: Int = 853,
    val rttMs: Int? = null,
    val reachable: Boolean = false,
    val isBest: Boolean = false
)

@Immutable
data class PrivateDnsStatus(
    val isActive: Boolean = false,
    val mode: String? = null,
    val specifier: String? = null
)

@Immutable
data class WifiLinkDetails(
    val isWifi: Boolean = false,
    val isEthernet: Boolean = false,
    val rssiDbm: Int? = null,
    val txLinkSpeedMbps: Int? = null,
    val rxLinkSpeedMbps: Int? = null,
    val frequencyMhz: Int? = null,
    val bandLabel: String? = null,
    val generationLabel: String? = null,
    val locationRestrictedNote: Boolean = false,
    val isLikelyPcHotspot: Boolean = false
)

@Immutable
data class ConnectionSnapshot(
    val slot: CompareSlot,
    val label: String,
    val timestampMs: Long,
    val transport: TransportKind,
    val minPingMs: Int?,
    val avgPingMs: Int?,
    val p95PingMs: Int?,
    val maxPingMs: Int?,
    val jitterMs: Double?,
    val lossPct: Int,
    val spikeCount: Int,
    val gatewayAvgMs: Int?,
    val bufferbloatGrade: BufferbloatGrade,
    val bufferbloatDeltaMs: Int?,
    val hitRegScore: Int,
    val wifiDetails: WifiLinkDetails? = null,
    val interfaceMtu: Int = 1500
)

@Immutable
data class ComparisonVerdict(
    val ethernetSnapshot: ConnectionSnapshot? = null,
    val wifiSnapshot: ConnectionSnapshot? = null,
    val winner: CompareSlot? = null,
    val headlineAr: String = "",
    val headlineEn: String = "",
    val reasonAr: String = "",
    val reasonEn: String = "",
    val timeGapMinutes: Long? = null,
    val staleTimeWarning: Boolean = false,
    val hotspotWarning: Boolean = false
)

@Immutable
data class AutoFixResult(
    val appliedActionsAr: List<String> = emptyList(),
    val appliedActionsEn: List<String> = emptyList(),
    val freedRamMb: Long = 0L,
    val dndEnabled: Boolean = false,
    val hzLocked: Float = 60f,
    val inactivePollingPaused: Boolean = true,
    val transportRefreshed: Boolean = false
)

@Immutable
data class RecommendedFixCard(
    val id: String,
    val priority: Int,
    val severity: CheckStatus,
    val titleAr: String,
    val titleEn: String,
    val adviceAr: String,
    val adviceEn: String,
    val actionLabelAr: String? = null,
    val actionLabelEn: String? = null,
    val actionTarget: FixActionTarget? = null
)

@Immutable
data class FullDiagnosticResult(
    val timestampMs: Long,
    val overallGrade: DiagnosticGrade,
    val hitRegScore: Int,
    val transport: TransportKind,
    val interfaceMtu: Int,
    val activeHz: Float,
    val maxHz: Float,
    val measuredFps: Float,
    val ramFreeMb: Long,
    val ramTotalMb: Long,
    val batteryTempC: Float,
    val isCharging: Boolean,
    val thermalLevel: ThermalLevel,
    val ethernetDrops: Int,
    val gatewayReport: GatewayIsolationReport?,
    val deepMinPingMs: Int?,
    val deepAvgPingMs: Int?,
    val deepP95PingMs: Int?,
    val deepMaxPingMs: Int?,
    val deepJitterMs: Double?,
    val deepSpikeCount: Int,
    val deepLossPct: Int,
    val bufferbloat: BufferbloatReport?,
    val dnsResults: List<PrivateDnsResult>,
    val privateDnsStatus: PrivateDnsStatus,
    val mtuResult: MtuDiscoveryResult?,
    val wifiDetails: WifiLinkDetails?,
    val vpnRunning: Boolean,
    val autoFix: AutoFixResult,
    val recommendedFixes: List<RecommendedFixCard>,
    val comparison: ComparisonVerdict?,
    val reportTextAr: String,
    val reportTextEn: String
)
