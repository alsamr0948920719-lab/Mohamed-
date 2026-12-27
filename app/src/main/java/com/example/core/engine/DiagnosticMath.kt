package com.example.core.engine

import com.example.core.model.BufferbloatGrade
import com.example.core.model.BufferbloatReport
import com.example.core.model.CheckStatus
import com.example.core.model.CompareSlot
import com.example.core.model.ComparisonVerdict
import com.example.core.model.ConnectionSnapshot
import com.example.core.model.DiagnosticGrade
import com.example.core.model.FaultLocation
import com.example.core.model.FixActionTarget
import com.example.core.model.GatewayIsolationReport
import com.example.core.model.PrivateDnsResult
import com.example.core.model.PrivateDnsStatus
import com.example.core.model.RecommendedFixCard
import com.example.core.model.ThermalLevel
import com.example.core.model.TransportKind
import com.example.core.model.WifiLinkDetails
import kotlin.math.abs
import kotlin.math.ceil

data class NullablePingStats(
    val minMs: Int?,
    val avgMs: Int?,
    val p95Ms: Int?,
    val maxMs: Int?,
    val jitterMs: Double?,
    val spikeCount: Int,
    val lossPct: Int
)

/**
 * Pure JVM diagnostic algorithms (zero Android framework dependencies, 100% unit-testable).
 * Uses null for every unmeasured/failed latency field — NEVER emits sentinel 999.
 */
object DiagnosticMath {

    const val STALE_COMPARISON_MINUTES = 30L

    fun computeStats(rawRtts: List<Int>, totalSamples: Int): NullablePingStats {
        val valid = rawRtts.filter { it > 0 && it != 999 }
        val safeTotal = totalSamples.coerceAtLeast(1)
        val lossPct = (((safeTotal - valid.size).coerceAtLeast(0)) * 100) / safeTotal
        if (valid.isEmpty()) {
            return NullablePingStats(
                minMs = null,
                avgMs = null,
                p95Ms = null,
                maxMs = null,
                jitterMs = null,
                spikeCount = 0,
                lossPct = 100
            )
        }
        val sorted = valid.sorted()
        val min = sorted.first()
        val max = sorted.last()
        val avg = valid.sum() / valid.size
        val p95Index = (ceil(0.95 * sorted.size).toInt() - 1).coerceIn(0, sorted.lastIndex)
        val p95 = sorted[p95Index]

        var jitter: Double? = null
        if (valid.size >= 2) {
            var smoothed = 0.0
            for (i in 1 until valid.size) {
                val delta = abs(valid[i] - valid[i - 1]).toDouble()
                smoothed += (delta - smoothed) / 16.0
            }
            jitter = (smoothed * 10.0).toInt() / 10.0
        }

        val spikeThreshold = (avg + 25).coerceAtLeast((avg * 1.5).toInt())
        val spikes = valid.count { it > spikeThreshold }

        return NullablePingStats(
            minMs = min,
            avgMs = avg,
            p95Ms = p95,
            maxMs = max,
            jitterMs = jitter,
            spikeCount = spikes,
            lossPct = lossPct
        )
    }

    /**
     * Isolates whether latency/loss originates locally (cable, hub, router, PC Wi-Fi hotspot)
     * or externally (ISP routing / game region path).
     */
    fun classifyFaultLocation(
        gatewayIp: String?,
        gatewayAvgMs: Int?,
        gatewayLossPct: Int,
        internetAvgMs: Int?,
        internetLossPct: Int,
        isWifi: Boolean,
        isEthernet: Boolean
    ): FaultLocation {
        if (internetAvgMs == null && gatewayAvgMs == null && internetLossPct >= 100) {
            return FaultLocation.OFFLINE
        }
        if (gatewayIp.isNullOrBlank()) {
            return if (internetAvgMs == null) FaultLocation.OFFLINE else FaultLocation.NO_GATEWAY
        }

        // Note: routers sometimes drop ICMP/TCP probes (100% loss while internet works fine)
        val gwUnresponsiveOnly = gatewayAvgMs == null && gatewayLossPct >= 100 && internetAvgMs != null && internetLossPct < 5
        if (gwUnresponsiveOnly) {
            return when {
                internetLossPct >= 3 || internetAvgMs > 85 -> FaultLocation.ISP_OR_EXTERNAL
                else -> FaultLocation.HEALTHY
            }
        }

        val localBadThresholdMs = if (isEthernet) 12 else 20
        val localFault = (gatewayAvgMs != null && gatewayAvgMs > localBadThresholdMs) ||
            (gatewayLossPct >= 5 && internetLossPct >= 3) ||
            (gatewayLossPct >= 20 && internetAvgMs != null)

        val extraExternalLoss = (internetLossPct - gatewayLossPct).coerceAtLeast(0)
        val externalFault = internetAvgMs == null ||
            extraExternalLoss >= 3 ||
            (gatewayAvgMs == null && internetLossPct >= 3) ||
            (gatewayAvgMs != null && (internetAvgMs - gatewayAvgMs) > 95)

        return when {
            localFault && externalFault -> FaultLocation.BOTH_LOCAL_AND_EXTERNAL
            localFault -> if (isWifi) FaultLocation.PC_HOTSPOT_OR_WIFI else FaultLocation.LOCAL_LAN_OR_CABLE
            externalFault -> FaultLocation.ISP_OR_EXTERNAL
            else -> FaultLocation.HEALTHY
        }
    }

