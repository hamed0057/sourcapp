package com.sourcvpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sourcvpn.app.data.model.DiagnosticReport
import com.sourcvpn.app.data.model.DiagnosticStatus
import com.sourcvpn.app.data.model.DiagnosticStepResult
import com.sourcvpn.app.ui.theme.AmberWarn
import com.sourcvpn.app.ui.theme.CoralError
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.SkyCyan

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    report: DiagnosticReport,
    onBack: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onShareReportImage: () -> Unit,
    onOpenApnGuide: () -> Unit
) {
    LaunchedEffect(Unit) {
        if (report.steps.isEmpty() && !report.isRunning) {
            onRunDiagnostics()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("چرا وصل نمی‌شم؟", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "بازگشت")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Context Snapshot Banner
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "بررسی مرحله‌به‌مرحله به زبان ساده",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MintEmerald
                    )
                    Text(
                        text = "اشتراک: ${report.subscriptionName.ifBlank { "—" }}  ·  سرور: ${report.serverName.ifBlank { "—" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (report.subscriptionQuotaSummary.isNotBlank()) {
                        Text(
                            text = "حجم: ${report.subscriptionQuotaSummary}  ·  شبکه: ${report.networkTypeFa}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (report.exitLocationDisplayFa.isNotBlank()) {
                        Text(
                            text = "موقعیت خروجی: ${report.exitLocationDisplayFa}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = SkyCyan
                        )
                    }
                }
            }

            // 4 Separate Diagnostic Steps
            report.steps.forEach { step ->
                DiagnosticStepCard(step = step)
            }

            // Overall Verdict Card
            if (!report.isRunning && report.overallSummaryFa.isNotBlank()) {
                val hasFailure = report.steps.any { it.status == DiagnosticStatus.FAILED }
                val accent = if (hasFailure) AmberWarn else MintEmerald

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "نتیجه نهایی عیب‌یابی",
                            style = MaterialTheme.typography.labelLarge,
                            color = accent
                        )
                        Text(
                            text = report.overallSummaryFa,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = report.recommendedActionFa,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Share Diagnostic Report Card via System Share Sheet
                Button(
                    onClick = onShareReportImage,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MintEmerald,
                        contentColor = Color(0xFF04221B)
                    )
                ) {
                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "اشتراک‌گذاری تصویر گزارش عیب‌یابی",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = onOpenApnGuide,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.SimCard, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("آموزش تنظیم APN", style = MaterialTheme.typography.labelMedium)
                }
            }

            // Re-run button
            OutlinedButton(
                onClick = onRunDiagnostics,
                enabled = !report.isRunning,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (report.isRunning) "در حال بررسی..." else "اجرای مجدد بررسی")
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun DiagnosticStepCard(step: DiagnosticStepResult) {
    val (color, badgeLabel) = when (step.status) {
        DiagnosticStatus.PASSED -> MintEmerald to "سالم"
        DiagnosticStatus.WARNING -> AmberWarn to "هشدار"
        DiagnosticStatus.FAILED -> CoralError to "مشکل"
        DiagnosticStatus.RUNNING -> SkyCyan to "در حال بررسی"
        DiagnosticStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant to "در انتظار"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                when (step.status) {
                    DiagnosticStatus.RUNNING -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = color
                    )
                    DiagnosticStatus.PASSED -> Icon(Icons.Rounded.CheckCircle, null, tint = color, modifier = Modifier.size(20.dp))
                    DiagnosticStatus.WARNING -> Icon(Icons.Rounded.WarningAmber, null, tint = color, modifier = Modifier.size(20.dp))
                    DiagnosticStatus.FAILED -> Icon(Icons.Rounded.Cancel, null, tint = color, modifier = Modifier.size(20.dp))
                    DiagnosticStatus.PENDING -> Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(color.copy(alpha = 0.4f))
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = step.titleFa,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = color.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = color,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = step.summaryFa,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (step.tipFa.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = "پیشنهاد: ${step.tipFa}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
