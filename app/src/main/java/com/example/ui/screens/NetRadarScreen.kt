package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.Locale
import com.example.core.engine.AdvancedProbeReport
import com.example.core.i18n.AppStrings
import com.example.core.model.BufferbloatReport
import com.example.core.model.CompareSlot
import com.example.core.model.ComparisonVerdict
import com.example.core.model.GatewayIsolationReport
import com.example.core.model.MtuDiscoveryResult
import com.example.core.model.PrivateDnsResult
import com.example.core.model.PrivateDnsStatus
import com.example.core.model.RegionProbeResult
import com.example.core.model.RootCauseDiagnosis
import com.example.core.model.RootCauseType
import com.example.core.model.WifiLinkDetails
import com.example.ui.components.BufferbloatTestCard
import com.example.ui.components.CableVsWifiArenaCard
import com.example.ui.components.GatewayIsolationCard
import com.example.ui.components.LivePingSparkline
import com.example.ui.components.ObsidianSectionCard
import com.example.ui.components.PrivateDnsBenchmarkCard
import com.example.ui.components.StatusBadgePill
import com.example.ui.components.TelemetryStatTile
import com.example.ui.theme.ObsidianOutlineSubtle
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.PulseAlert
import com.example.ui.theme.PulseAlertContainer
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseHealthy
import com.example.ui.theme.PulseHealthyContainer
import com.example.ui.theme.PulseWarning
import com.example.ui.theme.PulseWarningContainer
import com.example.ui.theme.TelemetryMonoFamily
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@Composable
fun NetRadarScreen(
    regionResults: List<RegionProbeResult>,
    isProbingRadar: Boolean,
    deepProbeReport: AdvancedProbeReport?,
    isProbingDeep: Boolean,
    mtuResult: MtuDiscoveryResult?,
    isProbingMtu: Boolean,
    selectedMtu: Int,
    diagnosis: RootCauseDiagnosis?,
    strings: AppStrings,
    onRunRadar: () -> Unit,
    onRunDeepProbe: () -> Unit,
    onRunMtu: () -> Unit,
    onClearLog: () -> Unit,
    modifier: Modifier = Modifier,
    isActiveTab: Boolean = true,
    comparisonVerdict: ComparisonVerdict = ComparisonVerdict(),
    wifiDetails: WifiLinkDetails? = null,
    recordingSlot: CompareSlot? = null,
    onRecordEthernet: () -> Unit = {},
    onRecordWifi: (String) -> Unit = {},
    onClearComparison: () -> Unit = {},
    gatewayReport: GatewayIsolationReport? = null,
    isProbingGateway: Boolean = false,
    onRunGatewayProbe: () -> Unit = {},
    bufferbloatReport: BufferbloatReport? = null,
    isProbingBufferbloat: Boolean = false,
    onRunBufferbloat: () -> Unit = {},
    dnsResults: List<PrivateDnsResult> = emptyList(),
    privateDnsStatus: PrivateDnsStatus = PrivateDnsStatus(),
    vpnRunning: Boolean = false,
    isProbingDns: Boolean = false,
    onRunDnsBenchmark: () -> Unit = {},
    onOpenDnsSettings: () -> Unit = {}
) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Cable vs Wi-Fi 7 (PC Hotspot) Comparison Arena
        item(key = "cable_vs_wifi_arena", contentType = "compare_card") {
            CableVsWifiArenaCard(
                comparison = comparisonVerdict,
                wifiDetails = wifiDetails,
                recordingSlot = recordingSlot,
                isArabic = strings.isArabic,
                isActiveTab = isActiveTab,
                onRecordEthernet = onRecordEthernet,
                onRecordWifi = onRecordWifi,
                onClearComparison = onClearComparison
            )
        }

        // Gateway / Router vs External Internet Isolation
        item(key = "gateway_isolation", contentType = "gateway_card") {
            GatewayIsolationCard(
                report = gatewayReport,
                isProbing = isProbingGateway,
                isArabic = strings.isArabic,
                isActiveTab = isActiveTab,
                onRunProbe = onRunGatewayProbe
            )
        }

        // Manual Bounded Bufferbloat Test (<= 3 MB)
        item(key = "bufferbloat_test", contentType = "bufferbloat_card") {
            BufferbloatTestCard(
                report = bufferbloatReport,
                isProbing = isProbingBufferbloat,
                isArabic = strings.isArabic,
                isActiveTab = isActiveTab,
                onRunTest = onRunBufferbloat
            )
        }

        // Private DNS (DoT) Benchmark
        item(key = "private_dns_benchmark", contentType = "dns_card") {
            PrivateDnsBenchmarkCard(
                results = dnsResults,
                status = privateDnsStatus,
                vpnRunning = vpnRunning,
                isProbing = isProbingDns,
                isArabic = strings.isArabic,
                isActiveTab = isActiveTab,
                onRunBenchmark = onRunDnsBenchmark,
                onOpenDnsSettings = onOpenDnsSettings
            )
        }

        // Multi-Region Server Probe
        item(key = "region_radar", contentType = "radar_card") {
            ObsidianSectionCard(
                title = strings.radarTitle,
                subtitle = strings.radarSubtitle,
                trailing = {
                    Button(
                        onClick = onRunRadar,
                        enabled = !isProbingRadar,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseHealthy,
                            contentColor = OnAccentDark
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("run_radar_btn")
                    ) {
                        if (isProbingRadar && isActiveTab) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OnAccentDark)
                            Spacer(Modifier.width(6.dp))
                            Text(strings.radarRunning)
                        } else if (isProbingRadar) {
                            Text(strings.radarRunning)
                        } else {
                            Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.radarRunBtn, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            ) {
                if (regionResults.isEmpty()) {
                    EmptyCardPlaceholder(
                        icon = Icons.Rounded.NetworkCheck,
                        text = strings.radarSubtitle
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        regionResults.forEach { res ->
                            key(res.server.id) {
                                RegionResultRow(res = res, strings = strings)
                            }
                        }
                    }
                }
            }
        }

        // Deep 20-Sample Hit-Reg Probe
        item(key = "deep_probe", contentType = "deep_probe_card") {
            ObsidianSectionCard(
                title = if (strings.isArabic) "الفحص العميق (20 عينة)" else "Deep Probe (20 Samples)",
                subtitle = if (strings.isArabic) "Min / Avg / P95 / Max · RFC 3550 Jitter · Spikes" else "Min / Avg / P95 / Max · RFC 3550 Jitter · Spikes",
                trailing = {
                    Button(
                        onClick = onRunDeepProbe,
                        enabled = !isProbingDeep,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseCyan,
                            contentColor = OnAccentDark
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("run_deep_probe_btn")
                    ) {
                        if (isProbingDeep && isActiveTab) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OnAccentDark)
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isArabic) "جاري..." else "Probing...")
                        } else if (isProbingDeep) {
                            Text(if (strings.isArabic) "جاري..." else "Probing...")
                        } else {
                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isArabic) "فحص عميق" else "Deep Probe", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            ) {
                if (deepProbeReport == null) {
                    EmptyCardPlaceholder(
                        icon = Icons.Rounded.Speed,
                        text = if (strings.isArabic) "اضغط فحص عميق لقياس 20 حزمة TCP وحساب درجة ثبات الطلقات." else "Run a 20-sample TCP probe to evaluate spikes, jitter, and Hit-Reg score."
                    )
                } else {
                    val accent = when {
                        deepProbeReport.hitRegScore >= 88 -> PulseHealthy
                        deepProbeReport.hitRegScore >= 70 -> PulseCyan
                        deepProbeReport.hitRegScore >= 45 -> PulseWarning
                        else -> PulseAlert
                    }
                    val minStr = deepProbeReport.minPingMs?.toString() ?: "--"
                    val avgStr = deepProbeReport.avgPingMs?.toString() ?: "--"
                    val p95Str = deepProbeReport.p95PingMs?.toString() ?: "--"
                    val maxStr = deepProbeReport.maxPingMs?.toString() ?: "--"
                    val jitterStr = deepProbeReport.jitterMs?.let { String.format(Locale.US, "%.1f", it) } ?: "--"

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        if (maxWidth >= 520.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TelemetryStatTile(label = "MIN", value = minStr, unit = strings.unitMs, accent = PulseHealthy, modifier = Modifier.weight(1f))
                                    TelemetryStatTile(label = "AVG", value = avgStr, unit = strings.unitMs, accent = accent, modifier = Modifier.weight(1f))
                                    TelemetryStatTile(label = "P95", value = p95Str, unit = strings.unitMs, accent = PulseWarning, modifier = Modifier.weight(1f))
                                    TelemetryStatTile(label = "MAX", value = maxStr, unit = strings.unitMs, accent = PulseAlert, modifier = Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TelemetryStatTile(label = strings.jitterLabel, value = jitterStr, unit = strings.unitMs, accent = PulseCyan, modifier = Modifier.weight(1f))
                                    TelemetryStatTile(label = strings.spikesLabel, value = "${deepProbeReport.spikeCount}", unit = "", accent = if (deepProbeReport.spikeCount > 0) PulseWarning else PulseHealthy, modifier = Modifier.weight(1f))
                                    TelemetryStatTile(label = strings.lossLabel, value = "${deepProbeReport.packetLossPct}", unit = "%", accent = if (deepProbeReport.packetLossPct > 0) PulseAlert else PulseHealthy, modifier = Modifier.weight(1f))
                                    TelemetryStatTile(label = "SCORE", value = "${deepProbeReport.hitRegScore}", unit = "", accent = accent, modifier = Modifier.weight(1f))
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TelemetryStatTile(label = "MIN", value = minStr, unit = strings.unitMs, accent = PulseHealthy, modifier = Modifier.weight(1f))
                                    TelemetryStatTile(label = "AVG", value = avgStr, unit = strings.unitMs, accent = accent, modifier = Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TelemetryStatTile(label = "P95", value = p95Str, unit = strings.unitMs, accent = PulseWarning, modifier = Modifier.weight(1f))
                                    TelemetryStatTile(label = "MAX", value = maxStr, unit = strings.unitMs, accent = PulseAlert, modifier = Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TelemetryStatTile(label = strings.jitterLabel, value = jitterStr, unit = strings.unitMs, accent = PulseCyan, modifier = Modifier.weight(1f))
                                    TelemetryStatTile(label = strings.spikesLabel, value = "${deepProbeReport.spikeCount}", unit = "", accent = if (deepProbeReport.spikeCount > 0) PulseWarning else PulseHealthy, modifier = Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TelemetryStatTile(label = strings.lossLabel, value = "${deepProbeReport.packetLossPct}", unit = "%", accent = if (deepProbeReport.packetLossPct > 0) PulseAlert else PulseHealthy, modifier = Modifier.weight(1f))
                                    TelemetryStatTile(label = "SCORE", value = "${deepProbeReport.hitRegScore}", unit = "", accent = accent, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (deepProbeReport.samplesMs.size >= 2) {
                        Spacer(Modifier.height(10.dp))
                        LivePingSparkline(
                            samplesMs = deepProbeReport.samplesMs,
                            lostIndices = deepProbeReport.lostIndices
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = accent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = deepProbeReport.verdictAr,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = accent,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        // Do-Not-Fragment MTU Discovery
        item(key = "mtu_discovery", contentType = "mtu_card") {
            ObsidianSectionCard(
                title = strings.mtuTitle,
                subtitle = strings.mtuSubtitle,
                trailing = {
                    Button(
                        onClick = onRunMtu,
                        enabled = !isProbingMtu,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseCyan,
                            contentColor = OnAccentDark
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("run_mtu_btn")
                    ) {
                        if (isProbingMtu && isActiveTab) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OnAccentDark)
                            Spacer(Modifier.width(6.dp))
                            Text(strings.mtuRunning)
                        } else if (isProbingMtu) {
                            Text(strings.mtuRunning)
                        } else {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.mtuRunBtn, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TelemetryStatTile(
                        label = strings.mtuOptimalLabel,
                        value = "${mtuResult?.optimalMtu ?: selectedMtu}",
                        unit = "B",
                        accent = PulseCyan,
                        modifier = Modifier.weight(1f)
                    )
                    if (mtuResult != null) {
                        StatusBadgePill(
                            text = if (mtuResult.dfSupported) "DF-OK" else "FALLBACK",
                            color = if (mtuResult.dfSupported) PulseHealthy else PulseWarning
                        )
                    }
                }
                if (mtuResult != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (mtuResult.dfSupported) strings.mtuDfActive else strings.mtuFallbackNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    mtuResult.steps.takeLast(5).forEach { step ->
                        key(step.mtuCandidate) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = "MTU ${step.mtuCandidate}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = step.note,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (step.success) PulseHealthy else PulseWarning
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4-Hour Match Log Root-Cause Analyzer
        item(key = "match_log_analyzer", contentType = "match_log_card") {
            ObsidianSectionCard(
                title = strings.matchLogTitle,
                subtitle = strings.matchLogSubtitle,
                trailing = {
                    TextButton(
                        onClick = onClearLog,
                        modifier = Modifier.testTag("clear_match_log_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = TextSecondary)
                        Spacer(Modifier.width(4.dp))
                        Text(strings.matchLogClear, color = TextSecondary)
                    }
                }
            ) {
                if (diagnosis == null || diagnosis.sampleCount == 0) {
                    EmptyCardPlaceholder(
                        icon = Icons.Rounded.Analytics,
                        text = strings.matchLogEmpty
                    )
                } else {
                    Text(
                        text = String.format(Locale.US, strings.matchLogSamplesFmt, diagnosis.sampleCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = PulseCyan
                    )
                    Spacer(Modifier.height(10.dp))

                    val (causeTitle, causeDesc, causeColor, causeBg) = when (diagnosis.primaryCause) {
                        RootCauseType.HEALTHY -> Quad(strings.causeHealthy, strings.causeHealthyDesc, PulseHealthy, PulseHealthyContainer)
                        RootCauseType.PACKET_LOSS -> Quad(strings.causeLoss, strings.causeLossDesc, PulseAlert, PulseAlertContainer)
                        RootCauseType.JITTER_SPIKE -> Quad(strings.causeJitter, strings.causeJitterDesc, PulseWarning, PulseWarningContainer)
                        RootCauseType.ETHERNET_DROP -> Quad(strings.causeEthDrop, strings.causeEthDropDesc, PulseAlert, PulseAlertContainer)
                        RootCauseType.THERMAL_THROTTLE -> Quad(strings.causeThermal, strings.causeThermalDesc, PulseWarning, PulseWarningContainer)
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = causeBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, causeColor.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = strings.rootCauseTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = causeColor.copy(alpha = 0.85f)
                            )
                            Text(
                                text = causeTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = causeColor
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = causeDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryStatTile(
                            label = strings.pingLabel,
                            value = "${diagnosis.avgPingMs.toInt()}",
                            unit = strings.unitMs,
                            accent = PulseHealthy,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = strings.jitterLabel,
                            value = String.format(Locale.US, "%.1f", diagnosis.avgJitterMs),
                            unit = strings.unitMs,
                            accent = PulseCyan,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = strings.p95Label,
                            value = "${diagnosis.p95PingMs.toInt()}",
                            unit = strings.unitMs,
                            accent = PulseWarning,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryStatTile(
                            label = strings.lossLabel,
                            value = String.format(Locale.US, "%.1f", diagnosis.avgLossPercent),
                            unit = "%",
                            accent = if (diagnosis.avgLossPercent >= 3f) PulseAlert else PulseHealthy,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = strings.dropCountLabel,
                            value = "${diagnosis.ethernetDropCount}",
                            unit = "",
                            accent = if (diagnosis.ethernetDropCount > 0) PulseAlert else PulseHealthy,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = strings.maxTempLabel,
                            value = String.format(Locale.US, "%.1f", diagnosis.peakTempC),
                            unit = "°C",
                            accent = if (diagnosis.peakTempC >= 41f) PulseAlert else PulseCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item(key = "radar_bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun RegionResultRow(res: RegionProbeResult, strings: AppStrings) {
    val accent = when {
        !res.isReachable || res.lossPercent >= 25f -> PulseAlert
        res.avgPingMs <= 55f && res.jitterMs < 8f -> PulseHealthy
        else -> PulseWarning
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = ObsidianSurfaceVariant.copy(alpha = 0.72f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (res.isBest) PulseHealthy.copy(alpha = 0.55f) else ObsidianOutlineSubtle)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(accent.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = res.server.regionTag,
                            style = MaterialTheme.typography.labelMedium,
                            color = accent
                        )
                    }
                    Column {
                        Text(
                            text = if (strings.isArabic) res.server.nameAr else res.server.nameEn,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = "${res.server.host}:${res.server.port}",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextTertiary
                            )
                        }
                    }
                }
                if (res.isBest) {
                    StatusBadgePill(text = strings.bestServerTag, color = PulseHealthy)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MiniMetric(strings.pingLabel, if (res.isReachable) "${res.avgPingMs.toInt()} ms" else "--", accent)
                MiniMetric(strings.jitterLabel, if (res.isReachable) "${String.format(Locale.US, "%.1f", res.jitterMs)} ms" else "--", PulseCyan)
                MiniMetric(strings.p95Label, if (res.isReachable) "${res.p95Ms.toInt()} ms" else "--", TextSecondary)
                MiniMetric(strings.lossLabel, "${String.format(Locale.US, "%.0f", res.lossPercent)}%", if (res.lossPercent > 0f) PulseAlert else PulseHealthy)
            }
        }
    }
}

@Composable
private fun MiniMetric(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFamily, fontWeight = FontWeight.Bold),
                color = color,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EmptyCardPlaceholder(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianSurfaceVariant.copy(alpha = 0.5f))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(22.dp))
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
