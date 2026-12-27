package com.example.core.engine

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.core.i18n.AppLanguage
import com.example.core.model.HudConfig
import com.example.core.model.HudMode
import com.example.core.model.WireGuardProfile
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores multi-country WireGuard profiles safely using hardware-backed
 * Android Keystore AES/GCM/NoPadding encryption (zero plaintext private keys at rest).
 * Also persists split-tunnel package selection, selected MTU, RAM whitelist, HUD config, and language.
 */
class CountryProfileStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun deleteKeySafely() {
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        }
    }

    private fun clearUnreadableProfilesAndMarkReset() {
        prefs.edit()
            .remove(KEY_PROFILES_ENC)
            .remove(KEY_ACTIVE_PROFILE_ID)
            .putBoolean(KEY_KEYSTORE_RESET_NOTICE, true)
            .apply()
    }

    fun hasKeystoreResetNotice(): Boolean = prefs.getBoolean(KEY_KEYSTORE_RESET_NOTICE, false)

    fun clearKeystoreResetNotice() {
        prefs.edit().remove(KEY_KEYSTORE_RESET_NOTICE).apply()
    }

    private fun encrypt(plainText: String): String? {
        repeat(2) { attempt ->
            try {
                val cipher = Cipher.getInstance(AES_GCM_MODE)
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
                val iv = cipher.iv
                val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
                val combined = ByteArray(1 + iv.size + encrypted.size)
                combined[0] = iv.size.toByte()
                System.arraycopy(iv, 0, combined, 1, iv.size)
                System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
                return Base64.encodeToString(combined, Base64.NO_WRAP)
            } catch (_: Exception) {
                if (attempt == 0) {
                    deleteKeySafely()
                    clearUnreadableProfilesAndMarkReset()
                }
            }
        }
        return null
    }

    private fun decrypt(encoded: String): String? {
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 2) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val cipherText = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(AES_GCM_MODE)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun loadAll(): List<WireGuardProfile> = loadProfiles()

    fun save(profile: WireGuardProfile) {
        val current = loadProfiles().filterNot { it.id == profile.id }.toMutableList()
        current.add(profile)
        saveProfiles(current)
    }

    fun delete(id: String) {
        saveProfiles(loadProfiles().filterNot { it.id == id })
    }

    fun loadProfiles(): List<WireGuardProfile> {
        val blob = prefs.getString(KEY_PROFILES_ENC, null) ?: return emptyList()
        val json = decrypt(blob)
        if (json == null) {
            // Key invalidated/corrupted or ciphertext unreadable: reset key cleanly and notify user
            deleteKeySafely()
            clearUnreadableProfilesAndMarkReset()
            return emptyList()
        }
        return try {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val dnsArr = o.optJSONArray("dns") ?: JSONArray()
                    val dns = buildList {
                        for (j in 0 until dnsArr.length()) add(dnsArr.getString(j))
                    }
                    val pkgsArr = o.optJSONArray("pkgs") ?: JSONArray()
                    val pkgs = buildList {
                        for (j in 0 until pkgsArr.length()) add(pkgsArr.getString(j))
                    }
                    add(
                        WireGuardProfile(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            countryCode = o.optString("cc", "EU"),
                            rawConfig = o.getString("raw"),
                            endpointHost = o.getString("host"),
                            endpointPort = o.getInt("port"),
                            dnsServers = dns.ifEmpty { listOf("1.1.1.1") },
                            mtu = o.optInt("mtu", 1380).coerceIn(1280, 1500),
                            isolatedPackages = pkgs,
                            updatedAtMs = o.optLong("ts", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            clearUnreadableProfilesAndMarkReset()
            emptyList()
        }
    }

    fun saveProfiles(profiles: List<WireGuardProfile>) {
        val arr = JSONArray()
        profiles.forEach { p ->
            val dns = JSONArray().apply { p.dnsServers.forEach { put(it) } }
            val pkgs = JSONArray().apply { p.isolatedPackages.forEach { put(it) } }
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("cc", p.countryCode)
                    put("raw", p.rawConfig)
                    put("host", p.endpointHost)
                    put("port", p.endpointPort)
                    put("dns", dns)
                    put("pkgs", pkgs)
                    put("mtu", p.mtu)
                    put("ts", p.updatedAtMs)
                }
            )
        }
        val encrypted = encrypt(arr.toString()) ?: return
        prefs.edit().putString(KEY_PROFILES_ENC, encrypted).apply()
    }

    fun getActiveProfileId(): String? = prefs.getString(KEY_ACTIVE_PROFILE_ID, null)
    fun setActiveProfileId(id: String?) {
        prefs.edit().putString(KEY_ACTIVE_PROFILE_ID, id).apply()
    }

    fun getSelectedMtu(): Int = prefs.getInt(KEY_MTU, 1380).coerceIn(1280, 1500)
    fun setSelectedMtu(mtu: Int) {
        prefs.edit().putInt(KEY_MTU, mtu.coerceIn(1280, 1500)).apply()
    }

    fun getSplitTunnelPackages(): Set<String> =
        prefs.getStringSet(KEY_SPLIT_PACKAGES, DEFAULT_GAME_PACKAGES)?.toSet() ?: DEFAULT_GAME_PACKAGES

    fun setSplitTunnelPackages(packages: Set<String>) {
        prefs.edit().putStringSet(KEY_SPLIT_PACKAGES, packages).apply()
    }

    fun getRamWhitelist(): Set<String> =
        prefs.getStringSet(KEY_RAM_WHITELIST, MemoryOptimizer.DEFAULT_WHITELIST)?.toSet()
            ?: MemoryOptimizer.DEFAULT_WHITELIST

    fun setRamWhitelist(packages: Set<String>) {
        prefs.edit().putStringSet(KEY_RAM_WHITELIST, packages).apply()
    }

    fun getHudConfig(): HudConfig = HudConfig(
        mode = if (prefs.getString(KEY_HUD_MODE, HudMode.MINIMAL.name) == HudMode.FULL.name) {
            HudMode.FULL
        } else {
            HudMode.MINIMAL
        },
        opacity = prefs.getFloat(KEY_HUD_OPACITY, 0.88f).coerceIn(0.35f, 1f),
        flagSecure = prefs.getBoolean(KEY_HUD_FLAG_SECURE, false),
        isRunning = false
    )

    fun saveHudConfig(config: HudConfig) {
        prefs.edit()
            .putString(KEY_HUD_MODE, config.mode.name)
            .putFloat(KEY_HUD_OPACITY, config.opacity.coerceIn(0.35f, 1f))
            .putBoolean(KEY_HUD_FLAG_SECURE, config.flagSecure)
            .apply()
    }

    fun getLanguage(): AppLanguage =
        if (prefs.getString(KEY_LANG, AppLanguage.AR.code) == AppLanguage.EN.code) {
            AppLanguage.EN
        } else {
            AppLanguage.AR
        }

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANG, language.code).apply()
    }

    companion object {
        private const val PREFS_NAME = "astrapulse_secure_store"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "astrapulse_wg_aes_key"
        private const val AES_GCM_MODE = "AES/GCM/NoPadding"
        private const val KEY_PROFILES_ENC = "wg_profiles_enc"
        private const val KEY_ACTIVE_PROFILE_ID = "active_profile_id"
        private const val KEY_KEYSTORE_RESET_NOTICE = "keystore_reset_notice"
        private const val KEY_MTU = "selected_mtu"
        private const val KEY_SPLIT_PACKAGES = "split_tunnel_packages"
        private const val KEY_RAM_WHITELIST = "ram_whitelist"
        private const val KEY_HUD_MODE = "hud_mode"
        private const val KEY_HUD_OPACITY = "hud_opacity"
        private const val KEY_HUD_FLAG_SECURE = "hud_flag_secure"
        private const val KEY_LANG = "ui_language"

        val DEFAULT_GAME_PACKAGES = setOf(
            "com.tencent.ig",
            "com.pubg.krmobile",
            "com.vng.pubgmobile",
            "com.pubg.imobile"
        )
    }
}
