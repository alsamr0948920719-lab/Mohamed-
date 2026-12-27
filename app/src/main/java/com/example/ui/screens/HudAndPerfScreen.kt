package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import com.example.core.i18n.AppStrings
import com.example.core.model.DisplayRefreshState
import com.example.core.model.HudConfig
import com.example.core.model.HudMode
import com.example.core.model.InstalledAppInfo
import com.example.core.model.ThermalLevel
import com.example.ui.components.ObsidianSectionCard
import com.example.ui.components.StatusBadgePill
import com.example.ui.components.TelemetryStatTile
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianOutlineSubtle
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.PulseAlert
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseHealthy
import com.example.ui.theme.PulseHealthyContainer
import com.example.ui.theme.PulseWarning
import com.example.ui.theme.TelemetryMonoFamily
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HudAndPerfScreen(
    hudConfig: HudConfig,
    hasOverlayPermission: Boolean,
    displayState: DisplayRefreshState,
    installedApps: List<InstalledAppInfo>,
    ramWhitelist: Set<String>,
    strings: AppStrings,
    onToggleHud: () -> Unit,
    onGrantOverlay: () -> Unit,
    onSetHudMode: (HudMode) -> Unit,
    onSetOpacity: (Float) -> Unit,
    onSetFlagSecure: (Boolean) -> Unit,
    onToggleWhitelist: (String) -> Unit,
    onLockMaxHz: () -> Unit,
    modifier: Modifier = Modifier,
    batteryTempC: Float = 0f,
    isCharging: Boolean = false,
    thermalLevel: ThermalLevel = ThermalLevel.NORMAL
) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Thermal / Battery / Charge Separation Guard Card
        item(key = "thermal_guard", contentType = "thermal_card") {
            val thermColor = when (thermalLevel) {
                ThermalLevel.NORMAL -> PulseHealthy
                ThermalLevel.LIGHT -> PulseCyan
                ThermalLevel.MODERATE -> PulseWarning
                ThermalLevel.SEVERE -> PulseAlert
            }
            val thermLabel = when (thermalLevel) {
                ThermalLevel.NORMAL -> strings.thermalNormal
                ThermalLevel.LIGHT -> strings.thermalLight
                ThermalLevel.MODERATE -> strings.thermalModerate
                ThermalLevel.SEVERE -> strings.thermalSevere
            }
            ObsidianSectionCard(
                title = if (strings.isArabic) "الحرارة وفصل الشحن (Charge Separation)" else "Thermals & Charge Separation",
                subtitle = if (strings.isArabic) "يراقب حرارة البطارية لتفادي اختناق 165Hz" else "Monitors battery heat to prevent 165Hz throttling",
                trailing = {
                    StatusBadgePill(text = thermLabel, color = thermColor)
                }
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TelemetryStatTile(
                        label = if (strings.isArabic) "حرارة البطارية" else "Battery Temp",
                        value = if (batteryTempC > 0f) String.format(Locale.US, "%.1f", batteryTempC) else "--",
                        unit = "°C",
                        accent = thermColor,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = if (strings.isArabic) "حالة الشحن" else "Power",
                        value = if (isCharging) (if (strings.isArabic) "يشحن" else "Charging") else (if (strings.isArabic) "مفصول/آمن" else "Bypass/OK"),
                        unit = "",
                        accent = if (isCharging && batteryTempC >= 37.5f) PulseWarning else PulseHealthy,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Floating HUD Controls Card
        item(key = "hud_controls", contentType = "hud_card") {
            ObsidianSectionCard(
                title = strings.hudTitle,
                subtitle = strings.hudSubtitle,
                trailing = {
                    StatusBadgePill(
                        text = if (hudConfig.isRunning) "LIVE" else "OFF",
                        color = if (hudConfig.isRunning) PulseHealthy else TextTertiary
                    )
                }
            ) {
                if (!hasOverlayPermission) {
                    Button(
                        onClick = onGrantOverlay,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseWarning,
                            contentColor = OnAccentDark
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("grant_overlay_btn")
                    ) {
                        Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.hudGrantOverlayBtn, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                } else {
                    Button(
                        onClick = onToggleHud,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (hudConfig.isRunning) PulseAlert else PulseHealthy,
                            contentColor = if (hudConfig.isRunning) MaterialTheme.colorScheme.onError else OnAccentDark
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("hud_toggle_btn")
                    ) {
                        Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (hudConfig.isRunning) strings.hudStopBtn else strings.hudStartBtn,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }

                // Minimal / Full Mode Toggle
                Text(strings.hudModeLabel, style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = hudConfig.mode == HudMode.MINIMAL,
                        onClick = { onSetHudMode(HudMode.MINIMAL) },
                        label = { Text(strings.hudModeMinimal) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PulseHealthyContainer,
                            selectedLabelColor = PulseHealthy
                        ),
                        modifier = Modifier.testTag("hud_mode_minimal_chip")
                    )
                    FilterChip(
                        selected = hudConfig.mode == HudMode.FULL,
                        onClick = { onSetHudMode(HudMode.FULL) },
                        label = { Text(strings.hudModeFull) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PulseHealthyContainer,
                            selectedLabelColor = PulseHealthy
                        ),
                        modifier = Modifier.testTag("hud_mode_full_chip")
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Opacity Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.hudOpacityLabel, style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = "${(hudConfig.opacity * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFamily),
                            color = PulseHealthy
                        )
                    }
                }
                Slider(
                    value = hudConfig.opacity,
                    onValueChange = onSetOpacity,
                    valueRange = 0.35f..1.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = PulseHealthy,
                        activeTrackColor = PulseHealthy,
                        inactiveTrackColor = ObsidianOutline
                    ),
                    modifier = Modifier.testTag("hud_opacity_slider")
                )

                Spacer(Modifier.height(6.dp))

                // FLAG_SECURE Capture Shield Switch
                Surface(
                    color = ObsidianSurfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianOutlineSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = if (hudConfig.flagSecure) PulseCyan else TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.hudFlagSecureTitle, style = MaterialTheme.typography.bodyLarge)
                            Text(strings.hudFlagSecureDesc, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        Switch(
                            checked = hudConfig.flagSecure,
                            onCheckedChange = onSetFlagSecure,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = OnAccentDark,
                                checkedTrackColor = PulseCyan
                            ),
                            modifier = Modifier.testTag("hud_flag_secure_switch")
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(strings.hudNativeNote, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            }
        }

        // 165Hz Frame-Rate Monitor Card
        item(key = "display_monitor", contentType = "display_card") {
            ObsidianSectionCard(
                title = strings.displayTitle,
                subtitle = strings.displaySubtitle,
                trailing = {
                    StatusBadgePill(
                        text = "${displayState.measuredFps.toInt()} FPS",
                        color = if (displayState.isHardwareCappedAt60) PulseWarning else PulseHealthy,
                        forceLtr = true
                    )
                }
            ) {
                val frameBudgetStr = String.format(Locale.US, "%.2f", displayState.frameBudgetMs)
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    if (maxWidth >= 520.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelemetryStatTile(
                                label = strings.displayActiveHz,
                                value = "${displayState.activeHz.toInt()}",
                                unit = strings.unitHz,
                                accent = if (displayState.isHardwareCappedAt60) PulseWarning else PulseHealthy,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryStatTile(
                                label = strings.displayMaxHz,
                                value = "${displayState.maxHz.toInt()}",
                                unit = strings.unitHz,
                                accent = PulseCyan,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryStatTile(
                                label = strings.displayLiveFps,
                                value = "${displayState.measuredFps.toInt()}",
                                unit = "FPS",
                                accent = if (displayState.isHardwareCappedAt60) PulseWarning else PulseHealthy,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryStatTile(
                                label = strings.displayBudget,
                                value = frameBudgetStr,
                                unit = strings.unitMs,
                                accent = PulseHealthy,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TelemetryStatTile(
                                    label = strings.displayActiveHz,
                                    value = "${displayState.activeHz.toInt()}",
                                    unit = strings.unitHz,
                                    accent = if (displayState.isHardwareCappedAt60) PulseWarning else PulseHealthy,
                                    modifier = Modifier.weight(1f)
                                )
                                TelemetryStatTile(
                                    label = strings.displayMaxHz,
                                    value = "${displayState.maxHz.toInt()}",
                                    unit = strings.unitHz,
                                    accent = PulseCyan,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TelemetryStatTile(
                                    label = strings.displayLiveFps,
                                    value = "${displayState.measuredFps.toInt()}",
                                    unit = "FPS",
                                    accent = if (displayState.isHardwareCappedAt60) PulseWarning else PulseHealthy,
                                    modifier = Modifier.weight(1f)
                                )
                                TelemetryStatTile(
                                    label = strings.displayBudget,
                                    value = frameBudgetStr,
                                    unit = strings.unitMs,
                                    accent = PulseHealthy,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                if (displayState.isHardwareCappedAt60) {
                    Spacer(Modifier.height(8.dp))
                    StatusBadgePill(
                        text = strings.displayCap60Notice,
                        color = PulseWarning
                    )
                }

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onLockMaxHz,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PulseCyan,
                        contentColor = OnAccentDark
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("lock_max_hz_btn")
                ) {
                    Text(strings.displayLockBtn, fontWeight = FontWeight.Bold)
                }

                if (displayState.lockRequested) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (displayState.isHardwareCappedAt60) {
                            strings.displayCap60Notice
                        } else {
                            strings.displayLockedMsg
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (displayState.isHardwareCappedAt60) PulseWarning else PulseHealthy
                    )
                }

                if (displayState.supportedModes.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(strings.displaySupportedModes, style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        displayState.supportedModes.take(8).forEach { mode ->
                            key(mode.modeId) {
                                val isCurrent = mode.modeId == displayState.activeModeId
                                Surface(
                                    color = if (isCurrent) PulseHealthyContainer else ObsidianSurfaceVariant,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (isCurrent) PulseHealthy else ObsidianOutlineSubtle)
                                ) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(
                                            text = "${mode.width}×${mode.height} · ${mode.refreshRate.toInt()} Hz",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isCurrent) PulseHealthy else TextSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // RAM Whitelist Editor
        item(key = "ram_whitelist", contentType = "whitelist_card") {
            ObsidianSectionCard(
                title = strings.whitelistTitle,
                subtitle = strings.whitelistSubtitle,
                trailing = {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = PulseHealthy, modifier = Modifier.size(18.dp))
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    installedApps.take(12).forEach { app ->
                        key(app.packageName) {
                            val isProtected = app.packageName in ramWhitelist
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isProtected) PulseHealthyContainer.copy(alpha = 0.45f) else ObsidianSurfaceVariant.copy(alpha = 0.45f))
                                    .clickable { onToggleWhitelist(app.packageName) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("whitelist_app_${app.packageName}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isProtected,
                                    onCheckedChange = { onToggleWhitelist(app.packageName) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = PulseHealthy,
                                        checkmarkColor = OnAccentDark
                                    )
                                )
                                Spacer(Modifier.width(4.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.packageName, style = MaterialTheme.typography.labelMedium, color = TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "hud_bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(8.dp)) }
    }
}
