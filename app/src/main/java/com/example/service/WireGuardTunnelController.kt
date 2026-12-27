package com.example.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.BadConfigException
import com.wireguard.config.Config
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.StringReader

data class WireGuardRuntimeState(
    val isUp: Boolean = false,
    val isConnecting: Boolean = false,
    val activeCountryLabel: String? = null,
    val activeMtu: Int? = null,
    val isolatedPackages: List<String> = emptyList(),
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val statusMessageAr: String = "متوقف — التطبيق يعمل مستقلاً",
    val errorMessageAr: String? = null
)

object WireGuardTunnelController {

    private const val TUNNEL_NAME = "AstraPulseWG"
    const val BACKEND_NAME = "WireGuardGoBackend"
    const val DEFAULT_PERSISTENT_KEEPALIVE_SECONDS = 25

    val defaultPubgPackages = listOf(
        "com.tencent.ig",      // العالمية
        "com.pubg.krmobile",   // الكورية
        "com.rekoo.pubgm",     // تايوان
        "com.vng.pubgmobile"   // فيتنام
    )

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var backend: GoBackend? = null
    private var statsJob: Job? = null

    private val _state = MutableStateFlow(WireGuardRuntimeState())
    val state: StateFlow<WireGuardRuntimeState> = _state.asStateFlow()

    private val tunnel = object : Tunnel {
        override fun getName(): String = TUNNEL_NAME

        override fun onStateChange(newState: Tunnel.State) {
            val isUp = newState == Tunnel.State.UP
            _state.value = _state.value.copy(
                isUp = isUp,
                isConnecting = false,
                statusMessageAr = if (isUp) {
                    _state.value.statusMessageAr
                } else {
                    "متوقف — التطبيق يعمل مستقلاً"
                }
            )
            if (!isUp) {
                statsJob?.cancel()
                statsJob = null
            }
        }
    }

    private fun getOrCreateBackend(context: Context): GoBackend {
        return backend ?: GoBackend(context.applicationContext).also { backend = it }
    }

    /**
     * يتحقق من الحزم المثبتة فعلياً لتجنب خطأ NameNotFoundException داخل VpnService.Builder
     */
    private fun filterInstalledPackages(context: Context, requested: List<String>): List<String> {
        val pm = context.packageManager
        return requested.distinct().filter { pkg ->
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }
    }

    /**
     * يبني Config نهائي من نص .conf مع فرض MTU المخصص وعزل حزم ببجي فقط (includeApplication)
     * دون خلط excludeApplication لتفادي BadConfigException.
     */
    internal fun buildIsolatedConfig(
        rawConf: String,
        mtuOverride: Int?,
        isolatedPackages: List<String>
    ): Config {
        val parsed = Config.parse(BufferedReader(StringReader(rawConf)))
        val baseIface = parsed.`interface`

        val ifaceBuilder = Interface.Builder()
            .setKeyPair(baseIface.keyPair)
            .addAddresses(baseIface.addresses)
            .addDnsServers(baseIface.dnsServers)
            .addDnsSearchDomains(baseIface.dnsSearchDomains)

        baseIface.listenPort.ifPresent { port ->
            ifaceBuilder.setListenPort(port)
        }

        val finalMtu = (mtuOverride ?: baseIface.mtu.orElse(1380)).coerceIn(1280, 1500)
        ifaceBuilder.setMtu(finalMtu)

        // جوهر العزل: يعادل VpnService.Builder.addAllowedApplication(pkg)
        // يوجّه ببجي فقط عبر WireGuard ويترك البث والديسكورد والنظام على الإنترنت المباشر
        isolatedPackages.forEach { pkg ->
            ifaceBuilder.includeApplication(pkg)
        }

        val cfgBuilder = Config.Builder()
            .setInterface(ifaceBuilder.build())

        parsed.peers.forEach { peer ->
            if (peer.persistentKeepalive.isPresent) {
                cfgBuilder.addPeer(peer)
            } else {
                val peerBuilder = Peer.Builder()
                    .setPublicKey(peer.publicKey)
                    .addAllowedIps(peer.allowedIps)
                    .setPersistentKeepalive(DEFAULT_PERSISTENT_KEEPALIVE_SECONDS)
                peer.endpoint.ifPresent { peerBuilder.setEndpoint(it) }
                peer.preSharedKey.ifPresent { peerBuilder.setPreSharedKey(it) }
                cfgBuilder.addPeer(peerBuilder.build())
            }
        }

        return cfgBuilder.build()
    }

    suspend fun connect(
        context: Context,
        rawConf: String,
        countryLabel: String,
        mtuOverride: Int? = 1380,
        isolatedOnly: Boolean = true,
        targetPackages: List<String> = defaultPubgPackages
    ): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            _state.value = _state.value.copy(
                isConnecting = true,
                errorMessageAr = null,
                statusMessageAr = "جاري تجهيز نفق WireGuard ($countryLabel)..."
            )

