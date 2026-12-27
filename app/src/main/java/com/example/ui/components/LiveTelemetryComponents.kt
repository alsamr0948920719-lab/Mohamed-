package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.i18n.AppStrings
import com.example.core.model.EthernetAlertState
import com.example.core.model.NetSample
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianOutlineSubtle
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.PulseAlert
import com.example.ui.theme.PulseAlertContainer
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseHealthy
import com.example.ui.theme.PulseHealthyContainer
import com.example.ui.theme.PulseWarning
import com.example.ui.theme.TelemetryMonoFamily
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@Composable
fun scoreAccentColor(score: Int): Color = when {
    score >= 85 -> PulseHealthy
    score >= 60 -> PulseWarning
    else -> PulseAlert
}

/**
 * High-precision Canvas Hit-Reg Stability Arc Gauge (165Hz spring-smoothed).
 */
@Composable
fun HitRegArcGauge(
    score: Int,
    strings: AppStrings,
    modifier: Modifier = Modifier,
    hasData: Boolean = true,
    isActiveTab: Boolean = true
) {
    val clamped = if (hasData) score.coerceIn(0, 100) else 0
    // Hold State<Float> without delegated read in composition so spring frames run strictly in draw phase
    val animatedSweepState = animateFloatAsState(
        targetValue = (clamped / 100f) * 240f,
        animationSpec = if (isActiveTab) spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f) else snap(),
        label = "hit_reg_sweep"
    )
    val accent = if (hasData) scoreAccentColor(clamped) else PulseCyan
    val statusLabel = when {
        !hasData -> if (strings.isArabic) "بانتظار القياس" else "Waiting for Probe"
        clamped >= 85 -> strings.hitRegOptimal
        clamped >= 60 -> strings.hitRegFair
        else -> strings.hitRegRisk
    }
    val tickCosSin = remember {
        Array(25) { i ->
            val deg = 150f + (240f / 24f) * i
            val rad = deg * (PI / 180.0)
            cos(rad).toFloat() to sin(rad).toFloat()
        }
    }

    Box(
        modifier = modifier.size(188.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer()
        ) {
            val animatedSweep = animatedSweepState.value
            val strokePx = 12.dp.toPx()
            val inset = strokePx / 2f + 10.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val startAngle = 150f
            val arcStroke = Stroke(width = strokePx, cap = StrokeCap.Round)

            // Atmospheric inner glow behind score
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.16f), Color.Transparent),
                    center = center,
                    radius = size.minDimension * 0.48f
                )
            )

            // Outer precision tick marks
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = size.minDimension / 2f - 2.dp.toPx()
            val innerR = outerR - 5.dp.toPx()
            val majorStroke = 2.dp.toPx()
            val minorStroke = 1.dp.toPx()
            val majorOffset = 2.dp.toPx()
            for (i in 0..24) {
                val degOffset = (240f / 24f) * i
                val (cosV, sinV) = tickCosSin[i]
                val isMajor = i % 6 == 0
                val rStart = if (isMajor) innerR - majorOffset else innerR
                drawLine(
                    color = if (degOffset <= animatedSweep) accent.copy(alpha = 0.85f) else ObsidianOutline,
                    start = Offset(cx + rStart * cosV, cy + rStart * sinV),
                    end = Offset(cx + outerR * cosV, cy + outerR * sinV),
                    strokeWidth = if (isMajor) majorStroke else minorStroke,
                    cap = StrokeCap.Round
                )
            }

            // Track arc
            drawArc(
                color = ObsidianSurfaceVariant,
                startAngle = startAngle,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = arcStroke
            )

            // Active value arc
            if (animatedSweep > 0.5f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.0f to accent,
                            0.5f to accent.copy(alpha = 0.9f),
                            1.0f to accent
                        ),
                        center = center
                    ),
                    startAngle = startAngle,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = arcStroke
                )

                // Tip indicator dot
                val tipRad = (startAngle + animatedSweep) * (PI / 180.0)
                val arcR = arcSize.width / 2f
                val tipCenter = Offset(
                    (cx + arcR * cos(tipRad)).toFloat(),
                    (cy + arcR * sin(tipRad)).toFloat()
                )
                drawCircle(color = accent.copy(alpha = 0.35f), radius = 9.dp.toPx(), center = tipCenter)
                drawCircle(color = Color.White, radius = 3.5.dp.toPx(), center = tipCenter)
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = if (hasData) "$clamped" else "--",
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontFamily = TelemetryMonoFamily,
                        fontSize = 42.sp,
                        color = accent
                    )
                )
            }
            Text(
                text = strings.hitRegTitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Surface(
                color = accent.copy(alpha = 0.14f),
                shape = RoundedCornerShape(99.dp)
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Custom 165Hz-smooth Jetpack Compose Canvas Sparkline plotting:
 * - Ping curve with translucent emerald gradient fill
 * - RFC 3550 Jitter envelope band
 * - Vertical coral Packet Loss event markers
 */
@Composable
fun TelemetrySparkline(
    samples: List<NetSample>,
    strings: AppStrings,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = ObsidianSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, ObsidianOutlineSubtle)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.liveSparklineTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = strings.liveSparklineSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Surface(
                    color = PulseHealthyContainer,
                    shape = RoundedCornerShape(99.dp),
                    border = BorderStroke(1.dp, PulseHealthy.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = strings.samplingEvery2s,
                        style = MaterialTheme.typography.labelMedium,
                        color = PulseHealthy,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            val validSamples = remember(samples) {
                samples.filter { it.pingMs > 0f && it.pingMs != 999f && it.pingMs.isFinite() }
            }

            if (validSamples.size < 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianSurfaceVariant.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = strings.waitingForSamples,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            } else {
                val maxPing = remember(validSamples) {
                    max(60f, validSamples.maxOf { it.pingMs + it.jitterMs } * 1.18f)
                }
                val pingPath = remember { Path() }
                val fillPath = remember { Path() }
                val jitterBand = remember { Path() }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .graphicsLayer()
                ) {
                    val w = size.width
                    val h = size.height
                    val padTop = 8.dp.toPx()
                    val padBottom = 14.dp.toPx()
                    val chartH = h - padTop - padBottom
                    val stepX = w / (validSamples.size - 1).coerceAtLeast(1)

                    // Horizontal subtle reference lines
                    for (i in 0..3) {
                        val y = padTop + (chartH / 3f) * i
                        drawLine(
                            color = ObsidianOutlineSubtle,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    fun yFor(valueMs: Float): Float {
                        val norm = (valueMs / maxPing).coerceIn(0f, 1f)
                        return padTop + chartH * (1f - norm)
                    }

                    pingPath.reset()
                    fillPath.reset()
                    jitterBand.reset()

                    validSamples.forEachIndexed { idx, s ->
                        val x = idx * stepX
                        val yPing = yFor(s.pingMs)
                        if (idx == 0) {
                            pingPath.moveTo(x, yPing)
                            fillPath.moveTo(x, padTop + chartH)
                            fillPath.lineTo(x, yPing)
                            jitterBand.moveTo(x, yFor(s.pingMs + s.jitterMs))
                        } else {
                            pingPath.lineTo(x, yPing)
                            fillPath.lineTo(x, yPing)
                            jitterBand.lineTo(x, yFor(s.pingMs + s.jitterMs))
                        }
                    }

                    // Close jitter band along bottom edge
                    for (idx in validSamples.lastIndex downTo 0) {
                        val s = validSamples[idx]
                        jitterBand.lineTo(idx * stepX, yFor((s.pingMs - s.jitterMs).coerceAtLeast(0f)))
                    }
                    jitterBand.close()

                    // Close area fill under ping curve
                    fillPath.lineTo((validSamples.size - 1) * stepX, padTop + chartH)
                    fillPath.close()

                    // Draw jitter envelope first
                    drawPath(path = jitterBand, color = PulseCyan.copy(alpha = 0.16f))

                    // Draw area fill
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(PulseHealthy.copy(alpha = 0.28f), Color.Transparent),
                            startY = padTop,
                            endY = padTop + chartH
                        )
                    )

                    // Draw Packet Loss vertical markers
                    validSamples.forEachIndexed { idx, s ->
                        if (s.lossPercent > 0f) {
                            val x = idx * stepX
                            drawLine(
                                color = PulseAlert.copy(alpha = 0.65f),
                                start = Offset(x, padTop),
                                end = Offset(x, padTop + chartH),
                                strokeWidth = 2.dp.toPx()
                            )
                            drawCircle(
                                color = PulseAlert,
                                radius = 3.5.dp.toPx(),
                                center = Offset(x, yFor(s.pingMs))
                            )
                        }
                    }

                    // Draw crisp Ping stroke
                    drawPath(
                        path = pingPath,
                        color = PulseHealthy,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // Latest point pulse dot
                    val last = validSamples.last()
                    val lastX = (validSamples.size - 1) * stepX
                    val lastY = yFor(last.pingMs)
                    drawCircle(color = PulseHealthy.copy(alpha = 0.3f), radius = 8.dp.toPx(), center = Offset(lastX, lastY))
                    drawCircle(color = PulseHealthy, radius = 3.5.dp.toPx(), center = Offset(lastX, lastY))
                }
            }

            Spacer(Modifier.height(10.dp))
            val peak = remember(validSamples) { validSamples.maxOfOrNull { it.pingMs }?.toInt() }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendChip(color = PulseHealthy, label = strings.sparklineLegendPing)
                LegendChip(color = PulseCyan, label = strings.sparklineLegendJitter)
                LegendChip(color = PulseAlert, label = strings.sparklineLegendLoss)
                Spacer(Modifier.weight(1f))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = if (peak == null) "MAX -- ms" else "MAX $peak ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextTertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendChip(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}

@Composable
fun EthernetDropAlertBanner(
    alert: EthernetAlertState,
    strings: AppStrings,
    onRecheck: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = alert.isCurrentlyDropped || alert.showRecoveryBanner
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically(),
        exit = fadeOut() + slideOutVertically(),
        modifier = modifier
    ) {
        val isDrop = alert.isCurrentlyDropped
        val container = if (isDrop) PulseAlertContainer else PulseHealthyContainer
        val accent = if (isDrop) PulseAlert else PulseHealthy
        val icon = if (isDrop) Icons.Rounded.Warning else Icons.Rounded.CheckCircle

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ethernet_drop_banner"),
            color = container,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(imageVector = icon, contentDescription = strings.ethernetDropTitle, tint = accent, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.ethernetDropTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = accent
                    )
                    val subtitle = if (isDrop) {
                        strings.ethernetDropActive
                    } else {
                        val secs = (alert.lastRecoveryDurationMs / 1000L).coerceAtLeast(1L)
                        "${strings.ethernetDropRecovered} \u2066(${secs}s)\u2069"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (isDrop) {
                    TextButton(
                        onClick = onRecheck,
                        modifier = Modifier.testTag("ethernet_recheck_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.recheck, color = accent)
                    }
                } else {
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("ethernet_dismiss_btn")) {
                        Icon(Icons.Rounded.Close, contentDescription = strings.dismiss, tint = accent, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun TelemetryStatTile(
    label: String,
    value: String,
    unit: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = ObsidianSurfaceVariant.copy(alpha = 0.8f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ObsidianOutlineSubtle)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(4.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = TelemetryMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    if (unit.isNotEmpty()) {
                        Text(
                            text = unit,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextTertiary,
                            modifier = Modifier.padding(bottom = 2.dp),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ObsidianSectionCard(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = ObsidianSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, ObsidianOutlineSubtle)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                if (trailing != null) {
                    Spacer(Modifier.width(8.dp))
                    trailing()
                }
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
fun StatusBadgePill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    showIcon: Boolean = false,
    forceLtr: Boolean = false
) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(99.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showIcon) {
                Icon(Icons.Rounded.Cable, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
            } else {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
            }
            if (forceLtr) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = color,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Compact 165Hz Canvas sparkline plotting discrete RTT samples (ms) and red packet-loss markers.
 */
@Composable
fun LivePingSparkline(
    samplesMs: List<Int>,
    lostIndices: List<Int> = emptyList(),
    modifier: Modifier = Modifier
) {
    val linePath = remember { Path() }
    val validSamples = remember(samplesMs) {
        samplesMs.filter { it > 0 && it != 999 }
    }
    val bounds = remember(validSamples) {
        val maxVal = (validSamples.maxOrNull() ?: 100).coerceAtLeast(80).toFloat()
        val minVal = (validSamples.minOrNull() ?: 0).coerceAtLeast(0).toFloat()
        val range = (maxVal - minVal).coerceAtLeast(20f)
        Triple(minVal, maxVal, range)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
            .graphicsLayer()
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianSurfaceVariant.copy(alpha = 0.45f))
    ) {
        if (validSamples.size < 2) return@Canvas
        val (minVal, _, range) = bounds
        val stepX = size.width / (validSamples.size - 1).coerceAtLeast(1)

        // Mid reference hairline
        drawLine(
            color = ObsidianOutline,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = 1.dp.toPx()
        )

        linePath.reset()
        validSamples.forEachIndexed { i, ms ->
            val x = i * stepX
            val normalized = (ms - minVal) / range
            val y = size.height - (normalized * (size.height - 16f)) - 8f
            if (i == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
        }

        drawPath(
            path = linePath,
            color = PulseCyan,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )

        // Packet loss dots
        val dotR = 4.dp.toPx()
        val dotY = 10.dp.toPx()
        lostIndices.forEach { idx ->
            val x = (idx * stepX).coerceIn(0f, size.width)
            drawCircle(
                color = PulseAlert,
                radius = dotR,
                center = Offset(x, dotY)
            )
        }
    }
}
