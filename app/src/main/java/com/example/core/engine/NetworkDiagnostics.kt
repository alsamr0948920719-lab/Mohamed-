package com.example.core.engine

import com.example.core.model.LatencyMath
import com.example.core.model.RegionProbeResult
import com.example.core.model.RegionServer
import com.example.core.model.Rfc3550JitterTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Pure non-root TCP RTT diagnostics on Dispatchers.IO.
 * Measures real socket handshake round-trip time (never touches game traffic or OBB files).
 */
class NetworkDiagnostics {

    val defaultRegions: List<RegionServer> = listOf(
        RegionServer(
            id = "me_cf",
            nameEn = "Middle East · Anycast",
            nameAr = "الشرق الأوسط · Anycast",
            regionTag = "ME",
            host = "1.1.1.1",
            port = 443
        ),
        RegionServer(
            id = "eu_google",
            nameEn = "Europe · Frankfurt/Anycast",
            nameAr = "أوروبا · فرانكفورت",
            regionTag = "EU",
            host = "8.8.8.8",
            port = 443
        ),
        RegionServer(
            id = "eu_quad9",
            nameEn = "Europe · Zurich Core",
            nameAr = "أوروبا · زيوريخ",
            regionTag = "CH",
            host = "9.9.9.9",
            port = 443
        ),
        RegionServer(
            id = "eu_opendns",
            nameEn = "Global · OpenDNS Edge",
            nameAr = "عالمي · OpenDNS",
            regionTag = "GL",
            host = "208.67.222.222",
            port = 443
        ),
        RegionServer(
            id = "sg_cf",
            nameEn = "Asia · Secondary Edge",
            nameAr = "آسيا · المسار الثانوي",
            regionTag = "AS",
            host = "1.0.0.1",
            port = 443
        )
    )

    /**
     * Measures a single TCP connect RTT in milliseconds, or null on timeout/failure.
     */
    suspend fun measureTcpRttMs(
        host: String,
        port: Int = 443,
        timeoutMs: Int = 1200
    ): Float? = withContext(Dispatchers.IO) {
        val socket = Socket()
        return@withContext try {
            val startNs = System.nanoTime()
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000f
            elapsedMs
        } catch (_: Exception) {
            null
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Probes a single server with multiple samples and computes Ping, RFC 3550 Jitter, P95, and Loss %.
     */
    suspend fun probeServer(
        server: RegionServer,
        samples: Int = 5,
        timeoutMs: Int = 1100
    ): RegionProbeResult = withContext(Dispatchers.IO) {
        val rtts = ArrayList<Float>(samples)
        var failed = 0
        repeat(samples) {
            val rtt = measureTcpRttMs(server.host, server.port, timeoutMs)
            if (rtt != null) {
                rtts.add(rtt)
            } else {
                failed++
            }
        }
        val lossPct = (failed.toFloat() / samples.toFloat()) * 100f
        if (rtts.isEmpty()) {
            return@withContext RegionProbeResult(
                server = server,
                avgPingMs = -1f,
                jitterMs = 0f,
                p95Ms = -1f,
                lossPercent = 100f,
                isReachable = false
            )
        }
        val avg = rtts.average().toFloat()
        val jitter = Rfc3550JitterTracker.computeSeries(rtts)
        val p95 = LatencyMath.percentile95(rtts)
        RegionProbeResult(
            server = server,
            avgPingMs = avg,
            jitterMs = jitter,
            p95Ms = p95,
            lossPercent = lossPct,
            isReachable = true
        )
    }

    /**
     * Probes all regions concurrently on Dispatchers.IO and flags the best reachable server.
     */
    suspend fun probeAllRegions(
        regions: List<RegionServer> = defaultRegions,
        samplesPerServer: Int = 5
    ): List<RegionProbeResult> = coroutineScope {
        val results = regions.map { server ->
            async(Dispatchers.IO) { probeServer(server, samplesPerServer) }
        }.awaitAll()

        val sorted = results.sortedWith(
            compareByDescending<RegionProbeResult> { it.isReachable }
                .thenBy { it.lossPercent }
                .thenBy { if (it.avgPingMs < 0f) Float.MAX_VALUE else it.avgPingMs + it.jitterMs * 1.5f }
        )
        val bestId = sorted.firstOrNull { it.isReachable }?.server?.id
        sorted.map { it.copy(isBest = it.server.id == bestId) }
    }
}
