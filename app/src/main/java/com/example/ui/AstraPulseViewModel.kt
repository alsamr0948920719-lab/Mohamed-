package com.example.ui

import android.app.Application
import android.view.Window
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AstraPulseApp
import com.example.core.engine.AdvancedProbeReport
import com.example.core.engine.WireGuardConfigParser
import com.example.core.i18n.AppLanguage
import com.example.core.model.BufferbloatReport
import com.example.core.model.CompareSlot
import com.example.core.model.ComparisonVerdict
import com.example.core.model.DisplayRefreshState
import com.example.core.model.FixActionTarget
import com.example.core.model.FullDiagnosticResult
import com.example.core.model.GatewayIsolationReport
import com.example.core.model.HudConfig
import com.example.core.model.HudMode
import com.example.core.model.InstalledAppInfo
import com.example.core.model.LiveTelemetryState
import com.example.core.model.MemoryReport
import com.example.core.model.MtuDiscoveryResult
import com.example.core.model.PreMatchAudit
import com.example.core.model.PrivateDnsResult
import com.example.core.model.PrivateDnsStatus
import com.example.core.model.RegionProbeResult
import com.example.core.model.RootCauseDiagnosis
import com.example.core.model.VpnTunnelState
import com.example.core.model.WifiLinkDetails
import com.example.core.model.WireGuardProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

enum class AstraTab {
    DASHBOARD,
    RADAR,
    VPN,
    HUD
}

@Immutable
data class WireGuardEditorState(
    val profileName: String = "",
    val countryCode: String = "DE",
    val rawConfig: String = "",
    val isValid: Boolean? = null,
    val errors: List<String> = emptyList(),
    val savedBanner: Boolean = false
)

class AstraPulseViewModel(application: Application) : AndroidViewModel(application) {

    private val hub = (application as AstraPulseApp).telemetryHub

    val language: StateFlow<AppLanguage> = hub.language
    val telemetry: StateFlow<LiveTelemetryState> = hub.telemetry
    val audit: StateFlow<PreMatchAudit> = hub.audit
    val memoryReport: StateFlow<MemoryReport?> = hub.memoryReport
    val regionResults: StateFlow<List<RegionProbeResult>> = hub.regionResults
    val deepProbeReport: StateFlow<AdvancedProbeReport?> = hub.deepProbeReport
    val mtuResult: StateFlow<MtuDiscoveryResult?> = hub.mtuResult
    val diagnosis: StateFlow<RootCauseDiagnosis?> = hub.diagnosis
    val gatewayReport: StateFlow<GatewayIsolationReport?> = hub.gatewayReport
    val bufferbloatReport: StateFlow<BufferbloatReport?> = hub.bufferbloatReport
    val dnsResults: StateFlow<List<PrivateDnsResult>> = hub.dnsResults
    val privateDnsStatus: StateFlow<PrivateDnsStatus> = hub.privateDnsStatus
    val wifiDetails: StateFlow<WifiLinkDetails?> = hub.wifiDetails
    val comparisonVerdict: StateFlow<ComparisonVerdict> = hub.comparisonVerdict
    val fullDiagnosticResult: StateFlow<FullDiagnosticResult?> = hub.fullDiagnosticResult
    val scanStepMessage: StateFlow<String> = hub.scanStepMessage
    val profiles: StateFlow<List<WireGuardProfile>> = hub.profiles
    val activeProfileId: StateFlow<String?> = hub.activeProfileId
    val selectedMtu: StateFlow<Int> = hub.selectedMtu
    val splitPackages: StateFlow<Set<String>> = hub.splitPackages
    val ramWhitelist: StateFlow<Set<String>> = hub.ramWhitelist
    val keystoreResetNotice: StateFlow<Boolean> = hub.keystoreResetNotice
    val hudConfig: StateFlow<HudConfig> = hub.hudConfig
    val vpnState: StateFlow<VpnTunnelState> = hub.vpnState
    val installedApps: StateFlow<List<InstalledAppInfo>> = hub.installedApps
    val displayState: StateFlow<DisplayRefreshState> = hub.displayHelper.state

    private val _selectedTab = MutableStateFlow(AstraTab.DASHBOARD)
    val selectedTab: StateFlow<AstraTab> = _selectedTab.asStateFlow()

    private val _isBoostingRam = MutableStateFlow(false)
    val isBoostingRam: StateFlow<Boolean> = _isBoostingRam.asStateFlow()

    private val _isProbingRadar = MutableStateFlow(false)
    val isProbingRadar: StateFlow<Boolean> = _isProbingRadar.asStateFlow()

