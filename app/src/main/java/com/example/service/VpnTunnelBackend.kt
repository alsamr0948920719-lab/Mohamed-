package com.example.service

import android.content.pm.PackageManager
import android.net.VpnService
import android.os.ParcelFileDescriptor
import com.example.core.model.WireGuardProfile

/**
 * Backend abstraction isolating GameVpnService from the tunnel engine.
 *
 * Fallback implementation: [LocalSplitDnsVpnBackend] (zero external handshake,
 * strict per-app Split Tunnel via [VpnService.Builder.addAllowedApplication],
 * DNS-only route so streaming/voice/ISP routes stay completely direct).
 *
 * Full WireGuard tunnel engine: [WireGuardTunnelController] wrapping
 * `com.wireguard.android.backend.GoBackend` with `Interface.Builder.includeApplication(pkg)`
 * and custom MTU override when an active WireGuard profile is selected.
 */
interface VpnTunnelBackend {
    val backendName: String
    val isRunning: Boolean

    fun start(
        service: VpnService,
        profile: WireGuardProfile?,
        mtu: Int,
        allowedPackages: Set<String>
    ): Boolean

    fun stop()
}

class LocalSplitDnsVpnBackend : VpnTunnelBackend {

    override val backendName: String = "LocalSplitDnsVpnBackend"

    private var tunnelInterface: ParcelFileDescriptor? = null

    override val isRunning: Boolean
        get() = tunnelInterface != null

    override fun start(
        service: VpnService,
        profile: WireGuardProfile?,
        mtu: Int,
        allowedPackages: Set<String>
    ): Boolean {
        stop()
        val safeMtu = mtu.coerceIn(1280, 1500)
        val builder = service.Builder()
            .setSession(profile?.name ?: "AstraPulse Split-DNS")
            .setMtu(safeMtu)
            .addAddress("10.99.0.2", 32)
            .setBlocking(false)

        // Add DNS servers from active profile (fallback to Cloudflare/Google)
        val dnsList = profile?.dnsServers?.takeIf { it.isNotEmpty() } ?: listOf("1.1.1.1", "8.8.8.8")
        dnsList.forEach { dns ->
            runCatching {
                builder.addDnsServer(dns)
                // Tight /32 DNS route keeps bulk game/stream/voice traffic on direct ISP path
                if (!dns.contains(":")) {
                    builder.addRoute(dns, 32)
                }
            }
        }

        // Strict per-app Split Tunneling: only selected installed games enter the VPN interface
        var appliedApps = 0
        allowedPackages.forEach { pkg ->
            if (pkg != service.packageName) {
                try {
                    builder.addAllowedApplication(pkg)
                    appliedApps++
                } catch (_: PackageManager.NameNotFoundException) {
                    // Skip packages not currently installed on this device
                }
            }
        }

        // If none of the selected game packages are installed locally (e.g. emulator test),
        // exclude AstraPulse itself so probes always measure real ISP latency.
        if (appliedApps == 0) {
            runCatching { builder.addDisallowedApplication(service.packageName) }
        }

        return try {
            tunnelInterface = builder.establish()
            tunnelInterface != null
        } catch (_: Exception) {
            tunnelInterface = null
            false
        }
    }

    override fun stop() {
        try {
            tunnelInterface?.close()
        } catch (_: Exception) {
        } finally {
            tunnelInterface = null
        }
    }
}
