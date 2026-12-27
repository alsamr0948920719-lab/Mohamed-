package com.example.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.core.engine.AdvancedNetEngine
import com.example.core.engine.AdvancedProbeReport
import com.example.core.engine.ArabicDiagnosticReportBuilder
import com.example.core.engine.AutoFixExecutor
import com.example.core.engine.ConnectionCompareRepository
import com.example.core.engine.CountryProfileStore
import com.example.core.engine.DiagnosticMath
import com.example.core.engine.Display165HzHelper
import com.example.core.engine.FullDiagnosticEngine
import com.example.core.engine.MatchLogRepository
import com.example.core.engine.MemoryOptimizer
import com.example.core.engine.NetworkDiagnostics
import com.example.core.engine.PreMatchGuard
import com.example.core.engine.ReportInput
import com.example.core.engine.WifiLinkInspector
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.stringsFor
import com.example.core.model.BufferbloatGrade
import com.example.core.model.BufferbloatReport
import com.example.core.model.CompareSlot
import com.example.core.model.ComparisonVerdict
import com.example.core.model.ConnectionSnapshot
import com.example.core.model.FixActionTarget
import com.example.core.model.FullDiagnosticResult
import com.example.core.model.GatewayIsolationReport
import com.example.core.model.HitRegCalculator
import com.example.core.model.HudConfig
import com.example.core.model.HudMode
import com.example.core.model.InstalledAppInfo
import com.example.core.model.LiveTelemetryState
import com.example.core.model.MatchLogEntry
import com.example.core.model.MemoryReport
import com.example.core.model.MtuDiscoveryResult
import com.example.core.model.NetSample
import com.example.core.model.PreMatchAudit
import com.example.core.model.PrivateDnsResult
import com.example.core.model.PrivateDnsStatus
import com.example.core.model.RegionProbeResult
import com.example.core.model.RootCauseDiagnosis
import com.example.core.model.VpnTunnelState
import com.example.core.model.WifiLinkDetails
import com.example.core.model.WireGuardProfile
import android.view.Window
import com.example.service.GameVpnService
import com.example.service.WireGuardControllerService
import com.example.service.WireGuardTunnelController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Shared app-scoped coordinator decoupling telemetry, RAM optimization, Pre-Match Guard,
 * MTU probe, Match Logger, and Floating HUD completely from VpnService.
 */
