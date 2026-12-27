package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.AstraPulseApp
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Isolated per-app Split-Tunnel VPN Service.
 * Completely decoupled: RAM boost, Pre-Match Guard, Radar, MTU probe, Match Logger,
 * and Floating HUD continue working normally when this service is stopped.
 */
class GameVpnService : VpnService() {

    private val backend: VpnTunnelBackend = LocalSplitDnsVpnBackend()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hub = (application as AstraPulseApp).telemetryHub
        if (intent?.action == ACTION_DISCONNECT || intent?.action == ACTION_STOP) {
            disconnectAndStop()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val profile = hub.activeProfile()
        val mtu = hub.selectedMtu.value
        val allowed = hub.splitPackages.value

        val notification = buildNotification(profile?.name ?: "Split-DNS")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val started = backend.start(
            service = this,
            profile = profile,
            mtu = mtu,
            allowedPackages = allowed
        )

        if (started) {
            _isRunning.value = true
            hub.updateVpnState {
                it.copy(
                    isRunning = true,
                    isConnecting = false,
                    activeProfileName = profile?.name ?: "Split-DNS (Local)",
                    activeMtu = mtu,
                    allowedPackages = allowed,
                    backendName = backend.backendName,
                    connectedSinceMs = System.currentTimeMillis(),
                    rxBytes = 0L,
                    txBytes = 0L,
                    statusMessage = "OK",
                    errorMessage = null
                )
            }
        } else {
            _isRunning.value = false
            hub.updateVpnState {
                it.copy(
                    isRunning = false,
                    isConnecting = false,
                    statusMessage = "Unable to establish TUN interface",
                    errorMessage = "Unable to establish TUN interface"
                )
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    override fun onRevoke() {
        disconnectAndStop()
        super.onRevoke()
    }

    override fun onDestroy() {
        backend.stop()
        _isRunning.value = false
        val hub = (application as? AstraPulseApp)?.telemetryHub
        hub?.updateVpnState {
            if (it.backendName == WireGuardTunnelController.BACKEND_NAME && it.isRunning) {
                it
            } else {
                it.copy(
                    isRunning = false,
                    isConnecting = false,
                    connectedSinceMs = 0L
                )
            }
        }
        super.onDestroy()
    }

    private fun disconnectAndStop() {
        backend.stop()
        _isRunning.value = false
        val hub = (application as AstraPulseApp).telemetryHub
        hub.updateVpnState {
            it.copy(
                isRunning = false,
                isConnecting = false,
                connectedSinceMs = 0L,
                statusMessage = null
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_vpn_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_vpn_desc)
                setShowBadge(false)
            }
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(profileLabel: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, GameVpnService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.vpn_notif_title))
            .setContentText(profileLabel)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.vpn_notif_stop), stopIntent)
            .build()
    }

    companion object {
        const val ACTION_CONNECT = "com.example.action.VPN_CONNECT"
        const val ACTION_DISCONNECT = "com.example.action.VPN_DISCONNECT"
        const val ACTION_STOP = ACTION_DISCONNECT
        private const val CHANNEL_ID = "astrapulse_vpn_channel"
        private const val NOTIFICATION_ID = 4101

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, GameVpnService::class.java).setAction(ACTION_CONNECT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, GameVpnService::class.java).setAction(ACTION_DISCONNECT)
            runCatching { context.startService(intent) }
        }
    }
}