            // إيقاف خدمة DNS المحلية إن كانت تعمل لمنع تعارض VpnService
            stopLocalDnsVpnIfActive(context)

            val allowedPackages = if (isolatedOnly) {
                val installed = filterInstalledPackages(context, targetPackages)
                if (installed.isEmpty()) {
                    val msg = "لم يتم العثور على أي نسخة ببجي مثبتة لعزلها. أوقف العزل أو تأكد من اسم الحزمة."
                    _state.value = WireGuardRuntimeState(
                        isUp = false,
                        isConnecting = false,
                        statusMessageAr = "متوقف",
                        errorMessageAr = msg
                    )
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                installed
            } else {
                emptyList()
            }

            return@withContext try {
                val finalConfig = buildIsolatedConfig(
                    rawConf = rawConf,
                    mtuOverride = mtuOverride,
                    isolatedPackages = allowedPackages
                )

                val wgBackend = getOrCreateBackend(context)
                val newState = wgBackend.setState(tunnel, Tunnel.State.UP, finalConfig)
                val isUp = newState == Tunnel.State.UP
                val appliedMtu = finalConfig.`interface`.mtu.orElse(1380)

                _state.value = WireGuardRuntimeState(
                    isUp = isUp,
                    isConnecting = false,
                    activeCountryLabel = countryLabel,
                    activeMtu = appliedMtu,
                    isolatedPackages = allowedPackages,
                    statusMessageAr = if (isolatedOnly) {
                        "متصل (معزول لببجي فقط) • $countryLabel • MTU $appliedMtu"
                    } else {
                        "متصل (شامل للجهاز) • $countryLabel • MTU $appliedMtu"
                    },
                    errorMessageAr = null
                )

                if (isUp) startStatsLoop(wgBackend)
                Result.success(Unit)
            } catch (e: BadConfigException) {
                val msg = "ملف WireGuard (.conf) غير صالح: ${e.message ?: e.reason}"
                failState(msg, e)
            } catch (e: BackendException) {
                val msg = "تعذر تشغيل محرك WireGuard (${e.reason}): تحقق من إذن الـ VPN وعدم تشغيل VPN آخر."
                failState(msg, e)
            } catch (e: SecurityException) {
                val msg = "مطلوب منح إذن الـ VPN من النظام أولاً."
                failState(msg, e)
            } catch (e: Exception) {
                val msg = "خطأ غير متوقع في الاتصال: ${e.message ?: "تحقق من الخادم"}"
                failState(msg, e)
            }
        }
    }

    suspend fun disconnect(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            statsJob?.cancel()
            statsJob = null
            return@withContext try {
                val wgBackend = backend ?: getOrCreateBackend(context)
                if (wgBackend.runningTunnelNames.contains(TUNNEL_NAME)) {
                    wgBackend.setState(tunnel, Tunnel.State.DOWN, null)
                }
                _state.value = WireGuardRuntimeState(
                    isUp = false,
                    isConnecting = false,
                    statusMessageAr = "متوقف — التطبيق يعمل مستقلاً"
                )
                Result.success(Unit)
            } catch (e: Exception) {
                _state.value = WireGuardRuntimeState(
                    isUp = false,
                    isConnecting = false,
                    statusMessageAr = "متوقف",
                    errorMessageAr = "حدث تنبيه أثناء الإغلاق: ${e.message}"
                )
                Result.failure(e)
            }
        }
    }

    private fun startStatsLoop(wgBackend: GoBackend) {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive && _state.value.isUp) {
                try {
                    val stats = wgBackend.getStatistics(tunnel)
                    _state.value = _state.value.copy(
                        rxBytes = stats.totalRx(),
                        txBytes = stats.totalTx()
                    )
                } catch (_: Exception) {
                    // تجاهل الخطأ المؤقت أثناء إغلاق النفق
                }
                delay(2000L)
            }
        }
    }

    private fun stopLocalDnsVpnIfActive(context: Context) {
        try {
            if (GameVpnService.isRunning.value) {
                val stopIntent = Intent(context, GameVpnService::class.java).apply {
                    action = GameVpnService.ACTION_STOP
                }
                context.startService(stopIntent)
            }
        } catch (_: Exception) {
        }
    }

    private fun failState(messageAr: String, error: Throwable): Result<Unit> {
        statsJob?.cancel()
        statsJob = null
        _state.value = WireGuardRuntimeState(
            isUp = false,
            isConnecting = false,
            statusMessageAr = "فشل الاتصال — التطبيق يعمل مستقلاً",
            errorMessageAr = messageAr
        )
        return Result.failure(error)
    }
}
