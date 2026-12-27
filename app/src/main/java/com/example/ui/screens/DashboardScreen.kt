package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.Locale
import com.example.core.i18n.AppStrings
import com.example.core.model.CheckStatus
import com.example.core.model.ComparisonVerdict
import com.example.core.model.FixActionTarget
import com.example.core.model.FullDiagnosticResult
import com.example.core.model.LiveTelemetryState
import com.example.core.model.MemoryReport
import com.example.core.model.PreMatchAction
import com.example.core.model.PreMatchAudit
import com.example.core.model.PreMatchCheckItem
import com.example.core.model.TransportKind
import com.example.ui.components.DiagnosticReportViewerCard
import com.example.ui.components.EthernetDropAlertBanner
import com.example.ui.components.FullScanHeroCard
import com.example.ui.components.HitRegArcGauge
import com.example.ui.components.ObsidianSectionCard
import com.example.ui.components.PrioritizedFixCardList
import com.example.ui.components.StatusBadgePill
import com.example.ui.components.TelemetrySparkline
import com.example.ui.components.TelemetryStatTile
import com.example.ui.theme.ObsidianOutlineSubtle
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.PulseAlert
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseHealthy
import com.example.ui.theme.PulseWarning
import com.example.ui.theme.TelemetryMonoFamily
import com.example.ui.theme.TextSecondary

