package com.sourcvpn.app.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import com.sourcvpn.app.core.ConfigSerializer
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.data.model.SubscriptionGroup
import com.sourcvpn.app.ui.i18n.LocalAppStrings
import com.sourcvpn.app.ui.theme.AmberWarn
import com.sourcvpn.app.ui.theme.CoralError
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.SkyCyan
import com.sourcvpn.app.ui.viewmodel.MainUiState
import com.sourcvpn.app.util.CountryDetector
import com.sourcvpn.app.util.JalaliCalendar
import com.sourcvpn.app.util.QrCodeGenerator

@Composable
fun SubscriptionsScreen(
    uiState: MainUiState,
    onImportClipboard: () -> Unit,
    onScanQr: () -> Unit,
    onManualImport: (rawText: String, customName: String?) -> Unit,
    onRefreshSubscription: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onTestAll: () -> Unit,
    onTestSubscription: (String) -> Unit,
    onTestSingle: (ServerConfig) -> Unit,
    onToggleSortByPing: () -> Unit,
    onToggleOnlyFavorites: () -> Unit,
    onToggleExpanded: (String) -> Unit,
    onSelectServer: (ServerConfig) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRenameSubscription: (String, String) -> Unit,
    onSetStaticIp: (String, Boolean) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onEditServer: (ServerConfig) -> Unit,
    onDeleteServer: (String) -> Unit,
    onCopyToast: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var showManualAddDialog by remember { mutableStateOf(false) }
    var renameTargetSub by remember { mutableStateOf<SubscriptionGroup?>(null) }
    var deleteTargetSub by remember { mutableStateOf<SubscriptionGroup?>(null) }
    var shareTargetSub by remember { mutableStateOf<SubscriptionGroup?>(null) }
    var shareTargetServer by remember { mutableStateOf<ServerConfig?>(null) }

    val subscriptions = uiState.persisted.subscriptions
    val allServers = uiState.persisted.servers

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Header + Refresh All / Manual Add
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = strings.subsTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ) {
                    Text(
                        text = strings.subsCountFmt(subscriptions.size, allServers.size),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = onRefreshAll,
                    shape = RoundedCornerShape(12.dp),
                    color = SkyCyan.copy(alpha = 0.13f),
                    border = BorderStroke(1.dp, SkyCyan.copy(alpha = 0.28f)),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Sync,
                            contentDescription = strings.refreshAllDesc,
                            tint = SkyCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Surface(
                    onClick = { showManualAddDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = strings.manualAddDesc,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Primary Import Bar: Clipboard + QR
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onImportClipboard,
                enabled = !uiState.isImporting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1.3f)
                    .height(44.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MintEmerald,
                    contentColor = Color(0xFF04221B)
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (uiState.isImporting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF04221B))
                } else {
                    Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(strings.importFromClipboard, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false)
            }

            OutlinedButton(
                onClick = onScanQr,
                enabled = !uiState.isImporting,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(0.9f)
                    .height(44.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Rounded.QrCodeScanner, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text(strings.scanQr, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, softWrap = false)
            }
        }

        Spacer(Modifier.height(10.dp))

        // Action & Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onTestAll,
                shape = RoundedCornerShape(11.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                modifier = Modifier.height(34.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (uiState.isTestingAll) AmberWarn.copy(alpha = 0.2f) else SkyCyan.copy(alpha = 0.16f),
                    contentColor = if (uiState.isTestingAll) AmberWarn else SkyCyan
                )
            ) {
                if (uiState.isTestingAll) {
                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = AmberWarn)
                    Spacer(Modifier.width(6.dp))
                    Text("${strings.testingPrefix} ${uiState.testingProgressText}", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                } else {
                    Icon(Icons.Rounded.NetworkCheck, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(strings.testAllBtn, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false)
                }
            }

            FilterChip(
                selected = uiState.sortByPing,
                onClick = onToggleSortByPing,
                shape = RoundedCornerShape(11.dp),
                label = { Text(strings.sortByPing, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                leadingIcon = {
                    Icon(Icons.AutoMirrored.Rounded.Sort, null, modifier = Modifier.size(15.dp))
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MintEmerald.copy(alpha = 0.2f),
                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                )
            )

            FilterChip(
                selected = uiState.onlyFavorites,
                onClick = onToggleOnlyFavorites,
                shape = RoundedCornerShape(11.dp),
                label = { Text(strings.favoritesOnly, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                leadingIcon = {
                    Icon(
                        if (uiState.onlyFavorites) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        null,
                        modifier = Modifier.size(15.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = AmberWarn.copy(alpha = 0.2f),
                    selectedLabelColor = AmberWarn,
                    selectedLeadingIconColor = AmberWarn
                )
            )
        }

        Spacer(Modifier.height(10.dp))

        if (uiState.onlyFavorites) {
            // Favorites mode: Hide ALL subscription cards & display ONLY favorited configs directly!
            val subMap = subscriptions.associateBy { it.id }
            val favServersRaw = allServers.filter { it.isFavorite }
            val favServers = if (uiState.sortByPing) {
                favServersRaw.sortedWith(
                    compareBy<ServerConfig>(
                        { it.lastPingMs == null || it.lastPingMs < 0 },
                        { if ((it.lastPingMs ?: Int.MAX_VALUE) > 0) it.lastPingMs else Int.MAX_VALUE }
                    )
                )
            } else {
                favServersRaw
            }

            if (favServers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.StarOutline,
                            contentDescription = null,
                            tint = AmberWarn.copy(alpha = 0.65f),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = strings.emptyFavoritesTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = strings.emptyFavoritesBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(favServers, key = { it.id }) { server ->
                        val parentSub = subMap[server.subscriptionId]
                        ServerRowItem(
                            server = server,
                            isSelected = server.id == uiState.selectedServer?.id,
                            isPinnedStaticIp = parentSub?.isStaticIp == true && parentSub.pinnedServerId == server.id,
                            isTesting = uiState.testingServerIds.contains(server.id),
                            allowDelete = parentSub?.isStandalone == true,
                            onSelect = { onSelectServer(server) },
                            onToggleFavorite = { onToggleFavorite(server.id) },
                            onTestPing = { onTestSingle(server) },
                            onShare = { shareTargetServer = server },
                            onEdit = { onEditServer(server) },
                            onDelete = { onDeleteServer(server.id) }
                        )
                    }
                }
            }
        } else if (subscriptions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = strings.emptySubsTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = strings.emptySubsBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(subscriptions, key = { it.id }) { sub ->
                    val rawServers = allServers.filter { it.subscriptionId == sub.id }
                    val ordered = if (uiState.sortByPing) {
                        rawServers.sortedWith(
                            compareBy<ServerConfig>(
                                { it.lastPingMs == null || it.lastPingMs < 0 },
                                { if ((it.lastPingMs ?: Int.MAX_VALUE) > 0) it.lastPingMs else Int.MAX_VALUE }
                            )
                        )
                    } else {
                        rawServers
                    }

                    SubscriptionCard(
                        subscription = sub,
                        servers = ordered,
                        totalServerCount = rawServers.size,
                        selectedServerId = uiState.selectedServer?.id,
                        isRefreshing = uiState.refreshingSubIds.contains(sub.id),
                        isTestingGroup = uiState.testingSubId == sub.id,
                        testingGroupProgressText = uiState.testingSubProgressText,
                        testingServerIds = uiState.testingServerIds,
                        onToggleExpanded = { onToggleExpanded(sub.id) },
                        onRefresh = { onRefreshSubscription(sub.id) },
                        onTestGroup = { onTestSubscription(sub.id) },
                        onRenameClick = { renameTargetSub = sub },
                        onToggleStaticIp = { onSetStaticIp(sub.id, !sub.isStaticIp) },
                        onShareSubQr = {
                            if (sub.url.isNotBlank()) shareTargetSub = sub
                        },
                        onCopyUrl = {
                            if (sub.url.isNotBlank()) {
                                clipboard.setText(AnnotatedString(sub.url))
                                onCopyToast(strings.subLinkCopied)
                            }
                        },
                        onDeleteClick = { deleteTargetSub = sub },
                        onSelectServer = onSelectServer,
                        onToggleFavorite = onToggleFavorite,
                        onTestSingle = onTestSingle,
                        onShareServer = { shareTargetServer = it },
                        onEditServer = onEditServer,
                        onDeleteServer = onDeleteServer
                    )
                }
            }
        }
    }

    // Manual Add Dialog
    if (showManualAddDialog) {
        ManualImportDialog(
            onDismiss = { showManualAddDialog = false },
            onConfirm = { text, name ->
                showManualAddDialog = false
                onManualImport(text, name)
            }
        )
    }

    // Rename Subscription Dialog
    renameTargetSub?.let { sub ->
        var draft by remember(sub.id) { mutableStateOf(sub.name) }
        AlertDialog(
            onDismissRequest = { renameTargetSub = null },
            title = { Text(strings.renameSubTitle) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(strings.renameSubLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameSubscription(sub.id, draft)
                    renameTargetSub = null
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetSub = null }) { Text(strings.cancel) }
            }
        )
    }

    // Delete Subscription Confirmation
    deleteTargetSub?.let { sub ->
        AlertDialog(
            onDismissRequest = { deleteTargetSub = null },
            title = { Text(strings.deleteSubTitle) },
            text = { Text(strings.deleteSubConfirmFmt(sub.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSubscription(sub.id)
                        deleteTargetSub = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralError)
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetSub = null }) { Text(strings.cancel) }
            }
        )
    }

    // Subscription QR Code + Copy Link Dialog (NEW in v3.6.0)
    shareTargetSub?.let { sub ->
        val subUrl = sub.url
        val qrBitmap = remember(subUrl) { QrCodeGenerator.generateBitmap(subUrl, 640) }
        AlertDialog(
            onDismissRequest = { shareTargetSub = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.shareSubTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MintEmerald.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "SUB",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MintEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.localizeSubscriptionName(sub.name, sub.isStandalone, sub.isCustomName),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (qrBitmap != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = strings.menuSubQrCode,
                                modifier = Modifier
                                    .size(220.dp)
                                    .padding(10.dp)
                            )
                        }
                    }
                    Text(
                        text = strings.shareSubDesc,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(subUrl))
                                onCopyToast(strings.subLinkCopied)
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MintEmerald,
                                contentColor = Color(0xFF04221B)
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = strings.copyLink,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, subUrl)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, strings.shareSubTitle))
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = strings.shareText,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { shareTargetSub = null }) { Text(strings.close) }
            }
        )
    }

    // Quick Share Config Dialog (Live QR Code + Copy Link — reflects edits!)
    shareTargetServer?.let { srv ->
        val shareUri = remember(srv) { ConfigSerializer.serialize(srv) }
        val qrBitmap = remember(shareUri) { QrCodeGenerator.generateBitmap(shareUri, 640) }
        AlertDialog(
            onDismissRequest = { shareTargetServer = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.shareConfigTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SkyCyan.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = srv.protocol.displayName,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = SkyCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = srv.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (qrBitmap != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = strings.shareConfigTitle,
                                modifier = Modifier
                                    .size(220.dp)
                                    .padding(10.dp)
                            )
                        }
                    }
                    Text(
                        text = strings.shareConfigDesc,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = shareUri,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(shareUri))
                                onCopyToast(strings.configLinkCopied)
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MintEmerald,
                                contentColor = Color(0xFF04221B)
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = strings.copyLink,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareUri)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, strings.shareConfigTitle))
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = strings.shareText,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { shareTargetServer = null }) { Text(strings.close) }
            }
        )
    }
}

