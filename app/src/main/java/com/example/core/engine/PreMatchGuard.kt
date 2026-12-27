package com.example.core.engine

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.example.core.i18n.AppStrings
import com.example.core.model.CheckStatus
import com.example.core.model.PreMatchAction
import com.example.core.model.PreMatchAudit
import com.example.core.model.PreMatchCheckItem
import com.example.core.model.ThermalLevel
import com.example.core.model.TransportKind
import java.util.Locale

/**
 * 6-point Pre-Match Readiness Guard operating completely independently of the VPN:
 * 1. Wired Ethernet link active
 * 2. SoC & battery thermal status (< 41°C, <= THERMAL_STATUS_LIGHT)
 * 3. Charging / Charge Separation heat warning (!charging || < 38°C)
 * 4. RAM headroom (>= 2500MB ideal for 165Hz gaming tablets)
 * 5. Do Not Disturb policy access
 * 6. Floating Mini-HUD overlay permission
 */
class PreMatchGuard(
    private val context: Context,
    private val netEngine: AdvancedNetEngine,
    private val memoryOptimizer: MemoryOptimizer
) {
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    data class BatterySnapshot(
        val isCharging: Boolean,
        val tempC: Float,
        val percent: Int
    )

    fun readBatterySnapshot(): BatterySnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        // Treat only active CHARGING (not FULL / bypass charge separation) as heat risk
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
        val rawTemp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        return BatterySnapshot(
            isCharging = isCharging,
            tempC = rawTemp / 10f,
            percent = pct
        )
    }

    fun readThermalLevel(batteryTempC: Float = readBatterySnapshot().tempC): ThermalLevel {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
            return when (powerManager.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> if (batteryTempC >= 41f) ThermalLevel.SEVERE else ThermalLevel.NORMAL
                PowerManager.THERMAL_STATUS_LIGHT -> if (batteryTempC >= 41f) ThermalLevel.MODERATE else ThermalLevel.LIGHT
                PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.MODERATE
                else -> ThermalLevel.SEVERE
            }
        }
        return when {
            batteryTempC >= 41f -> ThermalLevel.SEVERE
            batteryTempC >= 39f -> ThermalLevel.MODERATE
            batteryTempC >= 36f -> ThermalLevel.LIGHT
            else -> ThermalLevel.NORMAL
        }
    }

    fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(context)

    fun hasDndAccess(): Boolean = notificationManager?.isNotificationPolicyAccessGranted == true

    fun runAudit(strings: AppStrings): PreMatchAudit {
        val isAr = strings.isArabic
        val transport = netEngine.detectCurrentTransport()
        val transportState = netEngine.transportState.value
        val battery = readBatterySnapshot()
        val thermal = readThermalLevel(battery.tempC)
        val thermalOk = thermal == ThermalLevel.NORMAL || thermal == ThermalLevel.LIGHT
        val (freeMb, totalMb) = memoryOptimizer.readMemorySnapshot()
        val dndOk = hasDndAccess()
        val overlayOk = hasOverlayPermission()

        val items = listOf(
            // 1. Ethernet
            PreMatchCheckItem(
                id = "ethernet",
                status = when (transport) {
                    TransportKind.ETHERNET -> CheckStatus.PASS
                    TransportKind.WIFI, TransportKind.CELLULAR -> CheckStatus.WARN
                    TransportKind.OFFLINE -> CheckStatus.FAIL
                },
                detail = if (isAr) {
                    "${transportState.labelAr} · \u2066MTU ${netEngine.interfaceMtu.value}\u2069"
                } else when (transport) {
                    TransportKind.ETHERNET -> "${strings.transportEthernet} · MTU ${netEngine.interfaceMtu.value}"
                    TransportKind.WIFI -> strings.transportWifi
                    TransportKind.CELLULAR -> strings.transportCellular
                    TransportKind.OFFLINE -> strings.transportOffline
                },
                actionType = if (transport == TransportKind.ETHERNET) null else PreMatchAction.OPEN_WIFI_SETTINGS
            ),
            // 2. Thermal (< 41°C and <= THERMAL_STATUS_LIGHT)
            PreMatchCheckItem(
                id = "thermal",
                status = when {
                    thermal == ThermalLevel.NORMAL && battery.tempC < 41f -> CheckStatus.PASS
                    thermalOk && battery.tempC < 41f -> CheckStatus.PASS
                    thermal == ThermalLevel.MODERATE -> CheckStatus.WARN
                    else -> CheckStatus.FAIL
                },
                detail = "${
                    when (thermal) {
                        ThermalLevel.NORMAL -> strings.thermalNormal
                        ThermalLevel.LIGHT -> strings.thermalLight
                        ThermalLevel.MODERATE -> strings.thermalModerate
                        ThermalLevel.SEVERE -> strings.thermalSevere
                    }
                } (\u2066${String.format(Locale.US, "%.1f", battery.tempC)}°C\u2069)"
            ),
            // 3. Charging / Charge Separation heat warning
            PreMatchCheckItem(
                id = "charging",
                status = when {
                    !battery.isCharging || battery.tempC < 38f -> if (battery.isCharging) CheckStatus.WARN else CheckStatus.PASS
                    else -> CheckStatus.FAIL
                },
                detail = if (isAr) {
                    if (battery.isCharging) {
                        "يشحن الآن (\u2066${battery.percent}%\u2069) — فعّل فصل الشحن (Charge Separation) إن وُجد"
                    } else {
                        "غير مشحون/مفصول (\u2066${battery.percent}%\u2069) — مثالي للحرارة"
                    }
                } else {
                    if (battery.isCharging) {
                        "Charging (${battery.percent}%) — enable Charge Separation if supported"
                    } else {
                        "Unplugged/bypass (${battery.percent}%) — ideal thermals"
                    }
                }
            ),
            // 4. RAM Headroom (>= 2500MB ideal for 165Hz gaming tablets)
            PreMatchCheckItem(
                id = "ram",
                status = when {
                    freeMb >= 2500L -> CheckStatus.PASS
                    freeMb >= 1500L -> CheckStatus.WARN
                    else -> CheckStatus.FAIL
                },
                detail = if (isAr) {
                    "المتاح \u2066$freeMb MB\u2069 من \u2066$totalMb MB\u2069"
                } else {
                    "$freeMb MB free of $totalMb MB"
                },
                actionType = if (freeMb >= 2500L) null else PreMatchAction.BOOST_RAM
            ),
            // 5. DND Policy Access
            PreMatchCheckItem(
                id = "dnd",
                status = if (dndOk) CheckStatus.PASS else CheckStatus.WARN,
                detail = if (isAr) {
                    if (dndOk) "جاهزة لإسكات الإشعارات بالماتش" else "اختياري: امنح الصلاحية لمنع إشعارات المكالمات"
                } else {
                    if (dndOk) "Ready to mute match interruptions" else "Optional: grant access to silence calls"
                },
                actionType = if (dndOk) null else PreMatchAction.OPEN_DND_SETTINGS
            ),
            // 6. Overlay Permission
            PreMatchCheckItem(
                id = "overlay",
                status = if (overlayOk) CheckStatus.PASS else CheckStatus.WARN,
                detail = if (isAr) {
                    if (overlayOk) "جاهزة للظهور فوق اللعبة" else "فعّل إذن الظهور فوق التطبيقات"
                } else {
                    if (overlayOk) "Ready to overlay above your game" else "Enable Display Over Other Apps"
                },
                actionType = if (overlayOk) null else PreMatchAction.OPEN_OVERLAY_SETTINGS
            )
        )

        return PreMatchAudit(items = items, auditedAtMs = System.currentTimeMillis())
    }
}
