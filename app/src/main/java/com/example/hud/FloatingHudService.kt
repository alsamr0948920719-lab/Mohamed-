package com.example.hud

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.AstraPulseApp
import com.example.MainActivity
import com.example.R
import com.example.core.model.HudConfig
import com.example.core.model.HudMode
import com.example.core.model.LiveTelemetryState
import com.example.core.model.TransportKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Ultra-lightweight native Android View overlay HUD (zero Compose overhead inside overlay)
 * preserving the 6.06ms frame budget on 165Hz gaming tablets.
 *
 * Accepts both Intent extras (`EXTRA_TARGET_HOST`, `EXTRA_APPLIED_HZ`, `EXTRA_ALPHA`,
 * `EXTRA_SECURE_CAPTURE`) and live updates from [com.example.core.TelemetryHub].
 * Note: FLAG_SECURE hides the HUD from on-device screen recording only
 * (external HDMI capture cards capture raw HDMI output).
 */
class FloatingHudService : Service() {

    private var windowManager: WindowManager? = null
    private var hudView: LinearLayout? = null
    private var titleText: TextView? = null
    private var detailText: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var serviceScope: CoroutineScope? = null
    private var retainedTelemetry = false
    private var targetHost = "9.9.9.9"
    private var appliedHz = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val hub = (application as AstraPulseApp).telemetryHub

        // Apply optional Intent extras cleanly into shared HUD config
        targetHost = intent?.getStringExtra(EXTRA_TARGET_HOST) ?: targetHost
        val liveHz = hub.telemetry.value.activeHz.toInt()
        appliedHz = intent?.getIntExtra(EXTRA_APPLIED_HZ, liveHz) ?: liveHz
        if (intent?.hasExtra(EXTRA_ALPHA) == true || intent?.hasExtra(EXTRA_SECURE_CAPTURE) == true) {
            hub.updateHudConfig { current ->
                current.copy(
                    opacity = intent.getFloatExtra(EXTRA_ALPHA, current.opacity).coerceIn(0.35f, 1.0f),
                    flagSecure = intent.getBooleanExtra(EXTRA_SECURE_CAPTURE, current.flagSecure)
                )
            }
        }

        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (hudView == null) {
            val initialConfig = hub.hudConfig.value
            val attached = attachOverlay(initialConfig.opacity, initialConfig.flagSecure)
            if (!attached) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            hub.retainTelemetryLoop()
            retainedTelemetry = true
            hub.setHudRunning(true)

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            serviceScope = scope
            scope.launch {
                combine(hub.telemetry, hub.hudConfig) { telemetry, config ->
                    telemetry to config
                }.collect { (telemetry, config) ->
                    renderHud(telemetry, config)
                }
            }
        }
        return START_NOT_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlay(alpha: Float, secureCapture: Boolean): Boolean {
        val wm = getSystemService(WindowManager::class.java) ?: return false
        windowManager = wm
        val hub = (application as AstraPulseApp).telemetryHub
        val isArabic = hub.language.value.isRtl

        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#CC0B0F14"))
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), Color.parseColor("#5500E5A0"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = bg
            setPadding(dp(12), dp(7), dp(12), dp(7))
            this.alpha = alpha.coerceIn(0.35f, 1.0f)
        }

