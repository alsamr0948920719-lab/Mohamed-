package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground controller service keeping the official WireGuard GoBackend tunnel alive
 * with a persistent low-priority notification and one-tap disconnect action.
 */
class WireGuardControllerService : Service() {

    companion object {
        const val ACTION_CONNECT = "com.example.action.WG_CONNECT"
        const val ACTION_DISCONNECT = "com.example.action.WG_DISCONNECT"

        const val EXTRA_RAW_CONF = "extra_raw_conf"
        const val EXTRA_COUNTRY_LABEL = "extra_country_label"
        const val EXTRA_MTU = "extra_mtu"
        const val EXTRA_ISOLATED_ONLY = "extra_isolated_only"
        const val EXTRA_TARGET_PACKAGES = "extra_target_packages"

        private const val CHANNEL_ID = "astrapulse_wg_channel"
        private const val NOTIF_ID = 3003

        fun start(
            context: Context,
            rawConf: String,
            countryLabel: String,
            mtu: Int = 1380,
            isolatedOnly: Boolean = true,
            targetPackages: List<String> = WireGuardTunnelController.defaultPubgPackages
        ) {
            val intent = Intent(context, WireGuardControllerService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_RAW_CONF, rawConf)
                putExtra(EXTRA_COUNTRY_LABEL, countryLabel)
                putExtra(EXTRA_MTU, mtu)
                putExtra(EXTRA_ISOLATED_ONLY, isolatedOnly)
                putStringArrayListExtra(EXTRA_TARGET_PACKAGES, ArrayList(targetPackages))
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WireGuardControllerService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            runCatching { context.startService(intent) }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                serviceScope.launch {
                    WireGuardTunnelController.disconnect(applicationContext)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_CONNECT -> {
                val rawConf = intent.getStringExtra(EXTRA_RAW_CONF).orEmpty()
                val country = intent.getStringExtra(EXTRA_COUNTRY_LABEL) ?: "خادم مخصص"
                val mtu = intent.getIntExtra(EXTRA_MTU, 1380).coerceIn(1280, 1500)
                val isolatedOnly = intent.getBooleanExtra(EXTRA_ISOLATED_ONLY, true)
                val packages = intent.getStringArrayListExtra(EXTRA_TARGET_PACKAGES)
                    ?.takeIf { it.isNotEmpty() }
                    ?: ArrayList(WireGuardTunnelController.defaultPubgPackages)

                // Must enter foreground immediately (within 5s) with API 34+ specialUse type
                enterForeground(buildNotification("جاري الاتصال بـ $country..."))

                if (rawConf.isBlank()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }

                serviceScope.launch {
                    val result = WireGuardTunnelController.connect(
                        context = applicationContext,
                        rawConf = rawConf,
                        countryLabel = country,
                        mtuOverride = mtu,
                        isolatedOnly = isolatedOnly,
                        targetPackages = packages
                    )

                    if (result.isSuccess) {
                        val modeText = if (isolatedOnly) "معزول لببجي فقط" else "شامل"
                        val nm = getSystemService(NotificationManager::class.java)
                        nm?.notify(NOTIF_ID, buildNotification("نشط ($modeText) • $country • MTU $mtu"))
                    } else {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
                return START_NOT_STICKY
            }

            else -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun enterForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildNotification(text: String): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_wg_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_wg_desc)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }

        val openPending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = Intent(this, WireGuardControllerService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPending = PendingIntent.getService(
            this,
            1,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.wg_notif_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.wg_notif_stop), disconnectPending)
            .build()
    }

    override fun onDestroy() {
        val ctx = applicationContext
        val currentState = WireGuardTunnelController.state.value
        if (currentState.isUp || currentState.isConnecting) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                WireGuardTunnelController.disconnect(ctx)
            }
        }
        serviceScope.cancel()
        super.onDestroy()
    }
}
