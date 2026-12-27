package com.example.core.engine

import com.example.core.model.AutoFixResult
import com.example.core.model.BufferbloatReport
import com.example.core.model.CompareSlot
import com.example.core.model.ComparisonVerdict
import com.example.core.model.DiagnosticGrade
import com.example.core.model.FaultLocation
import com.example.core.model.GatewayIsolationReport
import com.example.core.model.PrivateDnsResult
import com.example.core.model.PrivateDnsStatus
import com.example.core.model.RecommendedFixCard
import com.example.core.model.ThermalLevel
import com.example.core.model.TransportKind
import com.example.core.model.WifiLinkDetails
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReportInput(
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
    val optimalMtu: Int?,
    val wifiDetails: WifiLinkDetails?,
    val vpnRunning: Boolean,
    val autoFix: AutoFixResult,
    val recommendedFixes: List<RecommendedFixCard>,
    val comparison: ComparisonVerdict?
)

/**
 * Generates structured Arabic (RTL-safe with U+2066..U+2069 LTR isolates & Locale.US numbers)
 * and English diagnostic reports ready for Clipboard copy or ACTION_SEND sharing.
 */
object ArabicDiagnosticReportBuilder {

    private const val LRI = "\u2066"
    private const val PDI = "\u2069"

    private fun ltr(value: String): String = "$LRI$value$PDI"

    private fun ms(value: Int?): String = value?.let { ltr("$it ms") } ?: ltr("--")

    private fun msDouble(value: Double?): String =
        value?.let { ltr("${String.format(Locale.US, "%.1f", it)} ms") } ?: ltr("--")

    private fun pct(value: Int): String = ltr("$value%")

    fun buildArabicReport(input: ReportInput): String = buildString {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(input.timestampMs))
        val bestDns = input.dnsResults.firstOrNull { it.isBest }

        appendLine("════════════════════════════")
        appendLine("تقرير تشخيص AstraPulse الكامل")
        appendLine("الوقت: ${ltr(ts)}")
        appendLine("════════════════════════════")
        appendLine()

        // 1. Summary & Final Verdict
        appendLine("1) الخلاصة والقرار النهائي")
        appendLine("• التقييم العام: ${ltr(input.overallGrade.label)} — مؤشر ثبات الطلقات: ${ltr("${input.hitRegScore}/100")}")
        appendLine("• نوع الاتصال: ${transportAr(input.transport)} | نفق VPN المعزول: ${if (input.vpnRunning) "مفعّل" else "متوقف (مستقل)"}")
        val cmp = input.comparison
        if (cmp != null && cmp.winner != null) {
            appendLine("• قرار المقارنة (كيبل مقابل Wi-Fi 7): ${cmp.headlineAr}")
            appendLine("  ${cmp.reasonAr}")
            if (cmp.staleTimeWarning && cmp.timeGapMinutes != null) {
                appendLine("  ⚠ تنبيه: الفرق الزمني بين الاختبارين ${ltr("${cmp.timeGapMinutes} min")} (> 30 دقيقة)، قد يكون حمل الشبكة قد تغيّر.")
            }
            if (cmp.hotspotWarning) {
                appendLine("  ⚠ تنبيه: اتصال Wi-Fi عبر نقطة اتصال الكمبيوتر قد يضيف NAT وتذبذب رفع البث.")
            }
        }
        appendLine()

        // 2. Detailed Root Cause Diagnosis
        appendLine("2) تشخيص مصدر المشكلة بالتفصيل")
        appendLine("• مصدر الشبكة: ${faultExplanationAr(input.gatewayReport?.faultLocation, input.transport)}")
        val bb = input.bufferbloat
        if (bb != null && bb.idleAvgMs != null && bb.loadedAvgMs != null) {
            val delta = bb.deltaMs ?: (bb.loadedAvgMs - bb.idleAvgMs).coerceAtLeast(0)
            appendLine("• ضغط الطابور (Bufferbloat): الدرجة ${ltr(bb.grade.label)} (زيادة ${ltr("+$delta ms")} تحت تحميل محدود ${ltr("${String.format(Locale.US, "%.2f", bb.downloadedBytes / 1_048_576.0)} MB")}).")
        }
        if (input.ethernetDrops > 0) {
            appendLine("• تم رصد ${ltr("${input.ethernetDrops}")} انقطاع للاتصال السلكي خلال هذه الجلسة — راجع وصلة Type-C والكيبل.")
        }
        if (input.thermalLevel == ThermalLevel.SEVERE || input.thermalLevel == ThermalLevel.MODERATE || input.batteryTempC >= 39.5f) {
            appendLine("• الحرارة مرتفعة (${ltr("${String.format(Locale.US, "%.1f", input.batteryTempC)}°C")}) وقد تسبب اختناقاً حرارياً وتقطيعاً في الفريمات.")
        } else if (input.isCharging && input.batteryTempC >= 37.5f) {
            appendLine("• الشحن المباشر يضيف حرارة إضافية — يُنصح بفصل الشحن (Charge Separation) إن وُجد.")
        }
        if (input.ramFreeMb in 1L..2499L) {
            appendLine("• ضغط الذاكرة: الرام المتاح ${ltr("${input.ramFreeMb} MB")} أقل من المثالي (${ltr("2500 MB")}).")
        }
        if (input.privateDnsStatus.isActive && input.vpnRunning) {
            appendLine("• تنبيه DNS: Android Private DNS مفعّل مع VPN — قد يسبب تعارضاً أو بطء استجابة.")
        }
        appendLine()