    /**
     * Grades queue bloat strictly from measured idle vs loaded RTT delta (ms).
     */
    fun gradeBufferbloat(idleAvgMs: Int?, loadedAvgMs: Int?): BufferbloatGrade {
        if (idleAvgMs == null || loadedAvgMs == null) return BufferbloatGrade.UNMEASURED
        val delta = (loadedAvgMs - idleAvgMs).coerceAtLeast(0)
        return when {
            delta <= 5 -> BufferbloatGrade.A_PLUS
            delta <= 15 -> BufferbloatGrade.A
            delta <= 30 -> BufferbloatGrade.B
            delta <= 60 -> BufferbloatGrade.C
            else -> BufferbloatGrade.D
        }
    }

    /**
     * Selects the fastest reachable Private DNS (DoT) hostname without mutating input order.
     */
    fun selectBestDns(results: List<PrivateDnsResult>): List<PrivateDnsResult> {
        val best = results
            .filter { it.reachable && it.rttMs != null && it.rttMs > 0 && it.rttMs != 999 }
            .minByOrNull { it.rttMs!! }
        return results.map { item ->
            item.copy(isBest = best != null && item.hostname == best.hostname)
        }
    }

    /**
     * Stability-first comparison: Packet Loss > Hit-Reg Score > Jitter > P95 > Bufferbloat > Avg Ping.
     * Raw link speed (Mbps) is intentionally NEVER used to pick the winner.
     */
    fun compareSnapshots(
        ethernet: ConnectionSnapshot?,
        wifi: ConnectionSnapshot?
    ): ComparisonVerdict {
        if (ethernet == null && wifi == null) {
            return ComparisonVerdict(
                headlineAr = "سجّل اختبار الإيثرنت واختبار Wi-Fi 7 للمقارنة",
                headlineEn = "Record both Ethernet and Wi-Fi 7 tests to compare",
                reasonAr = "المقارنة تعتمد على الثبات الفعلي (الفقد، الجتر، P95، Bufferbloat) وليس سرعة التحميل.",
                reasonEn = "Comparison prioritizes gaming stability (loss, jitter, P95, bufferbloat), not raw Mbps."
            )
        }
        if (ethernet == null || wifi == null) {
            val present = if (ethernet != null) "الإيثرنت" else "Wi-Fi 7"
            val missing = if (ethernet == null) "الإيثرنت" else "Wi-Fi 7"
            val presentEn = if (ethernet != null) "Ethernet" else "Wi-Fi 7"
            val missingEn = if (ethernet == null) "Ethernet" else "Wi-Fi 7"
            return ComparisonVerdict(
                ethernetSnapshot = ethernet,
                wifiSnapshot = wifi,
                headlineAr = "تم تسجيل $present — أضف اختبار $missing الآن",
                headlineEn = "$presentEn saved — record $missingEn next",
                reasonAr = "بعد تسجيل الاتصال الثاني سيظهر القرار النهائي المبني على ثبات الطلقات.",
                reasonEn = "Once both connections are saved, the stability-first winner appears here.",
                hotspotWarning = wifi?.wifiDetails?.isLikelyPcHotspot == true
            )
        }

        val timeGapMin = abs(ethernet.timestampMs - wifi.timestampMs) / 60_000L
        val stale = timeGapMin > STALE_COMPARISON_MINUTES
        val hotspotWarn = wifi.wifiDetails?.isLikelyPcHotspot == true ||
            wifi.label.contains("كمبيوتر", ignoreCase = true) ||
            wifi.label.contains("pc", ignoreCase = true) ||
            wifi.label.contains("hotspot", ignoreCase = true)

        val ethRank = stabilityScoreTuple(ethernet)
        val wifiRank = stabilityScoreTuple(wifi)
        val cmp = compareRankTuples(ethRank, wifiRank)

        val winner: CompareSlot
        val reasonAr: String
        val reasonEn: String
        when {
            cmp < 0 -> {
                winner = CompareSlot.ETHERNET
                val details = explainAdvantage(better = ethernet, worse = wifi, isArabic = true)
                val detailsEn = explainAdvantage(better = ethernet, worse = wifi, isArabic = false)
                reasonAr = "كيبل الإيثرنت أأمن للعب التنافسي: $details"
                reasonEn = "Wired Ethernet wins for competitive play: $detailsEn"
            }
            cmp > 0 -> {
                winner = CompareSlot.WIFI7_HOTSPOT
                val details = explainAdvantage(better = wifi, worse = ethernet, isArabic = true)
                val detailsEn = explainAdvantage(better = wifi, worse = ethernet, isArabic = false)
                reasonAr = "اتصال Wi-Fi 7 تفوّق في هذا القياس: $details"
                reasonEn = "Wi-Fi 7 outperformed Ethernet in this measurement: $detailsEn"
            }
            else -> {
                winner = CompareSlot.ETHERNET
                reasonAr = "النتيجتان متطابقتان تقريباً — يُفضّل الإيثرنت السلكي لأنه أقل عرضة لتداخل الهواء ورفع البث."
                reasonEn = "Metrics are nearly tied — wired Ethernet is preferred to avoid air interference and upload contention."
            }
        }

        val winnerNameAr = if (winner == CompareSlot.ETHERNET) "ابقَ على كيبل الإيثرنت" else "يمكن البقاء على Wi-Fi 7 مؤقتاً"
        val winnerNameEn = if (winner == CompareSlot.ETHERNET) "Stay on Wired Ethernet" else "Wi-Fi 7 Wins This Test"

        return ComparisonVerdict(
            ethernetSnapshot = ethernet,
            wifiSnapshot = wifi,
            winner = winner,
            headlineAr = winnerNameAr,
            headlineEn = winnerNameEn,
            reasonAr = reasonAr,
            reasonEn = reasonEn,
            timeGapMinutes = timeGapMin,
            staleTimeWarning = stale,
            hotspotWarning = hotspotWarn
        )
    }

