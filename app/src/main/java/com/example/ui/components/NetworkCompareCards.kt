package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.model.BufferbloatGrade
import com.example.core.model.BufferbloatReport
import com.example.core.model.CompareSlot
import com.example.core.model.ComparisonVerdict
import com.example.core.model.FaultLocation
import com.example.core.model.FixActionTarget
import com.example.core.model.GatewayIsolationReport
import com.example.core.model.PrivateDnsResult
import com.example.core.model.PrivateDnsStatus
import com.example.core.model.WifiLinkDetails
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianOutlineSubtle
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.PulseAlert
import com.example.ui.theme.PulseAlertContainer
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseCyanContainer
import com.example.ui.theme.PulseHealthy
import com.example.ui.theme.PulseHealthyContainer
import com.example.ui.theme.PulseWarning
import com.example.ui.theme.PulseWarningContainer
import com.example.ui.theme.TelemetryMonoFamily
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import java.util.Locale

@Composable
fun CableVsWifiArenaCard(
    comparison: ComparisonVerdict,
    wifiDetails: WifiLinkDetails?,
    recordingSlot: CompareSlot?,
    isArabic: Boolean,
    isActiveTab: Boolean,
    onRecordEthernet: () -> Unit,
    onRecordWifi: (String) -> Unit,
    onClearComparison: () -> Unit,
    modifier: Modifier = Modifier
) {
    var wifiLabel by remember {
        mutableStateOf(
            comparison.wifiSnapshot?.label ?: if (isArabic) "Wi-Fi 7 (من الكمبيوتر)" else "Wi-Fi 7 (PC Hotspot)"
        )
    }

    ObsidianSectionCard(
        title = if (isArabic) "مقارنة كيبل الإيثرنت vs Wi-Fi 7" else "Ethernet Cable vs Wi-Fi 7 Arena",
        subtitle = if (isArabic) "قرار مبني على الثبات (الفقد > الجتر > P95) وليس سرعة Mbps" else "Stability-first verdict (Loss > Jitter > P95), not raw Mbps",
        trailing = {
            TextButton(
                onClick = onClearComparison,
                modifier = Modifier.testTag("clear_compare_btn")
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (isArabic) "مسح المقارنة" else "Reset", color = TextSecondary)
            }
        },
        modifier = modifier
    ) {
        // Live Link Inspector Chip
        if (wifiDetails != null) {
            val linkText = when {
                wifiDetails.isEthernet -> if (isArabic) "الرابط الحالي: Ethernet سلكي" else "Live link: Wired Ethernet"
                wifiDetails.isWifi -> buildString {
                    append(wifiDetails.generationLabel ?: "Wi-Fi")
                    wifiDetails.bandLabel?.let { append(" · $it") }
                    wifiDetails.rssiDbm?.let { append(" · $it dBm") }
                    wifiDetails.txLinkSpeedMbps?.let { append(" · TX $it Mbps") }
                    wifiDetails.rxLinkSpeedMbps?.let { append(" · RX $it Mbps") }
                }
                else -> if (isArabic) "الرابط الحالي: غير سلكي / غير متصل" else "Live link: Cellular / Offline"
            }
            Surface(
                color = ObsidianSurfaceVariant,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ObsidianOutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (wifiDetails.isEthernet) Icons.Rounded.Cable else Icons.Rounded.Wifi,
                        contentDescription = null,
                        tint = if (wifiDetails.isEthernet) PulseHealthy else PulseCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        CompositionLocalProvider(LocalLayoutDirection provides if (wifiDetails.isWifi) LayoutDirection.Ltr else LocalLayoutDirection.current) {
                            Text(
                                text = linkText,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFamily),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (wifiDetails.isWifi && wifiDetails.locationRestrictedNote) {
                            Text(
                                text = if (isArabic) "اسم الشبكة مخفي بسبب قيود Android — لا نطلب صلاحية الموقع." else "SSID hidden by Android OS — no location permission required.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextTertiary
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // Editable Wi-Fi Label
        OutlinedTextField(
            value = wifiLabel,
            onValueChange = { wifiLabel = it.take(50) },
            label = { Text(if (isArabic) "تسمية اتصال Wi-Fi 7" else "Wi-Fi 7 Label") },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = PulseCyan,
                unfocusedBorderColor = ObsidianOutline,
                focusedContainerColor = ObsidianSurfaceVariant,
                unfocusedContainerColor = ObsidianSurfaceVariant.copy(alpha = 0.5f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wifi_label_input")
        )
        Spacer(Modifier.height(10.dp))

        // Record Snapshot Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onRecordEthernet,
                enabled = recordingSlot == null,
                colors = ButtonDefaults.buttonColors(containerColor = PulseHealthy, contentColor = OnAccentDark),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("record_ethernet_btn")
            ) {
                if (recordingSlot == CompareSlot.ETHERNET && isActiveTab) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OnAccentDark)
                } else {
                    Icon(Icons.Rounded.Cable, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isArabic) "تسجيل اختبار كيبل الإيثرنت" else "Record Ethernet",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = { onRecordWifi(wifiLabel) },
                enabled = recordingSlot == null,
                colors = ButtonDefaults.buttonColors(containerColor = PulseCyan, contentColor = OnAccentDark),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("record_wifi7_btn")
            ) {
                if (recordingSlot == CompareSlot.WIFI7_HOTSPOT && isActiveTab) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OnAccentDark)
                } else {
                    Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isArabic) "تسجيل اختبار Wi-Fi 7" else "Record Wi-Fi 7",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Winner Verdict Banner
        Spacer(Modifier.height(12.dp))
        val verdictColor = when (comparison.winner) {
            CompareSlot.ETHERNET -> PulseHealthy
            CompareSlot.WIFI7_HOTSPOT -> PulseCyan
            null -> TextSecondary
        }
        Surface(
            color = verdictColor.copy(alpha = 0.13f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, verdictColor.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("compare_verdict_card")
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isArabic) "على ماذا تبقى للعب؟" else "Which Should You Play On?",
                    style = MaterialTheme.typography.labelSmall,
                    color = verdictColor.copy(alpha = 0.85f)
                )
                Text(
                    text = if (isArabic) comparison.headlineAr else comparison.headlineEn,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = verdictColor
                )
                Text(
                    text = if (isArabic) comparison.reasonAr else comparison.reasonEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (comparison.staleTimeWarning && comparison.timeGapMinutes != null) {
                    Text(
                        text = if (isArabic) {
                            "⚠ الفرق الزمني بين الاختبارين \u2066${comparison.timeGapMinutes} min\u2069 (أكثر من 30 دقيقة) — قد يكون حمل الشبكة قد تغيّر."
                        } else {
                            "⚠ Tests recorded ${comparison.timeGapMinutes} min apart (> 30 min) — network load may differ."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = PulseWarning
                    )
                }
                if (comparison.hotspotWarning) {
                    Text(
                        text = if (isArabic) {
                            "⚠ نقطة اتصال الكمبيوتر (PC Hotspot) قد تضيف NAT إضافياً وجتر بسبب رفع البث."
                        } else {
                            "⚠ A PC Wi-Fi hotspot hop may introduce extra NAT latency and upload jitter."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = PulseWarning
                    )
                }
            }
        }

        // Side-by-Side Comparison Table
        val eth = comparison.ethernetSnapshot
        val wifi = comparison.wifiSnapshot
        if (eth != null || wifi != null) {
            Spacer(Modifier.height(10.dp))
            CompareRowHeader(
                ethLabel = eth?.label ?: (if (isArabic) "إيثرنت" else "Ethernet"),
                wifiLabel = wifi?.label ?: (if (isArabic) "Wi-Fi 7" else "Wi-Fi 7"),
                metricLabel = if (isArabic) "المقياس" else "Metric"
            )
            HorizontalDivider(color = ObsidianOutlineSubtle, thickness = 0.7.dp)
            CompareMetricRow("Min / Avg / P95", fmtTriplet(eth?.minPingMs, eth?.avgPingMs, eth?.p95PingMs), fmtTriplet(wifi?.minPingMs, wifi?.avgPingMs, wifi?.p95PingMs))
            CompareMetricRow("Max Ping", eth?.maxPingMs?.let { "$it ms" } ?: "--", wifi?.maxPingMs?.let { "$it ms" } ?: "--")
            CompareMetricRow(if (isArabic) "الجتر" else "Jitter", eth?.jitterMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--", wifi?.jitterMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--")
            CompareMetricRow(if (isArabic) "الفقد %" else "Loss %", eth?.let { "${it.lossPct}%" } ?: "--", wifi?.let { "${it.lossPct}%" } ?: "--")
            CompareMetricRow(if (isArabic) "القفزات" else "Spikes", eth?.spikeCount?.toString() ?: "--", wifi?.spikeCount?.toString() ?: "--")
            CompareMetricRow(if (isArabic) "البوابة (GW)" else "Gateway RTT", eth?.gatewayAvgMs?.let { "$it ms" } ?: "--", wifi?.gatewayAvgMs?.let { "$it ms" } ?: "--")
            CompareMetricRow("Bufferbloat", eth?.bufferbloatGrade?.label ?: "--", wifi?.bufferbloatGrade?.label ?: "--")
            CompareMetricRow("Hit-Reg", eth?.let { "${it.hitRegScore}/100" } ?: "--", wifi?.let { "${it.hitRegScore}/100" } ?: "--")
            CompareMetricRow("MTU", eth?.let { "${it.interfaceMtu}" } ?: "--", wifi?.let { "${it.interfaceMtu}" } ?: "--")
        }
    }
}

private fun fmtTriplet(min: Int?, avg: Int?, p95: Int?): String =
    if (min == null && avg == null && p95 == null) "--" else "${min ?: "--"}/${avg ?: "--"}/${p95 ?: "--"}"

@Composable
private fun CompareRowHeader(metricLabel: String, ethLabel: String, wifiLabel: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(metricLabel, style = MaterialTheme.typography.labelSmall, color = TextTertiary, modifier = Modifier.weight(1.1f))
        Text(ethLabel, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = PulseHealthy, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(wifiLabel, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = PulseCyan, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CompareMetricRow(label: String, ethVal: String, wifiVal: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary, modifier = Modifier.weight(1.1f))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(ethVal, style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFamily), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(wifiVal, style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFamily), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        }
    }
    HorizontalDivider(color = ObsidianOutlineSubtle.copy(alpha = 0.5f), thickness = 0.5.dp)
}

@Composable
fun GatewayIsolationCard(
    report: GatewayIsolationReport?,
    isProbing: Boolean,
    isArabic: Boolean,
    isActiveTab: Boolean,
    onRunProbe: () -> Unit,
    modifier: Modifier = Modifier
) {
    ObsidianSectionCard(
        title = if (isArabic) "عزل البوابة/الراوتر vs الإنترنت" else "Gateway vs External Internet",
        subtitle = if (isArabic) "يحدد هل اللاغ من الكابل/المحول أم من مزوّد الخدمة (ISP)" else "Pinpoints local cable/hub/Wi-Fi lag vs external ISP lag",
        trailing = {
            Button(
                onClick = onRunProbe,
                enabled = !isProbing,
                colors = ButtonDefaults.buttonColors(containerColor = PulseCyan, contentColor = OnAccentDark),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("run_gateway_probe_btn")
            ) {
                if (isProbing && isActiveTab) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OnAccentDark)
                    Spacer(Modifier.width(6.dp))
                } else {
                    Icon(Icons.Rounded.Router, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (isArabic) "عزل المسار" else "Isolate", fontWeight = FontWeight.Bold)
            }
        },
        modifier = modifier
    ) {
        if (report == null) {
            Text(
                text = if (isArabic) "اضغط عزل المسار لفحص الراوتر المحلي بشكل منفصل عن الإنترنت." else "Tap Isolate to probe your router gateway separately from external internet.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        } else {
            val (badge, color) = when (report.faultLocation) {
                FaultLocation.HEALTHY -> (if (isArabic) "المسار المحلي والخارجي سليم" else "Local & External Healthy") to PulseHealthy
                FaultLocation.LOCAL_LAN_OR_CABLE -> (if (isArabic) "خلل محلي: الكابل / محوّل Type-C" else "Local Fault: Cable / Hub") to PulseAlert
                FaultLocation.PC_HOTSPOT_OR_WIFI -> (if (isArabic) "خلل محلي: Wi-Fi / PC Hotspot" else "Local Fault: Wi-Fi / Hotspot") to PulseWarning
                FaultLocation.ISP_OR_EXTERNAL -> (if (isArabic) "خلل خارجي: مسار المزود (ISP)" else "External ISP Routing") to PulseWarning
                FaultLocation.BOTH_LOCAL_AND_EXTERNAL -> (if (isArabic) "خلل مزدوج محلي + خارجي" else "Dual Local + External Fault") to PulseAlert
                FaultLocation.NO_GATEWAY -> (if (isArabic) "البوابة غير متاحة" else "Gateway Unavailable") to TextSecondary
                FaultLocation.OFFLINE -> (if (isArabic) "غير متصل" else "Offline") to PulseAlert
            }
            StatusBadgePill(text = badge, color = color)
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TelemetryStatTile(
                    label = if (isArabic) "البوابة (${report.gatewayIp ?: "--"})" else "GW (${report.gatewayIp ?: "--"})",
                    value = report.gatewayAvgMs?.toString() ?: "--",
                    unit = "ms · ${report.gatewayLossPct}%",
                    accent = color,
                    modifier = Modifier.weight(1f)
                )
                TelemetryStatTile(
                    label = if (isArabic) "الإنترنت (${report.internetHost})" else "Internet (${report.internetHost})",
                    value = report.internetAvgMs?.toString() ?: "--",
                    unit = "ms · ${report.internetLossPct}%",
                    accent = PulseCyan,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun BufferbloatTestCard(
    report: BufferbloatReport?,
    isProbing: Boolean,
    isArabic: Boolean,
    isActiveTab: Boolean,
    onRunTest: () -> Unit,
    modifier: Modifier = Modifier
) {
    ObsidianSectionCard(
        title = if (isArabic) "اختبار Bufferbloat المحدود (≤ 3 MB)" else "Bounded Bufferbloat Test (≤ 3 MB)",
        subtitle = if (isArabic) "يقارن البنق وقت الخمول وأثناء تحميل محدود لكشف قفزات الطابور" else "Compares idle vs loaded RTT during a ≤ 3 MB burst",
        trailing = {
            Button(
                onClick = onRunTest,
                enabled = !isProbing,
                colors = ButtonDefaults.buttonColors(containerColor = PulseWarning, contentColor = OnAccentDark),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("run_bufferbloat_btn")
            ) {
                if (isProbing && isActiveTab) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OnAccentDark)
                    Spacer(Modifier.width(6.dp))
                } else {
                    Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (isArabic) "اختبار يدوي" else "Run Test", fontWeight = FontWeight.Bold)
            }
        },
        modifier = modifier
    ) {
        if (report == null) {
            Text(
                text = if (isArabic) "يعمل فقط عند الضغط اليدوي ويستهلك ≤ 3 MB كحد أقصى." else "Manual only — strictly capped at ≤ 3 MB download.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        } else {
            val gradeColor: Color = when (report.grade) {
                BufferbloatGrade.A_PLUS, BufferbloatGrade.A -> PulseHealthy
                BufferbloatGrade.B -> PulseCyan
                BufferbloatGrade.C -> PulseWarning
                BufferbloatGrade.D -> PulseAlert
                BufferbloatGrade.UNMEASURED -> TextSecondary
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TelemetryStatTile(label = if (isArabic) "الدرجة" else "Grade", value = report.grade.label, unit = "", accent = gradeColor, modifier = Modifier.weight(1f))
                TelemetryStatTile(label = if (isArabic) "خمول" else "Idle", value = report.idleAvgMs?.toString() ?: "--", unit = "ms", accent = PulseHealthy, modifier = Modifier.weight(1f))
                TelemetryStatTile(label = if (isArabic) "تحت الضغط" else "Loaded", value = report.loadedAvgMs?.toString() ?: "--", unit = "ms", accent = gradeColor, modifier = Modifier.weight(1f))
                TelemetryStatTile(label = "Δ", value = report.deltaMs?.let { "+$it" } ?: "--", unit = "ms", accent = gradeColor, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = String.format(Locale.US, "Downloaded: %.2f MB · %d ms", report.downloadedBytes / 1_048_576.0, report.durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFamily),
                    color = TextTertiary
                )
            }
            if (!report.errorNote.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(report.errorNote, style = MaterialTheme.typography.labelSmall, color = PulseWarning)
            }
        }
    }
}

@Composable
fun PrivateDnsBenchmarkCard(
    results: List<PrivateDnsResult>,
    status: PrivateDnsStatus,
    vpnRunning: Boolean,
    isProbing: Boolean,
    isArabic: Boolean,
    isActiveTab: Boolean,
    onRunBenchmark: () -> Unit,
    onOpenDnsSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var copiedHost by remember { mutableStateOf<String?>(null) }

    ObsidianSectionCard(
        title = if (isArabic) "قياس Private DNS (DoT :853)" else "Private DNS (DoT) Benchmark",
        subtitle = if (isArabic) "يفحص TLS 853 (بديل TCP 443) مع نسخ الاسم مباشرة" else "Probes DoT TLS 853 (TCP 443 fallback) with 1-tap copy",
        trailing = {
            Button(
                onClick = onRunBenchmark,
                enabled = !isProbing,
                colors = ButtonDefaults.buttonColors(containerColor = PulseHealthy, contentColor = OnAccentDark),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("run_dns_bench_btn")
            ) {
                if (isProbing && isActiveTab) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OnAccentDark)
                    Spacer(Modifier.width(6.dp))
                } else {
                    Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (isArabic) "قياس DNS" else "Bench DNS", fontWeight = FontWeight.Bold)
            }
        },
        modifier = modifier
    ) {
        if (status.isActive) {
            Surface(
                color = if (vpnRunning) PulseWarningContainer else PulseCyanContainer.copy(alpha = 0.6f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, (if (vpnRunning) PulseWarning else PulseCyan).copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (vpnRunning) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (vpnRunning) PulseWarning else PulseCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (vpnRunning) {
                            if (isArabic) "Android Private DNS مفعّل مع VPN — قد يحدث تعارض. يمكنك ضبطه تلقائياً." else "Private DNS active alongside VPN — may conflict."
                        } else {
                            if (isArabic) "Private DNS نشط بالنظام (${status.specifier ?: status.mode})" else "System Private DNS active (${status.specifier ?: status.mode})"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (results.isEmpty()) {
            Text(
                text = if (isArabic) "اضغط قياس DNS لاختيار أسرع مضيف متوافق مع Android Private DNS." else "Run benchmark to find the fastest Android Private DNS hostname.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                results.forEach { item ->
                    Surface(
                        color = if (item.isBest) PulseHealthyContainer.copy(alpha = 0.5f) else ObsidianSurfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (item.isBest) PulseHealthy.copy(alpha = 0.6f) else ObsidianOutlineSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(item.label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                                    if (item.isBest) {
                                        StatusBadgePill(text = if (isArabic) "الأسرع" else "BEST", color = PulseHealthy)
                                    }
                                }
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = "${item.hostname} · :${item.portUsed} · ${item.rttMs?.let { "$it ms" } ?: "--"}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFamily),
                                        color = if (item.reachable) TextSecondary else PulseAlert
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Private DNS", item.hostname))
                                    copiedHost = item.hostname
                                },
                                modifier = Modifier.testTag("copy_dns_${item.hostname}")
                            ) {
                                Icon(
                                    imageVector = if (copiedHost == item.hostname) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy ${item.hostname}",
                                    tint = if (copiedHost == item.hostname) PulseHealthy else PulseCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onOpenDnsSettings,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("open_private_dns_settings_btn")
        ) {
            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (isArabic) "فتح إعدادات Private DNS / الشبكة" else "Open Network / Private DNS Settings")
        }
    }
}