        val primary = TextView(this).apply {
            text = "-- ms • J:-- • L:--%"
            textDirection = View.TEXT_DIRECTION_LTR
            setTextColor(Color.parseColor("#00E5A0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val secondary = TextView(this).apply {
            text = if (isArabic) "اضغط للتبديل • اسحب للتحريك" else getString(R.string.hud_tap_hint)
            textDirection = View.TEXT_DIRECTION_LTR
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.MONOSPACE
            visibility = if (hub.hudConfig.value.mode == HudMode.MINIMAL) View.GONE else View.VISIBLE
        }

        container.addView(primary)
        container.addView(secondary)

        var windowFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (secureCapture) {
            // Hides HUD from on-device screen recording only (external HDMI capture keeps raw signal)
            windowFlags = windowFlags or WindowManager.LayoutParams.FLAG_SECURE
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            windowFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(96)
        }

        val touchSlop = dp(8)
        container.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            private var moved = false

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                val params = layoutParams ?: return false
                return when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        touchX = event.rawX
                        touchY = event.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchX).toInt()
                        val dy = (event.rawY - touchY).toInt()
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) moved = true
                        if (moved) {
                            params.x = startX + dx
                            params.y = startY + dy
                            try {
                                wm.updateViewLayout(v, params)
                            } catch (_: IllegalArgumentException) {
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            hub.cycleHudMode()
                            v.performClick()
                        }
                        true
                    }
                    else -> false
                }
            }
        })

        hudView = container
        titleText = primary
        detailText = secondary
        layoutParams = lp
        return try {
            wm.addView(container, lp)
            true
        } catch (_: Exception) {
            hudView = null
            titleText = null
            detailText = null
            layoutParams = null
            false
        }
    }

    private fun renderHud(state: LiveTelemetryState, config: HudConfig) {
        val view = hudView ?: return
        val params = layoutParams ?: return
        val wm = windowManager ?: return

        view.alpha = config.opacity.coerceIn(0.35f, 1.0f)

        val desiredSecure = if (config.flagSecure) WindowManager.LayoutParams.FLAG_SECURE else 0
        val currentSecure = params.flags and WindowManager.LayoutParams.FLAG_SECURE
        if (desiredSecure != currentSecure) {
            params.flags = (params.flags and WindowManager.LayoutParams.FLAG_SECURE.inv()) or desiredSecure
            runCatching { wm.updateViewLayout(view, params) }
        }

        val sample = state.latestSample
        val pingStr = sample?.let { if (it.pingMs > 0f) "${it.pingMs.toInt()} ms" else "-- ms" } ?: "-- ms"
        val jitterStr = sample?.let { String.format(Locale.US, "%.1f", it.jitterMs) } ?: "--"
        val p95Str = sample?.let { if (it.p95Ms > 0f) "${it.p95Ms.toInt()}" else "--" } ?: "--"
        val lossStr = sample?.let { "${it.lossPercent.toInt()}%" } ?: "--%"
        val rawHz = if (state.activeHz > 1f) state.activeHz.toInt() else appliedHz
        val hzStr = if (rawHz > 0) "$rawHz Hz" else "-- Hz"
        val ramStr = if (state.ramFreeMb > 0L) "${state.ramFreeMb}M" else "--"
        val ethTag = when (state.transport) {
            TransportKind.ETHERNET -> "ETH"
            TransportKind.WIFI -> "WIFI!"
            TransportKind.CELLULAR -> "CELL!"
            TransportKind.OFFLINE -> "OFF!"
        }
        val accent = when {
            sample == null -> "#38BDF8"
            state.ethernetAlert.isCurrentlyDropped || state.hitRegScore < 60 -> "#FF5252"
            state.hitRegScore >= 85 -> "#00E5A0"
            else -> "#FFC107"
        }

        titleText?.setTextColor(Color.parseColor(accent))
        titleText?.text = "$pingStr • J:$jitterStr • L:$lossStr"

        if (config.mode == HudMode.MINIMAL) {
            detailText?.visibility = View.GONE
        } else {
            detailText?.visibility = View.VISIBLE
            detailText?.text = "$ethTag • P95:$p95Str • RAM:$ramStr • $hzStr"
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    override fun onDestroy() {
        serviceScope?.cancel()
        serviceScope = null
        hudView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        hudView = null
        val hub = (application as? AstraPulseApp)?.telemetryHub
        if (retainedTelemetry) {
            hub?.releaseTelemetryLoop()
            retainedTelemetry = false
        }
        hub?.setHudRunning(false)
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_hud_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_hud_desc)
                setShowBadge(false)
            }
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatingHudService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("AstraPulse Mini-HUD")
            .setContentText("مراقبة البنق والدمج الوهمي فعالة")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.hud_notif_stop), stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.astrapulse.optimizer.HUD_START"
        const val ACTION_STOP = "com.astrapulse.optimizer.HUD_STOP"
        const val EXTRA_TARGET_HOST = "extra_target_host"
        const val EXTRA_APPLIED_HZ = "extra_applied_hz"
        const val EXTRA_ALPHA = "extra_alpha"
        const val EXTRA_SECURE_CAPTURE = "extra_secure_capture"
        private const val CHANNEL_ID = "astrapulse_hud_channel"
        private const val NOTIFICATION_ID = 2002

        fun start(
            context: Context,
            targetHost: String = "9.9.9.9",
            appliedHz: Int = 0,
            alpha: Float? = null,
            secureCapture: Boolean? = null
        ) {
            val intent = Intent(context, FloatingHudService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_TARGET_HOST, targetHost)
            if (appliedHz > 0) intent.putExtra(EXTRA_APPLIED_HZ, appliedHz)
            if (alpha != null) intent.putExtra(EXTRA_ALPHA, alpha)
            if (secureCapture != null) intent.putExtra(EXTRA_SECURE_CAPTURE, secureCapture)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, FloatingHudService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}