    private val _isProbingDeep = MutableStateFlow(false)
    val isProbingDeep: StateFlow<Boolean> = _isProbingDeep.asStateFlow()

    private val _isProbingMtu = MutableStateFlow(false)
    val isProbingMtu: StateFlow<Boolean> = _isProbingMtu.asStateFlow()

    private val _isRunningFullScan = MutableStateFlow(false)
    val isRunningFullScan: StateFlow<Boolean> = _isRunningFullScan.asStateFlow()

    private val _isProbingGateway = MutableStateFlow(false)
    val isProbingGateway: StateFlow<Boolean> = _isProbingGateway.asStateFlow()

    private val _isProbingBufferbloat = MutableStateFlow(false)
    val isProbingBufferbloat: StateFlow<Boolean> = _isProbingBufferbloat.asStateFlow()

    private val _isProbingDns = MutableStateFlow(false)
    val isProbingDns: StateFlow<Boolean> = _isProbingDns.asStateFlow()

    private val _isRecordingSnapshot = MutableStateFlow<CompareSlot?>(null)
    val isRecordingSnapshot: StateFlow<CompareSlot?> = _isRecordingSnapshot.asStateFlow()

    private val _wgEditor = MutableStateFlow(WireGuardEditorState())
    val wgEditor: StateFlow<WireGuardEditorState> = _wgEditor.asStateFlow()

    fun selectTab(tab: AstraTab) {
        _selectedTab.value = tab
    }

    fun toggleLanguage() = hub.toggleLanguage()

    fun onStartMonitoring(window: Window) {
        hub.retainTelemetryLoop()
        hub.displayHelper.requestMaxRefreshRate(window)
        hub.displayHelper.startFrameMonitoring()
        hub.runPreMatchAudit()
    }

    fun onStopMonitoring() {
        hub.displayHelper.stopFrameMonitoring()
        hub.releaseTelemetryLoop()
    }

    fun lockMaxRefreshRate(window: Window) {
        hub.displayHelper.requestMaxRefreshRate(window)
    }

    fun reRunAudit() = hub.runPreMatchAudit()

    fun recheckEthernet() = hub.recheckEthernetAndAudit()

    fun dismissEthernetBanner() = hub.dismissEthernetBanner()

    fun boostMemory() {
        if (_isBoostingRam.value) return
        _isBoostingRam.value = true
        viewModelScope.launch {
            try {
                hub.boostMemory()
            } finally {
                _isBoostingRam.value = false
            }
        }
    }

    fun runRegionRadar() {
        if (_isProbingRadar.value) return
        _isProbingRadar.value = true
        viewModelScope.launch {
            try {
                hub.runRegionRadar()
            } finally {
                _isProbingRadar.value = false
            }
        }
    }

    fun runDeepProbe(
        host: String = "1.1.1.1",
        labelAr: String = "الشرق الأوسط · Anycast"
    ) {
        if (_isProbingDeep.value) return
        _isProbingDeep.value = true
        viewModelScope.launch {
            try {
                hub.runDeepProbe(host = host, labelAr = labelAr)
            } finally {
                _isProbingDeep.value = false
            }
        }
    }

    fun runMtuDiscovery() {
        if (_isProbingMtu.value) return
        _isProbingMtu.value = true
        viewModelScope.launch {
            try {
                val res = hub.runMtuDiscovery()
                hub.setSelectedMtu(res.optimalMtu)
            } finally {
                _isProbingMtu.value = false
            }
        }
    }

    fun clearMatchLog() {
        viewModelScope.launch { hub.clearMatchLog() }
    }

    fun runFullScanAndAutoFix(window: Window?) {
        if (_isRunningFullScan.value) return
        _isRunningFullScan.value = true
        viewModelScope.launch {
            try {
                hub.runFullScanAndAutoFix(window)
            } finally {
                _isRunningFullScan.value = false
            }
        }
    }

    fun runGatewayIsolation() {
        if (_isProbingGateway.value) return
        _isProbingGateway.value = true
        viewModelScope.launch {
            try {
                hub.runGatewayIsolation()
            } finally {
                _isProbingGateway.value = false
            }
        }
    }

    fun runBufferbloatTest() {
        if (_isProbingBufferbloat.value) return
        _isProbingBufferbloat.value = true
        viewModelScope.launch {
            try {
                hub.runBufferbloatTest()
            } finally {
                _isProbingBufferbloat.value = false
            }
        }
    }

    fun runPrivateDnsBenchmark() {
        if (_isProbingDns.value) return
        _isProbingDns.value = true
        viewModelScope.launch {
            try {
                hub.runPrivateDnsBenchmark()
            } finally {
                _isProbingDns.value = false
            }
        }
    }

