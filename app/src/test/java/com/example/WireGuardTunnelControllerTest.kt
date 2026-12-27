package com.example

import com.example.service.WireGuardTunnelController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WireGuardTunnelControllerTest {

    private val rawWithoutKeepalive = """
        [Interface]
        PrivateKey = cO2+e4h0jP9wM1rS7vK3nL5qX8yZ2bF4gH6jD0aE3lM=
        Address = 10.77.0.2/32
        DNS = 1.1.1.1, 8.8.8.8

        [Peer]
        PublicKey = eR4+g6k2mN1qT3uV5wX7yZ9bC1dF3hJ5kL7mP9rS1nQ=
        Endpoint = 198.51.100.10:51820
        AllowedIPs = 0.0.0.0/0
    """.trimIndent()

    @Test
    fun defaultPubgPackages_containsAllFourVariants() {
        val pkgs = WireGuardTunnelController.defaultPubgPackages
        assertTrue(pkgs.contains("com.tencent.ig"))
        assertTrue(pkgs.contains("com.pubg.krmobile"))
        assertTrue(pkgs.contains("com.rekoo.pubgm"))
        assertTrue(pkgs.contains("com.vng.pubgmobile"))
    }

    @Test
    fun buildIsolatedConfig_setsIncludeApplicationsAndDefaultKeepalive25() {
        val target = listOf("com.tencent.ig", "com.pubg.krmobile")
        val cfg = WireGuardTunnelController.buildIsolatedConfig(
            rawConf = rawWithoutKeepalive,
            mtuOverride = 1380,
            isolatedPackages = target
        )

        assertEquals(1380, cfg.`interface`.mtu.orElse(-1))
        assertEquals(target.toSet(), cfg.`interface`.includedApplications)
        assertTrue(cfg.`interface`.excludedApplications.isEmpty())
        assertEquals(1, cfg.peers.size)
        assertEquals(25, cfg.peers.first().persistentKeepalive.orElse(-1))
    }

    @Test
    fun buildIsolatedConfig_clampsMtuBoundsAndPreservesExplicitKeepalive() {
        val rawWithKeepalive = rawWithoutKeepalive + "\nPersistentKeepalive = 15"

        val lowCfg = WireGuardTunnelController.buildIsolatedConfig(
            rawConf = rawWithKeepalive,
            mtuOverride = 1100,
            isolatedPackages = listOf("com.tencent.ig")
        )
        assertEquals(1280, lowCfg.`interface`.mtu.orElse(-1))
        assertEquals(15, lowCfg.peers.first().persistentKeepalive.orElse(-1))

        val highCfg = WireGuardTunnelController.buildIsolatedConfig(
            rawConf = rawWithKeepalive,
            mtuOverride = 1600,
            isolatedPackages = emptyList()
        )
        assertEquals(1500, highCfg.`interface`.mtu.orElse(-1))
        assertTrue(highCfg.`interface`.includedApplications.isEmpty())
    }
}
