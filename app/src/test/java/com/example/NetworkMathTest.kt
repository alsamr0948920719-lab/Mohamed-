package com.example

import com.example.core.model.HitRegCalculator
import com.example.core.model.LatencyMath
import com.example.core.model.MatchLogEntry
import com.example.core.model.Rfc3550JitterTracker
import com.example.core.model.RootCauseType
import com.example.core.model.ThermalLevel
import com.example.core.model.TransportKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkMathTest {

    @Test
    fun rfc3550Jitter_constantRttProducesZero() {
        val jitter = Rfc3550JitterTracker.computeSeries(listOf(28f, 28f, 28f, 28f, 28f))
        assertEquals(0f, jitter, 0.0001f)
    }

    @Test
    fun rfc3550Jitter_matchesFormulaStepByStep() {
        val tracker = Rfc3550JitterTracker()
        // First sample sets baseline -> J = 0
        assertEquals(0f, tracker.recordSample(20f), 0.0001f)
        // D = |36 - 20| = 16 -> J = 0 + (16 - 0) / 16 = 1.0
        assertEquals(1.0f, tracker.recordSample(36f), 0.0001f)
        // D = |20 - 36| = 16 -> J = 1 + (16 - 1) / 16 = 1.9375
        assertEquals(1.9375f, tracker.recordSample(20f), 0.0001f)
    }

    @Test
    fun latencyMath_percentile95NearestRank() {
        val samples = (1..20).map { it * 5f } // 5..100
        // ceil(0.95 * 20) = 19th element -> 95f
        assertEquals(95f, LatencyMath.percentile95(samples.shuffled()), 0.0001f)
    }

    @Test
    fun latencyMath_spikeCounterDetectsOutliers() {
        val samples = listOf(22f, 23f, 24f, 22f, 23f, 88f, 24f, 95f, 22f)
        assertEquals(2, LatencyMath.countSpikes(samples))
    }

    @Test
    fun hitRegCalculator_healthyEthernetScoresHigh() {
        val score = HitRegCalculator.calculateScore(
            pingMs = 24f,
            jitterMs = 1.4f,
            p95Ms = 28f,
            lossPercent = 0f,
            ethernetDropped = false,
            thermalLevel = ThermalLevel.NORMAL
        )
        assertTrue("Expected optimal score >= 95, got $score", score >= 95)
    }

    @Test
    fun hitRegCalculator_packetLossAndDropSeverelyPenalize() {
        val clean = HitRegCalculator.calculateScore(
            pingMs = 30f, jitterMs = 2f, p95Ms = 34f, lossPercent = 0f
        )
        val degraded = HitRegCalculator.calculateScore(
            pingMs = 30f,
            jitterMs = 18f,
            p95Ms = 95f,
            lossPercent = 6f,
            ethernetDropped = true,
            thermalLevel = ThermalLevel.SEVERE
        )
        assertTrue(degraded < 30)
        assertTrue(clean - degraded >= 65)
    }

    @Test
    fun diagnoseRootCause_identifiesPacketLossFirst() {
        val entries = List(10) {
            MatchLogEntry(
                timestampMs = it * 2000L,
                pingMs = 45f,
                jitterMs = 15f,
                p95Ms = 90f,
                lossPercent = 4.5f,
                transport = TransportKind.ETHERNET,
                ramFreeMb = 3200L,
                batteryTempC = 36f,
                thermalLevel = ThermalLevel.NORMAL,
                activeHz = 165f,
                ethernetDrop = false
            )
        }
        val diag = HitRegCalculator.diagnoseRootCause(entries)
        assertEquals(RootCauseType.PACKET_LOSS, diag.primaryCause)
    }

    @Test
    fun diagnoseRootCause_identifiesEthernetDrop() {
        val entries = listOf(
            MatchLogEntry(1000L, 25f, 1.5f, 28f, 0f, TransportKind.ETHERNET, 4000L, 34f, ThermalLevel.NORMAL, 165f, false),
            MatchLogEntry(3000L, 60f, 5f, 65f, 0f, TransportKind.WIFI, 4000L, 34f, ThermalLevel.NORMAL, 165f, true)
        )
        val diag = HitRegCalculator.diagnoseRootCause(entries)
        assertEquals(RootCauseType.ETHERNET_DROP, diag.primaryCause)
        assertEquals(1, diag.ethernetDropCount)
    }

    @Test
    fun deepProbeReport_cleanSamplesScoreTournamentReady() {
        val rtts = listOf(22, 23, 22, 24, 23, 22, 23, 22, 24, 23, 22, 23, 22, 23, 22, 23, 24, 22, 23, 22)
        val report = com.example.core.engine.AdvancedNetEngine.buildDeepProbeReport(
            host = "1.1.1.1",
            labelAr = "test",
            samples = 20,
            rtts = rtts,
            lostIdx = emptyList()
        )
        assertEquals(22, report.minPingMs)
        assertEquals(24, report.maxPingMs)
        assertEquals(0, report.packetLossPct)
        assertEquals(0, report.spikeCount)
        assertTrue("Expected >= 88, got ${report.hitRegScore}", report.hitRegScore >= 88)
    }

    @Test
    fun deepProbeReport_unreachableReturnsZeroScore() {
        val report = com.example.core.engine.AdvancedNetEngine.buildDeepProbeReport(
            host = "1.1.1.1",
            labelAr = "test",
            samples = 20,
            rtts = emptyList(),
            lostIdx = (0 until 20).toList()
        )
        assertEquals(0, report.hitRegScore)
        assertEquals(100, report.packetLossPct)
        assertEquals(null, report.minPingMs)
        assertEquals(null, report.avgPingMs)
        assertEquals(null, report.p95PingMs)
        assertEquals(null, report.maxPingMs)
        assertEquals(null, report.jitterMs)
    }

    @Test
    fun sessionDiagnosis_detectsEthernetTransitionAndThermal() {
        val ethDropSamples = listOf(
            MatchLogEntry(1000L, 25f, 1.5f, 28f, 0f, TransportKind.ETHERNET, 4000L, 34f, ThermalLevel.NORMAL, 165f, false),
            MatchLogEntry(3000L, 58f, 6.0f, 70f, 0f, TransportKind.WIFI, 4000L, 35f, ThermalLevel.NORMAL, 165f, true)
        )
        val diag = com.example.core.engine.MatchLogRepository.buildSessionDiagnosis(ethDropSamples)
        assertEquals(1, diag.ethDropsDetected)
        assertEquals(70, diag.worstPingMs)
        assertTrue(diag.rootCauseAr.contains("الإيثرنت"))

        val thermalSamples = List(6) { idx ->
            MatchLogEntry(idx * 2000L, 28f, 2.0f, 32f, 0f, TransportKind.ETHERNET, 4000L, 43f, ThermalLevel.SEVERE, 120f, false)
        }
        val tDiag = com.example.core.engine.MatchLogRepository.buildSessionDiagnosis(thermalSamples)
        assertEquals(6, tDiag.thermalSpikes)
        assertTrue(tDiag.rootCauseAr.contains("حرارة"))
    }

    @Test
    fun rollingLossWindow_tracksExactSlidingWindowLoss() {
        val window = com.example.core.engine.AdvancedNetEngine.RollingLossWindow(capacity = 4)
        // [ok, lost, ok, ok] -> 1/4 = 25%
        window.record(isLost = false)
        window.record(isLost = true)
        window.record(isLost = false)
        window.record(isLost = false)
        assertEquals(25f, window.lossPercent(), 0.001f)

        // Evict oldest (ok), add ok -> [lost, ok, ok, ok] -> MUST stay 25% (old bug dropped to 0%)
        window.record(isLost = false)
        assertEquals(25f, window.lossPercent(), 0.001f)

        // Evict oldest (lost), add ok -> [ok, ok, ok, ok] -> 0%
        window.record(isLost = false)
        assertEquals(0f, window.lossPercent(), 0.001f)

        // Add lost -> 25%
        window.record(isLost = true)
        assertEquals(25f, window.lossPercent(), 0.001f)

        window.reset()
        assertEquals(0f, window.lossPercent(), 0.001f)
    }

    @Test
    fun matchLogAndHitReg_ignoreLegacy999AndUnmeasuredSamples() {
        val mixedEntries = listOf(
            MatchLogEntry(1000L, 28f, 1.5f, 34f, 0f, TransportKind.ETHERNET, 4000L, 35f, ThermalLevel.NORMAL, 165f, false),
            MatchLogEntry(3000L, 999f, 999f, 999f, 100f, TransportKind.OFFLINE, 4000L, 35f, ThermalLevel.NORMAL, 165f, false),
            MatchLogEntry(5000L, 0f, 0f, 0f, 0f, TransportKind.OFFLINE, 4000L, 35f, ThermalLevel.NORMAL, 165f, false)
        )
        val sessionDiag = com.example.core.engine.MatchLogRepository.buildSessionDiagnosis(mixedEntries)
        assertEquals(34, sessionDiag.worstPingMs)

        val rootDiag = HitRegCalculator.diagnoseRootCause(mixedEntries)
        assertEquals(28f, rootDiag.avgPingMs, 0.01f)
        assertEquals(1.5f, rootDiag.avgJitterMs, 0.01f)
        assertEquals(28f, rootDiag.p95PingMs, 0.01f)

        val allOffline = listOf(
            MatchLogEntry(1000L, 999f, 999f, 999f, 100f, TransportKind.OFFLINE, 4000L, 35f, ThermalLevel.NORMAL, 60f, false)
        )
        val offlineDiag = com.example.core.engine.MatchLogRepository.buildSessionDiagnosis(allOffline)
        assertEquals(null, offlineDiag.worstPingMs)
        assertEquals(null, offlineDiag.avgHitReg)
    }
}
