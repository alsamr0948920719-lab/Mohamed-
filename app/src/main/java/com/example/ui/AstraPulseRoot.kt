package com.example.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.i18n.AppStrings
import com.example.core.i18n.stringsFor
import com.example.core.model.CompareSlot
import com.example.core.model.DisplayRefreshState
import com.example.core.model.FixActionTarget
import com.example.core.model.PreMatchAction
import com.example.core.model.WireGuardProfile
import com.example.hud.FloatingHudService
import com.example.service.GameVpnService
import com.example.service.WireGuardControllerService
import com.example.service.WireGuardTunnelController
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.HudAndPerfScreen
import com.example.ui.screens.IsolatedVpnScreen
import com.example.ui.screens.NetRadarScreen
import com.example.ui.theme.AstraPulseTheme
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianOutlineSubtle
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.PulseHealthy
import com.example.ui.theme.PulseHealthyContainer
import com.example.ui.theme.PulseWarning
import com.example.ui.theme.TelemetryMonoFamily
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.flow.StateFlow

private data class NavTabItem(
    val tab: AstraTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun AstraPulseRoot(
    viewModel: AstraPulseViewModel,
    activity: Activity
) {
    val context = LocalContext.current
    val language by viewModel.language.collectAsStateWithLifecycle()
    val strings = remember(language) { stringsFor(language) }
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()

    // Track visited tabs so each tab stays alive once opened (zero recreation / preserved scroll)
    var mountedTabs by remember { mutableStateOf(setOf(selectedTab)) }
    LaunchedEffect(selectedTab) {
        if (selectedTab !in mountedTabs) {
            mountedTabs = mountedTabs + selectedTab
        }
    }

    var hasOverlayPerm by remember { mutableStateOf(viewModel.hasOverlayPermission()) }
    var pendingWgProfile by remember { mutableStateOf<WireGuardProfile?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.reRunAudit()
    }

    val overlaySettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        hasOverlayPerm = viewModel.hasOverlayPermission()
        viewModel.reRunAudit()
    }

    val genericSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.reRunAudit()
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Lifecycle-scoped monitoring: Choreographer & telemetry pause on ON_STOP to save CPU/battery
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onStartMonitoring(activity.window)
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.lockMaxRefreshRate(activity.window)
                    hasOverlayPerm = viewModel.hasOverlayPermission()
                    viewModel.reRunAudit()
                }
                Lifecycle.Event.ON_STOP -> viewModel.onStopMonitoring()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onStopMonitoring()
        }
    }

    fun launchWireGuardService(
        profile: WireGuardProfile,
        isolatedOnly: Boolean,
        mtu: Int,
        targetPackagesOverride: List<String>? = null
    ) {
        val targetPackages = (targetPackagesOverride ?: viewModel.splitPackages.value.toList()).ifEmpty {
            profile.isolatedPackages.ifEmpty { WireGuardTunnelController.defaultPubgPackages }
        }
        val intent = Intent(context, WireGuardControllerService::class.java).apply {
            action = WireGuardControllerService.ACTION_CONNECT
            putExtra(WireGuardControllerService.EXTRA_RAW_CONF, profile.rawConfig)
            putExtra(WireGuardControllerService.EXTRA_COUNTRY_LABEL, "${profile.name} (${profile.countryCode})")
            putExtra(WireGuardControllerService.EXTRA_MTU, mtu)
            putExtra(WireGuardControllerService.EXTRA_ISOLATED_ONLY, isolatedOnly)
            putStringArrayListExtra(
                WireGuardControllerService.EXTRA_TARGET_PACKAGES,
                ArrayList(targetPackages)
            )
        }
        ContextCompat.startForegroundService(context, intent)
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val pending = pendingWgProfile
        pendingWgProfile = null
        if (result.resultCode == Activity.RESULT_OK) {
            if (pending != null) {
                launchWireGuardService(
                    profile = pending,
                    isolatedOnly = viewModel.vpnState.value.isolatedOnly,
                    mtu = viewModel.selectedMtu.value
                )
            } else {
                viewModel.connectVpn()
            }
        }
    }

    val onToggleWireGuard: (Boolean) -> Unit = remember(viewModel, context) {
        { enable ->
            if (enable) {
                val activeId = viewModel.activeProfileId.value
                val activeProfile = viewModel.profiles.value.find { it.id == activeId }
                val prepIntent = VpnService.prepare(context)
                if (activeProfile != null) {
                    if (prepIntent != null) {
                        pendingWgProfile = activeProfile
                        vpnPermissionLauncher.launch(prepIntent)
                    } else {
                        launchWireGuardService(
                            profile = activeProfile,
                            isolatedOnly = viewModel.vpnState.value.isolatedOnly,
                            mtu = viewModel.selectedMtu.value
                        )
                    }
                } else {
                    if (prepIntent != null) {
                        pendingWgProfile = null
                        vpnPermissionLauncher.launch(prepIntent)
                    } else {
                        viewModel.connectVpn()
                    }
                }
            } else {
                pendingWgProfile = null
                val wg = WireGuardTunnelController.state.value
                if (wg.isUp || wg.isConnecting) {
                    val stopIntent = Intent(context, WireGuardControllerService::class.java).apply {
                        action = WireGuardControllerService.ACTION_DISCONNECT
                    }
                    runCatching { context.startService(stopIntent) }
                }
                if (GameVpnService.isRunning.value) {
                    GameVpnService.stop(context)
                }
            }
        }
    }

    val connectProfile: (WireGuardProfile) -> Unit = remember(viewModel, context) {
        { profile ->
            viewModel.selectProfile(profile.id)
            val prepIntent = VpnService.prepare(context)
            if (prepIntent != null) {
                pendingWgProfile = profile
                vpnPermissionLauncher.launch(prepIntent)
            } else {
                launchWireGuardService(
                    profile = profile,
                    isolatedOnly = viewModel.vpnState.value.isolatedOnly,
                    mtu = profile.mtu,
                    targetPackagesOverride = profile.isolatedPackages.takeIf { it.isNotEmpty() }
                )
            }
        }
    }

    val toggleVpn = remember(viewModel) {
        {
            val vpn = viewModel.vpnState.value
            val wg = WireGuardTunnelController.state.value
            onToggleWireGuard(!(vpn.isRunning || vpn.isConnecting || wg.isUp || wg.isConnecting))
        }
    }

    val openOverlaySettings: () -> Unit = remember(context) {
        {
            val packageIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            runCatching { overlaySettingsLauncher.launch(packageIntent) }
                .onFailure {
                    runCatching { overlaySettingsLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) }
                }
        }
    }

    val handlePreMatchAction: (PreMatchAction) -> Unit = remember(viewModel, openOverlaySettings) {
        { action ->
            when (action) {
                PreMatchAction.OPEN_WIFI_SETTINGS -> runCatching {
                    genericSettingsLauncher.launch(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                }
                PreMatchAction.OPEN_DND_SETTINGS -> runCatching {
                    genericSettingsLauncher.launch(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                }.onFailure {
                    runCatching { genericSettingsLauncher.launch(Intent(Settings.ACTION_SETTINGS)) }
                }
                PreMatchAction.OPEN_OVERLAY_SETTINGS -> openOverlaySettings()
                PreMatchAction.BOOST_RAM -> viewModel.boostMemory()
            }
        }
    }

    val navItems = remember(strings) {
        listOf(
            NavTabItem(AstraTab.DASHBOARD, strings.tabDashboard, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
            NavTabItem(AstraTab.RADAR, strings.tabRadar, Icons.Rounded.Radar, Icons.Outlined.Radar),
            NavTabItem(AstraTab.VPN, strings.tabVpn, Icons.Rounded.Shield, Icons.Outlined.Shield),
            NavTabItem(AstraTab.HUD, strings.tabHud, Icons.Rounded.Tune, Icons.Outlined.Tune)
        )
    }

    val onLockMaxHz = remember(viewModel, activity) { { viewModel.lockMaxRefreshRate(activity.window) } }
    val onToggleHud = remember(viewModel, context, openOverlaySettings) {
        {
            if (viewModel.hudConfig.value.isRunning) {
                FloatingHudService.stop(context)
            } else if (viewModel.hasOverlayPermission()) {
                FloatingHudService.start(context)
            } else {
                openOverlaySettings()
            }
        }
    }

    AstraPulseTheme(isArabic = language.isRtl) {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground)
            ) {
                val useRail = maxWidth >= 720.dp

                // Keep-alive tab stack with fast 130ms GPU-layer fade (zero recomposition/scroll loss)
                val tabContent: @Composable (Modifier) -> Unit = { contentModifier ->
                    Box(modifier = contentModifier) {
                        AstraTab.entries.forEach { tab ->
                            if (tab in mountedTabs) {
                                key(tab) {
                                    val isSelected = selectedTab == tab
                                    val alphaState = animateFloatAsState(
                                        targetValue = if (isSelected) 1f else 0f,
                                        animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing),
                                        label = "tab_alpha_${tab.name}"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .zIndex(if (isSelected) 1f else 0f)
                                            .graphicsLayer { alpha = alphaState.value }
                                            .drawWithContent {
                                                // Skip all GPU draw calls when a keep-alive tab finishes fading out
                                                if (alphaState.value > 0.001f) {
                                                    drawContent()
                                                }
                                            }
                                            .then(
                                                if (isSelected) Modifier
                                                else Modifier.pointerInput(Unit) { /* swallow hidden touches */ }
                                            ),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        val bounded = Modifier
                                            .fillMaxSize()
                                            .widthIn(max = 860.dp)
                                        when (tab) {
                                            AstraTab.DASHBOARD -> DashboardTabHost(
                                                viewModel = viewModel,
                                                activity = activity,
                                                strings = strings,
                                                isActiveTab = isSelected,
                                                onPreMatchAction = handlePreMatchAction,
                                                modifier = bounded
                                            )
                                            AstraTab.RADAR -> RadarTabHost(
                                                viewModel = viewModel,
                                                strings = strings,
                                                isActiveTab = isSelected,
                                                modifier = bounded
                                            )
                                            AstraTab.VPN -> VpnTabHost(
                                                viewModel = viewModel,
                                                strings = strings,
                                                isActiveTab = isSelected,
                                                onToggleVpn = toggleVpn,
                                                onConnectProfile = connectProfile,
                                                modifier = bounded
                                            )
                                            AstraTab.HUD -> HudTabHost(
                                                viewModel = viewModel,
                                                hasOverlayPermission = hasOverlayPerm,
                                                strings = strings,
                                                isActiveTab = isSelected,
                                                onToggleHud = onToggleHud,
                                                onGrantOverlay = openOverlaySettings,
                                                onLockMaxHz = onLockMaxHz,
                                                modifier = bounded
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (useRail) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        NavigationRail(
                            containerColor = ObsidianSurface,
                            modifier = Modifier.fillMaxHeight(),
                            header = {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_astrapulse_fg_1798380788778),
                                    contentDescription = strings.appTitle,
                                    modifier = Modifier
                                        .padding(top = 8.dp, bottom = 12.dp)
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            }
                        ) {
                            navItems.forEach { item ->
                                key(item.tab) {
                                    val active = selectedTab == item.tab
                                    NavigationRailItem(
                                        selected = active,
                                        onClick = { viewModel.selectTab(item.tab) },
                                        icon = {
                                            Icon(
                                                imageVector = if (active) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = item.label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = PulseHealthy,
                                            selectedTextColor = PulseHealthy,
                                            indicatorColor = PulseHealthyContainer,
                                            unselectedIconColor = TextSecondary,
                                            unselectedTextColor = TextSecondary
                                        ),
                                        modifier = Modifier.testTag("nav_rail_${item.tab.name.lowercase()}")
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            AstraTopBar(
                                appTitle = strings.appTitle,
                                subtitle = strings.zeroBanBadge,
                                displayStateFlow = viewModel.displayState,
                                languageCode = language.code,
                                onToggleLanguage = viewModel::toggleLanguage
                            )
                            tabContent(Modifier.weight(1f).fillMaxWidth())
                        }
                    }
                } else {
                    Scaffold(
                        containerColor = ObsidianBackground,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        topBar = {
                            AstraTopBar(
                                appTitle = strings.appTitle,
                                subtitle = strings.zeroBanBadge,
                                displayStateFlow = viewModel.displayState,
                                languageCode = language.code,
                                onToggleLanguage = viewModel::toggleLanguage
                            )
                        },
                        bottomBar = {
                            NavigationBar(
                                containerColor = ObsidianSurface,
                                tonalElevation = 0.dp
                            ) {
                                navItems.forEach { item ->
                                    key(item.tab) {
                                        val active = selectedTab == item.tab
                                        NavigationBarItem(
                                            selected = active,
                                            onClick = { viewModel.selectTab(item.tab) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (active) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = item.label
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = item.label,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = PulseHealthy,
                                                selectedTextColor = PulseHealthy,
                                                indicatorColor = PulseHealthyContainer,
                                                unselectedIconColor = TextSecondary,
                                                unselectedTextColor = TextSecondary
                                            ),
                                            modifier = Modifier.testTag("nav_bar_${item.tab.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        tabContent(
                            Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Collects a [StateFlow] only while the owning tab is active, retaining the last emitted snapshot
 * while hidden so inactive keep-alive tabs trigger zero idle recompositions or animation ticks.
 */
@Composable
private fun <T> StateFlow<T>.collectWhileActive(isActive: Boolean): State<T> {
    val state = remember(this) { mutableStateOf(value) }
    LaunchedEffect(this, isActive) {
        if (isActive) {
            state.value = value
            collect { state.value = it }
        }
    }
    return state
}

@Composable
private fun DashboardTabHost(
    viewModel: AstraPulseViewModel,
    activity: Activity,
    strings: AppStrings,
    isActiveTab: Boolean,
    onPreMatchAction: (PreMatchAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val telemetry by viewModel.telemetry.collectWhileActive(isActiveTab)
    val audit by viewModel.audit.collectWhileActive(isActiveTab)
    val memoryReport by viewModel.memoryReport.collectWhileActive(isActiveTab)
    val isBoostingRam by viewModel.isBoostingRam.collectWhileActive(isActiveTab)
    val ramWhitelist by viewModel.ramWhitelist.collectWhileActive(isActiveTab)
    val vpnState by viewModel.vpnState.collectWhileActive(isActiveTab)
    val isRunningFullScan by viewModel.isRunningFullScan.collectWhileActive(isActiveTab)
    val scanStepMessage by viewModel.scanStepMessage.collectWhileActive(isActiveTab)
    val fullDiagnosticResult by viewModel.fullDiagnosticResult.collectWhileActive(isActiveTab)
    val comparisonVerdict by viewModel.comparisonVerdict.collectWhileActive(isActiveTab)

    DashboardScreen(
        telemetry = telemetry,
        audit = audit,
        memoryReport = memoryReport,
        isBoostingRam = isBoostingRam,
        whitelistCount = ramWhitelist.size,
        vpnRunning = vpnState.isRunning,
        strings = strings,
        onRecheckEthernet = viewModel::recheckEthernet,
        onDismissEthernet = viewModel::dismissEthernetBanner,
        onReAudit = viewModel::reRunAudit,
        onPreMatchAction = onPreMatchAction,
        onBoostRam = viewModel::boostMemory,
        isActiveTab = isActiveTab,
        isRunningFullScan = isRunningFullScan,
        scanStepMessage = scanStepMessage,
        fullDiagnosticResult = fullDiagnosticResult,
        comparisonVerdict = comparisonVerdict,
        onRunFullScan = { viewModel.runFullScanAndAutoFix(activity.window) },
        onOpenFixSettings = viewModel::openFixSettings,
        modifier = modifier
    )
}

@Composable
private fun RadarTabHost(
    viewModel: AstraPulseViewModel,
    strings: AppStrings,
    isActiveTab: Boolean,
    modifier: Modifier = Modifier
) {
    val regionResults by viewModel.regionResults.collectWhileActive(isActiveTab)
    val isProbingRadar by viewModel.isProbingRadar.collectWhileActive(isActiveTab)
    val deepProbeReport by viewModel.deepProbeReport.collectWhileActive(isActiveTab)
    val isProbingDeep by viewModel.isProbingDeep.collectWhileActive(isActiveTab)
    val mtuResult by viewModel.mtuResult.collectWhileActive(isActiveTab)
    val isProbingMtu by viewModel.isProbingMtu.collectWhileActive(isActiveTab)
    val selectedMtu by viewModel.selectedMtu.collectWhileActive(isActiveTab)
    val diagnosis by viewModel.diagnosis.collectWhileActive(isActiveTab)
    val comparisonVerdict by viewModel.comparisonVerdict.collectWhileActive(isActiveTab)
    val wifiDetails by viewModel.wifiDetails.collectWhileActive(isActiveTab)
    val recordingSlot by viewModel.isRecordingSnapshot.collectWhileActive(isActiveTab)
    val gatewayReport by viewModel.gatewayReport.collectWhileActive(isActiveTab)
    val isProbingGateway by viewModel.isProbingGateway.collectWhileActive(isActiveTab)
    val bufferbloatReport by viewModel.bufferbloatReport.collectWhileActive(isActiveTab)
    val isProbingBufferbloat by viewModel.isProbingBufferbloat.collectWhileActive(isActiveTab)
    val dnsResults by viewModel.dnsResults.collectWhileActive(isActiveTab)
    val privateDnsStatus by viewModel.privateDnsStatus.collectWhileActive(isActiveTab)
    val vpnState by viewModel.vpnState.collectWhileActive(isActiveTab)
    val isProbingDns by viewModel.isProbingDns.collectWhileActive(isActiveTab)

    NetRadarScreen(
        regionResults = regionResults,
        isProbingRadar = isProbingRadar,
        deepProbeReport = deepProbeReport,
        isProbingDeep = isProbingDeep,
        mtuResult = mtuResult,
        isProbingMtu = isProbingMtu,
        selectedMtu = selectedMtu,
        diagnosis = diagnosis,
        strings = strings,
        onRunRadar = viewModel::runRegionRadar,
        onRunDeepProbe = { viewModel.runDeepProbe() },
        onRunMtu = viewModel::runMtuDiscovery,
        onClearLog = viewModel::clearMatchLog,
        isActiveTab = isActiveTab,
        comparisonVerdict = comparisonVerdict,
        wifiDetails = wifiDetails,
        recordingSlot = recordingSlot,
        onRecordEthernet = { viewModel.recordCompareSnapshot(CompareSlot.ETHERNET) },
        onRecordWifi = { label -> viewModel.recordCompareSnapshot(CompareSlot.WIFI7_HOTSPOT, label) },
        onClearComparison = viewModel::clearComparison,
        gatewayReport = gatewayReport,
        isProbingGateway = isProbingGateway,
        onRunGatewayProbe = viewModel::runGatewayIsolation,
        bufferbloatReport = bufferbloatReport,
        isProbingBufferbloat = isProbingBufferbloat,
        onRunBufferbloat = viewModel::runBufferbloatTest,
        dnsResults = dnsResults,
        privateDnsStatus = privateDnsStatus,
        vpnRunning = vpnState.isRunning,
        isProbingDns = isProbingDns,
        onRunDnsBenchmark = viewModel::runPrivateDnsBenchmark,
        onOpenDnsSettings = { viewModel.openFixSettings(FixActionTarget.PRIVATE_DNS_SETTINGS) },
        modifier = modifier
    )
}

@Composable
private fun VpnTabHost(
    viewModel: AstraPulseViewModel,
    strings: AppStrings,
    isActiveTab: Boolean,
    onToggleVpn: () -> Unit,
    onConnectProfile: (WireGuardProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    val vpnState by viewModel.vpnState.collectWhileActive(isActiveTab)
    val installedApps by viewModel.installedApps.collectWhileActive(isActiveTab)
    val splitPackages by viewModel.splitPackages.collectWhileActive(isActiveTab)
    val profiles by viewModel.profiles.collectWhileActive(isActiveTab)
    val activeProfileId by viewModel.activeProfileId.collectWhileActive(isActiveTab)
    val selectedMtu by viewModel.selectedMtu.collectWhileActive(isActiveTab)
    val wgEditor by viewModel.wgEditor.collectWhileActive(isActiveTab)
    val keystoreResetNotice by viewModel.keystoreResetNotice.collectWhileActive(isActiveTab)
    val privateDnsStatus by viewModel.privateDnsStatus.collectWhileActive(isActiveTab)

    IsolatedVpnScreen(
        vpnState = vpnState,
        installedApps = installedApps,
        splitPackages = splitPackages,
        profiles = profiles,
        activeProfileId = activeProfileId,
        selectedMtu = selectedMtu,
        wgEditor = wgEditor,
        keystoreResetNotice = keystoreResetNotice,
        strings = strings,
        onToggleVpn = onToggleVpn,
        onConnectProfile = onConnectProfile,
        onSetIsolatedOnly = viewModel::setVpnIsolatedOnly,
        onToggleSplitPackage = viewModel::toggleSplitPackage,
        onUpdateWgName = viewModel::updateWgName,
        onUpdateWgCountry = viewModel::updateWgCountry,
        onUpdateWgRaw = viewModel::updateWgRaw,
        onLoadSample = viewModel::loadSampleWgConfig,
        onValidateAndSave = viewModel::validateAndSaveWgProfile,
        onSelectProfile = viewModel::selectProfile,
        onDeleteProfile = viewModel::deleteProfile,
        onSelectMtu = viewModel::setSelectedMtu,
        onDismissKeystoreReset = viewModel::dismissKeystoreResetNotice,
        isActiveTab = isActiveTab,
        privateDnsStatus = privateDnsStatus,
        onOpenDnsSettings = { viewModel.openFixSettings(FixActionTarget.PRIVATE_DNS_SETTINGS) },
        modifier = modifier
    )
}

@Composable
private fun HudTabHost(
    viewModel: AstraPulseViewModel,
    hasOverlayPermission: Boolean,
    strings: AppStrings,
    isActiveTab: Boolean,
    onToggleHud: () -> Unit,
    onGrantOverlay: () -> Unit,
    onLockMaxHz: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hudConfig by viewModel.hudConfig.collectWhileActive(isActiveTab)
    val displayState by viewModel.displayState.collectWhileActive(isActiveTab)
    val installedApps by viewModel.installedApps.collectWhileActive(isActiveTab)
    val ramWhitelist by viewModel.ramWhitelist.collectWhileActive(isActiveTab)
    val telemetry by viewModel.telemetry.collectWhileActive(isActiveTab)

    HudAndPerfScreen(
        hudConfig = hudConfig,
        hasOverlayPermission = hasOverlayPermission,
        displayState = displayState,
        installedApps = installedApps,
        ramWhitelist = ramWhitelist,
        strings = strings,
        onToggleHud = onToggleHud,
        onGrantOverlay = onGrantOverlay,
        onSetHudMode = viewModel::setHudMode,
        onSetOpacity = viewModel::setHudOpacity,
        onSetFlagSecure = viewModel::setHudFlagSecure,
        onToggleWhitelist = viewModel::toggleRamWhitelist,
        onLockMaxHz = onLockMaxHz,
        batteryTempC = telemetry.batteryTempC,
        isCharging = telemetry.isCharging,
        thermalLevel = telemetry.thermalLevel,
        modifier = modifier
    )
}

@Composable
private fun AstraTopBar(
    appTitle: String,
    subtitle: String,
    displayStateFlow: StateFlow<DisplayRefreshState>,
    languageCode: String,
    onToggleLanguage: () -> Unit
) {
    Surface(
        color = ObsidianSurface,
        border = BorderStroke(0.5.dp, ObsidianOutlineSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_astrapulse_fg_1798380788778),
                contentDescription = appTitle,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = PulseHealthy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TopBarHzBadge(displayStateFlow = displayStateFlow)
            Surface(
                onClick = onToggleLanguage,
                color = ObsidianSurfaceVariant,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ObsidianOutlineSubtle),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("language_toggle_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
                    Text(
                        text = languageCode,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBarHzBadge(displayStateFlow: StateFlow<DisplayRefreshState>) {
    val displayState by displayStateFlow.collectAsStateWithLifecycle()
    val accent = if (displayState.isHardwareCappedAt60) PulseWarning else PulseHealthy
    Surface(
        color = ObsidianSurfaceVariant,
        shape = RoundedCornerShape(99.dp),
        border = BorderStroke(1.dp, ObsidianOutlineSubtle)
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = "${displayState.activeHz.toInt()} Hz",
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFamily),
                color = accent,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                maxLines = 1
            )
        }
    }
}
