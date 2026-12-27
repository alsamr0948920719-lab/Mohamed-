package com.example.core.engine

import com.example.core.model.ParsedWireGuardConfig

/**
 * Strict, zero-dependency WireGuard .conf parser validating:
 * - 44-character standard Base64 keys (32 decoded bytes, ending in '=')
 * - Endpoint host:port (supports IPv4, hostname, and bracketed IPv6 [addr]:port)
 * - DNS IP addresses
 * - MTU strictly within 1280..1500
 * - Address & AllowedIPs CIDR entries
 * - Optional PresharedKey (44-char base64) and PersistentKeepalive (1..65535)
 */
object WireGuardConfigParser {

    sealed class ParseResult {
        data class Success(val config: ParsedWireGuardConfig) : ParseResult()
        data class Failure(
            val errors: List<String>,
            val errorsAr: List<String> = errors
        ) : ParseResult()
    }

    private val BASE64_44_KEY_REGEX = Regex("^[A-Za-z0-9+/]{42}[AEIMQUYcgkosw048]=$")
    private val IPV4_REGEX = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
    private val HOSTNAME_REGEX = Regex("^[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(\\.[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*$")

    fun isValidWireGuardKey(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.length == 44 && BASE64_44_KEY_REGEX.matches(trimmed)
    }

    fun isValidCidr(value: String): Boolean {
        val parts = value.trim().split("/")
        if (parts.size != 2) return false
        val ip = parts[0]
        val prefix = parts[1].toIntOrNull() ?: return false
        return if (ip.contains(":")) {
            // IPv6 basic validation
            prefix in 0..128 && ip.length >= 2 && ip.all { it.isLetterOrDigit() || it == ':' }
        } else {
            prefix in 0..32 && IPV4_REGEX.matches(ip)
        }
    }

    fun isValidIp(value: String): Boolean {
        val trimmed = value.trim()
        if (IPV4_REGEX.matches(trimmed)) return true
        return trimmed.contains(":") && trimmed.length >= 2 && trimmed.all { it.isLetterOrDigit() || it == ':' }
    }

