package com.example.core.engine

import android.content.Context
import com.example.core.model.HitRegCalculator
import com.example.core.model.MatchLogEntry
import com.example.core.model.RootCauseDiagnosis
import com.example.core.model.ThermalLevel
import com.example.core.model.TransportKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class SessionDiagnosis(
    val totalSamples: Int,
    val worstPingMs: Int?,
    val avgHitReg: Int?,
    val ethDropsDetected: Int,
    val thermalSpikes: Int,
    val rootCauseAr: String
)

/**
 * Zero-dependency thread-safe JSONL ring buffer retaining the last 4 hours of telemetry
 * at 2-second sampling (max 7,200 entries) plus automated fake-damage root-cause diagnosis.
 */
class MatchLogRepository(context: Context) {

    private val mutex = Mutex()
    private val logFile = File(context.applicationContext.filesDir, FILE_NAME)
    private val memoryRing = ArrayDeque<MatchLogEntry>(MAX_ENTRIES)
    private var loaded = false
    private var appendsSinceCompact = 0

    suspend fun loadIfNeeded() = withContext(Dispatchers.IO) {
        mutex.withLock { loadIfNeededLocked() }
    }

    private fun loadIfNeededLocked() {
        if (loaded) return
        loaded = true
        if (!logFile.exists()) return
        val cutoff = System.currentTimeMillis() - RETENTION_MS
        try {
            logFile.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    parseEntry(line)?.let { entry ->
                        if (entry.timestampMs >= cutoff) {
                            if (memoryRing.size >= MAX_ENTRIES) memoryRing.removeFirst()
                            memoryRing.addLast(entry)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    suspend fun append(entry: MatchLogEntry) = withContext(Dispatchers.IO) {
        mutex.withLock {
            loadIfNeededLocked()
            if (memoryRing.size >= MAX_ENTRIES) {
                memoryRing.removeFirst()
            }
            memoryRing.addLast(entry)
            try {
                logFile.appendText(toJsonLine(entry) + "\n")
                appendsSinceCompact++
                if (appendsSinceCompact >= COMPACT_INTERVAL) {
                    appendsSinceCompact = 0
                    compactLocked()
                }
            } catch (_: Exception) {
            }
        }
    }

    suspend fun getRecentEntries(maxCount: Int = MAX_ENTRIES): List<MatchLogEntry> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                loadIfNeededLocked()
                val cutoff = System.currentTimeMillis() - RETENTION_MS
                memoryRing.filter { it.timestampMs >= cutoff }.takeLast(maxCount)
            }
        }

    suspend fun analyze(): RootCauseDiagnosis = withContext(Dispatchers.IO) {
        val recent = getRecentEntries()
        HitRegCalculator.diagnoseRootCause(recent)
    }

    /**
     * Evaluates the most recent session slice (default last 900 samples = 30 min @ 2s)
     * detecting Ethernet transitions, repeated packet loss, jitter spikes, and thermal throttling.
     */
    suspend fun diagnoseLastSession(limit: Int = 900): SessionDiagnosis =
        withContext(Dispatchers.IO) {
            val samples = getRecentEntries(limit)
            buildSessionDiagnosis(samples)
        }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            memoryRing.clear()
            try {
                if (logFile.exists()) logFile.delete()
            } catch (_: Exception) {
            }
        }
    }

