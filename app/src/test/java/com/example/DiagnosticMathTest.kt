package com.example

import com.example.core.engine.ArabicDiagnosticReportBuilder
import com.example.core.engine.DiagnosticMath
import com.example.core.engine.ReportInput
import com.example.core.model.AutoFixResult
import com.example.core.model.BufferbloatGrade
import com.example.core.model.BufferbloatReport
import com.example.core.model.CompareSlot
import com.example.core.model.ConnectionSnapshot
import com.example.core.model.DiagnosticGrade
import com.example.core.model.FaultLocation
import com.example.core.model.GatewayIsolationReport
import com.example.core.model.PrivateDnsResult
import com.example.core.model.PrivateDnsStatus
import com.example.core.model.ThermalLevel
import com.example.core.model.TransportKind
import com.example.core.model.WifiLinkDetails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticMathTest {

    @Test
    fun computeStats_returnsNullForUnmeasuredAndExcludes999() {
        val allInvalid = DiagnosticMath.computeStats(listOf(0, -1, 999), totalSamples = 5)
        assertNull(allInvalid.minMs)
        assertNull(allInvalid.avgMs)
        assertNull(allInvalid.p95Ms)
        assertNull(allInvalid.maxMs)
        assertNull(allInvalid.jitterMs)
        assertEquals(0, allInvalid.spikeCount)
        assertEquals(100, allInvalid.lossPct)

        val mixed = DiagnosticMath.computeStats(listOf(22, 24, 999, 26), totalSamples = 5)
        assertEquals(22, mixed.minMs)
        assertEquals(24, mixed.avgMs)
        assertEquals(26, mixed.maxMs)
        assertEquals(40, mixed.lossPct)
        assertTrue(mixed.jitterMs != null && mixed.jitterMs < 10.0)
    }

    @Test
    fun classifyFaultLocation_isolatesLocalVsExternalVsHotspot() {
        val healthy = DiagnosticMath.classifyFaultLocation(
            gatewayIp = "192.168.1.1", gatewayAvgMs = 2, gatewayLossPct = 0,
            internetAvgMs = 28, internetLossPct = 0, isWifi = false, isEthernet = true
        )
        assertEquals(FaultLocation.HEALTHY, healthy)

        val localCable = DiagnosticMath.classifyFaultLocation(
            gatewayIp = "192.168.1.1", gatewayAvgMs = 35, gatewayLossPct = 10,
            internetAvgMs = 60, internetLossPct = 10, isWifi = false, isEthernet = true
        )
        assertEquals(FaultLocation.LOCAL_LAN_OR_CABLE, localCable)

        val pcHotspot = DiagnosticMath.classifyFaultLocation(
            gatewayIp = "192.168.137.1", gatewayAvgMs = 28, gatewayLossPct = 0,
            internetAvgMs = 55, internetLossPct = 0, isWifi = true, isEthernet = false
        )
        assertEquals(FaultLocation.PC_HOTSPOT_OR_WIFI, pcHotspot)

        val externalIsp = DiagnosticMath.classifyFaultLocation(
            gatewayIp = "192.168.1.1", gatewayAvgMs = 1, gatewayLossPct = 0,
            internetAvgMs = 65, internetLossPct = 8, isWifi = false, isEthernet = true
        )
        assertEquals(FaultLocation.ISP_OR_EXTERNAL, externalIsp)

        val gwBlocksIcmp = DiagnosticMath.classifyFaultLocation(
            gatewayIp = "192.168.1.1", gatewayAvgMs = null, gatewayLossPct = 100,
            internetAvgMs = 25, internetLossPct = 0, isWifi = false, isEthernet = true
        )
        assertEquals(FaultLocation.HEALTHY, gwBlocksIcmp)

        val offline = DiagnosticMath.classifyFaultLocation(
            gatewayIp = "192.168.1.1", gatewayAvgMs = null, gatewayLossPct = 100,
            internetAvgMs = null, internetLossPct = 100, isWifi = false, isEthernet = false
        )
        assertEquals(FaultLocation.OFFLINE, offline)
    }

    @Test
    fun gradeBufferbloat_gradesAllBandsAndNull() {
        assertEquals(BufferbloatGrade.UNMEASURED, DiagnosticMath.gradeBufferbloat(null, 30))
        assertEquals(BufferbloatGrade.UNMEASURED, DiagnosticMath.gradeBufferbloat(20, null))
        assertEquals(BufferbloatGrade.A_PLUS, DiagnosticMath.gradeBufferbloat(22, 26))
        assertEquals(BufferbloatGrade.A, DiagnosticMath.gradeBufferbloat(22, 34))
        assertEquals(BufferbloatGrade.B, DiagnosticMath.gradeBufferbloat(22, 48))
        assertEquals(BufferbloatGrade.C, DiagnosticMath.gradeBufferbloat(22, 70))
        assertEquals(BufferbloatGrade.D, DiagnosticMath.gradeBufferbloat(22, 110))
    }

    @Test
    fun selectBestDns_picksFastestReachableAndIgnores999() {
        val raw = listOf(
            PrivateDnsResult("one.one.one.one", "Cloudflare", 853, 32, reachable = true),
            PrivateDnsResult("dns.google", "Google", 853, 18, reachable = true),
            PrivateDnsResult("dns.quad9.net", "Quad9", 853, 999, reachable = true),
            PrivateDnsResult("dns.opendns.com", "OpenDNS", 443, null, reachable = false)
        )
        val ranked = DiagnosticMath.selectBestDns(raw)
        assertEquals(false, ranked[0].isBest)
        assertEquals(true, ranked[1].isBest)
        assertEquals("dns.google", ranked.first { it.isBest }.hostname)
        assertEquals(false, ranked[2].isBest)
        assertEquals(false, ranked[3].isBest)
    }

    @Test
    fun compareSnapshots_stabilityFirstIgnoresRawMbpsAndFlagsStaleAndHotspot() {
        val now = 1_700_000_000_000L
        val eth = ConnectionSnapshot(
            slot = CompareSlot.ETHERNET,
            label = "كيبل الإيثرنت",
            timestampMs = now,
            transport = TransportKind.ETHERNET,
            minPingMs = 20, avgPingMs = 24, p95PingMs = 30, maxPingMs = 38,
            jitterMs = 1.6, lossPct = 0, spikeCount = 0,
            gatewayAvgMs = 1, bufferbloatGrade = BufferbloatGrade.A, bufferbloatDeltaMs = 8,
            hitRegScore = 96
        )
        val wifi = ConnectionSnapshot(
            slot = CompareSlot.WIFI7_HOTSPOT,
            label = "Wi-Fi 7 (من الكمبيوتر)",
            timestampMs = now + (45L * 60_000L), // 45 min later -> stale warning
            transport = TransportKind.WIFI,
            minPingMs = 18, avgPingMs = 22, p95PingMs = 68, maxPingMs = 120,
            jitterMs = 7.4, lossPct = 3, spikeCount = 4,
            gatewayAvgMs = 14, bufferbloatGrade = BufferbloatGrade.C, bufferbloatDeltaMs = 42,
            hitRegScore = 71,
            wifiDetails = WifiLinkDetails(
                isWifi = true, txLinkSpeedMbps = 2400, rxLinkSpeedMbps = 2400,
                bandLabel = "6 GHz", generationLabel = "Wi-Fi 7 (11be)", isLikelyPcHotspot = true
            )
        )
        val verdict = DiagnosticMath.compareSnapshots(eth, wifi)
        assertEquals(CompareSlot.ETHERNET, verdict.winner)
        assertTrue(verdict.staleTimeWarning)
        assertEquals(45L, verdict.timeGapMinutes)
        assertTrue(verdict.hotspotWarning)
    }

    @Test
    fun compareSnapshots_wifiCanWinWhenActuallyMoreStable() {
        val now = 1_700_000_000_000L
        val eth = ConnectionSnapshot(
            slot = CompareSlot.ETHERNET,
            label = "Ethernet",
            timestampMs = now,
            transport = TransportKind.ETHERNET,
            minPingMs = 25, avgPingMs = 40, p95PingMs = 95, maxPingMs = 140,
            jitterMs = 9.0, lossPct = 4, spikeCount = 5,
            gatewayAvgMs = 22, bufferbloatGrade = BufferbloatGrade.D, bufferbloatDeltaMs = 75,
            hitRegScore = 62
        )
        val wifi = ConnectionSnapshot(
            slot = CompareSlot.WIFI7_HOTSPOT,
            label = "Wi-Fi 7 Direct",
            timestampMs = now + 5L * 60_000L,
            transport = TransportKind.WIFI,
            minPingMs = 19, avgPingMs = 22, p95PingMs = 28, maxPingMs = 34,
            jitterMs = 1.4, lossPct = 0, spikeCount = 0,
            gatewayAvgMs = 3, bufferbloatGrade = BufferbloatGrade.A_PLUS, bufferbloatDeltaMs = 4,
            hitRegScore = 97
        )
        val verdict = DiagnosticMath.compareSnapshots(eth, wifi)
        assertEquals(CompareSlot.WIFI7_HOTSPOT, verdict.winner)
        assertFalse(verdict.staleTimeWarning)
    }

    @Test
    fun arabicReportBuilder_containsFiveSectionsLtrIsolatesAndZero999() {
        val input = ReportInput(
            timestampMs = 1_700_000_000_000L,
            overallGrade = DiagnosticGrade.A,
            hitRegScore = 94,
            transport = TransportKind.ETHERNET,
            interfaceMtu = 1492,
            activeHz = 165f,
            maxHz = 165f,
            measuredFps = 164f,
            ramFreeMb = 4200L,
            ramTotalMb = 12000L,
            batteryTempC = 34.5f,
            isCharging = false,
            thermalLevel = ThermalLevel.NORMAL,
            ethernetDrops = 0,
            gatewayReport = GatewayIsolationReport(
                gatewayIp = "192.168.1.1", gatewayAvgMs = 1, gatewayLossPct = 0,
                internetHost = "1.1.1.1", internetAvgMs = 24, internetLossPct = 0,
                faultLocation = FaultLocation.HEALTHY, gatewayProbeMethod = "TCP:80"
            ),
            deepMinPingMs = 21,
            deepAvgPingMs = 24,
            deepP95PingMs = 29,
            deepMaxPingMs = 35,
            deepJitterMs = 1.8,
            deepSpikeCount = 0,
            deepLossPct = 0,
            bufferbloat = BufferbloatReport(
                idleAvgMs = 24, loadedAvgMs = 31, deltaMs = 7,
                downloadedBytes = 2_000_000L, durationMs = 1200L, grade = BufferbloatGrade.A
            ),
            dnsResults = listOf(
                PrivateDnsResult("one.one.one.one", "Cloudflare", 853, 19, reachable = true, isBest = true)
            ),
            privateDnsStatus = PrivateDnsStatus(isActive = false),
            optimalMtu = 1492,
            wifiDetails = WifiLinkDetails(isEthernet = true),
            vpnRunning = false,
            autoFix = AutoFixResult(
                appliedActionsAr = listOf("تفعيل DND"),
                appliedActionsEn = listOf("Enabled DND")
            ),
            recommendedFixes = emptyList(),
            comparison = null
        )

        val ar = ArabicDiagnosticReportBuilder.buildArabicReport(input)
        assertTrue(ar.contains("1) الخلاصة والقرار النهائي"))
        assertTrue(ar.contains("2) تشخيص مصدر المشكلة بالتفصيل"))
        assertTrue(ar.contains("3) الأرقام الفعلية المقاسة"))
        assertTrue(ar.contains("4) الإصلاحات التي نفّذها التطبيق تلقائياً"))
        assertTrue(ar.contains("5) خطوات الإصلاح العملية الموصى بها"))
        assertTrue(ar.contains("\u206624 ms\u2069"))
        assertTrue(ar.contains("\u2066165 Hz\u2069"))
        assertTrue(ar.contains("\u20660%\u2069"))
        assertFalse(ar.contains("999"))

        val en = ArabicDiagnosticReportBuilder.buildEnglishReport(input)
        assertTrue(en.contains("AstraPulse Full Diagnostic Report"))
        assertTrue(en.contains("24 ms"))
        assertFalse(en.contains("999"))
    }
}