    private fun stabilityScoreTuple(s: ConnectionSnapshot): DoubleArray {
        val bloatOrdinal = when (s.bufferbloatGrade) {
            BufferbloatGrade.A_PLUS -> 0.0
            BufferbloatGrade.A -> 1.0
            BufferbloatGrade.B -> 2.0
            BufferbloatGrade.C -> 3.0
            BufferbloatGrade.D -> 4.0
            BufferbloatGrade.UNMEASURED -> 2.5
        }
        // Lower is better in every dimension
        return doubleArrayOf(
            s.lossPct.toDouble(),
            (100 - s.hitRegScore).toDouble(),
            s.jitterMs ?: 99.0,
            (s.p95PingMs ?: 500).toDouble(),
            bloatOrdinal,
            (s.avgPingMs ?: 500).toDouble()
        )
    }

    private fun compareRankTuples(a: DoubleArray, b: DoubleArray): Int {
        // Tolerances prevent picking based on negligible noise
        val tolerances = doubleArrayOf(0.5, 2.0, 0.8, 4.0, 0.5, 4.0)
        for (i in a.indices) {
            val diff = a[i] - b[i]
            if (abs(diff) > tolerances[i]) return if (diff < 0) -1 else 1
        }
        return 0
    }

    private fun explainAdvantage(
        better: ConnectionSnapshot,
        worse: ConnectionSnapshot,
        isArabic: Boolean
    ): String {
        val parts = mutableListOf<String>()
        if (better.lossPct + 1 <= worse.lossPct) {
            parts += if (isArabic) "فقد أقل (\u2066${better.lossPct}%\u2069 مقابل \u2066${worse.lossPct}%\u2069)"
            else "lower loss (${better.lossPct}% vs ${worse.lossPct}%)"
        }
        if (better.hitRegScore > worse.hitRegScore + 2) {
            parts += if (isArabic) "ثبات أعلى (\u2066${better.hitRegScore}\u2069 مقابل \u2066${worse.hitRegScore}\u2069)"
            else "higher stability (${better.hitRegScore} vs ${worse.hitRegScore})"
        }
        val bj = better.jitterMs
        val wj = worse.jitterMs
        if (bj != null && wj != null && bj + 0.8 < wj) {
            parts += if (isArabic) "جتر أنعم (\u2066$bj ms\u2069 مقابل \u2066$wj ms\u2069)"
            else "smoother jitter ($bj ms vs $wj ms)"
        }
        val bp = better.p95PingMs
        val wp = worse.p95PingMs
        if (bp != null && wp != null && bp + 4 < wp) {
            parts += if (isArabic) "P95 أفضل (\u2066$bp ms\u2069 مقابل \u2066$wp ms\u2069)"
            else "tighter P95 ($bp ms vs $wp ms)"
        }
        if (parts.isEmpty()) {
            parts += if (isArabic) "تذبذب أقل في العينات المقاسة" else "more consistent measured latency"
        }
        return parts.joinToString(if (isArabic) " · " else " · ")
    }

