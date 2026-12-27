package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.model.CheckStatus
import com.example.core.model.CompareSlot
import com.example.core.model.ComparisonVerdict
import com.example.core.model.DiagnosticGrade
import com.example.core.model.FixActionTarget
import com.example.core.model.FullDiagnosticResult
import com.example.core.model.RecommendedFixCard
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianOutlineSubtle
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.PulseAlert
import com.example.ui.theme.PulseAlertContainer
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseCyanContainer
import com.example.ui.theme.PulseHealthy
import com.example.ui.theme.PulseHealthyContainer
import com.example.ui.theme.PulseWarning
import com.example.ui.theme.PulseWarningContainer
import com.example.ui.theme.TelemetryMonoFamily
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@Composable
fun FullScanHeroCard(
    isArabic: Boolean,
    isScanning: Boolean,
    scanStepMessage: String,
    result: FullDiagnosticResult?,
    comparison: ComparisonVerdict?,
    isActiveTab: Boolean,
    onRunFullScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gradeAccent = when (result?.overallGrade) {
        DiagnosticGrade.A_PLUS, DiagnosticGrade.A -> PulseHealthy
        DiagnosticGrade.B -> PulseCyan
        DiagnosticGrade.C -> PulseWarning
        DiagnosticGrade.D, DiagnosticGrade.F -> PulseAlert
        null -> PulseHealthy
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, gradeAccent.copy(alpha = 0.45f)),
        color = ObsidianSurface
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            gradeAccent.copy(alpha = 0.14f),
                            ObsidianSurface,
                            PulseCyan.copy(alpha = 0.08f)
                        )
                    )
                )
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isArabic) "التشخيص والإصلاح الشامل" else "Full Diagnostic & Auto-Fix",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isArabic) {
                                "فحص فعلي للبوابة والإنترنت وDNS وMTU — بدون روت وبدون VPN"
                            } else {
                                "Real gateway, latency, DNS & MTU scan — zero-root, VPN optional"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    if (result != null) {
                        Surface(
                            color = gradeAccent.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, gradeAccent.copy(alpha = 0.6f))
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = result.overallGrade.label,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = TelemetryMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = gradeAccent,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Quick Cable vs Wi-Fi 7 winner badge if both snapshots exist
                if (comparison?.winner != null) {
                    val winnerColor = if (comparison.winner == CompareSlot.ETHERNET) PulseHealthy else PulseCyan
                    Surface(
                        color = winnerColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, winnerColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = winnerColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isArabic) comparison.headlineAr else comparison.headlineEn,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = winnerColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (comparison.staleTimeWarning) {
                                StatusBadgePill(
                                    text = if (isArabic) ">30 د" else ">30m",
                                    color = PulseWarning
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onRunFullScan,
                    enabled = !isScanning,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PulseHealthy,
                        contentColor = OnAccentDark
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("full_scan_autofix_btn")
                ) {
                    if (isScanning && isActiveTab) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = OnAccentDark
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = scanStepMessage.ifBlank { if (isArabic) "جاري الفحص..." else "Scanning..." },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (isScanning) {
                        Text(if (isArabic) "جاري الفحص..." else "Scanning...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isArabic) "افحص وأصلح الكل" else "Scan & Auto-Fix All",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DiagnosticReportViewerCard(
    result: FullDiagnosticResult,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(true) }
    var copiedNotice by remember { mutableStateOf(false) }
    val reportText = if (isArabic) result.reportTextAr else result.reportTextEn

    ObsidianSectionCard(
        title = if (isArabic) "التقرير التشخيصي الكامل" else "Full Diagnostic Report",
        subtitle = if (isArabic) "جاهز للنسخ والمشاركة بأرقام LTR دقيقة" else "Structured report ready to copy or share",
        trailing = {
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.testTag("toggle_report_btn")
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = PulseCyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (expanded) (if (isArabic) "إخفاء" else "Hide") else (if (isArabic) "عرض" else "Show"),
                    color = PulseCyan
                )
            }
        },
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("AstraPulse Report", reportText))
                    copiedNotice = true
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PulseCyan,
                    contentColor = OnAccentDark
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("copy_report_btn")
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (copiedNotice) {
                        if (isArabic) "تم النسخ ✓" else "Copied ✓"
                    } else {
                        if (isArabic) "نسخ التقرير الكامل" else "Copy Full Report"
                    },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "AstraPulse Diagnostic Report")
                        putExtra(Intent.EXTRA_TEXT, reportText)
                    }
                    context.startActivity(
                        Intent.createChooser(
                            sendIntent,
                            if (isArabic) "مشاركة التقرير" else "Share Report"
                        )
                    )
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ObsidianOutline),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("share_report_btn")
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isArabic) "مشاركة التقرير" else "Share")
            }
        }

        AnimatedVisibility(visible = expanded) {
            Surface(
                color = ObsidianSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ObsidianOutlineSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = reportText,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
fun PrioritizedFixCardList(
    fixes: List<RecommendedFixCard>,
    isArabic: Boolean,
    onOpenSettings: (FixActionTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    if (fixes.isEmpty()) return
    ObsidianSectionCard(
        title = if (isArabic) "إصلاحات مطلوبة ومقترحة (${fixes.size})" else "Prioritized Action Cards (${fixes.size})",
        subtitle = if (isArabic) "تظهر فقط عند رصد مشكلة فعلية مع اختصار مباشر للإعدادات" else "Shown only for detected faults with 1-tap Settings shortcuts",
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fixes.forEach { fix ->
                val (accent, bg, icon) = when (fix.severity) {
                    CheckStatus.FAIL -> Triple(PulseAlert, PulseAlertContainer.copy(alpha = 0.65f), Icons.Rounded.ErrorOutline)
                    CheckStatus.WARN -> Triple(PulseWarning, PulseWarningContainer.copy(alpha = 0.6f), Icons.Rounded.Warning)
                    CheckStatus.PASS -> Triple(PulseHealthy, PulseHealthyContainer.copy(alpha = 0.55f), Icons.Rounded.CheckCircle)
                }
                Surface(
                    color = bg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("fix_card_${fix.id}")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (isArabic) fix.titleAr else fix.titleEn,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = accent,
                                modifier = Modifier.weight(1f)
                            )
                            StatusBadgePill(text = "P${fix.priority}", color = accent, forceLtr = true)
                        }
                        Text(
                            text = if (isArabic) fix.adviceAr else fix.adviceEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val target = fix.actionTarget
                        if (target != null) {
                            Button(
                                onClick = { onOpenSettings(target) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = OnAccentDark
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("fix_action_${fix.id}")
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isArabic) (fix.actionLabelAr ?: "فتح الإعدادات") else (fix.actionLabelEn ?: "Open Settings"),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
