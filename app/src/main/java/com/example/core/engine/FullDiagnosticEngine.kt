package com.example.core.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import com.example.core.model.BufferbloatGrade
import com.example.core.model.BufferbloatReport
import com.example.core.model.GatewayIsolationReport
import com.example.core.model.PrivateDnsResult
import com.example.core.model.PrivateDnsStatus
import com.example.core.model.TransportKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocketFactory

/**
 * Real-data diagnostic engine running strictly on Dispatchers.IO (zero root, VPN-independent):
 * - Gateway/router vs external internet fault isolation
 * - Bounded manual Bufferbloat test (<= 3 MB download burst)
 * - Private DNS (DoT port 853, TCP 443 fallback) benchmark + active status detection
 */
class FullDiagnosticEngine(
    context: Context,
    private val diagnostics: NetworkDiagnostics = NetworkDiagnostics()
) {
    private val appContext = context.applicationContext
    private val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)

    data class DnsCandidate(val hostname: String, val label: String)

    val dnsCandidates = listOf(
        DnsCandidate("one.one.one.one", "Cloudflare"),
        DnsCandidate("dns.google", "Google"),
        DnsCandidate("dns.quad9.net", "Quad9"),
        DnsCandidate("dns.opendns.com", "OpenDNS")
    )

    fun readDefaultGatewayIp(): String? {
        val cm = connectivityManager ?: return null
        val network = cm.activeNetwork ?: return null
        val lp = cm.getLinkProperties(network) ?: return null
        for (route in lp.routes) {
            val gw = route.gateway
            if (route.isDefaultRoute && gw is Inet4Address && !gw.isAnyLocalAddress && !gw.isLoopbackAddress) {
                return gw.hostAddress
            }
        }
        // Fallback: any non-zero IPv4 gateway route
        for (route in lp.routes) {
            val gw = route.gateway
            if (gw is Inet4Address && !gw.isAnyLocalAddress && !gw.isLoopbackAddress) {
                return gw.hostAddress
            }
        }
        return null
    }

    fun detectPrivateDnsStatus(): PrivateDnsStatus {
        val cm = connectivityManager
        val network = cm?.activeNetwork
        val lp = network?.let { cm.getLinkProperties(it) }
        val lpActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && lp != null) {
            runCatching { lp.isPrivateDnsActive }.getOrDefault(false)
        } else {
            false
        }
        val lpServer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && lp != null) {
            runCatching { lp.privateDnsServerName }.getOrNull()
        } else {
            null
        }
        val mode = runCatching {
            Settings.Global.getString(appContext.contentResolver, "private_dns_mode")
        }.getOrNull()
        val specifier = runCatching {
            Settings.Global.getString(appContext.contentResolver, "private_dns_specifier")
        }.getOrNull()

        val active = lpActive || mode.equals("hostname", ignoreCase = true) || mode.equals("opportunistic", ignoreCase = true)
        return PrivateDnsStatus(
            isActive = active,
            mode = mode ?: if (lpActive) "active" else "off",
            specifier = lpServer ?: specifier
        )
    }

    suspend fun probeGatewayVsInternet(
        internetHost: String = "1.1.1.1",
        samples: Int = 8
    ): GatewayIsolationReport = withContext(Dispatchers.IO) {
        val gwIp = readDefaultGatewayIp()
        val caps = connectivityManager?.activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val isEth = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        val (gwStats, method) = if (gwIp != null) {
            probeGateway(gwIp, samples)
        } else {
            DiagnosticMath.computeStats(emptyList(), samples) to "NONE"
        }

        val inetRtts = mutableListOf<Int>()
        repeat(samples) {
            val rtt = diagnostics.measureTcpRttMs(internetHost, 443, 1200)
            if (rtt != null) {
                inetRtts.add(rtt.toInt().coerceAtLeast(1))
            }
            delay(50L)
        }
        val inetStats = DiagnosticMath.computeStats(inetRtts, samples)

        val fault = DiagnosticMath.classifyFaultLocation(
            gatewayIp = gwIp,
            gatewayAvgMs = gwStats.avgMs,
            gatewayLossPct = gwStats.lossPct,
            internetAvgMs = inetStats.avgMs,
            internetLossPct = inetStats.lossPct,
            isWifi = isWifi,
            isEthernet = isEth
        )

        GatewayIsolationReport(
            gatewayIp = gwIp,
            gatewayMinMs = gwStats.minMs,
            gatewayAvgMs = gwStats.avgMs,
            gatewayP95Ms = gwStats.p95Ms,
            gatewayMaxMs = gwStats.maxMs,
            gatewayJitterMs = gwStats.jitterMs,
            gatewayLossPct = gwStats.lossPct,
            internetHost = internetHost,
            internetMinMs = inetStats.minMs,
            internetAvgMs = inetStats.avgMs,
            internetP95Ms = inetStats.p95Ms,
            internetMaxMs = inetStats.maxMs,
            internetJitterMs = inetStats.jitterMs,
            internetLossPct = inetStats.lossPct,
            faultLocation = fault,
            gatewayProbeMethod = method,
            timestampMs = System.currentTimeMillis()
        )
    }

    private suspend fun probeGateway(gwIp: String, samples: Int): Pair<NullablePingStats, String> {
        // First try fast TCP handshake on common router ports (80, 443, 53)
        val openPort = listOf(80, 443, 53).firstOrNull { port ->
            diagnostics.measureTcpRttMs(gwIp, port, 450) != null
        }
        if (openPort != null) {
            val rtts = mutableListOf<Int>()
            repeat(samples) {
                val rtt = diagnostics.measureTcpRttMs(gwIp, openPort, 600)
                if (rtt != null) rtts.add(rtt.toInt().coerceAtLeast(1))
                delay(40L)
            }
            return DiagnosticMath.computeStats(rtts, samples) to "TCP:$openPort"
        }

        // Fallback to single-packet ICMP ping if router drops TCP on LAN ports
        val rtts = mutableListOf<Int>()
        repeat(samples.coerceAtMost(6)) {
            val rtt = runSingleIcmpPing(gwIp)
            if (rtt != null) rtts.add(rtt)
            delay(40L)
        }
        return DiagnosticMath.computeStats(rtts, samples.coerceAtMost(6)) to "ICMP"
    }

    private fun runSingleIcmpPing(host: String): Int? {
        return try {
            val process = ProcessBuilder("ping", "-c", "1", "-W", "1", host)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val finished = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                process.waitFor(1400L, TimeUnit.MILLISECONDS)
            } else {
                val deadline = System.currentTimeMillis() + 1400L
                var done = false
                while (System.currentTimeMillis() < deadline) {
                    try {
                        process.exitValue()
                        done = true
                        break
                    } catch (_: IllegalThreadStateException) {
                        Thread.sleep(30L)
                    }
                }
                done
            }
            if (!finished) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) process.destroyForcibly() else process.destroy()
                return null
            }
            if (process.exitValue() != 0) return null
            val match = PING_TIME_REGEX.find(output)
            match?.groupValues?.getOrNull(1)?.toFloatOrNull()?.toInt()?.coerceAtLeast(1)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Manual bounded Bufferbloat test:
     * 1) Measures 5 idle TCP RTT samples to 1.1.1.1:443
     * 2) Runs a bounded HTTP download burst (strictly capped at <= 3 MB and 8 seconds)
     *    while probing TCP RTT concurrently to expose router queue spikes.
     */
    suspend fun runBoundedBufferbloatTest(
        probeHost: String = "1.1.1.1",
        downloadUrl: String = BOUNDED_DOWNLOAD_URL
    ): BufferbloatReport = withContext(Dispatchers.IO) {
        val startedMs = System.currentTimeMillis()

        // Step 1: Idle RTT baseline
        val idleRtts = mutableListOf<Int>()
        repeat(5) {
            diagnostics.measureTcpRttMs(probeHost, 443, 1200)?.let {
                idleRtts.add(it.toInt().coerceAtLeast(1))
            }
            delay(50L)
        }
        val idleAvg = idleRtts.takeIf { it.isNotEmpty() }?.let { it.sum() / it.size }
        if (idleAvg == null) {
            return@withContext BufferbloatReport(
                grade = BufferbloatGrade.UNMEASURED,
                targetHost = probeHost,
                timestampMs = startedMs,
                errorNote = "لا يمكن قياس البنق وقت الخمول — تحقق من اتصال الإنترنت."
            )
        }

        // Step 2: Bounded download burst (<= 3 MB) + concurrent loaded probes
        val stopProbing = AtomicBoolean(false)
        val loadedRtts = mutableListOf<Int>()
        var bytesReadTotal = 0L
        var errorNote: String? = null

        coroutineScope {
            val probeJob = async(Dispatchers.IO) {
                while (!stopProbing.get() && loadedRtts.size < 14) {
                    diagnostics.measureTcpRttMs(probeHost, 443, 1200)?.let { rtt ->
                        synchronized(loadedRtts) { loadedRtts.add(rtt.toInt().coerceAtLeast(1)) }
                    }
                    delay(120L)
                }
            }

            val downloadJob = async(Dispatchers.IO) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 4000
                        readTimeout = 4500
                        requestMethod = "GET"
                        instanceFollowRedirects = true
                        setRequestProperty("Accept-Encoding", "identity")
                    }
                    val buffer = ByteArray(16 * 1024)
                    val deadline = System.currentTimeMillis() + MAX_BURST_DURATION_MS
                    conn.inputStream.use { stream ->
                        while (bytesReadTotal < MAX_DOWNLOAD_BYTES && System.currentTimeMillis() < deadline) {
                            val remaining = (MAX_DOWNLOAD_BYTES - bytesReadTotal).toInt().coerceAtMost(buffer.size)
                            val read = stream.read(buffer, 0, remaining)
                            if (read <= 0) break
                            bytesReadTotal += read
                        }
                    }
                } catch (e: Exception) {
                    errorNote = e.message
                } finally {
                    runCatching { conn?.disconnect() }
                    stopProbing.set(true)
                }
            }

            downloadJob.await()
            stopProbing.set(true)
            probeJob.await()
        }

        val snapshotLoaded = synchronized(loadedRtts) { loadedRtts.toList() }
        val loadedAvg = snapshotLoaded.takeIf { it.isNotEmpty() }?.let { it.sum() / it.size }
        val durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
        val delta = if (loadedAvg != null) (loadedAvg - idleAvg).coerceAtLeast(0) else null
        val grade = DiagnosticMath.gradeBufferbloat(idleAvg, loadedAvg)

        BufferbloatReport(
            idleAvgMs = idleAvg,
            loadedAvgMs = loadedAvg,
            deltaMs = delta,
            downloadedBytes = bytesReadTotal,
            durationMs = durationMs,
            grade = grade,
            targetHost = probeHost,
            timestampMs = System.currentTimeMillis(),
            errorNote = if (bytesReadTotal == 0L) errorNote ?: "تعذر تنفيذ التحميل المحدود (≤ 3 MB)" else null
        )
    }

    /**
     * Benchmarks Android Private DNS (DoT) compatible hostnames over TLS 853 (fallback TCP 443).
     */
    suspend fun benchmarkPrivateDns(): List<PrivateDnsResult> = coroutineScope {
        val rawResults = dnsCandidates.map { candidate ->
            async(Dispatchers.IO) {
                val dotRtt = measureTlsPortRttMs(candidate.hostname, 853, 1200)
                if (dotRtt != null) {
                    PrivateDnsResult(
                        hostname = candidate.hostname,
                        label = candidate.label,
                        portUsed = 853,
                        rttMs = dotRtt,
                        reachable = true
                    )
                } else {
                    val tcpFallback = diagnostics.measureTcpRttMs(candidate.hostname, 443, 1100)
                    PrivateDnsResult(
                        hostname = candidate.hostname,
                        label = candidate.label,
                        portUsed = 443,
                        rttMs = tcpFallback?.toInt()?.coerceAtLeast(1),
                        reachable = tcpFallback != null
                    )
                }
            }
        }.awaitAll()
        DiagnosticMath.selectBestDns(rawResults)
    }

    private fun measureTlsPortRttMs(host: String, port: Int, timeoutMs: Int): Int? {
        val rawSocket = Socket()
        return try {
            val startNs = System.nanoTime()
            rawSocket.tcpNoDelay = true
            rawSocket.connect(InetSocketAddress(host, port), timeoutMs)
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            (factory.createSocket(rawSocket, host, port, true) as javax.net.ssl.SSLSocket).use { ssl ->
                ssl.soTimeout = timeoutMs
                ssl.startHandshake()
            }
            ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { rawSocket.close() }
        }
    }

    fun detectCurrentTransport(): TransportKind {
        val cm = connectivityManager ?: return TransportKind.OFFLINE
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } ?: return TransportKind.OFFLINE
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> TransportKind.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TransportKind.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TransportKind.CELLULAR
            else -> TransportKind.OFFLINE
        }
    }

    companion object {
        private const val BOUNDED_DOWNLOAD_URL = "https://speed.cloudflare.com/__down?bytes=2000000"
        private const val MAX_DOWNLOAD_BYTES = 3_000_000L // Hard cap <= 3 MB
        private const val MAX_BURST_DURATION_MS = 8_000L
        private val PING_TIME_REGEX = Regex("""time[=<]\s*([0-9]+(?:\.[0-9]+)?)\s*ms""")
    }
}
