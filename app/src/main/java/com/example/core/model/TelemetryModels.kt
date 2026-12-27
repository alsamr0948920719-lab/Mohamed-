package com.example.core.model

import androidx.compose.runtime.Immutable
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class TransportKind {
    ETHERNET,
    WIFI,
    CELLULAR,
    OFFLINE
}

enum class CheckStatus {
    PASS,
    WARN,
    FAIL
}

enum class ThermalLevel {
    NORMAL,
    LIGHT,
    MODERATE,
    SEVERE
}

enum class HudMode {
    MINIMAL,
    FULL
}

enum class RootCauseType {
    HEALTHY,
    PACKET_LOSS,
    JITTER_SPIKE,
    ETHERNET_DROP,
    THERMAL_THROTTLE
}

@Immutable
data class NetSample(
    val timestampMs: Long,
    val pingMs: Float,
    val jitterMs: Float,
    val p95Ms: Float,
    val lossPercent: Float,
    val spikeCount: Int,
    val transport: TransportKind,
    val ethernetDropEvent: Boolean = false
)

@Immutable
data class EthernetAlertState(
    val isCurrentlyDropped: Boolean = false,
    val dropStartedAtMs: Long = 0L,
    val lastRecoveryDurationMs: Long = 0L,
    val totalDropsThisSession: Int = 0,
    val showRecoveryBanner: Boolean = false
)

@Immutable
data class LiveTelemetryState(
    val latestSample: NetSample? = null,
    val history: List<NetSample> = emptyList(),
    val hitRegScore: Int = 100,
    val transport: TransportKind = TransportKind.OFFLINE,
    val interfaceMtu: Int = 1500,
    val ramFreeMb: Long = 0L,
    val ramTotalMb: Long = 1L,
    val batteryTempC: Float = 0f,
    val isCharging: Boolean = false,
    val thermalLevel: ThermalLevel = ThermalLevel.NORMAL,
    val activeHz: Float = 60f,
    val maxHz: Float = 60f,
    val measuredFps: Float = 60f,
    val ethernetAlert: EthernetAlertState = EthernetAlertState()
)

@Immutable
data class RegionServer(
    val id: String,
    val nameEn: String,
    val nameAr: String,
    val regionTag: String,
    val host: String,
    val port: Int
)

@Immutable
data class RegionProbeResult(
    val server: RegionServer,
    val avgPingMs: Float,
    val jitterMs: Float,
    val p95Ms: Float,
    val lossPercent: Float,
    val isReachable: Boolean,
    val isBest: Boolean = false
)

@Immutable
data class MtuProbeStep(
    val mtuCandidate: Int,
    val success: Boolean,
    val note: String
)

@Immutable
data class MtuDiscoveryResult(
    val optimalMtu: Int,
    val dfSupported: Boolean,
    val targetHost: String,
    val timestampMs: Long,
    val steps: List<MtuProbeStep> = emptyList()
)

@Immutable
data class MatchLogEntry(
    val timestampMs: Long,
    val pingMs: Float,
    val jitterMs: Float,
    val p95Ms: Float,
    val lossPercent: Float,
    val transport: TransportKind,
    val ramFreeMb: Long,
    val batteryTempC: Float,
    val thermalLevel: ThermalLevel,
    val activeHz: Float,
    val ethernetDrop: Boolean
)

@Immutable
data class RootCauseDiagnosis(
    val primaryCause: RootCauseType,
    val sampleCount: Int,
    val avgPingMs: Float,
    val avgJitterMs: Float,
    val p95PingMs: Float,
    val avgLossPercent: Float,
    val ethernetDropCount: Int,
    val peakTempC: Float,
    val severeThermalSamples: Int,
    val hitRegScore: Int
)

@Immutable
data class PreMatchCheckItem(
    val id: String,
    val status: CheckStatus,
    val detail: String,
    val actionType: PreMatchAction? = null
)

enum class PreMatchAction {
    OPEN_WIFI_SETTINGS,
    OPEN_DND_SETTINGS,
    OPEN_OVERLAY_SETTINGS,
    BOOST_RAM
}

@Immutable
data class PreMatchAudit(
    val items: List<PreMatchCheckItem> = emptyList(),
    val auditedAtMs: Long = 0L
) {
    val allPassed: Boolean get() = items.isNotEmpty() && items.all { it.status == CheckStatus.PASS }
    val failCount: Int get() = items.count { it.status == CheckStatus.FAIL }
    val warnCount: Int get() = items.count { it.status == CheckStatus.WARN }
}

