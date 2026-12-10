package com.sourcvpn.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.sourcvpn.app.R
import com.sourcvpn.app.core.ExitLocationResolver
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.data.model.SubscriptionGroup
import com.sourcvpn.app.data.model.VpnConnectionState
import com.sourcvpn.app.data.model.VpnRuntimeStatus
import com.sourcvpn.app.ui.i18n.LocalAppStrings
import com.sourcvpn.app.ui.theme.AmberWarn
import com.sourcvpn.app.ui.theme.CoralError
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.NeonMagenta
import com.sourcvpn.app.ui.theme.PurpleAccent
import com.sourcvpn.app.ui.theme.SkyCyan
import com.sourcvpn.app.ui.viewmodel.MainUiState
import com.sourcvpn.app.util.CountryDetector
import com.sourcvpn.app.util.JalaliCalendar
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    uiState: MainUiState,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onImportClipboard: () -> Unit,
    onScanQr: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onRefreshSubscription: (String) -> Unit,
    onAcceptNewStaticLocation: () -> Unit
) {
    val strings = LocalAppStrings.current
    val vpnStatus = uiState.vpnStatus
    val selectedServer = uiState.selectedServer
    val selectedSub = uiState.selectedSubscription
    val lifecycleOwner = LocalLifecycleOwner.current

    // Battery-friendly session timer: ticks ONLY while UI is visible (STARTED/RESUMED)
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycleOwner, vpnStatus.isConnected, vpnStatus.connectedSinceMillis) {
        if (vpnStatus.isConnected && vpnStatus.connectedSinceMillis > 0L) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    nowMillis = System.currentTimeMillis()
                    delay(1000)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Sleek Brand Header featuring the SourcVPN Neon Emblem
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .border(
                            width = 1.5.dp,
                            brush = Brush.linearGradient(listOf(SkyCyan, PurpleAccent, NeonMagenta)),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.sourcvpn_logo),
                        contentDescription = "SourcVPN",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "SourcVPN",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = strings.homeTagline,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (selectedSub?.isStaticIp == true || vpnStatus.isStaticIpLocked) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = strings.staticIpBadge,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(30.dp))

        // Upgraded Neon Connect Hero Button
        ConnectHeroButton(
            vpnStatus = vpnStatus,
            hasServer = selectedServer != null,
            onClick = {
                if (vpnStatus.isActiveOrBusy) onDisconnectClick() else onConnectClick()
            }
        )

        Spacer(Modifier.height(16.dp))

        // Verified Traffic Status Pill & Session Timer
        StatusPillBanner(
            vpnStatus = vpnStatus,
            connectedDurationMillis = if (vpnStatus.isConnected && vpnStatus.connectedSinceMillis > 0L) {
                (nowMillis - vpnStatus.connectedSinceMillis).coerceAtLeast(0L)
            } else 0L,
            onDiagnoseClick = onOpenDiagnostics
        )

        // Live Speed & Verified Exit Country+City Card when connected
        if (vpnStatus.isConnected) {
            Spacer(Modifier.height(16.dp))
            LiveTelemetryCard(
                vpnStatus = vpnStatus,
                onAcceptNewStaticLocation = onAcceptNewStaticLocation
            )
        }

        Spacer(Modifier.height(22.dp))

        // Selected Server Card OR Clean Onboarding Card
        if (selectedServer != null) {
            val effectivePing = if (vpnStatus.activeServerId == selectedServer.id &&
                vpnStatus.verifiedLatencyMs != null &&
                vpnStatus.verifiedLatencyMs > 0
            ) {
                vpnStatus.verifiedLatencyMs
            } else {
                selectedServer.lastPingMs
            }
            SelectedServerCard(
                server = selectedServer,
                displayPingMs = effectivePing,
                isStaticIp = selectedSub?.isStaticIp == true,
                onClick = onOpenSubscriptions
            )
        } else {
            EmptyOnboardingCard(
                isImporting = uiState.isImporting,
                onImportClipboard = onImportClipboard,
                onScanQr = onScanQr
            )
        }

        // Active Subscription Volume & Shamsi Expiry Card
        if (selectedSub != null && !selectedSub.isStandalone) {
            Spacer(Modifier.height(14.dp))
            ActiveSubscriptionQuotaCard(
                subscription = selectedSub,
                isRefreshing = uiState.refreshingSubIds.contains(selectedSub.id),
                onRefresh = { onRefreshSubscription(selectedSub.id) }
            )
        }

        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun ConnectHeroButton(
    vpnStatus: VpnRuntimeStatus,
    hasServer: Boolean,
    onClick: () -> Unit
) {
    val accentColor by animateColorAsState(
        targetValue = when (vpnStatus.state) {
            VpnConnectionState.CONNECTED_VERIFIED -> MintEmerald
            VpnConnectionState.CONNECTED_NO_TRAFFIC -> AmberWarn
            VpnConnectionState.CONNECTING,
            VpnConnectionState.VERIFYING_TRAFFIC,
            VpnConnectionState.RECONNECTING_STATIC_IP -> SkyCyan
            VpnConnectionState.ERROR -> CoralError
            VpnConnectionState.DISCONNECTED -> if (hasServer) SkyCyan else MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(420),
        label = "accentColor"
    )

    val secondaryRingColor by animateColorAsState(
        targetValue = when (vpnStatus.state) {
            VpnConnectionState.CONNECTED_VERIFIED -> SkyCyan
            VpnConnectionState.CONNECTED_NO_TRAFFIC -> AmberWarn
            VpnConnectionState.ERROR -> CoralError
            else -> NeonMagenta
        },
        animationSpec = tween(420),
        label = "secondaryRing"
    )

    val isBusy = vpnStatus.state == VpnConnectionState.CONNECTING ||
        vpnStatus.state == VpnConnectionState.VERIFYING_TRAFFIC ||
        vpnStatus.state == VpnConnectionState.RECONNECTING_STATIC_IP

    // Battery optimization: pulse ONLY during transient connecting/verifying states
    val pulseScale = if (isBusy) {
        val infiniteTransition = rememberInfiniteTransition(label = "pulse")
        val anim by infiniteTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.09f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseScale"
        )
        anim
    } else {
        1f
    }

    Box(
        modifier = Modifier.size(226.dp),
        contentAlignment = Alignment.Center
    ) {
        // Outer soft neon aura
        Box(
            modifier = Modifier
                .size(220.dp)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = if (vpnStatus.isConnected) 0.30f else 0.16f),
                            secondaryRingColor.copy(alpha = if (vpnStatus.isConnected) 0.10f else 0.08f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Concentric gradient neon halo ring
        Box(
            modifier = Modifier
                .size(182.dp)
                .clip(CircleShape)
                .border(
                    width = 2.dp,
                    brush = Brush.sweepGradient(
                        listOf(
                            accentColor.copy(alpha = 0.85f),
                            secondaryRingColor.copy(alpha = 0.55f),
                            accentColor.copy(alpha = 0.2f),
                            accentColor.copy(alpha = 0.85f)
                        )
                    ),
                    shape = CircleShape
                )
        )

        // Main Interactive Power Core
        Box(
            modifier = Modifier
                .size(154.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        colors = when (vpnStatus.state) {
                            VpnConnectionState.CONNECTED_VERIFIED -> listOf(Color(0xFF0A4E40), Color(0xFF062524))
                            VpnConnectionState.CONNECTED_NO_TRAFFIC -> listOf(Color(0xFF4B350C), Color(0xFF281D0A))
                            VpnConnectionState.ERROR -> listOf(Color(0xFF47161E), Color(0xFF220C12))
                            else -> listOf(
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.surface
                            )
                        }
                    )
                )
                .border(
                    width = 2.5.dp,
                    brush = Brush.linearGradient(
                        listOf(accentColor, secondaryRingColor.copy(alpha = 0.75f))
                    ),
                    shape = CircleShape
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = accentColor,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(44.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = "اتصال",
                        tint = accentColor,
                        modifier = Modifier.size(52.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                val strings = LocalAppStrings.current
                Text(
                    text = when (vpnStatus.state) {
                        VpnConnectionState.DISCONNECTED, VpnConnectionState.ERROR -> strings.connect
                        VpnConnectionState.CONNECTING -> strings.connecting
                        VpnConnectionState.VERIFYING_TRAFFIC -> strings.verifyingTraffic
                        VpnConnectionState.RECONNECTING_STATIC_IP -> strings.reconnecting
                        VpnConnectionState.CONNECTED_VERIFIED -> strings.connected
                        VpnConnectionState.CONNECTED_NO_TRAFFIC -> strings.noTraffic
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = accentColor
                )
            }
        }
    }
}

@Composable
private fun StatusPillBanner(
    vpnStatus: VpnRuntimeStatus,
    connectedDurationMillis: Long,
    onDiagnoseClick: () -> Unit
) {
    val (bg, tint, icon) = when (vpnStatus.state) {
        VpnConnectionState.CONNECTED_VERIFIED -> Triple(
            MintEmerald.copy(alpha = 0.14f),
            MintEmerald,
            Icons.Rounded.VerifiedUser
        )
        VpnConnectionState.CONNECTED_NO_TRAFFIC -> Triple(
            AmberWarn.copy(alpha = 0.16f),
            AmberWarn,
            Icons.Rounded.WarningAmber
        )
        VpnConnectionState.ERROR -> Triple(
            CoralError.copy(alpha = 0.16f),
            CoralError,
            Icons.Rounded.ErrorOutline
        )
        VpnConnectionState.CONNECTING,
        VpnConnectionState.VERIFYING_TRAFFIC,
        VpnConnectionState.RECONNECTING_STATIC_IP -> Triple(
            SkyCyan.copy(alpha = 0.14f),
            SkyCyan,
            Icons.Rounded.Bolt
        )
        VpnConnectionState.DISCONNECTED -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.Shield
        )
    }

    val strings = LocalAppStrings.current
    val pillText = if (strings.language == AppLanguage.FA) {
        vpnStatus.statusDetailFa
    } else {
        when (vpnStatus.state) {
            VpnConnectionState.DISCONNECTED -> strings.disconnectedDefault
            VpnConnectionState.CONNECTING -> strings.connecting
            VpnConnectionState.VERIFYING_TRAFFIC -> strings.verifyingTraffic
            VpnConnectionState.RECONNECTING_STATIC_IP -> strings.reconnecting
            VpnConnectionState.CONNECTED_VERIFIED -> buildString {
                append(strings.connected)
                val ping = vpnStatus.verifiedLatencyMs
                if (ping != null && ping > 0) append(" (${ping} ms)")
            }
            VpnConnectionState.CONNECTED_NO_TRAFFIC -> strings.noTraffic
            VpnConnectionState.ERROR -> vpnStatus.statusDetailFa
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = RoundedCornerShape(50),
            color = bg,
            border = BorderStroke(1.dp, tint.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = pillText,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = tint
                )
            }
        }

        if (vpnStatus.isConnected && connectedDurationMillis > 0L) {
            Spacer(Modifier.height(7.dp))
            Text(
                text = "${strings.sessionDuration}: ${JalaliCalendar.formatDuration(connectedDurationMillis, strings.language)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Contextual troubleshooting shortcut shown ONLY when an active error occurs
        if (vpnStatus.state == VpnConnectionState.CONNECTED_NO_TRAFFIC || vpnStatus.state == VpnConnectionState.ERROR) {
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = onDiagnoseClick,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = AmberWarn.copy(alpha = 0.18f),
                    contentColor = AmberWarn
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.diagnoseIssueBtn, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun LiveTelemetryCard(
    vpnStatus: VpnRuntimeStatus,
    onAcceptNewStaticLocation: () -> Unit
) {
    val strings = LocalAppStrings.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (vpnStatus.staticLocationChanged) AmberWarn.copy(alpha = 0.7f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ArrowDownward, null, tint = MintEmerald, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.downloadLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = JalaliCalendar.formatSpeed(vpnStatus.downloadSpeedBps),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = JalaliCalendar.formatDataSizeShort(vpnStatus.sessionDownloadBytes, strings.language),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(44.dp)
                        .background(MaterialTheme.colorScheme.outline)
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ArrowUpward, null, tint = SkyCyan, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.uploadLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = JalaliCalendar.formatSpeed(vpnStatus.uploadSpeedBps),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = JalaliCalendar.formatDataSizeShort(vpnStatus.sessionUploadBytes, strings.language),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val localizedExitLoc = ExitLocationResolver.formatLocalizedExitLocation(
                countryCode = vpnStatus.exitCountryCode,
                cityRaw = vpnStatus.exitCityRaw,
                fallbackDisplayFa = vpnStatus.exitLocationDisplayFa,
                language = strings.language
            )
            if (localizedExitLoc.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = if (vpnStatus.staticLocationChanged) AmberWarn else MintEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = strings.verifiedExitLocation,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = localizedExitLoc,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (vpnStatus.staticLocationChanged) AmberWarn else MintEmerald
                    )
                }

                if (vpnStatus.isStaticIpLocked && vpnStatus.staticLocationChanged) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AmberWarn.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "${strings.staticLocationChangedPrefix} (${vpnStatus.expectedPinnedLocationFa ?: "—"}).",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarn
                            )
                            FilledTonalButton(
                                onClick = onAcceptNewStaticLocation,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AmberWarn.copy(alpha = 0.22f),
                                    contentColor = AmberWarn
                                )
                            ) {
                                Text(strings.acceptNewLocationBtn, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedServerCard(
    server: ServerConfig,
    displayPingMs: Int?,
    isStaticIp: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(text = server.flagEmoji, fontSize = 24.sp)
            }

            Spacer(Modifier.width(12.dp))

            val strings = LocalAppStrings.current
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.selectedServerLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = server.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = CountryDetector.localizedName(server.countryCode, server.countryNameFa, strings.language),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    Surface(
                        modifier = Modifier.weight(1f, fill = false),
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "${server.protocol.displayName} · ${server.securitySummary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (isStaticIp) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = strings.staticIpBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                PingBadge(pingMs = displayPingMs)
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = strings.changeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveSubscriptionQuotaCard(
    subscription: SubscriptionGroup,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val strings = LocalAppStrings.current
    val lang = strings.language
    val isExpired = JalaliCalendar.isExpired(subscription.expireTimestampSeconds)
    val remainingSentence = JalaliCalendar.formatRemainingVolumeSentence(
        subscription.uploadBytes,
        subscription.downloadBytes,
        subscription.totalBytes,
        lang
    )
    val remainingDaysText = JalaliCalendar.formatRemainingDays(subscription.expireTimestampSeconds, language = lang)
    val expiryDateStr = JalaliCalendar.formatDateNumeric(subscription.expireTimestampSeconds * 1000L, lang)
    val lastUpdatedText = JalaliCalendar.formatRelativeLastUpdated(subscription.lastUpdatedMillis, language = lang)
    val displaySubName = strings.localizeSubscriptionName(subscription.name, subscription.isStandalone, subscription.isCustomName)

    val progressColor = when {
        isExpired -> CoralError
        subscription.totalBytes > 0L && subscription.remainingProgress < 0.15f -> CoralError
        subscription.totalBytes > 0L && subscription.remainingProgress < 0.35f -> AmberWarn
        else -> MintEmerald
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(15.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displaySubName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${strings.lastUpdatePrefix} $lastUpdatedText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.width(8.dp))

                FilledTonalButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.updatingSubBtn,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false
                        )
                    } else {
                        Text(
                            text = strings.updateSubBtn,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = remainingSentence,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )

            if (subscription.totalBytes > 0L) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { subscription.remainingProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    color = progressColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = remainingDaysText,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = if (isExpired) CoralError else MaterialTheme.colorScheme.secondary
                )
                if (subscription.expireTimestampSeconds > 0L) {
                    Text(
                        text = "${strings.expiryPrefix} $expiryDateStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyOnboardingCard(
    isImporting: Boolean,
    onImportClipboard: () -> Unit,
    onScanQr: () -> Unit
) {
    val strings = LocalAppStrings.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, SkyCyan.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = strings.emptyOnboardingTitle,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = strings.emptyOnboardingBody,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onImportClipboard,
                    enabled = !isImporting,
                    modifier = Modifier.weight(1.28f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MintEmerald, contentColor = Color(0xFF04221B))
                ) {
                    Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = strings.importFromClipboard,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onScanQr,
                    enabled = !isImporting,
                    modifier = Modifier.weight(0.78f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = strings.scanQr,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun PingBadge(pingMs: Int?) {
    val strings = LocalAppStrings.current
    val (text, color) = when {
        pingMs == null -> "—" to MaterialTheme.colorScheme.onSurfaceVariant
        pingMs < 0 -> strings.pingOffline to CoralError
        pingMs <= 250 -> "${strings.formatDigits(pingMs)} ms" to MintEmerald
        pingMs <= 600 -> "${strings.formatDigits(pingMs)} ms" to AmberWarn
        else -> "${strings.formatDigits(pingMs)} ms" to CoralError
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
