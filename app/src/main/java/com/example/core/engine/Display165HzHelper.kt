package com.example.core.engine

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Choreographer
import android.view.Display
import android.view.View
import android.view.Window
import com.example.core.model.DisplayModeInfo
import com.example.core.model.DisplayRefreshState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs

/**
 * High-refresh display controller (preferring >= 120Hz up to 165Hz+, ~6.06ms frame budget)
 * using DisplayManager exclusively (zero deprecated defaultDisplay calls).
 */
class Display165HzHelper(context: Context) {

    private val displayManager: DisplayManager? =
        context.applicationContext.getSystemService(DisplayManager::class.java)

    private val _state = MutableStateFlow(readCurrentDisplayState())
    val state: StateFlow<DisplayRefreshState> = _state.asStateFlow()

    private var lastFrameNanos = 0L
    private var frameCount = 0
    private var accumNanos = 0L
    private var lastEmitNanos = 0L
    private var isMonitoringFrames = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isMonitoringFrames) return
            if (lastFrameNanos != 0L) {
                val delta = frameTimeNanos - lastFrameNanos
                // Ignore background/idle pauses > 500ms or bogus sub-1ms bursts
                if (delta in 1_000_000L..500_000_000L) {
                    accumNanos += delta
                    frameCount++
                    val elapsedSinceEmit = frameTimeNanos - lastEmitNanos
                    // Throttle state emissions (~2 Hz max) so FPS sampling never induces jank
                    if (frameCount >= 24 && elapsedSinceEmit >= 500_000_000L) {
                        val avgFrameMs = (accumNanos / frameCount.toFloat()) / 1_000_000f
                        val measuredFps = if (avgFrameMs > 0.5f) {
                            (1000f / avgFrameMs).coerceIn(1f, 240f)
                        } else {
                            _state.value.activeHz
                        }
                        val freshDisplay = readCurrentDisplayState()
                        _state.update { current ->
                            freshDisplay.copy(
                                measuredFrameMs = avgFrameMs,
                                measuredFps = measuredFps,
                                lockRequested = current.lockRequested
                            )
                        }
                        accumNanos = 0L
                        frameCount = 0
                        lastEmitNanos = frameTimeNanos
                    }
                }
            } else {
                lastEmitNanos = frameTimeNanos
            }
            lastFrameNanos = frameTimeNanos
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun readCurrentDisplayState(): DisplayRefreshState {
        val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
            ?: return DisplayRefreshState()

        val activeMode = display.mode
        val allModes = display.supportedModes
            .sortedWith(
                compareByDescending<Display.Mode> { it.refreshRate }
                    .thenByDescending { it.physicalWidth * it.physicalHeight }
            )
            .map { mode ->
                DisplayModeInfo(
                    modeId = mode.modeId,
                    width = mode.physicalWidth,
                    height = mode.physicalHeight,
                    refreshRate = mode.refreshRate
                )
            }
        val maxRate = allModes.maxOfOrNull { it.refreshRate } ?: display.refreshRate
        val activeHz = activeMode?.refreshRate ?: display.refreshRate

        return DisplayRefreshState(
            activeModeId = activeMode?.modeId ?: -1,
            activeHz = activeHz,
            maxHz = maxRate,
            measuredFrameMs = if (activeHz > 1f) 1000f / activeHz else 16.67f,
            measuredFps = activeHz,
            supportedModes = allModes
        )
    }

    /**
     * Selects the best native-resolution Display.Mode prioritizing the highest refresh rate
     * >= 120Hz (e.g., 165Hz > 144Hz > 120Hz). Applies both preferredDisplayModeId and
     * preferredRefreshRate plus modern Frame Rate hint APIs when supported.
     */
    fun requestMaxRefreshRate(window: Window): Float {
        val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
            ?: return _state.value.activeHz

        val current = display.mode
        val sameResModes = display.supportedModes.filter {
            it.physicalWidth == current.physicalWidth &&
                it.physicalHeight == current.physicalHeight
        }

        val bestMode = sameResModes
            .filter { it.refreshRate >= MIN_TARGET_HIGH_HZ }
            .maxByOrNull { it.refreshRate }
            ?: sameResModes.maxByOrNull { it.refreshRate }
            ?: display.supportedModes.maxByOrNull { it.refreshRate }
            ?: current

        val params = window.attributes
        val needsWindowUpdate = params.preferredDisplayModeId != bestMode.modeId ||
            abs(params.preferredRefreshRate - bestMode.refreshRate) > 0.5f

        if (needsWindowUpdate) {
            params.preferredDisplayModeId = bestMode.modeId
            params.preferredRefreshRate = bestMode.refreshRate
            window.attributes = params
        }

        // Apply modern compositor frame-rate hint API on Android 15+ (API 35+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            runCatching {
                window.decorView.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            }
        }

        _state.update { prev ->
            readCurrentDisplayState().copy(
                lockRequested = true,
                measuredFrameMs = prev.measuredFrameMs,
                measuredFps = prev.measuredFps
            )
        }
        return bestMode.refreshRate
    }

    fun startFrameMonitoring() {
        if (isMonitoringFrames) return
        isMonitoringFrames = true
        lastFrameNanos = 0L
        frameCount = 0
        accumNanos = 0L
        lastEmitNanos = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    fun stopFrameMonitoring() {
        if (!isMonitoringFrames) return
        isMonitoringFrames = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    fun isTarget165Reached(): Boolean = abs(_state.value.activeHz - _state.value.maxHz) <= 2f

    companion object {
        const val MIN_TARGET_HIGH_HZ = 120f
    }
}
