package com.example.core.engine

import android.content.Context
import com.example.core.model.BufferbloatGrade
import com.example.core.model.CompareSlot
import com.example.core.model.ComparisonVerdict
import com.example.core.model.ConnectionSnapshot
import com.example.core.model.TransportKind
import com.example.core.model.WifiLinkDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Local JSON store persisting Ethernet vs Wi-Fi 7 (PC Hotspot) benchmark snapshots across restarts.
 */
class ConnectionCompareRepository(context: Context) {

    private val mutex = Mutex()
    private val file = File(context.applicationContext.filesDir, FILE_NAME)
    private var loaded = false
    private var ethSnapshot: ConnectionSnapshot? = null
    private var wifiSnapshot: ConnectionSnapshot? = null

    private val _verdict = MutableStateFlow(DiagnosticMath.compareSnapshots(null, null))
    val verdict: StateFlow<ComparisonVerdict> = _verdict.asStateFlow()

    suspend fun loadIfNeeded() = withContext(Dispatchers.IO) {
        mutex.withLock {
            loadLocked()
            emitLocked()
        }
    }

    suspend fun saveSnapshot(snapshot: ConnectionSnapshot): ComparisonVerdict = withContext(Dispatchers.IO) {
        mutex.withLock {
            loadLocked()
            when (snapshot.slot) {
                CompareSlot.ETHERNET -> ethSnapshot = snapshot
                CompareSlot.WIFI7_HOTSPOT -> wifiSnapshot = snapshot
            }
            persistLocked()
            emitLocked()
        }
    }

    suspend fun updateWifiLabel(newLabel: String) = withContext(Dispatchers.IO) {
        val cleaned = newLabel.trim().take(60)
        if (cleaned.isEmpty()) return@withContext
        mutex.withLock {
            loadLocked()
            wifiSnapshot = wifiSnapshot?.copy(label = cleaned)
            persistLocked()
            emitLocked()
        }
    }

    suspend fun clearAll(): ComparisonVerdict = withContext(Dispatchers.IO) {
        mutex.withLock {
            ethSnapshot = null
            wifiSnapshot = null
            try {
                if (file.exists()) file.delete()
            } catch (_: Exception) {
            }
            emitLocked()
        }
    }

    private fun loadLocked() {
        if (loaded) return
        loaded = true
        if (!file.exists()) return
        try {
            val root = JSONObject(file.readText())
            ethSnapshot = root.optJSONObject("ethernet")?.let(::fromJson)
            wifiSnapshot = root.optJSONObject("wifi7")?.let(::fromJson)
        } catch (_: Exception) {
            ethSnapshot = null
            wifiSnapshot = null
        }
    }

    private fun persistLocked() {
        try {
            val root = JSONObject().apply {
                ethSnapshot?.let { put("ethernet", toJson(it)) }
                wifiSnapshot?.let { put("wifi7", toJson(it)) }
            }
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun emitLocked(): ComparisonVerdict {
        val next = DiagnosticMath.compareSnapshots(ethSnapshot, wifiSnapshot)
        _verdict.value = next
        return next
    }

    private fun toJson(s: ConnectionSnapshot): JSONObject = JSONObject().apply {
        put("slot", s.slot.name)
        put("label", s.label)
        put("ts", s.timestampMs)
        put("tr", s.transport.name)
        s.minPingMs?.let { put("min", it) }
        s.avgPingMs?.let { put("avg", it) }
        s.p95PingMs?.let { put("p95", it) }
        s.maxPingMs?.let { put("max", it) }
        s.jitterMs?.let { put("jit", it) }
        put("loss", s.lossPct)
        put("spikes", s.spikeCount)
        s.gatewayAvgMs?.let { put("gw", it) }
        put("bbGrade", s.bufferbloatGrade.name)
        s.bufferbloatDeltaMs?.let { put("bbDelta", it) }
        put("score", s.hitRegScore)
        put("mtu", s.interfaceMtu)
        s.wifiDetails?.let { w ->
            put("wifi", JSONObject().apply {
                put("isWifi", w.isWifi)
                put("isEth", w.isEthernet)
                w.rssiDbm?.let { put("rssi", it) }
                w.txLinkSpeedMbps?.let { put("tx", it) }
                w.rxLinkSpeedMbps?.let { put("rx", it) }
                w.frequencyMhz?.let { put("freq", it) }
                w.bandLabel?.let { put("band", it) }
                w.generationLabel?.let { put("gen", it) }
                put("locRestricted", w.locationRestrictedNote)
                put("pcHotspot", w.isLikelyPcHotspot)
            })
        }
    }

    private fun fromJson(o: JSONObject): ConnectionSnapshot? = try {
        val slot = CompareSlot.valueOf(o.getString("slot"))
        val wifiObj = o.optJSONObject("wifi")
        val wifi = wifiObj?.let { w ->
            WifiLinkDetails(
                isWifi = w.optBoolean("isWifi", false),
                isEthernet = w.optBoolean("isEth", false),
                rssiDbm = w.optNullableInt("rssi"),
                txLinkSpeedMbps = w.optNullableInt("tx"),
                rxLinkSpeedMbps = w.optNullableInt("rx"),
                frequencyMhz = w.optNullableInt("freq"),
                bandLabel = w.optString("band").takeIf { it.isNotBlank() },
                generationLabel = w.optString("gen").takeIf { it.isNotBlank() },
                locationRestrictedNote = w.optBoolean("locRestricted", false),
                isLikelyPcHotspot = w.optBoolean("pcHotspot", false)
            )
        }
        ConnectionSnapshot(
            slot = slot,
            label = o.optString("label", if (slot == CompareSlot.ETHERNET) "Ethernet" else "Wi-Fi 7 (PC)"),
            timestampMs = o.getLong("ts"),
            transport = runCatching { TransportKind.valueOf(o.getString("tr")) }.getOrDefault(TransportKind.OFFLINE),
            minPingMs = o.optNullableInt("min")?.takeUnless { it == 999 },
            avgPingMs = o.optNullableInt("avg")?.takeUnless { it == 999 },
            p95PingMs = o.optNullableInt("p95")?.takeUnless { it == 999 },
            maxPingMs = o.optNullableInt("max")?.takeUnless { it == 999 },
            jitterMs = if (o.has("jit") && !o.isNull("jit")) o.optDouble("jit").takeUnless { it == 999.0 || !it.isFinite() } else null,
            lossPct = o.optInt("loss", 0),
            spikeCount = o.optInt("spikes", 0),
            gatewayAvgMs = o.optNullableInt("gw")?.takeUnless { it == 999 },
            bufferbloatGrade = runCatching { BufferbloatGrade.valueOf(o.optString("bbGrade")) }.getOrDefault(BufferbloatGrade.UNMEASURED),
            bufferbloatDeltaMs = o.optNullableInt("bbDelta"),
            hitRegScore = o.optInt("score", 0),
            wifiDetails = wifi,
            interfaceMtu = o.optInt("mtu", 1500)
        )
    } catch (_: Exception) {
        null
    }

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null

    companion object {
        private const val FILE_NAME = "astrapulse_compare.json"
    }
}
