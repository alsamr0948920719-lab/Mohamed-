package com.example.core.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.compose.runtime.Immutable
import com.example.core.model.EthernetAlertState
import com.example.core.model.LatencyMath
import com.example.core.model.MtuDiscoveryResult
import com.example.core.model.MtuProbeStep
import com.example.core.model.NetSample
import com.example.core.model.Rfc3550JitterTracker
import com.example.core.model.TransportKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ceil

@Immutable
data class TransportState(
    val isConnected: Boolean = false,
    val isEthernet: Boolean = false,
    val labelAr: String = "جاري الفحص...",
    val droppedFromEthernet: Boolean = false
)

@Immutable
data class AdvancedProbeReport(
    val host: String,
    val labelAr: String,
    val minPingMs: Int?,
    val avgPingMs: Int?,
    val p95PingMs: Int?,
    val maxPingMs: Int?,
    val jitterMs: Double?,
    val spikeCount: Int,
    val packetLossPct: Int,
    val hitRegScore: Int,
    val samplesMs: List<Int>,
    val lostIndices: List<Int>,
    val verdictAr: String
)

sealed class MtuProbeResult {
    data class Optimal(val mtu: Int, val testedHost: String, val noteAr: String) : MtuProbeResult()
    data class Unsupported(val reasonAr: String) : MtuProbeResult()
}

/**
 * Advanced network monitor providing:
 * - ConnectivityManager.NetworkCallback Ethernet-drop guard (zero deprecated APIs)
 * - RFC 3550 smoothed jitter, P95 latency & spike counter
 * - 20-sample TCP Deep Probe with Hit-Reg Score & fake-damage verdict
 * - Do-Not-Fragment MTU discovery across [1500, 1492, 1472, 1452, 1420, 1400, 1380, 1280]
 *   with graceful LinkProperties fallback when ICMP -M do is restricted
 */