    fun recordCompareSnapshot(slot: CompareSlot, customLabel: String? = null) {
        if (_isRecordingSnapshot.value != null) return
        _isRecordingSnapshot.value = slot
        viewModelScope.launch {
            try {
                hub.recordCompareSnapshot(slot, customLabel)
            } finally {
                _isRecordingSnapshot.value = null
            }
        }
    }

    fun updateWifiCompareLabel(label: String) {
        viewModelScope.launch { hub.updateWifiCompareLabel(label) }
    }

    fun clearComparison() {
        viewModelScope.launch { hub.clearComparison() }
    }

    fun openFixSettings(target: FixActionTarget) {
        hub.openFixSettings(target)
    }

    fun refreshPrivateDnsAndWifi() = hub.refreshPrivateDnsAndWifi()

    fun updateWgName(name: String) {
        _wgEditor.value = _wgEditor.value.copy(profileName = name, savedBanner = false)
    }

    fun updateWgCountry(code: String) {
        _wgEditor.value = _wgEditor.value.copy(countryCode = code.take(4).uppercase(), savedBanner = false)
    }

    fun updateWgRaw(raw: String) {
        _wgEditor.value = _wgEditor.value.copy(rawConfig = raw, savedBanner = false)
    }

    fun loadSampleWgConfig() {
        _wgEditor.value = _wgEditor.value.copy(
            profileName = if (_wgEditor.value.profileName.isBlank()) "Frankfurt Low-Ping" else _wgEditor.value.profileName,
            countryCode = "DE",
            rawConfig = WireGuardConfigParser.SAMPLE_VALID_CONFIG,
            isValid = null,
            errors = emptyList(),
            savedBanner = false
        )
    }

    fun validateAndSaveWgProfile() {
        val current = _wgEditor.value
        when (val result = WireGuardConfigParser.parse(current.rawConfig)) {
            is WireGuardConfigParser.ParseResult.Failure -> {
                val localizedErrors = if (language.value.isRtl) result.errorsAr else result.errors
                _wgEditor.value = current.copy(
                    isValid = false,
                    errors = localizedErrors,
                    savedBanner = false
                )
            }
            is WireGuardConfigParser.ParseResult.Success -> {
                val cfg = result.config
                val name = current.profileName.trim().ifBlank { "${current.countryCode.ifBlank { "WG" }} · ${cfg.endpointHost}" }
                val cc = current.countryCode.trim().ifBlank { "WG" }.uppercase()
                val profile = WireGuardProfile(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    countryCode = cc,
                    rawConfig = current.rawConfig.trim(),
                    endpointHost = cfg.endpointHost,
                    endpointPort = cfg.endpointPort,
                    dnsServers = cfg.dnsServers,
                    mtu = cfg.mtu,
                    isolatedPackages = splitPackages.value.toList(),
                    updatedAtMs = System.currentTimeMillis()
                )
                hub.addOrUpdateProfile(profile)
                hub.selectActiveProfile(profile.id)
                _wgEditor.value = current.copy(
                    isValid = true,
                    errors = emptyList(),
                    savedBanner = true
                )
            }
        }
    }

    fun selectProfile(id: String) = hub.selectActiveProfile(id)
    fun deleteProfile(id: String) = hub.deleteProfile(id)
    fun dismissKeystoreResetNotice() = hub.dismissKeystoreResetNotice()
    fun setSelectedMtu(mtu: Int) = hub.setSelectedMtu(mtu)
    fun toggleSplitPackage(pkg: String) = hub.toggleSplitPackage(pkg)
    fun setVpnIsolatedOnly(isolatedOnly: Boolean) = hub.setVpnIsolatedOnly(isolatedOnly)
    fun toggleRamWhitelist(pkg: String) = hub.toggleRamWhitelist(pkg)

    fun connectVpn() {
        viewModelScope.launch {
            hub.connectVpn(getApplication())
        }
    }

    fun disconnectVpn() {
        viewModelScope.launch {
            hub.disconnectVpn(getApplication())
        }
    }

    fun setHudMode(mode: HudMode) = hub.updateHudConfig { it.copy(mode = mode) }
    fun setHudOpacity(opacity: Float) = hub.updateHudConfig { it.copy(opacity = opacity) }
    fun setHudFlagSecure(enabled: Boolean) = hub.updateHudConfig { it.copy(flagSecure = enabled) }

    fun hasOverlayPermission(): Boolean = hub.preMatchGuard.hasOverlayPermission()
}