@Composable
private fun SubscriptionCard(
    subscription: SubscriptionGroup,
    servers: List<ServerConfig>,
    totalServerCount: Int,
    selectedServerId: String?,
    isRefreshing: Boolean,
    isTestingGroup: Boolean,
    testingGroupProgressText: String,
    testingServerIds: Set<String>,
    onToggleExpanded: () -> Unit,
    onRefresh: () -> Unit,
    onTestGroup: () -> Unit,
    onRenameClick: () -> Unit,
    onToggleStaticIp: () -> Unit,
    onShareSubQr: () -> Unit,
    onCopyUrl: () -> Unit,
    onDeleteClick: () -> Unit,
    onSelectServer: (ServerConfig) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onTestSingle: (ServerConfig) -> Unit,
    onShareServer: (ServerConfig) -> Unit,
    onEditServer: (ServerConfig) -> Unit,
    onDeleteServer: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val lang = strings.language
    var menuExpanded by remember { mutableStateOf(false) }

    val hasSelectedServer = selectedServerId != null && servers.any { it.id == selectedServerId }
    val isExpired = JalaliCalendar.isExpired(subscription.expireTimestampSeconds)
    val volumeSentence = JalaliCalendar.formatRemainingVolumeSentence(
        subscription.uploadBytes,
        subscription.downloadBytes,
        subscription.totalBytes,
        lang
    )
    val remainingDays = JalaliCalendar.formatRemainingDays(subscription.expireTimestampSeconds, language = lang)
    val expiryDateStr = JalaliCalendar.formatDateNumeric(subscription.expireTimestampSeconds * 1000L, lang)
    val lastUpdated = JalaliCalendar.formatRelativeLastUpdated(subscription.lastUpdatedMillis, language = lang)
    val displaySubName = strings.localizeSubscriptionName(subscription.name, subscription.isStandalone, subscription.isCustomName)

    val progressColor = when {
        isExpired -> CoralError
        subscription.totalBytes > 0L && subscription.remainingProgress < 0.15f -> CoralError
        subscription.totalBytes > 0L && subscription.remainingProgress < 0.35f -> AmberWarn
        else -> MintEmerald
    }

    val cardBorderColor = when {
        hasSelectedServer -> MintEmerald.copy(alpha = 0.50f)
        subscription.isStaticIp -> SkyCyan.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.82f)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (hasSelectedServer) 1.25.dp else 1.dp,
            color = cardBorderColor
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Card Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpanded() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (subscription.isExpanded) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (subscription.isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = if (subscription.isExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (hasSelectedServer) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MintEmerald)
                            )
                        }
                        Text(
                            text = displaySubName,
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (subscription.isStaticIp) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                            ) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = strings.staticIpBadge,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp).size(11.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = if (subscription.isStandalone) {
                            strings.standaloneCountFmt(totalServerCount)
                        } else {
                            strings.serversUpdatedFmt(totalServerCount, lastUpdated)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.width(6.dp))

                // Per-Subscription / Standalone Group Ping Pill
                Surface(
                    onClick = onTestGroup,
                    shape = RoundedCornerShape(9.dp),
                    color = if (isTestingGroup) AmberWarn.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isTestingGroup) AmberWarn.copy(alpha = 0.48f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                    ),
                    modifier = Modifier.height(29.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isTestingGroup) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(11.dp),
                                strokeWidth = 1.8.dp,
                                color = AmberWarn
                            )
                            Text(
                                text = testingGroupProgressText.ifBlank { strings.pingGroupBtn },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                color = AmberWarn,
                                maxLines = 1,
                                softWrap = false
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.NetworkCheck,
                                contentDescription = strings.pingGroupBtn,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = strings.pingGroupBtn,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (!subscription.isStandalone) {
                    Spacer(Modifier.width(5.dp))
                    Surface(
                        onClick = { if (!isRefreshing) onRefresh() },
                        shape = RoundedCornerShape(9.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, SkyCyan.copy(alpha = 0.25f)),
                        modifier = Modifier.height(29.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(11.dp),
                                    strokeWidth = 1.8.dp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = strings.updatingSubBtn,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            } else {
                                Text(
                                    text = strings.updateSubBtn,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(strings.menuRenameSub) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                            onClick = {
                                menuExpanded = false
                                onRenameClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (subscription.isStaticIp) strings.menuDisableStaticIp else strings.menuEnableStaticIp) },
                            leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                            onClick = {
                                menuExpanded = false
                                onToggleStaticIp()
                            }
                        )
                        if (!subscription.isStandalone) {
                            DropdownMenuItem(
                                text = { Text(strings.menuSubQrCode) },
                                leadingIcon = { Icon(Icons.Rounded.QrCode2, null, tint = SkyCyan) },
                                onClick = {
                                    menuExpanded = false
                                    onShareSubQr()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.menuCopySubLink) },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                onClick = {
                                    menuExpanded = false
                                    onCopyUrl()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(strings.menuDeleteSub, color = CoralError) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = CoralError) },
                            onClick = {
                                menuExpanded = false
                                onDeleteClick()
                            }
                        )
                    }
                }
            }

            // Quota & Expiry
            if (!subscription.isStandalone) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = volumeSentence,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (subscription.totalBytes > 0L) {
                                val pct = (subscription.remainingProgress * 100f).toInt().coerceIn(0, 100)
                                val pctText = if (lang == com.sourcvpn.app.data.model.AppLanguage.FA) {
                                    "${JalaliCalendar.toPersianDigits(pct)}٪"
                                } else {
                                    "$pct%"
                                }
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = progressColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = pctText,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                                        color = progressColor,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(4.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = remainingDays,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = if (isExpired) CoralError else SkyCyan
                            )
                            if (subscription.expireTimestampSeconds > 0L) {
                                Text(
                                    text = "${strings.expiryPrefix} $expiryDateStr",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (subscription.totalBytes > 0L) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { subscription.remainingProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(7.dp)),
                                color = progressColor,
                                trackColor = MaterialTheme.colorScheme.surface,
                                strokeCap = StrokeCap.Round
                            )
                        }

                        if (!subscription.lastError.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.WarningAmber, null, tint = AmberWarn, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "${subscription.lastError} ${strings.subErrorKeptOldSuffix}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberWarn
                                )
                            }
                        }
                    }
                }
            }

            // Expandable Server Rows
            AnimatedVisibility(visible = subscription.isExpanded) {
                Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (servers.isEmpty()) {
                        Text(
                            text = strings.noServersMatchFilter,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    } else {
                        servers.forEach { server ->
                            ServerRowItem(
                                server = server,
                                isSelected = server.id == selectedServerId,
                                isPinnedStaticIp = subscription.isStaticIp && subscription.pinnedServerId == server.id,
                                isTesting = testingServerIds.contains(server.id),
                                allowDelete = subscription.isStandalone,
                                onSelect = { onSelectServer(server) },
                                onToggleFavorite = { onToggleFavorite(server.id) },
                                onTestPing = { onTestSingle(server) },
                                onShare = { onShareServer(server) },
                                onEdit = { onEditServer(server) },
                                onDelete = { onDeleteServer(server.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerRowItem(
    server: ServerConfig,
    isSelected: Boolean,
    isPinnedStaticIp: Boolean,
    isTesting: Boolean,
    allowDelete: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTestPing: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalAppStrings.current
    val borderColor = if (isSelected) MintEmerald else MaterialTheme.colorScheme.outlineVariant
    val bgColor = if (isSelected) MintEmerald.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
    val localizedCountry = CountryDetector.localizedName(server.countryCode, server.countryNameFa, strings.language)
    val showCountryLabel = server.countryCode.isNotBlank() &&
        !server.countryCode.equals("UN", ignoreCase = true) &&
        localizedCountry.isNotBlank() &&
        localizedCountry != "نامشخص" &&
        localizedCountry != "Unknown" &&
        localizedCountry != "Неизвестно"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable { onSelect() }
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Row 1: Full-width Flag + Server Name + Tappable Ping Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center
            ) {
                Text(text = server.flagEmoji, fontSize = 19.sp)
            }

            Spacer(Modifier.width(10.dp))

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MintEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                }
                if (isPinnedStaticIp) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "IP ثابت پین‌شده",
                        tint = SkyCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = server.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(8.dp))

            // Tap Ping Badge to re-test single server
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onTestPing() }
            ) {
                if (isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp,
                        color = SkyCyan
                    )
                } else {
                    PingBadge(pingMs = server.lastPingMs)
                }
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            thickness = 0.75.dp
        )

        // Row 2: Crisp Protocol Pill + Country (start) & Compact Action Toolbar (end)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = SkyCyan.copy(alpha = 0.13f)
                ) {
                    Text(
                        text = "${server.protocol.displayName} · ${server.securitySummary}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = SkyCyan,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                if (showCountryLabel) {
                    Text(
                        text = localizedCountry,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(onClick = onShare, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = "اشتراک‌گذاری و QR",
                        tint = SkyCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "ویرایش کانفیگ",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = if (server.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = "علاقه‌مندی",
                        tint = if (server.isFavorite) AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                if (allowDelete) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "حذف",
                            tint = CoralError.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualImportDialog(
    onDismiss: () -> Unit,
    onConfirm: (rawText: String, customName: String?) -> Unit
) {
    val strings = LocalAppStrings.current
    var linkText by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.manualAddTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.manualAddDescText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = linkText,
                    onValueChange = { linkText = it },
                    label = { Text(strings.manualAddInputLabel) },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = { Text(strings.manualAddNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(linkText, customName.takeIf { it.isNotBlank() }) },
                enabled = linkText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MintEmerald, contentColor = Color(0xFF04221B))
            ) { Text(strings.add) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