class AdvancedNetEngine(
    context: Context,
    private val diagnostics: NetworkDiagnostics = NetworkDiagnostics()
) {
    private val connectivityManager =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    private val _transport = MutableStateFlow(detectCurrentTransport())
    val transport: StateFlow<TransportKind> = _transport.asStateFlow()

    private val _transportState = MutableStateFlow(readCurrentTransport(previousEthernet = false))
    val transportState: StateFlow<TransportState> = _transportState.asStateFlow()

    private val _interfaceMtu = MutableStateFlow(detectInterfaceMtu())
    val interfaceMtu: StateFlow<Int> = _interfaceMtu.asStateFlow()

    private val _ethernetAlert = MutableStateFlow(EthernetAlertState())
    val ethernetAlert: StateFlow<EthernetAlertState> = _ethernetAlert.asStateFlow()

    private val _mtuResult = MutableStateFlow<MtuDiscoveryResult?>(null)
    val mtuResult: StateFlow<MtuDiscoveryResult?> = _mtuResult.asStateFlow()

    private val _mtuProbeResult = MutableStateFlow<MtuProbeResult?>(null)
    val mtuProbeResult: StateFlow<MtuProbeResult?> = _mtuProbeResult.asStateFlow()

    private val statsLock = Any()
    private val jitterTracker = Rfc3550JitterTracker()
    private val rollingRtts = ArrayDeque<Float>(MAX_ROLLING_WINDOW)
    private val rollingLossWindow = RollingLossWindow(MAX_ROLLING_WINDOW)

    @Volatile
    private var hadEthernetInSession = _transportState.value.isEthernet
    @Volatile
    private var pendingDropFlagForSample = false
    private var callbackRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshNetworkState()
        }

        override fun onLost(network: Network) {
            refreshNetworkState(fromLossEvent = true)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            refreshNetworkState()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            val mtu = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                linkProperties.mtu
            } else {
                0
            }
            if (mtu in 1280..1500) {
                _interfaceMtu.value = mtu
            }
        }
    }

    fun startMonitoring() {
        if (callbackRegistered || connectivityManager == null) return
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
            callbackRegistered = true
        } catch (_: Exception) {
            callbackRegistered = false
        }
        refreshNetworkState()
    }

    fun stopMonitoring() {
        if (!callbackRegistered || connectivityManager == null) return
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        } finally {
            callbackRegistered = false
        }
    }

    fun acknowledgeEthernetWarning() {
        hadEthernetInSession = _transportState.value.isEthernet
        _transportState.value = _transportState.value.copy(droppedFromEthernet = false)
        _ethernetAlert.update { it.copy(showRecoveryBanner = false) }
    }

    fun dismissEthernetBanner() = acknowledgeEthernetWarning()

    fun refreshNetworkState(fromLossEvent: Boolean = false) {
        val current = detectCurrentTransport()
        val previous = _transport.value
        _transport.value = current
        _interfaceMtu.value = detectInterfaceMtu()

        val state = readCurrentTransport(previousEthernet = hadEthernetInSession)
        if (state.isEthernet) hadEthernetInSession = true
        _transportState.value = state

        val now = System.currentTimeMillis()
        if (current == TransportKind.ETHERNET) {
            if (_ethernetAlert.value.isCurrentlyDropped) {
                val duration = (now - _ethernetAlert.value.dropStartedAtMs).coerceAtLeast(0L)
                _ethernetAlert.update {
                    it.copy(
                        isCurrentlyDropped = false,
                        lastRecoveryDurationMs = duration,
                        showRecoveryBanner = true
                    )
                }
            }
        } else if (
            (previous == TransportKind.ETHERNET || (hadEthernetInSession && fromLossEvent)) &&
            !_ethernetAlert.value.isCurrentlyDropped
        ) {
            pendingDropFlagForSample = true
            _ethernetAlert.update {
                it.copy(
                    isCurrentlyDropped = true,
                    dropStartedAtMs = now,
                    totalDropsThisSession = it.totalDropsThisSession + 1,
                    showRecoveryBanner = false
                )
            }
        }
    }

    private fun readCurrentTransport(previousEthernet: Boolean): TransportState {
        val cm = connectivityManager
            ?: return TransportState(false, false, "حالة الشبكة غير معروفة", previousEthernet)
        val active = cm.activeNetwork
            ?: return TransportState(
                isConnected = false,
                isEthernet = false,
                labelAr = "لا يوجد اتصال بالإنترنت",
                droppedFromEthernet = previousEthernet
            )
        val caps = cm.getNetworkCapabilities(active)
            ?: return TransportState(false, false, "حالة الشبكة غير معروفة", previousEthernet)
        val isEth = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val isCell = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val label = when {
            isEth -> "كيبل إيثرنت نشط (الأفضل للثبات)"
            isWifi -> "واي فاي (احتمالية أعلى للـ Jitter)"
            isCell -> "بيانات الجوال"
            else -> "اتصال نشط"
        }
        return TransportState(
            isConnected = true,
            isEthernet = isEth,
            labelAr = label,
            droppedFromEthernet = previousEthernet && !isEth
        )
    }

    fun detectCurrentTransport(): TransportKind {
        val cm = connectivityManager ?: return TransportKind.OFFLINE
        val active = cm.activeNetwork ?: return TransportKind.OFFLINE
        val caps = cm.getNetworkCapabilities(active) ?: return TransportKind.OFFLINE
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> TransportKind.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TransportKind.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TransportKind.CELLULAR
            else -> TransportKind.OFFLINE
        }
    }

    private fun detectInterfaceMtu(): Int {
        val cm = connectivityManager ?: return 1500
        val active = cm.activeNetwork ?: return 1500
        val props = cm.getLinkProperties(active) ?: return 1500
        val mtu = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) props.mtu else 0
        return if (mtu in 1280..1500) mtu else 1500
    }

    /**
     * Captures a single live network sample on Dispatchers.IO.
     * Operates fully independently of VpnService.
     */
    suspend fun sampleOnce(probeHost: String = "1.1.1.1", probePort: Int = 443): NetSample =
        withContext(Dispatchers.IO) {
            val currentTransport = detectCurrentTransport()
            _transport.value = currentTransport

            val rtt = if (currentTransport == TransportKind.OFFLINE) {
                null
            } else {
                diagnostics.measureTcpRttMs(probeHost, probePort, timeoutMs = 1100)
            }

            val isLost = rtt == null
            val measuredPing: Float
            val jitter: Float
            val p95: Float
            val spikes: Int
            val lossPct: Float
            val dropFlag: Boolean

            synchronized(statsLock) {
                rollingLossWindow.record(isLost = isLost)
                measuredPing = rtt ?: (rollingRtts.lastOrNull() ?: 0f)
                if (rtt != null) {
                    if (rollingRtts.size >= MAX_ROLLING_WINDOW) {
                        rollingRtts.removeFirst()
                    }
                    rollingRtts.addLast(rtt)
                    jitterTracker.recordSample(rtt)
                }

                val rttList = rollingRtts.toList()
                p95 = LatencyMath.percentile95(rttList)
                spikes = LatencyMath.countSpikes(rttList)
                lossPct = rollingLossWindow.lossPercent()
                jitter = jitterTracker.smoothedJitterMs
                dropFlag = pendingDropFlagForSample
                pendingDropFlagForSample = false
            }

            NetSample(
                timestampMs = System.currentTimeMillis(),
                pingMs = measuredPing,
                jitterMs = jitter,
                p95Ms = p95,
                lossPercent = lossPct.coerceIn(0f, 100f),
                spikeCount = spikes,
                transport = currentTransport,
                ethernetDropEvent = dropFlag
            )
        }

    /**
     * Deep 20-sample TCP RTT probe computing Min/Avg/P95/Max, RFC 3550 smoothed jitter,
     * desync spike count, packet loss %, Hit-Reg score, and Arabic tournament verdict.
     */
    suspend fun runDeepProbe(
        host: String = "1.1.1.1",
        labelAr: String = "الشرق الأوسط · Anycast",
        port: Int = 443,
        samples: Int = 20,
        timeoutMs: Int = 900
    ): AdvancedProbeReport = withContext(Dispatchers.IO) {
        val rtts = mutableListOf<Int>()
        val lostIdx = mutableListOf<Int>()

        for (i in 0 until samples) {
            val t0 = System.nanoTime()
            try {
                Socket().use { s ->
                    s.tcpNoDelay = true
                    s.connect(InetSocketAddress(host, port), timeoutMs)
                }
                val ms = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                rtts.add(ms)
            } catch (_: Exception) {
                lostIdx.add(i)
            }
        }

        buildDeepProbeReport(host, labelAr, samples, rtts, lostIdx)
    }

    /**
     * Tests optimal MTU using ICMP Do-Not-Fragment (-M do) across standard candidates:
     * [1500, 1492, 1472, 1452, 1420, 1400, 1380, 1280].
     * Gracefully falls back with clear guidance when -M do is restricted on Android.
     */
    suspend fun discoverOptimalMtu(targetHost: String = "1.1.1.1"): MtuDiscoveryResult =
        withContext(Dispatchers.IO) {
            val candidates = listOf(1500, 1492, 1472, 1452, 1420, 1400, 1380, 1280)
            val steps = mutableListOf<MtuProbeStep>()

            for (mtu in candidates) {
                val payload = mtu - 28 // 20B IPv4 + 8B ICMP header
                try {
                    val process = ProcessBuilder(
                        "ping", "-c", "1", "-M", "do", "-s", payload.toString(), "-W", "1", targetHost
                    ).redirectErrorStream(true).start()

                    val output = process.inputStream.bufferedReader().use { it.readText() }
                    val finished = awaitProcess(process, 1800L)
                    if (!finished) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            process.destroyForcibly()
                        } else {
                            process.destroy()
                        }
                        steps.add(MtuProbeStep(mtu, false, "Timeout (payload ${payload}B)"))
                        continue
                    }
                    val exit = process.exitValue()
                    if (output.contains("invalid option", ignoreCase = true) ||
                        output.contains("Usage:", ignoreCase = true) ||
                        output.contains("not permitted", ignoreCase = true)
                    ) {
                        val fallbackMtu = detectInterfaceMtu()
                        val reason = "نظام الجهاز لا يدعم فحص -M do عبر ping. استخدم القيمة الآمنة 1380 لنفق VPN أو 1420/1492 للإيثرنت."
                        _mtuProbeResult.value = MtuProbeResult.Unsupported(reason)
                        steps.add(MtuProbeStep(fallbackMtu, true, reason))
                        val fallback = MtuDiscoveryResult(
                            optimalMtu = fallbackMtu,
                            dfSupported = false,
                            targetHost = targetHost,
                            timestampMs = System.currentTimeMillis(),
                            steps = steps
                        )
                        _mtuResult.value = fallback
                        return@withContext fallback
                    }

                    if (exit == 0) {
                        val note = if (mtu >= 1492) {
                            "مسار نظيف بدون تجزئة (للـ VPN يفضّل خصم ترويسة النفق واستخدام 1380–1420)."
                        } else {
                            "اضبط قيمة MTU في الـ VPN على $mtu لمنع تكسير الحزم وتقليل الدمج الوهمي."
                        }
                        steps.add(MtuProbeStep(mtu, true, note))
                        _mtuProbeResult.value = MtuProbeResult.Optimal(mtu, targetHost, note)
                        val optimal = MtuDiscoveryResult(
                            optimalMtu = mtu,
                            dfSupported = true,
                            targetHost = targetHost,
                            timestampMs = System.currentTimeMillis(),
                            steps = steps
                        )
                        _mtuResult.value = optimal
                        return@withContext optimal
                    } else {
                        steps.add(MtuProbeStep(mtu, false, "Fragment/drop (payload ${payload}B)"))
                    }
                } catch (e: Exception) {
                    val fallbackMtu = detectInterfaceMtu()
                    val reason = "تعذر تشغيل فاحص ICMP: ${e.message ?: "غير مدعوم"} — القيمة الموصى بها 1380."
                    _mtuProbeResult.value = MtuProbeResult.Unsupported(reason)
                    steps.add(MtuProbeStep(fallbackMtu, true, reason))
                    val fallback = MtuDiscoveryResult(
                        optimalMtu = fallbackMtu,
                        dfSupported = false,
                        targetHost = targetHost,
                        timestampMs = System.currentTimeMillis(),
                        steps = steps
                    )
                    _mtuResult.value = fallback
                    return@withContext fallback
                }
            }

            val fallbackMtu = detectInterfaceMtu()
            val reason = "لم تمر أي حزمة اختبار؛ تأكد من اتصال الإنترنت أو استخدم 1280–1380."
            _mtuProbeResult.value = MtuProbeResult.Unsupported(reason)
            steps.add(MtuProbeStep(fallbackMtu, false, reason))
            val result = MtuDiscoveryResult(
                optimalMtu = fallbackMtu,
                dfSupported = false,
                targetHost = targetHost,
                timestampMs = System.currentTimeMillis(),
                steps = steps
            )
            _mtuResult.value = result
            result
        }

    fun resetSessionStats() {
        synchronized(statsLock) {
            jitterTracker.reset()
            rollingRtts.clear()
            rollingLossWindow.reset()
            pendingDropFlagForSample = false
        }
    }

    /**
     * Exact sliding-window packet loss tracker (zero drift on eviction).
     */
    internal class RollingLossWindow(private val capacity: Int) {
        private val outcomes = ArrayDeque<Boolean>(capacity)
        private var lostCount = 0

        fun record(isLost: Boolean) {
            if (outcomes.size >= capacity) {
                if (outcomes.removeFirst()) {
                    lostCount = (lostCount - 1).coerceAtLeast(0)
                }
            }
            outcomes.addLast(isLost)
            if (isLost) lostCount++
        }

        fun lossPercent(): Float {
            if (outcomes.isEmpty()) return 0f
            return (lostCount.toFloat() / outcomes.size.toFloat()) * 100f
        }

        fun reset() {
            outcomes.clear()
            lostCount = 0
        }
    }

    companion object {
        private const val MAX_ROLLING_WINDOW = 40

        /**
         * Pure deep-probe report builder (unit-testable, zero Android dependencies).
         */
        fun buildDeepProbeReport(
            host: String,
            labelAr: String,
            samples: Int,
            rtts: List<Int>,
            lostIdx: List<Int>
        ): AdvancedProbeReport {
            if (rtts.isEmpty()) {
                return AdvancedProbeReport(
                    host = host,
                    labelAr = labelAr,
                    minPingMs = null,
                    avgPingMs = null,
                    p95PingMs = null,
                    maxPingMs = null,
                    jitterMs = null,
                    spikeCount = 0,
                    packetLossPct = 100,
                    hitRegScore = 0,
                    samplesMs = emptyList(),
                    lostIndices = lostIdx,
                    verdictAr = "المسار لا يستجيب حالياً"
                )
            }

            val sorted = rtts.sorted()
            val min = sorted.first()
            val max = sorted.last()
            val avg = rtts.average().toInt()
            val p95Index = (ceil(0.95 * sorted.size).toInt() - 1).coerceIn(0, sorted.lastIndex)
            val p95 = sorted[p95Index]

            // RFC 3550 smoothed jitter
            var smoothedJitter = 0.0
            for (i in 1 until rtts.size) {
                val diff = abs(rtts[i] - rtts[i - 1]).toDouble()
                smoothedJitter += (diff - smoothedJitter) / 16.0
            }

            // Spike threshold causing shot-registration desync
            val spikeThreshold = (avg + 25).coerceAtLeast((avg * 1.5).toInt())
            val spikeCount = rtts.count { it > spikeThreshold }

            val safeSamples = samples.coerceAtLeast(1)
            val lossPct = (lostIdx.size * 100) / safeSamples

            val penalty = (lossPct * 9) +
                (smoothedJitter * 2.4).toInt() +
                (spikeCount * 3) +
                ((p95 - avg).coerceAtLeast(0) / 2) +
                ((avg - 35).coerceAtLeast(0) / 4)
            val score = (100 - penalty).coerceIn(0, 100)

            val verdict = when {
                score >= 88 -> "ممتاز للبطولات — تسجيل طلقات صلب"
                score >= 70 -> "جيد — تذبذب بسيط مقبول"
                score >= 45 -> "تحذير دمج وهمي — راجع الكيبل أو السيرفر"
                else -> "خطر دمج وهمي عالٍ — لا تبدأ الماتش قبل التغيير"
            }

            return AdvancedProbeReport(
                host = host,
                labelAr = labelAr,
                minPingMs = min,
                avgPingMs = avg,
                p95PingMs = p95,
                maxPingMs = max,
                jitterMs = (smoothedJitter * 10).toInt() / 10.0,
                spikeCount = spikeCount,
                packetLossPct = lossPct,
                hitRegScore = score,
                samplesMs = rtts,
                lostIndices = lostIdx,
                verdictAr = verdict
            )
        }
    }

    private fun awaitProcess(process: Process, timeoutMs: Long): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        } else {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                try {
                    process.exitValue()
                    return true
                } catch (_: IllegalThreadStateException) {
                    try {
                        Thread.sleep(40L)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return false
                    }
                }
            }
            false
        }
    }
}