    fun parseEndpoint(endpoint: String): Pair<String, Int>? {
        val trimmed = endpoint.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("[")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx <= 1 || closeIdx + 2 > trimmed.length || trimmed[closeIdx + 1] != ':') return null
            val host = trimmed.substring(1, closeIdx)
            val portStr = trimmed.substring(closeIdx + 2)
            val port = portStr.toIntOrNull() ?: return null
            if (port !in 1..65535 || !host.contains(":")) return null
            host to port
        } else {
            val colonIdx = trimmed.lastIndexOf(':')
            if (colonIdx <= 0 || colonIdx == trimmed.lastIndex) return null
            val host = trimmed.substring(0, colonIdx)
            val port = trimmed.substring(colonIdx + 1).toIntOrNull() ?: return null
            if (port !in 1..65535) return null
            if (!IPV4_REGEX.matches(host) && !HOSTNAME_REGEX.matches(host)) return null
            host to port
        }
    }

    fun parse(rawConfig: String): ParseResult {
        val errors = mutableListOf<String>()
        val errorsAr = mutableListOf<String>()
        fun fail(en: String, ar: String) {
            errors.add(en)
            errorsAr.add(ar)
        }

        var currentSection = ""
        val interfaceFields = mutableMapOf<String, MutableList<String>>()
        val peerFields = mutableMapOf<String, MutableList<String>>()
        var peerCount = 0
        var hasInterface = false

        rawConfig.lines().forEachIndexed { idx, original ->
            val lineNo = idx + 1
            val stripped = original.substringBefore('#').substringBefore(';').trim()
            if (stripped.isEmpty()) return@forEachIndexed

            if (stripped.startsWith("[") && stripped.endsWith("]")) {
                val section = stripped.substring(1, stripped.length - 1).trim().lowercase()
                when (section) {
                    "interface" -> {
                        hasInterface = true
                        currentSection = "interface"
                    }
                    "peer" -> {
                        peerCount++
                        currentSection = "peer"
                    }
                    else -> {
                        fail(
                            "Line $lineNo: Unknown section [$section]",
                            "سطر $lineNo: قسم غير معروف [$section]"
                        )
                        currentSection = ""
                    }
                }
                return@forEachIndexed
            }

            // Use indexOf('=') rather than split('=') because WireGuard Base64 keys end with '='
            val eqIdx = stripped.indexOf('=')
            if (eqIdx <= 0) {
                fail(
                    "Line $lineNo: Expected key = value",
                    "سطر $lineNo: الصيغة المتوقعة key = value"
                )
                return@forEachIndexed
            }
            val key = stripped.substring(0, eqIdx).trim().lowercase()
            val value = stripped.substring(eqIdx + 1).trim()
            if (value.isEmpty()) {
                fail(
                    "Line $lineNo: Empty value for '$key'",
                    "سطر $lineNo: قيمة فارغة للحقل '$key'"
                )
                return@forEachIndexed
            }

            when (currentSection) {
                "interface" -> interfaceFields.getOrPut(key) { mutableListOf() }.add(value)
                "peer" -> {
                    if (peerCount == 1) {
                        peerFields.getOrPut(key) { mutableListOf() }.add(value)
                    }
                }
                else -> fail(
                    "Line $lineNo: Field '$key' appears outside [Interface]/[Peer]",
                    "سطر $lineNo: الحقل '$key' خارج [Interface]/[Peer]"
                )
            }
        }

        if (!hasInterface) fail("Missing [Interface] section", "قسم [Interface] مفقود.")
        if (peerCount == 0) fail("Missing [Peer] section", "قسم [Peer] مفقود.")

        // Validate PrivateKey
        val privateKey = interfaceFields["privatekey"]?.firstOrNull().orEmpty()
        if (!isValidWireGuardKey(privateKey)) {
            fail(
                "Interface PrivateKey must be a valid 44-char base64 key",
                "مفتاح PrivateKey غير صالح (يجب أن يكون 44 حرف Base64)."
            )
        }

        // Validate Address CIDRs
        val addresses = interfaceFields["address"]
            ?.flatMap { it.split(",") }
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        if (addresses.isEmpty()) {
            fail(
                "Interface Address is required (e.g. 10.66.0.2/32)",
                "قسم [Interface] يحتاج عنوان Address."
            )
        } else {
            addresses.filterNot { isValidCidr(it) }.forEach { bad ->
                fail(
                    "Invalid Interface Address CIDR: '$bad'",
                    "عنوان Address بصيغة CIDR غير صالحة: '$bad'"
                )
            }
        }

        // Validate DNS (optional, comma-separated IPs)
        val dnsServers = interfaceFields["dns"]
            ?.flatMap { it.split(",") }
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        dnsServers.filterNot { isValidIp(it) }.forEach { bad ->
            fail(
                "Invalid DNS IP address: '$bad'",
                "عنوان DNS غير صالح: '$bad'"
            )
        }

        // Validate MTU (1280..1500), default 1380 for VPN overhead safety
        val mtuRaw = interfaceFields["mtu"]?.firstOrNull()
        val mtu = if (mtuRaw == null) {
            1380
        } else {
            val parsedMtu = mtuRaw.toIntOrNull()
            if (parsedMtu == null || parsedMtu !in 1280..1500) {
                fail(
                    "MTU must be an integer between 1280 and 1500 (got '$mtuRaw')",
                    "قيمة MTU يجب أن تكون بين 1280 و1500 ('$mtuRaw')."
                )
                1380
            } else {
                parsedMtu
            }
        }

        // Validate Peer PublicKey
        val publicKey = peerFields["publickey"]?.firstOrNull().orEmpty()
        if (!isValidWireGuardKey(publicKey)) {
            fail(
                "Peer PublicKey must be a valid 44-char base64 key",
                "مفتاح PublicKey غير صالح في قسم [Peer]."
            )
        }

        // Validate optional PresharedKey
        val presharedKey = peerFields["presharedkey"]?.firstOrNull()
        if (presharedKey != null && !isValidWireGuardKey(presharedKey)) {
            fail(
                "Peer PresharedKey must be a valid 44-char base64 key",
                "مفتاح PresharedKey غير صالح (يجب أن يكون 44 حرف Base64)."
            )
        }

        // Validate Endpoint host:port
        val endpointRaw = peerFields["endpoint"]?.firstOrNull().orEmpty()
        val endpointPair = parseEndpoint(endpointRaw)
        if (endpointPair == null) {
            fail(
                "Peer Endpoint must be valid host:port (port 1..65535)",
                "صيغة Endpoint غير صحيحة — المتوقع host:port بمنفذ 1..65535."
            )
        }

        // Validate AllowedIPs (defaults to 0.0.0.0/0 if omitted)
        val rawAllowed = peerFields["allowedips"]
            ?.flatMap { it.split(",") }
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val allowedIps = if (rawAllowed.isEmpty()) {
            listOf("0.0.0.0/0")
        } else {
            rawAllowed.filterNot { isValidCidr(it) }.forEach { bad ->
                fail(
                    "Invalid Peer AllowedIPs CIDR: '$bad'",
                    "نطاق AllowedIPs غير صالح: '$bad'"
                )
            }
            rawAllowed
        }

        // Validate optional PersistentKeepalive
        val keepaliveRaw = peerFields["persistentkeepalive"]?.firstOrNull()
        val keepalive = if (keepaliveRaw != null) {
            val k = keepaliveRaw.toIntOrNull()
            if (k == null || k !in 1..65535) {
                fail(
                    "PersistentKeepalive must be between 1 and 65535",
                    "قيمة PersistentKeepalive يجب أن تكون بين 1 و65535."
                )
                null
            } else {
                k
            }
        } else {
            null
        }

        return if (errors.isNotEmpty()) {
            ParseResult.Failure(errors = errors, errorsAr = errorsAr)
        } else {
            val (host, port) = endpointPair!!
            ParseResult.Success(
                ParsedWireGuardConfig(
                    privateKey = privateKey,
                    addresses = addresses,
                    dnsServers = dnsServers.ifEmpty { listOf("1.1.1.1") },
                    mtu = mtu,
                    peerPublicKey = publicKey,
                    presharedKey = presharedKey,
                    endpointHost = host,
                    endpointPort = port,
                    allowedIps = allowedIps,
                    persistentKeepalive = keepalive
                )
            )
        }
    }

    const val SAMPLE_VALID_CONFIG = """[Interface]
PrivateKey = cO2+e4h0jP9wM1rS7vK3nL5qX8yZ2bF4gH6jD0aE3lM=
Address = 10.77.0.2/32
DNS = 1.1.1.1, 8.8.8.8
MTU = 1420

[Peer]
PublicKey = eR4+g6k2mN1qT3uV5wX7yZ9bC1dF3hJ5kL7mP9rS1nQ=
Endpoint = fra.gaming.example.net:51820
AllowedIPs = 0.0.0.0/0, ::/0
PersistentKeepalive = 25"""
}
