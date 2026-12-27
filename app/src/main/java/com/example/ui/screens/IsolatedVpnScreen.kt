package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.core.model.InstalledAppInfo
import com.example.core.model.PrivateDnsStatus
import com.example.core.model.VpnTunnelState
import com.example.core.model.WireGuardProfile
import com.example.ui.WireGuardEditorState
import com.example.ui.components.ObsidianSectionCard
import com.example.ui.components.StatusBadgePill
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianOutlineSubtle
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.PulseAlert
import com.example.ui.theme.PulseAlertContainer
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseCyanContainer
import com.example.ui.theme.PulseHealthy
import com.example.ui.theme.PulseHealthyContainer
import com.example.ui.theme.TelemetryMonoFamily
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IsolatedVpnScreen(
    vpnState: VpnTunnelState,
    installedApps: List<InstalledAppInfo>,
    splitPackages: Set<String>,
    profiles: List<WireGuardProfile>,
    activeProfileId: String?,
    selectedMtu: Int,
    wgEditor: WireGuardEditorState,
    strings: AppStrings,
    onToggleVpn: () -> Unit,
    onConnectProfile: (WireGuardProfile) -> Unit,
    onSetIsolatedOnly: (Boolean) -> Unit,
    onToggleSplitPackage: (String) -> Unit,
    onUpdateWgName: (String) -> Unit,
    onUpdateWgCountry: (String) -> Unit,
    onUpdateWgRaw: (String) -> Unit,
    onLoadSample: () -> Unit,
    onValidateAndSave: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onSelectMtu: (Int) -> Unit,
    modifier: Modifier = Modifier,
    keystoreResetNotice: Boolean = false,
    onDismissKeystoreReset: () -> Unit = {},
    isActiveTab: Boolean = true,
    privateDnsStatus: PrivateDnsStatus = PrivateDnsStatus(),
    onOpenDnsSettings: () -> Unit = {}
) {
    var showGoBackendGuide by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (keystoreResetNotice) {
            item(key = "keystore_reset_notice", contentType = "alert_banner") {
                Surface(
                    color = PulseAlertContainer,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, PulseAlert.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("keystore_reset_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = strings.keystoreResetTitle,
                            tint = PulseAlert,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.keystoreResetTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = PulseAlert
                            )
                            Text(
                                text = strings.keystoreResetDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        TextButton(
                            onClick = onDismissKeystoreReset,
                            modifier = Modifier.testTag("keystore_reset_dismiss_btn")
                        ) {
                            Text(strings.dismiss, color = PulseAlert)
                        }
                    }
                }
            }
        }

        if (privateDnsStatus.isActive) {
            item(key = "private_dns_vpn_notice", contentType = "info_banner") {
                Surface(
                    color = PulseCyanContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vpn_private_dns_notice")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = PulseCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (strings.isArabic) {
                                "Private DNS مفعّل بالنظام (${privateDnsStatus.specifier ?: privateDnsStatus.mode}). عند تشغيل الـ VPN قد يحدث تعارض DNS."
                            } else {
                                "System Private DNS is active (${privateDnsStatus.specifier ?: privateDnsStatus.mode}). May conflict with VPN DNS."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onOpenDnsSettings) {
                            Text(if (strings.isArabic) "إعدادات" else "Settings", color = PulseCyan)
                        }
                    }
                }
            }
        }

        // Primary Isolated VPN Toggle Card
        item(key = "vpn_primary_card", contentType = "vpn_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianSurface,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, if (vpnState.isRunning) PulseCyan.copy(alpha = 0.55f) else ObsidianOutlineSubtle)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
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
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = if (vpnState.isRunning) PulseCyan else PulseHealthy,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(strings.vpnTitle, style = MaterialTheme.typography.titleMedium)
                                Text(strings.vpnSubtitle, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusBadgePill(
                                text = if (vpnState.isRunning) "ON" else "OFF",
                                color = if (vpnState.isRunning) PulseCyan else TextTertiary
                            )
                            Switch(
                                checked = vpnState.isRunning || vpnState.isConnecting,
                                onCheckedChange = { onToggleVpn() },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = OnAccentDark,
                                    checkedTrackColor = PulseCyan
                                ),
                                modifier = Modifier.testTag("vpn_master_switch")
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = when {
                            vpnState.isConnecting -> vpnState.statusMessage ?: strings.vpnConnecting
                            vpnState.isRunning -> vpnState.statusMessage ?: strings.vpnConnectedDesc
                            else -> strings.vpnDisconnectedDesc
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (vpnState.isRunning || vpnState.isConnecting) PulseCyan else TextSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${strings.vpnSplitNote} · ${vpnState.backendName} · \u2066MTU $selectedMtu\u2069",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextTertiary
                    )

                    if (vpnState.isRunning && (vpnState.rxBytes > 0L || vpnState.txBytes > 0L)) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusBadgePill(
                                text = "RX ${formatBytes(vpnState.rxBytes)}",
                                color = PulseHealthy,
                                forceLtr = true
                            )
                            StatusBadgePill(
                                text = "TX ${formatBytes(vpnState.txBytes)}",
                                color = PulseCyan,
                                forceLtr = true
                            )
                        }
                    }

                    if (!vpnState.errorMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = PulseAlertContainer,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, PulseAlert.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = PulseAlert,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = vpnState.errorMessage,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = ObsidianSurfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(strings.vpnIsolatedOnlyTitle, style = MaterialTheme.typography.labelLarge)
                                Text(strings.vpnIsolatedOnlyDesc, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            Switch(
                                checked = vpnState.isolatedOnly,
                                onCheckedChange = onSetIsolatedOnly,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = OnAccentDark,
                                    checkedTrackColor = PulseCyan
                                ),
                                modifier = Modifier.testTag("vpn_isolated_only_switch")
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onToggleVpn,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (vpnState.isRunning || vpnState.isConnecting) PulseAlert else PulseCyan,
                            contentColor = if (vpnState.isRunning || vpnState.isConnecting) MaterialTheme.colorScheme.onError else OnAccentDark
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("vpn_toggle_btn")
                    ) {
                        if (vpnState.isConnecting && isActiveTab) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onError,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(strings.vpnConnecting, fontWeight = FontWeight.Bold)
                        } else if (vpnState.isConnecting) {
                            Text(strings.vpnConnecting, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (vpnState.isRunning) strings.vpnToggleOff else strings.vpnToggleOn,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Game-Package Split Tunnel Picker
        item(key = "split_tunnel_picker", contentType = "picker_card") {
            ObsidianSectionCard(
                title = strings.splitPickerTitle,
                subtitle = strings.splitPickerSubtitle,
                trailing = {
                    StatusBadgePill(
                        text = String.format(Locale.US, strings.splitSelectedCount, splitPackages.size),
                        color = PulseCyan
                    )
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    installedApps.take(12).forEach { app ->
                        key(app.packageName) {
                            val checked = app.packageName in splitPackages
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (checked) PulseCyanContainer.copy(alpha = 0.45f) else ObsidianSurfaceVariant.copy(alpha = 0.45f))
                                    .clickable { onToggleSplitPackage(app.packageName) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("split_app_${app.packageName}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onToggleSplitPackage(app.packageName) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = PulseCyan,
                                        checkmarkColor = OnAccentDark
                                    )
                                )
                                Spacer(Modifier.width(4.dp))
                                if (app.isLikelyGame) {
                                    Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = PulseHealthy, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // MTU Selector (1280..1500)
        item(key = "vpn_mtu_selector", contentType = "mtu_selector") {
            ObsidianSectionCard(
                title = strings.mtuSelectorTitle,
                trailing = {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = "$selectedMtu B",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = TelemetryMonoFamily),
                            color = PulseCyan
                        )
                    }
                }
            ) {
                val presets = listOf(1280, 1360, 1400, 1420, 1492, 1500)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = selectedMtu == preset,
                            onClick = { onSelectMtu(preset) },
                            label = {
                                Text(
                                    text = "$preset",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PulseCyanContainer,
                                selectedLabelColor = PulseCyan
                            )
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Slider(
                    value = selectedMtu.toFloat(),
                    onValueChange = { onSelectMtu(it.toInt()) },
                    valueRange = 1280f..1500f,
                    colors = SliderDefaults.colors(
                        thumbColor = PulseCyan,
                        activeTrackColor = PulseCyan,
                        inactiveTrackColor = ObsidianOutline
                    ),
                    modifier = Modifier.testTag("mtu_slider")
                )
            }
        }

        // WireGuard .conf Parser & Validator
        item(key = "wg_parser_editor", contentType = "wg_editor") {
            ObsidianSectionCard(
                title = strings.wgParserTitle,
                subtitle = strings.wgParserSubtitle,
                trailing = {
                    TextButton(
                        onClick = onLoadSample,
                        modifier = Modifier.testTag("wg_load_sample_btn")
                    ) {
                        Text(strings.wgSampleBtn, color = PulseCyan)
                    }
                }
            ) {
                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PulseCyan,
                    unfocusedBorderColor = ObsidianOutline,
                    focusedContainerColor = ObsidianSurfaceVariant,
                    unfocusedContainerColor = ObsidianSurfaceVariant.copy(alpha = 0.6f)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = wgEditor.profileName,
                        onValueChange = onUpdateWgName,
                        placeholder = { Text(strings.wgProfileNameHint, style = MaterialTheme.typography.bodyMedium) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("wg_name_input")
                    )
                    OutlinedTextField(
                        value = wgEditor.countryCode,
                        onValueChange = onUpdateWgCountry,
                        placeholder = { Text("DE", style = MaterialTheme.typography.labelMedium) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .width(86.dp)
                            .testTag("wg_country_input")
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = wgEditor.rawConfig,
                    onValueChange = onUpdateWgRaw,
                    placeholder = { Text(strings.wgPasteHint, style = MaterialTheme.typography.bodyMedium) },
                    textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFamily),
                    minLines = 6,
                    maxLines = 10,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wg_raw_input")
                )

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onValidateAndSave,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PulseHealthy,
                        contentColor = OnAccentDark
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("wg_validate_save_btn")
                ) {
                    Text(strings.wgValidateSave, fontWeight = FontWeight.Bold)
                }

                if (wgEditor.isValid == true) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = PulseHealthyContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, PulseHealthy.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = PulseHealthy, modifier = Modifier.size(18.dp))
                            Text(strings.wgValidBadge, color = PulseHealthy, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                } else if (wgEditor.isValid == false) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = PulseAlertContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, PulseAlert.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = PulseAlert, modifier = Modifier.size(18.dp))
                                Text(strings.wgInvalidBadge, color = PulseAlert, style = MaterialTheme.typography.labelLarge)
                            }
                            wgEditor.errors.forEach { err ->
                                Text("• $err", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        // Encrypted Country Profiles
        item(key = "saved_profiles", contentType = "profiles_card") {
            ObsidianSectionCard(
                title = strings.profilesTitle,
                subtitle = strings.profilesSubtitle,
                trailing = {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = PulseHealthy, modifier = Modifier.size(18.dp))
                }
            ) {
                if (profiles.isEmpty()) {
                    Text(strings.profilesEmpty, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        profiles.forEach { profile ->
                            key(profile.id) {
                                val isActive = profile.id == activeProfileId
                                Surface(
                                    color = if (isActive) PulseHealthyContainer.copy(alpha = 0.6f) else ObsidianSurfaceVariant.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, if (isActive) PulseHealthy.copy(alpha = 0.6f) else ObsidianOutlineSubtle),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectProfile(profile.id) }
                                        .testTag("profile_card_${profile.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isActive) PulseHealthy.copy(alpha = 0.2f) else ObsidianOutline)
                                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = profile.countryCode,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isActive) PulseHealthy else TextSecondary
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(profile.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (isActive) {
                                                    StatusBadgePill(text = strings.activeTag, color = PulseHealthy)
                                                }
                                            }
                                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                                Text(
                                                    text = "${profile.endpointHost}:${profile.endpointPort} · MTU ${profile.mtu}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = TextTertiary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { onConnectProfile(profile) },
                                            modifier = Modifier.testTag("connect_profile_${profile.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PowerSettingsNew,
                                                contentDescription = strings.vpnToggleOn,
                                                tint = if (isActive && vpnState.isRunning) PulseCyan else PulseHealthy,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteProfile(profile.id) },
                                            modifier = Modifier.testTag("delete_profile_${profile.id}")
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = strings.deleteLabel, tint = TextSecondary, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(strings.encryptedNote, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                }
            }
        }

        // WireGuard GoBackend Engine Status
        item(key = "wg_engine_status", contentType = "info_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianSurface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, ObsidianOutlineSubtle)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showGoBackendGuide = !showGoBackendGuide }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Code, contentDescription = null, tint = PulseCyan, modifier = Modifier.size(20.dp))
                            Text(strings.goBackendDocTitle, style = MaterialTheme.typography.titleMedium)
                        }
                        Icon(
                            imageVector = if (showGoBackendGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = TextSecondary
                        )
                    }
                    AnimatedVisibility(visible = showGoBackendGuide) {
                        Surface(
                            color = ObsidianSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                        ) {
                            Text(
                                text = strings.goBackendDocBody,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFamily),
                                color = TextSecondary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        item(key = "vpn_bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(8.dp)) }
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