    fun computeOverallGrade(
        hitRegScore: Int,
        lossPct: Int,
        bufferbloat: BufferbloatGrade,
        thermalLevel: ThermalLevel,
        ethernetDrops: Int
    ): DiagnosticGrade {
        var score = hitRegScore
        if (lossPct >= 5) score -= 25
        else if (lossPct >= 2) score -= 12
        when (bufferbloat) {
            BufferbloatGrade.D -> score -= 20
            BufferbloatGrade.C -> score -= 10
            BufferbloatGrade.B -> score -= 4
            else -> Unit
        }
        if (thermalLevel == ThermalLevel.SEVERE) score -= 15
        else if (thermalLevel == ThermalLevel.MODERATE) score -= 6
        if (ethernetDrops > 0) score -= 10
        return when {
            score >= 92 -> DiagnosticGrade.A_PLUS
            score >= 82 -> DiagnosticGrade.A
            score >= 70 -> DiagnosticGrade.B
            score >= 55 -> DiagnosticGrade.C
            score >= 40 -> DiagnosticGrade.D
            else -> DiagnosticGrade.F
        }
    }

    /**
     * Generates prioritized, honest OS-restricted fix cards ONLY for detected faults.
     */
    fun buildRecommendedFixes(
        transport: TransportKind,
        gatewayReport: GatewayIsolationReport?,
        bufferbloat: BufferbloatReport?,
        privateDnsStatus: PrivateDnsStatus,
        vpnRunning: Boolean,
        batteryTempC: Float,
        isCharging: Boolean,
        thermalLevel: ThermalLevel,
        ramFreeMb: Long,
        ethernetDrops: Int,
        dndGranted: Boolean,
        overlayGranted: Boolean,
        activeHz: Float,
        maxHz: Float,
        wifiDetails: WifiLinkDetails?
    ): List<RecommendedFixCard> {
        val fixes = mutableListOf<RecommendedFixCard>()

        if (transport == TransportKind.OFFLINE || gatewayReport?.faultLocation == FaultLocation.OFFLINE) {
            fixes += RecommendedFixCard(
                id = "offline",
                priority = 1,
                severity = CheckStatus.FAIL,
                titleAr = "لا يوجد اتصال إنترنت فعّال",
                titleEn = "No Active Internet Connection",
                adviceAr = "تأكد من تركيب محول Type-C Ethernet بإحكام أو الاتصال بشبكة Wi-Fi مستقرّة.",
                adviceEn = "Reseat your Type-C Ethernet adapter or connect to a stable Wi-Fi network.",
                actionLabelAr = "فتح إعدادات الشبكة",
                actionLabelEn = "Open Network Settings",
                actionTarget = FixActionTarget.WIRELESS_SETTINGS
            )
        } else {
            when (gatewayReport?.faultLocation) {
                FaultLocation.LOCAL_LAN_OR_CABLE -> fixes += RecommendedFixCard(
                    id = "local_cable",
                    priority = 1,
                    severity = CheckStatus.FAIL,
                    titleAr = "مشكلة محلية في الكابل أو محوّل Type-C",
                    titleEn = "Local Ethernet Cable or Hub Fault",
                    adviceAr = "زمن الوصول إلى الراوتر مرتفع أو متذبذب محلياً. أعد تركيب محوّل الإيثرنت أو جرّب كابل Cat6 ومنفذ آخر بالراوتر، وأغلق Wi-Fi أثناء اللعب السلكي.",
                    adviceEn = "Gateway latency/loss is elevated locally. Reseat the Type-C hub, try another Cat6 cable/LAN port, and turn OFF Wi-Fi while wired.",
                    actionLabelAr = "فتح إعدادات Wi-Fi/الشبكة",
                    actionLabelEn = "Open Network Settings",
                    actionTarget = FixActionTarget.WIRELESS_SETTINGS
                )
                FaultLocation.PC_HOTSPOT_OR_WIFI -> fixes += RecommendedFixCard(
                    id = "pc_hotspot",
                    priority = 1,
                    severity = CheckStatus.WARN,
                    titleAr = "تذبذب في قفزة Wi-Fi / نقطة اتصال الكمبيوتر",
                    titleEn = "Wi-Fi / PC Hotspot Hop Jitter",
                    adviceAr = "بث الفيديو من الكمبيوتر + نقطة اتصال Wi-Fi يضيفان NAT وازدحام رفع يرفع الجتر. اختبر كيبل الإيثرنت المباشر وقارن الثبات قبل البقاء على Wi-Fi.",
                    adviceEn = "A PC hotspot adds an extra NAT hop and contends with streaming upload. Test direct wired Ethernet and compare stability.",
                    actionLabelAr = "فتح إعدادات Wi-Fi",
                    actionLabelEn = "Open Wi-Fi Settings",
                    actionTarget = FixActionTarget.WIFI_SETTINGS
                )
                FaultLocation.BOTH_LOCAL_AND_EXTERNAL -> fixes += RecommendedFixCard(
                    id = "both_fault",
                    priority = 1,
                    severity = CheckStatus.FAIL,
                    titleAr = "خلل مزدوج: محلي وخارجي معاً",
                    titleEn = "Dual Fault: Local & External",
                    adviceAr = "تم رصد تذبذب محلي للراوتر وتدهور خارجي نحو الإنترنت. ابدأ بإعادة تشغيل الراوتر وتثبيت الكابل أولاً.",
                    adviceEn = "Both gateway and external hops show instability. Reboot the router and reseat the cable first.",
                    actionLabelAr = "إعدادات الشبكة",
                    actionLabelEn = "Network Settings",
                    actionTarget = FixActionTarget.WIRELESS_SETTINGS
                )
                FaultLocation.ISP_OR_EXTERNAL -> fixes += RecommendedFixCard(
                    id = "isp_external",
                    priority = 2,
                    severity = CheckStatus.WARN,
                    titleAr = "مشكلة خارجية في مسار المزود (ISP)",
                    titleEn = "External ISP Routing Issue",
                    adviceAr = "الرابط المحلي سليم لكن الفقد أو التأخير يظهر بعد الراوتر. جرّب منطقة سيرفر أخرى في الرادار أو فعّل WireGuard المعزول لاختيار مسار أنظف.",
                    adviceEn = "Your local link is clean, but delay/loss starts past the router. Switch region or test the isolated WireGuard tunnel.",
                    actionLabelAr = "إعدادات الشبكة",
                    actionLabelEn = "Network Settings",
                    actionTarget = FixActionTarget.WIRELESS_SETTINGS
                )
                else -> Unit
            }
        }

        if (transport != TransportKind.ETHERNET && transport != TransportKind.OFFLINE) {
            fixes += RecommendedFixCard(
                id = "not_ethernet",
                priority = 2,
                severity = CheckStatus.WARN,
                titleAr = if (wifiDetails?.isLikelyPcHotspot == true) "الاتصال عبر Wi-Fi / PC Hotspot" else "الاتصال لاسلكي وليس إيثرنت سلكي",
                titleEn = "Running on Wi-Fi Instead of Wired Ethernet",
                adviceAr = "أوقف Wi-Fi عند استخدام وصلة الإيثرنت لمنع التبديل التلقائي أثناء المباراة.",
                adviceEn = "Disable Wi-Fi when using an Ethernet hub to prevent mid-match failover.",
                actionLabelAr = "فتح إعدادات Wi-Fi",
                actionLabelEn = "Open Wi-Fi Settings",
                actionTarget = FixActionTarget.WIFI_SETTINGS
            )
        }

        if (ethernetDrops > 0) {
            fixes += RecommendedFixCard(
                id = "eth_drops",
                priority = 1,
                severity = CheckStatus.FAIL,
                titleAr = "تم رصد انقطاع كابل الإيثرنت",
                titleEn = "Ethernet Disconnects Detected",
                adviceAr = "تأكد من عدم ارتخاء محول Type-C ومن استخدام منفذ يدعم طاقة مستقرة (أو وصلة PD مستقلة).",
                adviceEn = "Check the Type-C adapter fit and prefer a powered PD Ethernet hub.",
                actionLabelAr = "إعدادات الشبكة",
                actionLabelEn = "Network Settings",
                actionTarget = FixActionTarget.WIRELESS_SETTINGS
            )
        }

        if (bufferbloat?.grade == BufferbloatGrade.C || bufferbloat?.grade == BufferbloatGrade.D) {
            fixes += RecommendedFixCard(
                id = "bufferbloat",
                priority = 2,
                severity = if (bufferbloat.grade == BufferbloatGrade.D) CheckStatus.FAIL else CheckStatus.WARN,
                titleAr = "ازدحام طابور الراوتر (Bufferbloat ${bufferbloat.grade.label})",
                titleEn = "Router Queue Bufferbloat (${bufferbloat.grade.label})",
                adviceAr = "البنق يقفز تحت الضغط حتى لو بدا منخفضاً وقت الخمول. فعّل SQM / QoS في الراوتر وخصّص أولوية للتابلت وخفّض معدل رفع البث قليلاً.",
                adviceEn = "Ping spikes sharply under load even when idle looks green. Enable SQM/QoS on your router and reserve bandwidth for gaming.",
                actionLabelAr = "إعدادات الشبكة",
                actionLabelEn = "Network Settings",
                actionTarget = FixActionTarget.WIRELESS_SETTINGS
            )
        }

        if (privateDnsStatus.isActive && vpnRunning) {
            fixes += RecommendedFixCard(
                id = "dns_vpn_conflict",
                priority = 2,
                severity = CheckStatus.WARN,
                titleAr = "تعارض محتمل: Private DNS مع VPN",
                titleEn = "Potential Private DNS + VPN Conflict",
                adviceAr = "نظام Android Private DNS مفعّل حالياً مع تشغيل نفق WireGuard. إن لاحظت بطء الفتح أو فشل الحل، حوّل Private DNS إلى تلقائي أو إيقاف مؤقتاً.",
                adviceEn = "Android Private DNS is active while VPN is ON. If DNS stalls, switch Private DNS to Off/Automatic temporarily.",
                actionLabelAr = "إعدادات Private DNS",
                actionLabelEn = "Private DNS Settings",
                actionTarget = FixActionTarget.PRIVATE_DNS_SETTINGS
            )
        }

        if (thermalLevel == ThermalLevel.SEVERE || thermalLevel == ThermalLevel.MODERATE || batteryTempC >= 39.5f) {
            fixes += RecommendedFixCard(
                id = "thermal",
                priority = 2,
                severity = if (thermalLevel == ThermalLevel.SEVERE) CheckStatus.FAIL else CheckStatus.WARN,
                titleAr = "حرارة الجهاز مرتفعة (\u2066${String.format(java.util.Locale.US, "%.1f", batteryTempC)}°C\u2069)",
                titleEn = "Elevated Device Thermals (${String.format(java.util.Locale.US, "%.1f", batteryTempC)}°C)",
                adviceAr = "الحرارة تخفض التردد وتسبب تقطيع 165Hz. فعّل المبرد أو فصل الشحن (Charge Separation) وخفّض سطوع الشاشة قليلاً.",
                adviceEn = "Heat triggers throttling and frame drops. Attach a cooler, enable Charge Separation, and trim brightness slightly.",
                actionLabelAr = "إعدادات البطارية",
                actionLabelEn = "Battery Settings",
                actionTarget = FixActionTarget.BATTERY_OPTIMIZATION
            )
        } else if (isCharging && batteryTempC >= 37.5f) {
            fixes += RecommendedFixCard(
                id = "charging_heat",
                priority = 3,
                severity = CheckStatus.WARN,
                titleAr = "الشحن المباشر يرفع الحرارة",
                titleEn = "Charging Adds Thermal Load",
                adviceAr = "إن كان جهازك يدعم فصل الشحن (Charge Separation) ففعّله أثناء اللعب لإبقاء البطارية باردة.",
                adviceEn = "Enable Charge Separation (bypass charging) while playing to keep battery thermals cool.",
                actionLabelAr = "تحسين البطارية",
                actionLabelEn = "Battery Optimization",
                actionTarget = FixActionTarget.BATTERY_OPTIMIZATION
            )
        }

        if (ramFreeMb in 1L..2499L) {
            fixes += RecommendedFixCard(
                id = "ram_low",
                priority = 3,
                severity = if (ramFreeMb < 1500L) CheckStatus.FAIL else CheckStatus.WARN,
                titleAr = "ذاكرة RAM الحرة منخفضة (\u2066$ramFreeMb MB\u2069)",
                titleEn = "Low Free RAM ($ramFreeMb MB)",
                adviceAr = "أغلق التطبيقات الثقيلة في الخلفية يدوياً أو افتح صفحة PUBG Mobile لمراجعة قيود البطارية.",
                adviceEn = "Close heavy background apps or inspect PUBG Mobile battery restrictions.",
                actionLabelAr = "تفاصيل PUBG / التطبيق",
                actionLabelEn = "App Details",
                actionTarget = FixActionTarget.APP_DETAILS_PUBG
            )
        }

        if (!dndGranted) {
            fixes += RecommendedFixCard(
                id = "dnd_perm",
                priority = 4,
                severity = CheckStatus.WARN,
                titleAr = "صلاحية عدم الإزعاج غير مفعّلة",
                titleEn = "DND Access Not Granted",
                adviceAr = "منح الصلاحية يسمح للتطبيق بإسكات المكالمات والإشعارات تلقائياً عند الفحص.",
                adviceEn = "Granting policy access lets Auto-Fix silence interruptions before matches.",
                actionLabelAr = "منح إذن DND",
                actionLabelEn = "Grant DND Access",
                actionTarget = FixActionTarget.DND_SETTINGS
            )
        }

        if (!overlayGranted) {
            fixes += RecommendedFixCard(
                id = "overlay_perm",
                priority = 5,
                severity = CheckStatus.WARN,
                titleAr = "صلاحية النافذة العائمة غير مفعّلة",
                titleEn = "Overlay Permission Missing",
                adviceAr = "فعّلها فقط إن رغبت في عرض Floating Mini-HUD فوق اللعبة.",
                adviceEn = "Enable only if you want the native Floating Mini-HUD overlay during matches.",
                actionLabelAr = "منح إذن العائمة",
                actionLabelEn = "Grant Overlay",
                actionTarget = FixActionTarget.OVERLAY_SETTINGS
            )
        }

        if (maxHz >= 118f && activeHz < 110f) {
            fixes += RecommendedFixCard(
                id = "refresh_rate",
                priority = 3,
                severity = CheckStatus.WARN,
                titleAr = "معدل التحديث الحالي أقل من قدرة الشاشة",
                titleEn = "Refresh Rate Below Panel Max",
                adviceAr = "الشاشة تدعم \u2066${maxHz.toInt()} Hz\u2069 لكن الوضع النشط \u2066${activeHz.toInt()} Hz\u2069. اضبط أعلى معدل تحديث في إعدادات الشاشة.",
                adviceEn = "Panel supports ${maxHz.toInt()} Hz but active mode is ${activeHz.toInt()} Hz. Raise it in Display settings.",
                actionLabelAr = "إعدادات الشاشة",
                actionLabelEn = "Display Settings",
                actionTarget = FixActionTarget.DISPLAY_SETTINGS
            )
        }

        return fixes.sortedBy { it.priority }
    }
}