    private fun compactLocked() {
        val cutoff = System.currentTimeMillis() - RETENTION_MS
        while (memoryRing.isNotEmpty() && memoryRing.first().timestampMs < cutoff) {
            memoryRing.removeFirst()
        }
        try {
            val tmp = File(logFile.parentFile, "$FILE_NAME.tmp")
            tmp.bufferedWriter().use { writer ->
                memoryRing.forEach { entry ->
                    writer.write(toJsonLine(entry))
                    writer.newLine()
                }
            }
            if (!tmp.renameTo(logFile)) {
                tmp.copyTo(logFile, overwrite = true)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun toJsonLine(entry: MatchLogEntry): String = JSONObject().apply {
        put("t", entry.timestampMs)
        put("p", entry.pingMs.toDouble())
        put("j", entry.jitterMs.toDouble())
        put("p95", entry.p95Ms.toDouble())
        put("l", entry.lossPercent.toDouble())
        put("tr", entry.transport.name)
        put("r", entry.ramFreeMb)
        put("bt", entry.batteryTempC.toDouble())
        put("th", entry.thermalLevel.name)
        put("hz", entry.activeHz.toDouble())
        put("ed", entry.ethernetDrop)
    }.toString()

    private fun parseEntry(line: String): MatchLogEntry? {
        if (line.isBlank()) return null
        return try {
            val o = JSONObject(line)
            val rawPing = o.optDouble("p", 0.0)
            val rawP95 = o.optDouble("p95", 0.0)
            MatchLogEntry(
                timestampMs = o.getLong("t"),
                pingMs = if (rawPing == 999.0 || rawPing < 0.0 || !rawPing.isFinite()) 0f else rawPing.toFloat(),
                jitterMs = o.optDouble("j", 0.0).let { if (it == 999.0 || it < 0.0 || !it.isFinite()) 0f else it.toFloat() },
                p95Ms = if (rawP95 == 999.0 || rawP95 < 0.0 || !rawP95.isFinite()) 0f else rawP95.toFloat(),
                lossPercent = o.optDouble("l", 0.0).toFloat(),
                transport = runCatching { TransportKind.valueOf(o.getString("tr")) }
                    .getOrDefault(TransportKind.OFFLINE),
                ramFreeMb = o.optLong("r", 0L),
                batteryTempC = o.optDouble("bt", 0.0).toFloat(),
                thermalLevel = runCatching { ThermalLevel.valueOf(o.getString("th")) }
                    .getOrDefault(ThermalLevel.NORMAL),
                activeHz = o.optDouble("hz", 60.0).toFloat(),
                ethernetDrop = o.optBoolean("ed", false)
            )
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val FILE_NAME = "match_telemetry.jsonl"
        private const val RETENTION_MS = 4L * 60L * 60L * 1000L // 4 hours
        private const val MAX_ENTRIES = 7200 // 4h @ 2s
        private const val COMPACT_INTERVAL = 120

        /**
         * Pure session root-cause diagnosis helper (unit-testable, zero Android dependencies).
         */
        fun buildSessionDiagnosis(samples: List<MatchLogEntry>): SessionDiagnosis {
            if (samples.isEmpty()) {
                return SessionDiagnosis(0, null, null, 0, 0, "لا توجد بيانات جلسة كافية بعد.")
            }

            val validP95s = samples.map { it.p95Ms }.filter { it > 0f && it != 999f && it.isFinite() }
            val worst = validP95s.maxOrNull()?.toInt()
            val measuredSamples = samples.filter { it.pingMs > 0f && it.pingMs != 999f && it.p95Ms != 999f && it.pingMs.isFinite() }
            val avgScore = if (measuredSamples.isEmpty()) {
                null
            } else {
                measuredSamples.map { s ->
                    HitRegCalculator.calculateScore(
                        pingMs = s.pingMs,
                        jitterMs = s.jitterMs,
                        p95Ms = s.p95Ms.coerceAtLeast(0f).let { if (it == 999f) 0f else it },
                        lossPercent = s.lossPercent,
                        ethernetDropped = s.ethernetDrop,
                        thermalLevel = s.thermalLevel
                    )
                }.average().toInt()
            }
            val lossCount = samples.count { it.lossPercent > 0f }
            val jitterSpikes = measuredSamples.count { it.jitterMs > 12f && it.jitterMs != 999f }
            val thermalCount = samples.count { it.thermalLevel == ThermalLevel.SEVERE }

            var ethDrops = 0
            for (i in 1 until samples.size) {
                val prevEth = samples[i - 1].transport == TransportKind.ETHERNET
                val curEth = samples[i].transport == TransportKind.ETHERNET
                if (prevEth && !curEth) ethDrops++
            }

            val rootCause = when {
                ethDrops > 0 -> "السبب الأرجح: فصل محول الإيثرنت أو التحويل التلقائي للواي فاي ($ethDrops مرة)."
                lossCount > samples.size / 10 -> "السبب الأرجح: فقدان حزم متكرر (Packet Loss) من مزود الخدمة أو السيرفر."
                jitterSpikes > samples.size / 8 -> "السبب الأرجح: تذبذب عالٍ في الجيتر (Jitter Spikes) — جرّب VPN معزول على فرانكفورت/دبي."
                thermalCount > 3 -> "السبب الأرجح: ارتفاع حرارة الجهاز أدى لهبوط الأداء — شغّل المبرّد أو فعل فصل الشحن."
                avgScore != null && avgScore >= 85 -> "أداء الجلسة ممتاز ومستقر بدون مؤشرات دمج وهمي."
                avgScore == null -> "لا توجد قراءات بنق صالحة بعد لتشخيص الجلسة."
                else -> "عدم استقرار متقطع — افحص قيمة MTU وقارن السيرفرات قبل الماتش القادم."
            }

            return SessionDiagnosis(
                totalSamples = samples.size,
                worstPingMs = worst,
                avgHitReg = avgScore,
                ethDropsDetected = ethDrops,
                thermalSpikes = thermalCount,
                rootCauseAr = rootCause
            )
        }
    }
}
