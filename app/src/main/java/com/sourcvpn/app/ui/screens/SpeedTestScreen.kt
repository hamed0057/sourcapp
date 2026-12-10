package com.sourcvpn.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sourcvpn.app.core.ExitLocationResolver
import com.sourcvpn.app.data.model.SpeedTestPhase
import com.sourcvpn.app.data.model.SpeedTestResult
import com.sourcvpn.app.ui.i18n.LocalAppStrings
import com.sourcvpn.app.ui.theme.AmberWarn
import com.sourcvpn.app.ui.theme.CoralError
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.PurpleAccent
import com.sourcvpn.app.ui.theme.SkyCyan
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedTestScreen(
    result: SpeedTestResult,
    isVpnConnected: Boolean,
    activeServerName: String,
    onBack: () -> Unit,
    onStartTest: () -> Unit,
    onStopTest: () -> Unit
) {
    val strings = LocalAppStrings.current
    val isRunning = result.phase == SpeedTestPhase.PING ||
        result.phase == SpeedTestPhase.DOWNLOAD ||
        result.phase == SpeedTestPhase.UPLOAD

    DisposableEffect(Unit) {
        onDispose {
            onStopTest()
        }
    }

    val animatedGauge by animateFloatAsState(
        targetValue = (result.currentGaugeMbps / 100.0).toFloat().coerceIn(0f, 1f),
        animationSpec = tween(250),
        label = "speedGauge"
    )

    val phaseText = when (result.phase) {
        SpeedTestPhase.IDLE -> strings.speedPhaseIdle
        SpeedTestPhase.PING -> strings.speedPhasePing
        SpeedTestPhase.DOWNLOAD -> strings.speedPhaseDownload
        SpeedTestPhase.UPLOAD -> strings.speedPhaseUpload
        SpeedTestPhase.DONE -> strings.speedPhaseDone
        SpeedTestPhase.ERROR -> strings.speedPhaseError
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.speedTestTitle, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.back)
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
                .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Mode Badge (VPN vs Direct)
            Surface(
                shape = RoundedCornerShape(50),
                color = if (isVpnConnected) MintEmerald.copy(alpha = 0.14f) else SkyCyan.copy(alpha = 0.14f),
                border = BorderStroke(
                    1.dp,
                    if (isVpnConnected) MintEmerald.copy(alpha = 0.45f) else SkyCyan.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (isVpnConnected) MintEmerald else SkyCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isVpnConnected) strings.speedViaVpnFmt(activeServerName) else strings.speedDirectMode,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isVpnConnected) MintEmerald else SkyCyan
                    )
                }
            }

            // Speedometer Arc Gauge
            Box(
                modifier = Modifier.size(230.dp),
                contentAlignment = Alignment.Center
            ) {
                val trackColor = MaterialTheme.colorScheme.surfaceVariant
                val arcColors = if (result.phase == SpeedTestPhase.UPLOAD) {
                    listOf(SkyCyan, PurpleAccent)
                } else {
                    listOf(SkyCyan, MintEmerald)
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 18.dp.toPx()
                    val pad = strokeWidth / 2f + 8.dp.toPx()
                    val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                    val topLeft = Offset(pad, pad)

                    drawArc(
                        color = trackColor,
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    drawArc(
                        brush = Brush.sweepGradient(arcColors),
                        startAngle = 135f,
                        sweepAngle = 270f * animatedGauge,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = String.format(Locale.US, "%.1f", result.currentGaugeMbps),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Mbps",
                        style = MaterialTheme.typography.titleSmall,
                        color = MintEmerald
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = phaseText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isRunning) {
                LinearProgressIndicator(
                    progress = { result.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(7.dp)),
                    color = MintEmerald,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
            }

            // Quality Verdict Banner (shown on DONE)
            if (result.phase == SpeedTestPhase.DONE && result.qualityRatingKey.isNotBlank()) {
                val (qualityText, qualityColor) = when (result.qualityRatingKey) {
                    "EXCELLENT" -> strings.speedQualityExcellent to MintEmerald
                    "GOOD" -> strings.speedQualityGood to SkyCyan
                    "FAIR" -> strings.speedQualityFair to AmberWarn
                    else -> strings.speedQualityWeak to CoralError
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = qualityColor.copy(alpha = 0.13f),
                    border = BorderStroke(1.dp, qualityColor.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Verified, null, tint = qualityColor, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.speedQualityTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = qualityColor
                            )
                            Text(
                                text = qualityText,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Metrics 2x2 Grid
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SpeedMetricTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.ArrowDownward,
                    label = strings.downloadLabel,
                    value = if (result.downloadMbps > 0.0) "${String.format(Locale.US, "%.1f", result.downloadMbps)} Mbps" else "—",
                    accent = MintEmerald
                )
                SpeedMetricTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.ArrowUpward,
                    label = strings.uploadLabel,
                    value = if (result.uploadMbps > 0.0) "${String.format(Locale.US, "%.1f", result.uploadMbps)} Mbps" else "—",
                    accent = PurpleAccent
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SpeedMetricTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.NetworkPing,
                    label = strings.speedPingLabel,
                    value = result.pingMs?.let { "${strings.formatDigits(it)} ms" } ?: "—",
                    accent = SkyCyan
                )
                SpeedMetricTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Timeline,
                    label = strings.speedJitterLabel,
                    value = result.jitterMs?.let { "${strings.formatDigits(it)} ms" } ?: "—",
                    accent = AmberWarn
                )
            }

            // Exit Location Info (Country + City ONLY, no raw IP)
            val localizedSpeedLoc = ExitLocationResolver.formatLocalizedExitLocation(
                countryCode = result.exitCountryCode,
                cityRaw = result.exitCityRaw,
                fallbackDisplayFa = result.exitLocationDisplayFa,
                language = strings.language
            )
            if (localizedSpeedLoc.isNotBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.speedTestedLoc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = localizedSpeedLoc,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MintEmerald
                        )
                    }
                }
            }

            // Error Box
            if (!result.errorMessageFa.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CoralError.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, CoralError.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = result.errorMessageFa,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralError,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Start / Stop Button
            Button(
                onClick = { if (isRunning) onStopTest() else onStartTest() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRunning) CoralError else MintEmerald,
                    contentColor = if (isRunning) Color.White else Color(0xFF04221B)
                )
            ) {
                Icon(
                    imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isRunning) strings.speedStopBtn else strings.speedStartBtn,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }

            Text(
                text = strings.speedFooterNote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SpeedMetricTile(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