@Immutable
data class MemoryReport(
    val freeBeforeMb: Long,
    val freeAfterMb: Long,
    val totalMb: Long,
    val freedMb: Long,
    val trimmedCount: Int,
    val timestampMs: Long
) {
    val headroomPercent: Int
        get() = if (totalMb <= 0L) 0 else ((freeAfterMb * 100L) / totalMb).toInt().coerceIn(0, 100)
}

@Immutable
data class DisplayModeInfo(
    val modeId: Int,
    val width: Int,
    val height: Int,
    val refreshRate: Float
)

@Immutable
data class DisplayRefreshState(
    val activeModeId: Int = -1,
    val activeHz: Float = 60f,
    val maxHz: Float = 60f,
    val measuredFrameMs: Float = 16.67f,
    val measuredFps: Float = 60f,
    val supportedModes: List<DisplayModeInfo> = emptyList(),
    val lockRequested: Boolean = false
) {
    val frameBudgetMs: Float get() = if (activeHz > 1f) 1000f / activeHz else 16.67f
    val isHardwareCappedAt60: Boolean get() = maxHz <= 62f
}

@Immutable
data class ParsedWireGuardConfig(
    val privateKey: String,
    val addresses: List<String>,
    val dnsServers: List<String>,
    val mtu: Int,
    val peerPublicKey: String,
    val presharedKey: String?,
    val endpointHost: String,
    val endpointPort: Int,
    val allowedIps: List<String>,
    val persistentKeepalive: Int?
)

@Immutable
data class WireGuardProfile(
    val id: String,
    val name: String,
    val countryCode: String,
    val rawConfig: String,
    val endpointHost: String,
    val endpointPort: Int,
    val dnsServers: List<String>,
    val mtu: Int,
    val isolatedPackages: List<String> = emptyList(),
    val updatedAtMs: Long
)

@Immutable
data class HudConfig(
    val mode: HudMode = HudMode.MINIMAL,
    val opacity: Float = 0.88f,
    val flagSecure: Boolean = false,
    val isRunning: Boolean = false
)

@Immutable
data class VpnTunnelState(
    val isRunning: Boolean = false,
    val isConnecting: Boolean = false,
    val isolatedOnly: Boolean = true,
    val activeProfileName: String? = null,
    val activeMtu: Int = 1380,
    val allowedPackages: Set<String> = emptySet(),
    val backendName: String = "LocalSplitDnsVpnBackend",
    val connectedSinceMs: Long = 0L,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@Immutable
data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isLikelyGame: Boolean
)

/**
 * Pure RFC 3550 interarrival jitter estimator (unit-testable, zero Android deps).
 * Formula: J(i) = J(i-1) + (|D(i-1,i)| - J(i-1)) / 16
 */
class Rfc3550JitterTracker {
    private var previousRttMs: Float? = null
    var smoothedJitterMs: Float = 0f
        private set

    fun recordSample(rttMs: Float): Float {
        val safeRtt = max(0f, rttMs)
        val prev = previousRttMs
        if (prev != null) {
            val delta = kotlin.math.abs(safeRtt - prev)
            smoothedJitterMs += (delta - smoothedJitterMs) / 16f
        }
        previousRttMs = safeRtt
        return smoothedJitterMs
    }

    fun reset() {
        previousRttMs = null
        smoothedJitterMs = 0f
    }

    companion object {
        fun computeSeries(samplesMs: List<Float>): Float {
            if (samplesMs.size < 2) return 0f
            val tracker = Rfc3550JitterTracker()
            samplesMs.forEach { tracker.recordSample(it) }
            return tracker.smoothedJitterMs
        }
    }
}

/**
 * Pure latency statistics calculator (nearest-rank P95 & spike counter).
 */
