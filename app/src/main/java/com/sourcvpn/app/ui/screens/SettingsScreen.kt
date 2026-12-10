package com.sourcvpn.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sourcvpn.app.BuildConfig
import com.sourcvpn.app.R
import com.sourcvpn.app.data.DirectBypassCatalog
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.ThemeMode
import com.sourcvpn.app.ui.i18n.LocalAppStrings
import com.sourcvpn.app.ui.theme.AmberWarn
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.PurpleAccent
import com.sourcvpn.app.ui.theme.SkyCyan
import com.sourcvpn.app.util.ApnSettingsLauncher
import com.sourcvpn.app.vpn.SourcQuickSettingsTileService
import libv2ray.Libv2ray

@Composable
fun SettingsScreen(
    settings: AppSettings,
    logs: List<String>,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenLanShare: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSpeedTest: () -> Unit,
    onOpenApnGuide: () -> Unit,
    onOpenPerAppVpn: () -> Unit,
    onOpenDirectDomains: () -> Unit,
    onClearLogs: () -> Unit,
    onCheckForUpdates: () -> Unit = {},
    onShowMessage: (String) -> Unit = {}
) {
    val strings = LocalAppStrings.current
    var showDnsDialog by remember { mutableStateOf(false) }
    var showAdvancedCoreDialog by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showWidgetPickerDialog by remember { mutableStateOf(false) }

    // Collapsible accordion state — clean, minimal, uncluttered by default!
    var expandedSection by remember { mutableStateOf<String?>(null) }

    fun toggleSection(key: String) {
        expandedSection = if (expandedSection == key) null else key
    }

    val context = LocalContext.current
    val ignoringBatteryOpt = remember { ApnSettingsLauncher.isIgnoringBatteryOptimizations(context) }

    val xrayVersion = remember {
        try {
            Libv2ray.checkVersionX()
        } catch (_: Throwable) {
            "Xray-core"
        }
    }

    val directPresetsActive = DirectBypassCatalog.enabledPresetCount(settings)
    val directCustomActive = settings.customDirectDomains.orEmpty().size
    val advancedSummary = buildString {
        append("Fragment: ")
        append(if (settings.enableFragment) strings.onLabel else strings.offLabel)
        append("  ·  Mux: ")
        append(if (settings.enableMux) strings.onLabel else strings.offLabel)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = strings.settingsTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = strings.settingsSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(2.dp))

        // 1. Connection & Traffic Routing
        CollapsibleSettingsSection(
            icon = Icons.Rounded.Hub,
            iconTint = MintEmerald,
            title = strings.catConnectionTitle,
            subtitle = strings.catConnectionSub,
            badgeText = null,
            expanded = expandedSection == "connection",
            onToggle = { toggleSection("connection") }
        ) {
            SettingsNavRow(
                icon = Icons.Rounded.Apps,
                iconTint = PurpleAccent,
                title = strings.perAppTitle,
                subtitle = if (settings.perAppVpnEnabled && settings.selectedAppPackages.isNotEmpty()) {
                    val mode = if (settings.perAppOnlySelectedUseVpn) strings.perAppOnlySelected else strings.perAppExcludeSelected
                    "${strings.activeLabel} · $mode (${strings.formatDigits(settings.selectedAppPackages.size)})"
                } else {
                    strings.perAppSubOff
                },
                onClick = onOpenPerAppVpn
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsSwitchNavRow(
                icon = Icons.Rounded.Language,
                iconTint = MintEmerald,
                title = strings.directBypassTitle,
                subtitle = if (settings.bypassIranDomains) {
                    "${strings.activeLabel} · ${strings.formatDigits(directPresetsActive + directCustomActive)}"
                } else {
                    strings.directBypassSubOff
                },
                checked = settings.bypassIranDomains,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(bypassIranDomains = enabled) }
                },
                onRowClick = onOpenDirectDomains
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsSwitchRow(
                icon = Icons.Rounded.Router,
                iconTint = SkyCyan,
                title = strings.bypassLanTitle,
                subtitle = strings.bypassLanSub,
                checked = settings.bypassLan,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(bypassLan = enabled) }
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsSwitchRow(
                icon = Icons.Rounded.Lock,
                iconTint = SkyCyan,
                title = strings.staticIpReconnectTitle,
                subtitle = strings.staticIpReconnectSub,
                checked = settings.staticIpAutoReconnect,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(staticIpAutoReconnect = enabled) }
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.Dns,
                iconTint = MintEmerald,
                title = strings.dnsTitle,
                subtitle = "${settings.primaryDns}  /  ${settings.secondaryDns}",
                onClick = { showDnsDialog = true }
            )
        }

        // 2. VPN Sharing (Hotspot/Wi-Fi) & Quick Access
        CollapsibleSettingsSection(
            icon = Icons.Rounded.WifiTethering,
            iconTint = SkyCyan,
            title = strings.catShareQuickTitle,
            subtitle = strings.catShareQuickSub,
            badgeText = if (settings.lanProxyShareEnabled) strings.onLabel else null,
            badgeColor = MintEmerald,
            expanded = expandedSection == "share",
            onToggle = { toggleSection("share") }
        ) {
            SettingsNavRow(
                icon = Icons.Rounded.WifiTethering,
                iconTint = if (settings.lanProxyShareEnabled) MintEmerald else SkyCyan,
                title = strings.lanShareTitle,
                subtitle = if (settings.lanProxyShareEnabled) strings.lanShareSubOn else strings.lanShareSubOff,
                onClick = onOpenLanShare
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.Widgets,
                iconTint = SkyCyan,
                title = strings.widgetsTitle,
                subtitle = strings.widgetsSub,
                onClick = { showWidgetPickerDialog = true }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.ToggleOn,
                iconTint = MintEmerald,
                title = strings.qsTileTitle,
                subtitle = strings.qsTileSub,
                onClick = {
                    SourcQuickSettingsTileService.requestPinQuickSettingsTile(context, onShowMessage)
                }
            )
        }

        // 3. Subscriptions & Xray Core
        CollapsibleSettingsSection(
            icon = Icons.Rounded.Sync,
            iconTint = AmberWarn,
            title = strings.catSubCoreTitle,
            subtitle = strings.catSubCoreSub,
            badgeText = null,
            expanded = expandedSection == "core",
            onToggle = { toggleSection("core") }
        ) {
            SettingsSwitchRow(
                icon = Icons.Rounded.Sync,
                iconTint = MintEmerald,
                title = strings.autoUpdateTitle,
                subtitle = strings.autoUpdateSub,
                checked = settings.autoUpdateEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(autoUpdateEnabled = enabled) }
                }
            )
            if (settings.autoUpdateEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.autoUpdateInterval,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    listOf(6, 12, 24).forEach { hours ->
                        FilterChip(
                            selected = settings.autoUpdateIntervalHours == hours,
                            onClick = { onUpdateSettings { it.copy(autoUpdateIntervalHours = hours) } },
                            label = {
                                Text(
                                    text = "${strings.formatDigits(hours)} ${strings.hoursUnit}",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.Tune,
                iconTint = AmberWarn,
                title = strings.advancedCoreTitle,
                subtitle = advancedSummary,
                onClick = { showAdvancedCoreDialog = true }
            )
        }

        // 4. Tools & Diagnostics
        CollapsibleSettingsSection(
            icon = Icons.Rounded.Build,
            iconTint = PurpleAccent,
            title = strings.catToolsTitle,
            subtitle = strings.catToolsSub,
            badgeText = null,
            expanded = expandedSection == "tools",
            onToggle = { toggleSection("tools") }
        ) {
            SettingsNavRow(
                icon = Icons.Rounded.Speed,
                iconTint = SkyCyan,
                title = strings.speedTestTitle,
                subtitle = strings.speedTestSub,
                onClick = onOpenSpeedTest
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.AutoMirrored.Rounded.HelpOutline,
                iconTint = AmberWarn,
                title = strings.diagnosticsTitle,
                subtitle = strings.diagnosticsSub,
                onClick = onOpenDiagnostics
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.SimCard,
                iconTint = MintEmerald,
                title = strings.apnGuideTitle,
                subtitle = strings.apnGuideSub,
                onClick = onOpenApnGuide
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.Terminal,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                title = strings.logsTitle,
                subtitle = strings.logsSub,
                onClick = { showLogsDialog = true }
            )
        }

        // 5. Language, Appearance & Privacy
        CollapsibleSettingsSection(
            icon = Icons.Rounded.Translate,
            iconTint = MintEmerald,
            title = strings.catAppearanceTitle,
            subtitle = strings.catAppearanceSub,
            badgeText = settings.language.nativeName,
            badgeColor = SkyCyan,
            expanded = expandedSection == "appearance",
            onToggle = { toggleSection("appearance") }
        ) {
            // Language Selector (FA / EN / RU)
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Translate, null, tint = SkyCyan, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(strings.languageLabel, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = settings.language == lang,
                            onClick = { onUpdateSettings { it.copy(language = lang) } },
                            label = {
                                Text(
                                    text = lang.nativeName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            // Theme Selector
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Palette, null, tint = PurpleAccent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(strings.themeLabel, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                            label = { Text(strings.themeLabelFor(mode), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.BatterySaver,
                iconTint = MintEmerald,
                title = strings.batteryTitle,
                subtitle = if (ignoringBatteryOpt) strings.batterySubOn else strings.batterySubOff,
                onClick = { ApnSettingsLauncher.openBatteryOptimizationSettings(context) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.PrivacyTip,
                iconTint = SkyCyan,
                title = strings.privacyTitle,
                subtitle = strings.privacySub,
                onClick = { showPrivacyDialog = true }
            )
            if (BuildConfig.ENABLE_GITHUB_UPDATER) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsNavRow(
                    icon = Icons.Rounded.SystemUpdate,
                    iconTint = MintEmerald,
                    title = strings.checkUpdatesTitle,
                    subtitle = strings.checkUpdatesSub,
                    onClick = onCheckForUpdates
                )
            }
        }

        // Compact App Footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.sourcvpn_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "SourcVPN ${BuildConfig.VERSION_NAME}  ·  $xrayVersion",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(12.dp))
    }

    if (showWidgetPickerDialog) {
        AlertDialog(
            onDismissRequest = { showWidgetPickerDialog = false },
            title = { Text(strings.widgetPickerTitle) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.widgetPickerDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    com.sourcvpn.app.widget.SourcWidgetStyle.entries.forEach { style ->
                        Card(
                            onClick = {
                                showWidgetPickerDialog = false
                                com.sourcvpn.app.widget.SourcWidgetHelper.requestPinWidgetStyle(
                                    context = context,
                                    style = style,
                                    onMessage = onShowMessage
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = style.localizedTitle(strings.language),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f, fill = false),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(SkyCyan.copy(alpha = 0.16f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = style.localizedSizeBadge(strings.language),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = SkyCyan,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Text(
                                    text = style.localizedSubtitle(strings.language),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showWidgetPickerDialog = false }) { Text(strings.close) }
            }
        )
    }

    if (showDnsDialog) {
        var primary by remember { mutableStateOf(settings.primaryDns) }
        var secondary by remember { mutableStateOf(settings.secondaryDns) }
        AlertDialog(
            onDismissRequest = { showDnsDialog = false },
            title = { Text(strings.dnsTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = primary == "1.1.1.1",
                            onClick = { primary = "1.1.1.1"; secondary = "1.0.0.1" },
                            label = { Text("Cloudflare", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = primary == "8.8.8.8",
                            onClick = { primary = "8.8.8.8"; secondary = "8.8.4.4" },
                            label = { Text("Google", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = primary == "9.9.9.9",
                            onClick = { primary = "9.9.9.9"; secondary = "1.1.1.1" },
                            label = { Text("Quad9", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    OutlinedTextField(
                        value = primary,
                        onValueChange = { primary = it.trim() },
                        label = { Text(strings.dnsPrimaryLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = secondary,
                        onValueChange = { secondary = it.trim() },
                        label = { Text(strings.dnsSecondaryLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateSettings {
                        it.copy(
                            primaryDns = primary.ifBlank { "1.1.1.1" },
                            secondaryDns = secondary.ifBlank { "8.8.8.8" }
                        )
                    }
                    showDnsDialog = false
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showDnsDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showAdvancedCoreDialog) {
        AlertDialog(
            onDismissRequest = { showAdvancedCoreDialog = false },
            title = { Text(strings.advancedCoreDialogTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.fragmentTitle, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text(
                                text = strings.fragmentDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.enableFragment,
                            onCheckedChange = { enabled -> onUpdateSettings { it.copy(enableFragment = enabled) } }
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.muxTitle, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text(
                                text = strings.muxDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.enableMux,
                            onCheckedChange = { enabled -> onUpdateSettings { it.copy(enableMux = enabled) } }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAdvancedCoreDialog = false }) { Text(strings.close) }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text(strings.privacyTitle) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(text = strings.privacyBullet1, style = MaterialTheme.typography.bodySmall)
                    Text(text = strings.privacyBullet2, style = MaterialTheme.typography.bodySmall)
                    Text(text = strings.privacyBullet3, style = MaterialTheme.typography.bodySmall)
                    Text(text = strings.privacyBullet4, style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "SourcVPN ${BuildConfig.VERSION_NAME} (${strings.formatDigits(BuildConfig.VERSION_CODE)}) · $xrayVersion",
                        style = MaterialTheme.typography.labelSmall,
                        color = SkyCyan
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) { Text(strings.understood) }
            }
        )
    }

    if (showLogsDialog) {
        AlertDialog(
            onDismissRequest = { showLogsDialog = false },
            title = { Text(strings.logsDialogTitle) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = if (logs.isEmpty()) strings.logsEmpty else logs.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLogsDialog = false }) { Text(strings.close) }
            },
            dismissButton = {
                TextButton(onClick = onClearLogs) { Text(strings.clearLogs) }
            }
        )
    }
}

@Composable
private fun CollapsibleSettingsSection(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    badgeText: String?,
    badgeColor: Color = MintEmerald,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "accordionArrow"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (expanded) 1.2.dp else 1.dp,
            color = if (expanded) iconTint.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(iconTint.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f, fill = false),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!badgeText.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = badgeColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = badgeColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = if (expanded) iconTint else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(24.dp)
                        .rotate(arrowRotation)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    content()
                }
            }
        }
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsSwitchNavRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onRowClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onRowClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(6.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(2.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