class TelemetryHub(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val diagnostics = NetworkDiagnostics()
    val netEngine = AdvancedNetEngine(appContext, diagnostics)
    val memoryOptimizer = MemoryOptimizer(appContext)
    val displayHelper = Display165HzHelper(appContext)
    val profileStore = CountryProfileStore(appContext)
    val matchLogRepository = MatchLogRepository(appContext)
    val preMatchGuard = PreMatchGuard(appContext, netEngine, memoryOptimizer)
    val wifiInspector = WifiLinkInspector(appContext)
    val compareRepository = ConnectionCompareRepository(appContext)
    val fullDiagnosticEngine = FullDiagnosticEngine(appContext, diagnostics)
    val autoFixExecutor = AutoFixExecutor(appContext, memoryOptimizer, displayHelper, netEngine)

    private val _language = MutableStateFlow(profileStore.getLanguage())
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _telemetry = MutableStateFlow(LiveTelemetryState())
    val telemetry: StateFlow<LiveTelemetryState> = _telemetry.asStateFlow()

    private val _audit = MutableStateFlow(PreMatchAudit())
    val audit: StateFlow<PreMatchAudit> = _audit.asStateFlow()

    private val _memoryReport = MutableStateFlow<MemoryReport?>(null)
    val memoryReport: StateFlow<MemoryReport?> = _memoryReport.asStateFlow()

    private val _regionResults = MutableStateFlow<List<RegionProbeResult>>(emptyList())
    val regionResults: StateFlow<List<RegionProbeResult>> = _regionResults.asStateFlow()

    private val _deepProbeReport = MutableStateFlow<AdvancedProbeReport?>(null)
    val deepProbeReport: StateFlow<AdvancedProbeReport?> = _deepProbeReport.asStateFlow()

    private val _mtuResult = MutableStateFlow<MtuDiscoveryResult?>(null)
    val mtuResult: StateFlow<MtuDiscoveryResult?> = _mtuResult.asStateFlow()

    private val _diagnosis = MutableStateFlow<RootCauseDiagnosis?>(null)
    val diagnosis: StateFlow<RootCauseDiagnosis?> = _diagnosis.asStateFlow()

    private val _gatewayReport = MutableStateFlow<GatewayIsolationReport?>(null)
    val gatewayReport: StateFlow<GatewayIsolationReport?> = _gatewayReport.asStateFlow()

    private val _bufferbloatReport = MutableStateFlow<BufferbloatReport?>(null)
    val bufferbloatReport: StateFlow<BufferbloatReport?> = _bufferbloatReport.asStateFlow()

    private val _dnsResults = MutableStateFlow<List<PrivateDnsResult>>(emptyList())
    val dnsResults: StateFlow<List<PrivateDnsResult>> = _dnsResults.asStateFlow()

    private val _privateDnsStatus = MutableStateFlow(PrivateDnsStatus())
    val privateDnsStatus: StateFlow<PrivateDnsStatus> = _privateDnsStatus.asStateFlow()

    private val _wifiDetails = MutableStateFlow<WifiLinkDetails?>(null)
    val wifiDetails: StateFlow<WifiLinkDetails?> = _wifiDetails.asStateFlow()

    val comparisonVerdict: StateFlow<ComparisonVerdict> = compareRepository.verdict

    private val _fullDiagnosticResult = MutableStateFlow<FullDiagnosticResult?>(null)
    val fullDiagnosticResult: StateFlow<FullDiagnosticResult?> = _fullDiagnosticResult.asStateFlow()

    private val _scanStepMessage = MutableStateFlow("")
    val scanStepMessage: StateFlow<String> = _scanStepMessage.asStateFlow()

    private val _profiles = MutableStateFlow<List<WireGuardProfile>>(emptyList())
    val profiles: StateFlow<List<WireGuardProfile>> = _profiles.asStateFlow()

    private val _activeProfileId = MutableStateFlow(profileStore.getActiveProfileId())
    val activeProfileId: StateFlow<String?> = _activeProfileId.asStateFlow()

    private val _selectedMtu = MutableStateFlow(profileStore.getSelectedMtu())
    val selectedMtu: StateFlow<Int> = _selectedMtu.asStateFlow()

    private val _splitPackages = MutableStateFlow(profileStore.getSplitTunnelPackages())
    val splitPackages: StateFlow<Set<String>> = _splitPackages.asStateFlow()

    private val _ramWhitelist = MutableStateFlow(profileStore.getRamWhitelist())
    val ramWhitelist: StateFlow<Set<String>> = _ramWhitelist.asStateFlow()

    private val _keystoreResetNotice = MutableStateFlow(profileStore.hasKeystoreResetNotice())
    val keystoreResetNotice: StateFlow<Boolean> = _keystoreResetNotice.asStateFlow()

    private val _hudConfig = MutableStateFlow(profileStore.getHudConfig())
    val hudConfig: StateFlow<HudConfig> = _hudConfig.asStateFlow()

    private val _vpnState = MutableStateFlow(
        VpnTunnelState(
            isRunning = false,
            activeMtu = profileStore.getSelectedMtu(),
            allowedPackages = profileStore.getSplitTunnelPackages()
        )
    )
    val vpnState: StateFlow<VpnTunnelState> = _vpnState.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val sampleHistory = ArrayDeque<NetSample>(MAX_SPARKLINE_SAMPLES)
    private val storeMutex = Mutex()
    private var samplingJob: Job? = null
    private var activeConsumers = 0

    init {
        scope.launch {
            _profiles.value = profileStore.loadProfiles()
            _activeProfileId.value = profileStore.getActiveProfileId()
            _keystoreResetNotice.value = profileStore.hasKeystoreResetNotice()
            _installedApps.value = queryInstalledApps()
            matchLogRepository.loadIfNeeded()
            compareRepository.loadIfNeeded()
            _privateDnsStatus.value = fullDiagnosticEngine.detectPrivateDnsStatus()
            _wifiDetails.value = wifiInspector.inspect()
            _diagnosis.value = matchLogRepository.analyze()
            runPreMatchAudit()
        }
        scope.launch {
            netEngine.ethernetAlert.collect { alert ->
                _telemetry.update { it.copy(ethernetAlert = alert) }
            }
        }
        scope.launch {
            netEngine.transport.collect { tr ->
                _telemetry.update { it.copy(transport = tr) }
            }
        }
        scope.launch {
            displayHelper.state.collect { ds ->
                _telemetry.update {
                    it.copy(
                        activeHz = ds.activeHz,
                        maxHz = ds.maxHz,
                        measuredFps = ds.measuredFps
                    )
                }
            }
        }
        scope.launch {
            WireGuardTunnelController.state.collect { wg ->
                _vpnState.update { current ->
                    // Do not overwrite an active LocalSplitDnsVpnBackend session when WireGuard is idle
                    if (!wg.isUp && !wg.isConnecting && wg.errorMessageAr == null &&
                        GameVpnService.isRunning.value
                    ) {
                        current
                    } else {
                        current.copy(
                            isRunning = wg.isUp,
                            isConnecting = wg.isConnecting,
                            activeProfileName = wg.activeCountryLabel ?: current.activeProfileName,
                            activeMtu = wg.activeMtu ?: _selectedMtu.value,
                            allowedPackages = if (wg.isolatedPackages.isNotEmpty()) wg.isolatedPackages.toSet() else _splitPackages.value,
                            backendName = if (wg.isUp || wg.isConnecting || activeProfile() != null) {
                                WireGuardTunnelController.BACKEND_NAME
                            } else {
                                current.backendName
                            },
                            connectedSinceMs = when {
                                wg.isUp && current.connectedSinceMs == 0L -> System.currentTimeMillis()
                                !wg.isUp -> 0L
                                else -> current.connectedSinceMs
                            },
                            rxBytes = wg.rxBytes,
                            txBytes = wg.txBytes,
                            statusMessage = wg.statusMessageAr,
                            errorMessage = wg.errorMessageAr
                        )
                    }
                }
            }
        }
    }

    @Synchronized
    fun retainTelemetryLoop() {
        activeConsumers++
        if (samplingJob == null || samplingJob?.isActive != true) {
            netEngine.startMonitoring()
            samplingJob = scope.launch {
                while (isActive) {
                    collectOneSample()
                    delay(SAMPLE_INTERVAL_MS)
                }
            }
        }
    }

    @Synchronized
    fun releaseTelemetryLoop() {
        activeConsumers = (activeConsumers - 1).coerceAtLeast(0)
        if (activeConsumers == 0) {
            samplingJob?.cancel()
            samplingJob = null
            netEngine.stopMonitoring()
        }
    }

    private suspend fun collectOneSample() {
        val sample = netEngine.sampleOnce()
        val (freeMb, totalMb) = memoryOptimizer.readMemorySnapshot()
        val battery = preMatchGuard.readBatterySnapshot()
        val thermal = preMatchGuard.readThermalLevel(battery.tempC)
        val displayState = displayHelper.state.value

        if (sampleHistory.size >= MAX_SPARKLINE_SAMPLES) {
            sampleHistory.removeFirst()
        }
        sampleHistory.addLast(sample)

        val score = HitRegCalculator.calculateScore(
            pingMs = sample.pingMs,
            jitterMs = sample.jitterMs,
            p95Ms = sample.p95Ms,
            lossPercent = sample.lossPercent,
            ethernetDropped = _telemetry.value.ethernetAlert.isCurrentlyDropped,
            thermalLevel = thermal
        )

        _telemetry.update {
            it.copy(
                latestSample = sample,
                history = sampleHistory.toList(),
                hitRegScore = score,
                transport = sample.transport,
                interfaceMtu = netEngine.interfaceMtu.value,
                ramFreeMb = freeMb,
                ramTotalMb = totalMb,
                batteryTempC = battery.tempC,
                isCharging = battery.isCharging,
                thermalLevel = thermal,
                activeHz = displayState.activeHz,
                maxHz = displayState.maxHz
            )
        }

        // Persist into 4-hour JSONL ring buffer
        matchLogRepository.append(
            MatchLogEntry(
                timestampMs = sample.timestampMs,
                pingMs = sample.pingMs,
                jitterMs = sample.jitterMs,
                p95Ms = sample.p95Ms,
                lossPercent = sample.lossPercent,
                transport = sample.transport,
                ramFreeMb = freeMb,
                batteryTempC = battery.tempC,
                thermalLevel = thermal,
                activeHz = displayState.activeHz,
                ethernetDrop = sample.ethernetDropEvent
            )
        )
        _diagnosis.value = matchLogRepository.analyze()
    }

    fun setLanguage(language: AppLanguage) {
        _language.value = language
        profileStore.setLanguage(language)
        runPreMatchAudit()
    }

    fun toggleLanguage() {
        setLanguage(if (_language.value == AppLanguage.AR) AppLanguage.EN else AppLanguage.AR)
    }

    fun runPreMatchAudit() {
        val strings = stringsFor(_language.value)
        scope.launch {
            _audit.value = preMatchGuard.runAudit(strings)
        }
    }

    fun recheckEthernetAndAudit() {
        val strings = stringsFor(_language.value)
        scope.launch {
            netEngine.refreshNetworkState()
            _audit.value = preMatchGuard.runAudit(strings)
        }
    }

    fun dismissEthernetBanner() {
        netEngine.dismissEthernetBanner()
    }

    suspend fun boostMemory(): MemoryReport {
        val candidates = _installedApps.value.map { it.packageName }
        val report = memoryOptimizer.optimizeMemory(
            whitelistedPackages = _ramWhitelist.value,
            candidatePackages = candidates
        )
        _memoryReport.value = report
        _telemetry.update { it.copy(ramFreeMb = report.freeAfterMb, ramTotalMb = report.totalMb) }
        runPreMatchAudit()
        return report
    }

    suspend fun runRegionRadar(): List<RegionProbeResult> {
        val results = diagnostics.probeAllRegions()
        _regionResults.value = results
        return results
    }

    suspend fun runDeepProbe(
        host: String = "1.1.1.1",
        labelAr: String = "الشرق الأوسط · Anycast"
    ): AdvancedProbeReport {
        val report = netEngine.runDeepProbe(host = host, labelAr = labelAr)
        _deepProbeReport.value = report
        return report
    }

    suspend fun runMtuDiscovery(): MtuDiscoveryResult {
        val result = netEngine.discoverOptimalMtu()
        _mtuResult.value = result
        return result
    }

    suspend fun clearMatchLog() {
        matchLogRepository.clear()
        _diagnosis.value = matchLogRepository.analyze()
    }

    fun refreshPrivateDnsAndWifi() {
        _privateDnsStatus.value = fullDiagnosticEngine.detectPrivateDnsStatus()
        _wifiDetails.value = wifiInspector.inspect()
    }

    suspend fun runGatewayIsolation(): GatewayIsolationReport {
        val report = fullDiagnosticEngine.probeGatewayVsInternet()
        _gatewayReport.value = report
        _wifiDetails.value = wifiInspector.inspect()
        return report
    }

    suspend fun runBufferbloatTest(): BufferbloatReport {
        val report = fullDiagnosticEngine.runBoundedBufferbloatTest()
        _bufferbloatReport.value = report
        return report
    }

    suspend fun runPrivateDnsBenchmark(): List<PrivateDnsResult> {
        _privateDnsStatus.value = fullDiagnosticEngine.detectPrivateDnsStatus()
        val list = fullDiagnosticEngine.benchmarkPrivateDns()
        _dnsResults.value = list
        return list
    }

    suspend fun recordCompareSnapshot(slot: CompareSlot, customLabel: String? = null): ComparisonVerdict {
        val isAr = _language.value.isRtl
        val wifi = wifiInspector.inspect()
        _wifiDetails.value = wifi
        val transport = netEngine.detectCurrentTransport()
        val gw = fullDiagnosticEngine.probeGatewayVsInternet(samples = 6)
        _gatewayReport.value = gw
        val deep = netEngine.runDeepProbe(samples = 12)
        _deepProbeReport.value = deep
        val bb = _bufferbloatReport.value
        val defaultLabel = when (slot) {
            CompareSlot.ETHERNET -> if (isAr) "كيبل الإيثرنت" else "Wired Ethernet"
            CompareSlot.WIFI7_HOTSPOT -> if (isAr) "Wi-Fi 7 (من الكمبيوتر)" else "Wi-Fi 7 (PC Hotspot)"
        }
        val snapshot = ConnectionSnapshot(
            slot = slot,
            label = customLabel?.trim()?.takeIf { it.isNotEmpty() } ?: defaultLabel,
            timestampMs = System.currentTimeMillis(),
            transport = transport,
            minPingMs = deep.minPingMs,
            avgPingMs = deep.avgPingMs,
            p95PingMs = deep.p95PingMs,
            maxPingMs = deep.maxPingMs,
            jitterMs = deep.jitterMs,
            lossPct = deep.packetLossPct,
            spikeCount = deep.spikeCount,
            gatewayAvgMs = gw.gatewayAvgMs,
            bufferbloatGrade = bb?.grade ?: BufferbloatGrade.UNMEASURED,
            bufferbloatDeltaMs = bb?.deltaMs,
            hitRegScore = deep.hitRegScore,
            wifiDetails = wifi,
            interfaceMtu = netEngine.interfaceMtu.value
        )
        return compareRepository.saveSnapshot(snapshot)
    }

    suspend fun updateWifiCompareLabel(label: String) {
        compareRepository.updateWifiLabel(label)
    }

    suspend fun clearComparison(): ComparisonVerdict = compareRepository.clearAll()

    fun openFixSettings(target: FixActionTarget) {
        autoFixExecutor.openSettings(target)
    }

    suspend fun runFullScanAndAutoFix(window: Window?): FullDiagnosticResult {
        val isAr = _language.value.isRtl
        val candidates = _installedApps.value.map { it.packageName }

        _scanStepMessage.value = if (isAr) "1/5 تنفيذ الإصلاحات التلقائية الآمنة..." else "1/5 Applying safe auto-fixes..."
        val autoFix = autoFixExecutor.applyAllowedFixes(
            whitelistedPackages = _ramWhitelist.value,
            candidatePackages = candidates,
            window = window
        )

        _scanStepMessage.value = if (isAr) "2/5 عزل البوابة/الراوتر عن الإنترنت..." else "2/5 Isolating gateway vs internet..."
        val gwReport = fullDiagnosticEngine.probeGatewayVsInternet(samples = 8)
        _gatewayReport.value = gwReport

        _scanStepMessage.value = if (isAr) "3/5 الفحص العميق للبنق والجتر والفقد..." else "3/5 Running deep latency probe..."
        val deepReport = netEngine.runDeepProbe(samples = 20)
        _deepProbeReport.value = deepReport

        _scanStepMessage.value = if (isAr) "4/5 فحص Private DNS و MTU ورادار السيرفرات..." else "4/5 Benchmarking Private DNS, MTU & regions..."
        val dnsStatus = fullDiagnosticEngine.detectPrivateDnsStatus()
        _privateDnsStatus.value = dnsStatus
        val dnsBench = fullDiagnosticEngine.benchmarkPrivateDns()
        _dnsResults.value = dnsBench
        val mtuRes = netEngine.discoverOptimalMtu()
        _mtuResult.value = mtuRes
        _regionResults.value = diagnostics.probeAllRegions()

        _scanStepMessage.value = if (isAr) "5/5 إعداد التقرير التشخيصي..." else "5/5 Building diagnostic report..."
        val wifi = wifiInspector.inspect()
        _wifiDetails.value = wifi
        val (freeMb, totalMb) = memoryOptimizer.readMemorySnapshot()
        val battery = preMatchGuard.readBatterySnapshot()
        val thermal = preMatchGuard.readThermalLevel(battery.tempC)
        val display = displayHelper.state.value
        val transport = netEngine.detectCurrentTransport()
        val ethDrops = _telemetry.value.ethernetAlert.totalDropsThisSession
        val vpnRunning = _vpnState.value.isRunning
        val bb = _bufferbloatReport.value
        val cmp = compareRepository.verdict.value

        _telemetry.update {
            it.copy(
                ramFreeMb = freeMb,
                ramTotalMb = totalMb,
                batteryTempC = battery.tempC,
                isCharging = battery.isCharging,
                thermalLevel = thermal,
                transport = transport,
                interfaceMtu = netEngine.interfaceMtu.value
            )
        }
        runPreMatchAudit()

        val fixes = DiagnosticMath.buildRecommendedFixes(
            transport = transport,
            gatewayReport = gwReport,
            bufferbloat = bb,
            privateDnsStatus = dnsStatus,
            vpnRunning = vpnRunning,
            batteryTempC = battery.tempC,
            isCharging = battery.isCharging,
            thermalLevel = thermal,
            ramFreeMb = freeMb,
            ethernetDrops = ethDrops,
            dndGranted = preMatchGuard.hasDndAccess(),
            overlayGranted = preMatchGuard.hasOverlayPermission(),
            activeHz = display.activeHz,
            maxHz = display.maxHz,
            wifiDetails = wifi
        )
        val overallGrade = DiagnosticMath.computeOverallGrade(
            hitRegScore = deepReport.hitRegScore,
            lossPct = deepReport.packetLossPct,
            bufferbloat = bb?.grade ?: BufferbloatGrade.UNMEASURED,
            thermalLevel = thermal,
            ethernetDrops = ethDrops
        )
        val now = System.currentTimeMillis()
        val reportInput = ReportInput(
            timestampMs = now,
            overallGrade = overallGrade,
            hitRegScore = deepReport.hitRegScore,
            transport = transport,
            interfaceMtu = netEngine.interfaceMtu.value,
            activeHz = display.activeHz,
            maxHz = display.maxHz,
            measuredFps = display.measuredFps,
            ramFreeMb = freeMb,
            ramTotalMb = totalMb,
            batteryTempC = battery.tempC,
            isCharging = battery.isCharging,
            thermalLevel = thermal,
            ethernetDrops = ethDrops,
            gatewayReport = gwReport,
            deepMinPingMs = deepReport.minPingMs,
            deepAvgPingMs = deepReport.avgPingMs,
            deepP95PingMs = deepReport.p95PingMs,
            deepMaxPingMs = deepReport.maxPingMs,
            deepJitterMs = deepReport.jitterMs,
            deepSpikeCount = deepReport.spikeCount,
            deepLossPct = deepReport.packetLossPct,
            bufferbloat = bb,
            dnsResults = dnsBench,
            privateDnsStatus = dnsStatus,
            optimalMtu = mtuRes.optimalMtu,
            wifiDetails = wifi,
            vpnRunning = vpnRunning,
            autoFix = autoFix,
            recommendedFixes = fixes,
            comparison = cmp
        )
        val reportAr = ArabicDiagnosticReportBuilder.buildArabicReport(reportInput)
        val reportEn = ArabicDiagnosticReportBuilder.buildEnglishReport(reportInput)
        val full = FullDiagnosticResult(
            timestampMs = now,
            overallGrade = overallGrade,
            hitRegScore = deepReport.hitRegScore,
            transport = transport,
            interfaceMtu = netEngine.interfaceMtu.value,
            activeHz = display.activeHz,
            maxHz = display.maxHz,
            measuredFps = display.measuredFps,
            ramFreeMb = freeMb,
            ramTotalMb = totalMb,
            batteryTempC = battery.tempC,
            isCharging = battery.isCharging,
            thermalLevel = thermal,
            ethernetDrops = ethDrops,
            gatewayReport = gwReport,
            deepMinPingMs = deepReport.minPingMs,
            deepAvgPingMs = deepReport.avgPingMs,
            deepP95PingMs = deepReport.p95PingMs,
            deepMaxPingMs = deepReport.maxPingMs,
            deepJitterMs = deepReport.jitterMs,
            deepSpikeCount = deepReport.spikeCount,
            deepLossPct = deepReport.packetLossPct,
            bufferbloat = bb,
            dnsResults = dnsBench,
            privateDnsStatus = dnsStatus,
            mtuResult = mtuRes,
            wifiDetails = wifi,
            vpnRunning = vpnRunning,
            autoFix = autoFix,
            recommendedFixes = fixes,
            comparison = cmp,
            reportTextAr = reportAr,
            reportTextEn = reportEn
        )
        _fullDiagnosticResult.value = full
        _scanStepMessage.value = ""
        return full
    }

    fun addOrUpdateProfile(profile: WireGuardProfile) {
        val updated = (_profiles.value.filterNot { it.id == profile.id } + profile)
            .sortedByDescending { it.updatedAtMs }
        _profiles.value = updated
        dismissKeystoreResetNotice()
        persistProfilesAsync(updated)
        if (_activeProfileId.value == null) {
            selectActiveProfile(profile.id)
        }
    }

    fun dismissKeystoreResetNotice() {
        _keystoreResetNotice.value = false
        profileStore.clearKeystoreResetNotice()
    }

    fun deleteProfile(profileId: String) {
        val updated = _profiles.value.filterNot { it.id == profileId }
        _profiles.value = updated
        persistProfilesAsync(updated)
        if (_activeProfileId.value == profileId) {
            val next = updated.firstOrNull()?.id
            _activeProfileId.value = next
            profileStore.setActiveProfileId(next)
        }
    }

    private fun persistProfilesAsync(profiles: List<WireGuardProfile>) {
        scope.launch {
            storeMutex.withLock {
                profileStore.saveProfiles(profiles)
                if (profileStore.hasKeystoreResetNotice()) {
                    _keystoreResetNotice.value = true
                    _profiles.value = emptyList()
                    _activeProfileId.value = null
                }
            }
        }
    }

    fun selectActiveProfile(profileId: String) {
        _activeProfileId.value = profileId
        profileStore.setActiveProfileId(profileId)
        val profile = _profiles.value.find { it.id == profileId }
        if (profile != null) {
            setSelectedMtu(profile.mtu)
            if (profile.isolatedPackages.isNotEmpty()) {
                val restored = profile.isolatedPackages.toSet()
                _splitPackages.value = restored
                profileStore.setSplitTunnelPackages(restored)
                _vpnState.update { it.copy(allowedPackages = restored) }
            }
        }
    }

    fun activeProfile(): WireGuardProfile? =
        _profiles.value.find { it.id == _activeProfileId.value }

    fun setSelectedMtu(mtu: Int) {
        val clamped = mtu.coerceIn(1280, 1500)
        _selectedMtu.value = clamped
        profileStore.setSelectedMtu(clamped)
        _vpnState.update { it.copy(activeMtu = clamped) }
    }

    fun toggleSplitPackage(pkg: String) {
        val current = _splitPackages.value.toMutableSet()
        if (!current.add(pkg)) current.remove(pkg)
        _splitPackages.value = current
        profileStore.setSplitTunnelPackages(current)
        _vpnState.update { it.copy(allowedPackages = current) }
    }

    fun toggleRamWhitelist(pkg: String) {
        val current = _ramWhitelist.value.toMutableSet()
        if (!current.add(pkg)) current.remove(pkg)
        _ramWhitelist.value = current
        profileStore.setRamWhitelist(current)
    }

    fun updateHudConfig(transform: (HudConfig) -> HudConfig) {
        val updated = transform(_hudConfig.value)
        _hudConfig.value = updated
        profileStore.saveHudConfig(updated)
    }

    fun cycleHudMode() {
        updateHudConfig {
            it.copy(mode = if (it.mode == HudMode.MINIMAL) HudMode.FULL else HudMode.MINIMAL)
        }
    }

    fun setHudRunning(running: Boolean) {
        _hudConfig.update { it.copy(isRunning = running) }
    }

    fun updateVpnState(transform: (VpnTunnelState) -> VpnTunnelState) {
        _vpnState.update(transform)
    }

    fun setVpnIsolatedOnly(isolatedOnly: Boolean) {
        _vpnState.update { it.copy(isolatedOnly = isolatedOnly) }
    }

    suspend fun connectVpn(context: Context) {
        val profile = activeProfile()
        if (profile != null) {
            val targetPackages = _splitPackages.value.toList()
                .ifEmpty { WireGuardTunnelController.defaultPubgPackages }
            WireGuardControllerService.start(
                context = context,
                rawConf = profile.rawConfig,
                countryLabel = "${profile.name} (${profile.countryCode})",
                mtu = _selectedMtu.value,
                isolatedOnly = _vpnState.value.isolatedOnly,
                targetPackages = targetPackages
            )
        } else {
            GameVpnService.start(context)
        }
    }

    suspend fun disconnectVpn(context: Context) {
        if (WireGuardTunnelController.state.value.isUp || WireGuardTunnelController.state.value.isConnecting) {
            WireGuardControllerService.stop(context)
        }
        if (GameVpnService.isRunning.value) {
            GameVpnService.stop(context)
        }
    }

    private fun queryInstalledApps(): List<InstalledAppInfo> {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val discovered = resolveInfos
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == appContext.packageName) return@mapNotNull null
                val label = info.loadLabel(pm).toString().ifBlank { pkg }
                val likelyGame = KNOWN_GAME_PACKAGES.contains(pkg) ||
                    pkg.contains("game", ignoreCase = true) ||
                    pkg.contains("pubg", ignoreCase = true) ||
                    pkg.contains("shooter", ignoreCase = true)
                InstalledAppInfo(pkg, label, likelyGame)
            }
            .distinctBy { it.packageName }

        // Ensure canonical competitive games are always selectable even in emulator/dev previews
        val merged = discovered.associateBy { it.packageName }.toMutableMap()
        FALLBACK_GAMES.forEach { fallback ->
            merged.putIfAbsent(fallback.packageName, fallback)
        }

        return merged.values.sortedWith(
            compareByDescending<InstalledAppInfo> { it.isLikelyGame }
                .thenBy { it.label.lowercase() }
        )
    }

    companion object {
        private const val SAMPLE_INTERVAL_MS = 2000L
        private const val MAX_SPARKLINE_SAMPLES = 45

        val KNOWN_GAME_PACKAGES = setOf(
            "com.tencent.ig",
            "com.pubg.krmobile",
            "com.vng.pubgmobile",
            "com.rekoo.pubgm",
            "com.pubg.imobile",
            "com.activision.callofduty.shooter",
            "com.dts.freefireth",
            "com.dts.freefiremax",
            "com.miHoYo.GenshinImpact",
            "com.mobile.legends",
            "com.riotgames.league.wildrift",
            "com.supercell.brawlstars"
        )

        private val FALLBACK_GAMES = listOf(
            InstalledAppInfo("com.tencent.ig", "PUBG Mobile (Global)", true),
            InstalledAppInfo("com.pubg.krmobile", "PUBG Mobile (KR)", true),
            InstalledAppInfo("com.vng.pubgmobile", "PUBG Mobile (VNG)", true),
            InstalledAppInfo("com.pubg.imobile", "BGMI", true),
            InstalledAppInfo("com.activision.callofduty.shooter", "Call of Duty: Mobile", true),
            InstalledAppInfo("com.dts.freefiremax", "Free Fire MAX", true),
            InstalledAppInfo("com.riotgames.league.wildrift", "Wild Rift", true),
            InstalledAppInfo("com.discord", "Discord", false)
        )
    }
}