object LatencyMath {
    fun percentile95(samplesMs: List<Float>): Float {
        if (samplesMs.isEmpty()) return 0f
        val sorted = samplesMs.filter { it >= 0f }.sorted()
        if (sorted.isEmpty()) return 0f
        val rank = ceil(0.95 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    fun median(samplesMs: List<Float>): Float {
        if (samplesMs.isEmpty()) return 0f
        val sorted = samplesMs.filter { it >= 0f }.sorted()
        if (sorted.isEmpty()) return 0f
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2f else sorted[mid]
    }

    fun countSpikes(samplesMs: List<Float>, absoluteJumpMs: Float = 25f): Int {
        if (samplesMs.size < 3) return 0
        val med = median(samplesMs)
        val threshold = max(med * 2f, med + absoluteJumpMs)
        return samplesMs.count { it > threshold }
    }
}

/**
 * Pure Hit-Reg Stability Index (0..100) weighting Packet Loss, Jitter, P95 spread,
 * baseline Ping, Ethernet Drops, and Thermal state.
 */
object HitRegCalculator {
    fun calculateScore(
        pingMs: Float,
        jitterMs: Float,
        p95Ms: Float,
        lossPercent: Float,
        ethernetDropped: Boolean = false,
        thermalLevel: ThermalLevel = ThermalLevel.NORMAL
    ): Int {
        var score = 100f

        // Packet loss is the #1 driver of fake damage
        score -= when {
            lossPercent <= 0f -> 0f
            lossPercent <= 1f -> lossPercent * 8f
            lossPercent <= 5f -> 8f + (lossPercent - 1f) * 9f
            else -> 44f + min(26f, (lossPercent - 5f) * 3f)
        }

        // RFC 3550 jitter penalty
        score -= when {
            jitterMs <= 2f -> 0f
            jitterMs <= 10f -> (jitterMs - 2f) * 1.5f
            else -> 12f + min(20f, (jitterMs - 10f) * 1.4f)
        }

        // P95 tail latency spread above ping
        val spread = max(0f, p95Ms - pingMs)
        if (spread > 10f) {
            score -= min(18f, (spread - 10f) * 0.35f)
        }

        // Absolute ping penalty beyond competitive band (35ms)
        if (pingMs > 35f) {
            score -= min(22f, (pingMs - 35f) * 0.18f)
        }

        // Active wired Ethernet drop
        if (ethernetDropped) {
            score -= 24f
        }

        // Thermal throttling penalty
        score -= when (thermalLevel) {
            ThermalLevel.NORMAL -> 0f
            ThermalLevel.LIGHT -> 2f
            ThermalLevel.MODERATE -> 6f
            ThermalLevel.SEVERE -> 14f
        }

        return score.roundToInt().coerceIn(0, 100)
    }

    fun diagnoseRootCause(
        entries: List<MatchLogEntry>
    ): RootCauseDiagnosis {
        if (entries.isEmpty()) {
            return RootCauseDiagnosis(
                primaryCause = RootCauseType.HEALTHY,
                sampleCount = 0,
                avgPingMs = 0f,
                avgJitterMs = 0f,
                p95PingMs = 0f,
                avgLossPercent = 0f,
                ethernetDropCount = 0,
                peakTempC = 0f,
                severeThermalSamples = 0,
                hitRegScore = 100
            )
        }

        val validEntries = entries.filter { it.pingMs > 0f && it.pingMs != 999f && it.pingMs.isFinite() }
        val pings = validEntries.map { it.pingMs }
        val avgPing = if (pings.isEmpty()) 0f else pings.average().toFloat()
        val jitters = validEntries.map { it.jitterMs }.filter { it >= 0f && it != 999f && it.isFinite() }
        val avgJitter = if (jitters.isEmpty()) 0f else jitters.average().toFloat()
        val p95 = LatencyMath.percentile95(pings)
        val avgLoss = entries.map { it.lossPercent }.average().toFloat()
        val ethDrops = entries.count { it.ethernetDrop }
        val peakTemp = entries.maxOfOrNull { it.batteryTempC } ?: 0f
        val severeThermals = entries.count { it.thermalLevel == ThermalLevel.SEVERE }

        val score = calculateScore(
            pingMs = avgPing,
            jitterMs = avgJitter,
            p95Ms = p95,
            lossPercent = avgLoss,
            ethernetDropped = ethDrops > 0,
            thermalLevel = if (severeThermals > entries.size / 10) ThermalLevel.SEVERE else ThermalLevel.NORMAL
        )

        val primary = when {
            avgLoss >= 3.0f -> RootCauseType.PACKET_LOSS
            ethDrops > 0 -> RootCauseType.ETHERNET_DROP
            avgJitter >= 12.0f || (p95 - avgPing) >= 35f -> RootCauseType.JITTER_SPIKE
            severeThermals > 0 || peakTemp >= 41.5f -> RootCauseType.THERMAL_THROTTLE
            else -> RootCauseType.HEALTHY
        }

        return RootCauseDiagnosis(
            primaryCause = primary,
            sampleCount = entries.size,
            avgPingMs = avgPing,
            avgJitterMs = avgJitter,
            p95PingMs = p95,
            avgLossPercent = avgLoss,
            ethernetDropCount = ethDrops,
            peakTempC = peakTemp,
            severeThermalSamples = severeThermals,
            hitRegScore = score
        )
    }
}