        // 3. Measured Metrics Table (strictly LTR-isolated)
        appendLine("3) الأرقام الفعلية المقاسة")
        appendLine("• البنق العميق (Min / Avg / P95 / Max): ${ms(input.deepMinPingMs)} / ${ms(input.deepAvgPingMs)} / ${ms(input.deepP95PingMs)} / ${ms(input.deepMaxPingMs)}")
        appendLine("• الجتر (RFC 3550): ${msDouble(input.deepJitterMs)} | القفزات: ${ltr("${input.deepSpikeCount}")} | الفقد: ${pct(input.deepLossPct)}")
        val gw = input.gatewayReport
        if (gw != null) {
            appendLine("• البوابة/الراوتر (${ltr(gw.gatewayIp ?: "--")}): متوسط ${ms(gw.gatewayAvgMs)} | فقد ${pct(gw.gatewayLossPct)} (${ltr(gw.gatewayProbeMethod)})")
            appendLine("• الإنترنت الخارجي (${ltr(gw.internetHost)}): متوسط ${ms(gw.internetAvgMs)} | فقد ${pct(gw.internetLossPct)}")
        }
        if (bestDns != null) {
            appendLine("• أسرع Private DNS (DoT): ${ltr("${bestDns.hostname} (${bestDns.rttMs ?: "--"} ms, :${bestDns.portUsed})")}")
        }
        val mtuVal = input.optimalMtu ?: input.interfaceMtu
        appendLine("• MTU الرابط/الموصى به: ${ltr("MTU $mtuVal")}")
        val wifi = input.wifiDetails
        if (wifi != null && wifi.isWifi) {
            val parts = buildList {
                wifi.generationLabel?.let { add(it) }
                wifi.bandLabel?.let { add(it) }
                wifi.rssiDbm?.let { add("$it dBm") }
                wifi.txLinkSpeedMbps?.let { add("TX $it Mbps") }
                wifi.rxLinkSpeedMbps?.let { add("RX $it Mbps") }
            }
            if (parts.isNotEmpty()) {
                appendLine("• تفاصيل Wi-Fi: ${ltr(parts.joinToString(" · "))}")
            }
        }
        appendLine("• الشاشة والأداء: ${ltr("${input.activeHz.toInt()} Hz")} (أقصى ${ltr("${input.maxHz.toInt()} Hz")}) | حي ${ltr("${input.measuredFps.toInt()} FPS")}")
        appendLine("• الحرارة والذاكرة: ${ltr("${String.format(Locale.US, "%.1f", input.batteryTempC)}°C")} | RAM ${ltr("${input.ramFreeMb}/${input.ramTotalMb} MB")}")
        appendLine()

        // 4. Automatic Fixes Applied
        appendLine("4) الإصلاحات التي نفّذها التطبيق تلقائياً")
        if (input.autoFix.appliedActionsAr.isEmpty()) {
            appendLine("• لم يتطلب الأمر أي تعديل تلقائي إضافي.")
        } else {
            input.autoFix.appliedActionsAr.forEach { action ->
                appendLine("• $action")
            }
        }
        appendLine()

