package com.example

import com.example.core.engine.WireGuardConfigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WireGuardConfigParserTest {

    @Test
    fun parseValidSampleConfig_succeeds() {
        val result = WireGuardConfigParser.parse(WireGuardConfigParser.SAMPLE_VALID_CONFIG)
        assertTrue(result is WireGuardConfigParser.ParseResult.Success)
        val cfg = (result as WireGuardConfigParser.ParseResult.Success).config
        assertEquals(44, cfg.privateKey.length)
        assertEquals(44, cfg.peerPublicKey.length)
        assertEquals("fra.gaming.example.net", cfg.endpointHost)
        assertEquals(51820, cfg.endpointPort)
        assertEquals(1420, cfg.mtu)
        assertEquals(listOf("1.1.1.1", "8.8.8.8"), cfg.dnsServers)
        assertEquals(25, cfg.persistentKeepalive)
        assertNull(cfg.presharedKey)
    }

    @Test
    fun parseIpv6EndpointAndPresharedKey_succeeds() {
        val raw = """
            [Interface]
            PrivateKey = cO2+e4h0jP9wM1rS7vK3nL5qX8yZ2bF4gH6jD0aE3lM=
            Address = 10.66.0.2/32, fd42:42:42::2/128
            DNS = 1.1.1.1
            MTU = 1280

            [Peer]
            PublicKey = eR4+g6k2mN1qT3uV5wX7yZ9bC1dF3hJ5kL7mP9rS1nQ=
            PresharedKey = gT6+i8m4oP3sV5wX7yZ9aC1eF3hJ5kL7mN9pR1tV3uQ=
            Endpoint = [2001:db8::1]:51820
            AllowedIPs = 0.0.0.0/0, ::/0
        """.trimIndent()

        val result = WireGuardConfigParser.parse(raw)
        assertTrue(result is WireGuardConfigParser.ParseResult.Success)
        val cfg = (result as WireGuardConfigParser.ParseResult.Success).config
        assertEquals("2001:db8::1", cfg.endpointHost)
        assertEquals(51820, cfg.endpointPort)
        assertEquals(1280, cfg.mtu)
        assertEquals(2, cfg.addresses.size)
        assertEquals(44, cfg.presharedKey?.length)
    }

    @Test
    fun rejectInvalidBase64KeyLength() {
        val raw = """
            [Interface]
            PrivateKey = too_short_key=
            Address = 10.66.0.2/32
            MTU = 1420

            [Peer]
            PublicKey = eR4+g6k2mN1qT3uV5wX7yZ9bC1dF3hJ5kL7mP9rS1nQ=
            Endpoint = 1.2.3.4:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()

        val result = WireGuardConfigParser.parse(raw)
        assertTrue(result is WireGuardConfigParser.ParseResult.Failure)
        val errors = (result as WireGuardConfigParser.ParseResult.Failure).errors
        assertTrue(errors.any { it.contains("PrivateKey", ignoreCase = true) })
    }

    @Test
    fun rejectMtuOutOfBounds() {
        val lowMtu = WireGuardConfigParser.SAMPLE_VALID_CONFIG.replace("MTU = 1420", "MTU = 1200")
        val lowResult = WireGuardConfigParser.parse(lowMtu)
        assertTrue(lowResult is WireGuardConfigParser.ParseResult.Failure)
        assertTrue((lowResult as WireGuardConfigParser.ParseResult.Failure).errors.any { it.contains("MTU") })

        val highMtu = WireGuardConfigParser.SAMPLE_VALID_CONFIG.replace("MTU = 1420", "MTU = 1520")
        val highResult = WireGuardConfigParser.parse(highMtu)
        assertTrue(highResult is WireGuardConfigParser.ParseResult.Failure)
        assertTrue((highResult as WireGuardConfigParser.ParseResult.Failure).errors.any { it.contains("MTU") })
    }

    @Test
    fun rejectInvalidEndpointAndDns() {
        val bad = WireGuardConfigParser.SAMPLE_VALID_CONFIG
            .replace("Endpoint = fra.gaming.example.net:51820", "Endpoint = badhost:99999")
            .replace("DNS = 1.1.1.1, 8.8.8.8", "DNS = 999.999.1.1")
        val result = WireGuardConfigParser.parse(bad)
        assertTrue(result is WireGuardConfigParser.ParseResult.Failure)
        val errors = (result as WireGuardConfigParser.ParseResult.Failure).errors
        assertTrue(errors.any { it.contains("Endpoint") })
        assertTrue(errors.any { it.contains("DNS") })
    }

    @Test
    fun keyValidatorRejectsInvalidTrailingPadding() {
        assertFalse(WireGuardConfigParser.isValidWireGuardKey("cO2+e4h0jP9wM1rS7vK3nL5qX8yZ2bF4gH6jD0aE3lB="))
        assertTrue(WireGuardConfigParser.isValidWireGuardKey("cO2+e4h0jP9wM1rS7vK3nL5qX8yZ2bF4gH6jD0aE3lM="))
    }
}