@Composable
fun DashboardScreen(
    telemetry: LiveTelemetryState,
    audit: PreMatchAudit,
    memoryReport: MemoryReport?,
    isBoostingRam: Boolean,
    whitelistCount: Int,
    vpnRunning: Boolean,
    strings: AppStrings,
    onRecheckEthernet: () -> Unit,
    onDismissEthernet: () -> Unit,
    onReAudit: () -> Unit,
    onPreMatchAction: (PreMatchAction) -> Unit,
    onBoostRam: () -> Unit,
    modifier: Modifier = Modifier,
    isActiveTab: Boolean = true,
    isRunningFullScan: Boolean = false,
    scanStepMessage: String = "",
    fullDiagnosticResult: FullDiagnosticResult? = null,
    comparisonVerdict: ComparisonVerdict? = null,
    onRunFullScan: () -> Unit = {},
    onOpenFixSettings: (FixActionTarget) -> Unit = {}
) {
    val latest = telemetry.latestSample
    val formatted = remember(latest) {
        val ping = latest?.let { if (it.pingMs > 0f) "${it.pingMs.toInt()}" else "--" } ?: "--"
        val jitter = latest?.let { String.format(Locale.US, "%.1f", it.jitterMs) } ?: "--"
        val p95 = latest?.let { if (it.p95Ms > 0f) "${it.p95Ms.toInt()}" else "--" } ?: "--"
        val loss = latest?.let { String.format(Locale.US, "%.1f", it.lossPercent) } ?: "--"
        val spikes = latest?.spikeCount?.toString() ?: "--"
        arrayOf(ping, jitter, p95, loss, spikes)
    }
    val pingStr = formatted[0]
    val jitterStr = formatted[1]
    val p95Str = formatted[2]
    val lossStr = formatted[3]
    val spikesStr = formatted[4]
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Ethernet Drop Banner (appears dynamically on drop/recovery)
        item(key = "eth_drop_banner", contentType = "alert_banner") {
            EthernetDropAlertBanner(
                alert = telemetry.ethernetAlert,
                strings = strings,
                onRecheck = onRecheckEthernet,
                onDismiss = onDismissEthernet
            )
        }

        // Hero Full Diagnostic & Auto-Fix Card
        item(key = "full_scan_hero", contentType = "hero_scan") {
            FullScanHeroCard(
                isArabic = strings.isArabic,
                isScanning = isRunningFullScan,
                scanStepMessage = scanStepMessage,
                result = fullDiagnosticResult,
                comparison = comparisonVerdict,
                isActiveTab = isActiveTab,
                onRunFullScan = onRunFullScan
            )
        }

        // Hero Hit-Reg Arc Gauge + live telemetry metrics
        item(key = "hero_hitreg", contentType = "hero_gauge") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianSurface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, ObsidianOutlineSubtle)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusBadgePill(
                            text = if (vpnRunning) strings.vpnActiveBadge else strings.vpnOffIndependent,
                            color = if (vpnRunning) PulseCyan else PulseHealthy
                        )
                        StatusBadgePill(
                            text = when (telemetry.transport) {
                                TransportKind.ETHERNET -> "${strings.transportEthernet} · \u2066MTU ${telemetry.interfaceMtu}\u2069"
                                TransportKind.WIFI -> strings.transportWifi
                                TransportKind.CELLULAR -> strings.transportCellular
                                TransportKind.OFFLINE -> strings.transportOffline
                            },
                            color = if (telemetry.transport == TransportKind.ETHERNET) PulseHealthy else PulseWarning,
                            showIcon = true
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    HitRegArcGauge(
                        score = telemetry.hitRegScore,
                        strings = strings,
                        hasData = latest != null,
                        isActiveTab = isActiveTab
                    )
                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryStatTile(
                            label = strings.pingLabel,
                            value = pingStr,
                            unit = strings.unitMs,
                            accent = PulseHealthy,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = strings.jitterLabel,
                            value = jitterStr,
                            unit = strings.unitMs,
                            accent = PulseCyan,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = strings.p95Label,
                            value = p95Str,
                            unit = strings.unitMs,
                            accent = if ((latest?.p95Ms ?: 0f) > 95f) PulseWarning else PulseHealthy,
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
                            value = lossStr,
                            unit = "%",
                            accent = if ((latest?.lossPercent ?: 0f) >= 2f) PulseAlert else PulseHealthy,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = strings.spikesLabel,
                            value = spikesStr,
                            unit = "",
                            accent = if ((latest?.spikeCount ?: 0) > 2) PulseWarning else PulseCyan,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = strings.displayActiveHz,
                            value = "${telemetry.activeHz.toInt()}",
                            unit = strings.unitHz,
                            accent = PulseHealthy,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Live 165Hz-Smooth Canvas Sparkline
        item(key = "live_sparkline", contentType = "sparkline") {
            TelemetrySparkline(samples = telemetry.history, strings = strings)
        }

        // Prioritized 1-Tap Fix Cards (shown ONLY for detected faults)
        if (fullDiagnosticResult != null && fullDiagnosticResult.recommendedFixes.isNotEmpty()) {
            item(key = "prioritized_fixes", contentType = "fix_cards") {
                PrioritizedFixCardList(
                    fixes = fullDiagnosticResult.recommendedFixes,
                    isArabic = strings.isArabic,
                    onOpenSettings = onOpenFixSettings
                )
            }
        }

        // Detailed Arabic/English Diagnostic Report Viewer (Copy / Share)
        if (fullDiagnosticResult != null) {
            item(key = "diagnostic_report_viewer", contentType = "report_card") {
                DiagnosticReportViewerCard(
                    result = fullDiagnosticResult,
                    isArabic = strings.isArabic
                )
            }
        }

        // 6-Point Pre-Match Guard
        item(key = "prematch_guard", contentType = "audit_card") {
            ObsidianSectionCard(
                title = strings.preMatchTitle,
                subtitle = if (audit.allPassed) strings.preMatchReady else strings.preMatchWarnings,
                trailing = {
                    TextButton(
                        onClick = onReAudit,
                        modifier = Modifier.testTag("prematch_reaudit_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.runAudit)
                    }
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    audit.items.forEachIndexed { index, item ->
                        key(item.id) {
                            PreMatchItemRow(
                                item = item,
                                strings = strings,
                                onAction = onPreMatchAction
                            )
                            if (index < audit.items.lastIndex) {
                                HorizontalDivider(color = ObsidianOutlineSubtle, thickness = 0.7.dp)
                            }
                        }
                    }
                }
            }
        }

        // Safe RAM Optimizer Card
        item(key = "ram_optimizer", contentType = "ram_card") {
            val totalMb = telemetry.ramTotalMb.coerceAtLeast(1L)
            val freeMb = telemetry.ramFreeMb.coerceAtLeast(0L)
            val headroomRatio = (freeMb.toFloat() / totalMb.toFloat()).coerceIn(0f, 1f)
            val ramColor = when {
                headroomRatio >= 0.28f -> PulseHealthy
                headroomRatio >= 0.16f -> PulseWarning
                else -> PulseAlert
            }

            ObsidianSectionCard(
                title = strings.ramCardTitle,
                subtitle = strings.ramWhitelistNote,
                trailing = {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = "${(headroomRatio * 100).toInt()}%",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = TelemetryMonoFamily),
                            color = ramColor
                        )
                    }
                }
            ) {
                Text(
                    text = String.format(Locale.US, strings.ramAvailableOf, freeMb, totalMb),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = TelemetryMonoFamily),
                    color = TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { headroomRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(RoundedCornerShape(99.dp)),
                    color = ramColor,
                    trackColor = ObsidianSurfaceVariant,
                    strokeCap = StrokeCap.Round
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = String.format(Locale.US, strings.ramProtectedCount, whitelistCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        if (memoryReport != null) {
                            Text(
                                text = String.format(Locale.US, strings.ramFreedFmt, memoryReport.freedMb),
                                style = MaterialTheme.typography.labelMedium,
                                color = PulseHealthy
                            )
                        }
                    }
                    Button(
                        onClick = onBoostRam,
                        enabled = !isBoostingRam,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseHealthy,
                            contentColor = OnAccentDark
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("ram_boost_btn")
                    ) {
                        if (isBoostingRam && isActiveTab) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = OnAccentDark
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(strings.ramBoosting)
                        } else if (isBoostingRam) {
                            Text(strings.ramBoosting)
                        } else {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.ramBoostBtn, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item(key = "dashboard_bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun PreMatchItemRow(
    item: PreMatchCheckItem,
    strings: AppStrings,
    onAction: (PreMatchAction) -> Unit
) {
    val icon: ImageVector = when (item.id) {
        "ethernet" -> Icons.Rounded.Cable
        "thermal" -> Icons.Rounded.Thermostat
        "charging" -> Icons.Rounded.BatteryChargingFull
        "ram" -> Icons.Rounded.Memory
        "dnd" -> Icons.Rounded.DoNotDisturbOn
        else -> Icons.Rounded.Layers
    }
    val label = when (item.id) {
        "ethernet" -> strings.checkEthernet
        "thermal" -> strings.checkThermal
        "charging" -> strings.checkCharging
        "ram" -> strings.checkRam
        "dnd" -> strings.checkDnd
        else -> strings.checkOverlay
    }
    val (statusColor, statusIcon) = when (item.status) {
        CheckStatus.PASS -> PulseHealthy to Icons.Rounded.CheckCircle
        CheckStatus.WARN -> PulseWarning to Icons.Rounded.Warning
        CheckStatus.FAIL -> PulseAlert to Icons.Rounded.ErrorOutline
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier.size(34.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.detail,
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (item.actionType != null && item.status != CheckStatus.PASS) {
            TextButton(
                onClick = { onAction(item.actionType) },
                modifier = Modifier.testTag("prematch_fix_${item.id}")
            ) {
                Text(strings.fixNow, color = statusColor)
            }
        }
        Icon(imageVector = statusIcon, contentDescription = item.status.name, tint = statusColor, modifier = Modifier.size(20.dp))
    }
}