        // 5. Prioritized Practical Fixes
        appendLine("5) خطوات الإصلاح العملية الموصى بها (من الأهم للأقل أهمية)")
        if (input.recommendedFixes.isEmpty()) {
            appendLine("• كل الفحوصات سليمة — جهازك جاهز للمباراة.")
        } else {
            input.recommendedFixes.forEachIndexed { idx, fix ->
                appendLine("${ltr("${idx + 1}.")} ${fix.titleAr}")
                appendLine("   ← ${fix.adviceAr}")
            }
        }
    }.trimEnd()

    fun buildEnglishReport(input: ReportInput): String = buildString {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(input.timestampMs))
        val bestDns = input.dnsResults.firstOrNull { it.isBest }

        appendLine("============================")
        appendLine("AstraPulse Full Diagnostic Report")
        appendLine("Time: $ts")
        appendLine("============================")
        appendLine()

        appendLine("1) Summary & Final Verdict")
        appendLine("- Overall Grade: ${input.overallGrade.label} | Hit-Reg Score: ${input.hitRegScore}/100")
        appendLine("- Transport: ${transportEn(input.transport)} | Isolated VPN: ${if (input.vpnRunning) "ON" else "OFF (Standalone)"}")
        val cmp = input.comparison
        if (cmp != null && cmp.winner != null) {
            appendLine("- Cable vs Wi-Fi 7 Verdict: ${cmp.headlineEn}")
            appendLine("  ${cmp.reasonEn}")
            if (cmp.staleTimeWarning && cmp.timeGapMinutes != null) {
                appendLine("  [!] Warning: Tests recorded ${cmp.timeGapMinutes} min apart (> 30 min); network load may differ.")
            }
            if (cmp.hotspotWarning) {
                appendLine("  [!] Warning: PC Wi-Fi hotspot hop may add NAT latency and upload jitter.")
            }
        }
        appendLine()

        appendLine("2) Detailed Root-Cause Diagnosis")
        appendLine("- Network Fault Isolation: ${faultExplanationEn(input.gatewayReport?.faultLocation, input.transport)}")
        val bb = input.bufferbloat
        if (bb != null && bb.idleAvgMs != null && bb.loadedAvgMs != null) {
            val delta = bb.deltaMs ?: (bb.loadedAvgMs - bb.idleAvgMs).coerceAtLeast(0)
            appendLine("- Bufferbloat: Grade ${bb.grade.label} (+$delta ms under bounded ${String.format(Locale.US, "%.2f", bb.downloadedBytes / 1_048_576.0)} MB load).")
        }
        if (input.ethernetDrops > 0) {
            appendLine("- Detected ${input.ethernetDrops} wired Ethernet drop event(s) this session.")
        }
        if (input.thermalLevel == ThermalLevel.SEVERE || input.thermalLevel == ThermalLevel.MODERATE || input.batteryTempC >= 39.5f) {
            appendLine("- High device temperature (${String.format(Locale.US, "%.1f", input.batteryTempC)}°C) may trigger throttling.")
        }
        if (input.ramFreeMb in 1L..2499L) {
            appendLine("- Free RAM is ${input.ramFreeMb} MB (below ideal 2500 MB headroom).")
        }
        if (input.privateDnsStatus.isActive && input.vpnRunning) {
            appendLine("- Private DNS appears active alongside VPN — watch for DNS resolution conflicts.")
        }
        appendLine()

        appendLine("3) Measured Metrics")
        appendLine("- Deep Probe (Min / Avg / P95 / Max): ${input.deepMinPingMs?.let { "$it ms" } ?: "--"} / ${input.deepAvgPingMs?.let { "$it ms" } ?: "--"} / ${input.deepP95PingMs?.let { "$it ms" } ?: "--"} / ${input.deepMaxPingMs?.let { "$it ms" } ?: "--"}")
        appendLine("- Jitter (RFC 3550): ${input.deepJitterMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--"} | Spikes: ${input.deepSpikeCount} | Loss: ${input.deepLossPct}%")
        val gw = input.gatewayReport
        if (gw != null) {
            appendLine("- Gateway (${gw.gatewayIp ?: "--"}): Avg ${gw.gatewayAvgMs?.let { "$it ms" } ?: "--"} | Loss ${gw.gatewayLossPct}% (${gw.gatewayProbeMethod})")
            appendLine("- External (${gw.internetHost}): Avg ${gw.internetAvgMs?.let { "$it ms" } ?: "--"} | Loss ${gw.internetLossPct}%")
        }
        if (bestDns != null) {
            appendLine("- Fastest Private DNS (DoT): ${bestDns.hostname} (${bestDns.rttMs ?: "--"} ms, port ${bestDns.portUsed})")
        }
        appendLine("- Link / Recommended MTU: ${input.optimalMtu ?: input.interfaceMtu}")
        appendLine("- Display: ${input.activeHz.toInt()} Hz (Max ${input.maxHz.toInt()} Hz) | Live ${input.measuredFps.toInt()} FPS")
        appendLine("- Thermals & RAM: ${String.format(Locale.US, "%.1f", input.batteryTempC)}°C | RAM ${input.ramFreeMb}/${input.ramTotalMb} MB")
        appendLine()

        appendLine("4) Automatic Fixes Executed")
        if (input.autoFix.appliedActionsEn.isEmpty()) {
            appendLine("- No extra automatic changes needed.")
        } else {
            input.autoFix.appliedActionsEn.forEach { appendLine("- $it") }
        }
        appendLine()

        appendLine("5) Recommended Practical Steps (Highest Priority First)")
        if (input.recommendedFixes.isEmpty()) {
            appendLine("- All checks healthy — ready for competitive play.")
        } else {
            input.recommendedFixes.forEachIndexed { idx, fix ->
                appendLine("${idx + 1}. ${fix.titleEn}")
                appendLine("   -> ${fix.adviceEn}")
            }
        }
    }.trimEnd()

    private fun transportAr(kind: TransportKind): String = when (kind) {
        TransportKind.ETHERNET -> "Ethernet سلكي"
        TransportKind.WIFI -> "Wi-Fi"
        TransportKind.CELLULAR -> "بيانات الجوال"
        TransportKind.OFFLINE -> "غير متصل"
    }

    private fun transportEn(kind: TransportKind): String = when (kind) {
        TransportKind.ETHERNET -> "Wired Ethernet"
        TransportKind.WIFI -> "Wi-Fi"
        TransportKind.CELLULAR -> "Cellular"
        TransportKind.OFFLINE -> "Offline"
    }

    private fun faultExplanationAr(fault: FaultLocation?, transport: TransportKind): String = when (fault) {
        FaultLocation.HEALTHY -> "المسار المحلي (الراوتر/الكابل) والخارجي (الإنترنت) كلاهما مستقر حالياً."
        FaultLocation.LOCAL_LAN_OR_CABLE -> "المشكلة محلية داخل الشبكة المنزلية: كابل الإيثرنت أو محول Type-C أو منفذ الراوتر يرفع البنق أو يسبب فقد حزم."
        FaultLocation.PC_HOTSPOT_OR_WIFI -> "المشكلة في قفزة Wi-Fi أو نقطة اتصال الكمبيوتر (PC Hotspot): وجود NAT إضافي ومزاحمة رفع البث يسبب تذبذب الجتر."
        FaultLocation.ISP_OR_EXTERNAL -> "الكابل والراوتر المحلي سليمان — لكن التذبذب أو الفقد يبدأ خارجياً في مسار مزود الخدمة (ISP) أو السيرفر."
        FaultLocation.BOTH_LOCAL_AND_EXTERNAL -> "خلل مزدوج: ارتفاع/فقد محلي في الرابط المنزلي وكذلك تأخير أو فقد خارجي نحو الإنترنت."
        FaultLocation.NO_GATEWAY -> "تعذر تحديد عنوان البوابة (الراوتر) الافتراضي — راجع حالة اتصال ${transportAr(transport)}."
        FaultLocation.OFFLINE -> "لا يوجد اتصال فعّال بالبوابة أو الإنترنت."
        null -> "لم يُجرَ اختبار عزل البوابة بعد."
    }

    private fun faultExplanationEn(fault: FaultLocation?, transport: TransportKind): String = when (fault) {
        FaultLocation.HEALTHY -> "Both local hop (cable/router) and external internet path appear stable."
        FaultLocation.LOCAL_LAN_OR_CABLE -> "Local fault detected: Ethernet cable, Type-C hub, or LAN port is introducing delay or loss."
        FaultLocation.PC_HOTSPOT_OR_WIFI -> "Wi-Fi / PC Hotspot hop fault: extra NAT hop or streaming upload contention is causing jitter."
        FaultLocation.ISP_OR_EXTERNAL -> "Local link is healthy; delay or packet loss originates externally in ISP routing or remote server path."
        FaultLocation.BOTH_LOCAL_AND_EXTERNAL -> "Both local gateway hop and external internet path show instability."
        FaultLocation.NO_GATEWAY -> "Default gateway IP unavailable on ${transportEn(transport)}."
        FaultLocation.OFFLINE -> "Neither gateway nor external internet is reachable."
        null -> "Gateway isolation probe has not been run yet."
    }
}
