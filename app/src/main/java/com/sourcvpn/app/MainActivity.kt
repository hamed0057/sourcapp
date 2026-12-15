package com.sourcvpn.app

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.sourcvpn.app.core.ExitLocationResolver
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.ui.i18n.LocalAppStrings
import com.sourcvpn.app.ui.scanner.PortraitCaptureActivity
import com.sourcvpn.app.ui.screens.ApnGuideScreen
import com.sourcvpn.app.ui.screens.ConfigEditorScreen
import com.sourcvpn.app.ui.screens.DiagnosticsScreen
import com.sourcvpn.app.ui.screens.DirectDomainsScreen
import com.sourcvpn.app.ui.screens.HomeScreen
import com.sourcvpn.app.ui.screens.LanShareScreen
import com.sourcvpn.app.ui.screens.PerAppVpnScreen
import com.sourcvpn.app.ui.screens.SettingsScreen
import com.sourcvpn.app.ui.screens.SpeedTestScreen
import com.sourcvpn.app.ui.screens.SubscriptionsScreen
import com.sourcvpn.app.ui.theme.AmberWarn
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.SourcVpnTheme
import com.sourcvpn.app.ui.viewmodel.MainViewModel
import com.sourcvpn.app.util.SubscriptionQuotaAlert
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class BottomTab(val route: String, val labelFa: String, val icon: ImageVector) {
    HOME("home", "خانه", Icons.Rounded.Home),
    SUBSCRIPTIONS("subscriptions", "اشتراک‌ها", Icons.Rounded.Dns),
    SETTINGS("settings", "تنظیمات", Icons.Rounded.Settings)
}

private object ExtraRoutes {
    const val LAN_SHARE = "lan_share"
    const val DIAGNOSTICS = "diagnostics"
    const val SPEED_TEST = "speed_test"
    const val APN_GUIDE = "apn_guide"
    const val PER_APP_VPN = "per_app_vpn"
    const val DIRECT_DOMAINS = "direct_domains"
    const val CONFIG_EDITOR = "config_editor/{serverId}"
    fun configEditor(serverId: String) = "config_editor/$serverId"
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val pendingTileConnectRequest = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            SourcVpnTheme(
                themeMode = uiState.persisted.settings.themeMode,
                language = uiState.persisted.settings.language
            ) {
                SourcVpnAppRoot(
                    viewModel = viewModel,
                    pendingTileConnect = pendingTileConnectRequest.value,
                    onConsumeTileConnect = { pendingTileConnectRequest.value = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_AUTO_CONNECT_FROM_TILE, false)) {
            intent.removeExtra(EXTRA_AUTO_CONNECT_FROM_TILE)
            pendingTileConnectRequest.value = true
        }
        val data = intent.dataString?.trim() ?: return
        if (data.isBlank()) return
        intent.data = null
        viewModel.importFromText(data)
    }

    companion object {
        const val EXTRA_AUTO_CONNECT_FROM_TILE = "extra_auto_connect_from_tile"
    }
}

@Composable
private fun SourcVpnAppRoot(
    viewModel: MainViewModel,
    pendingTileConnect: Boolean,
    onConsumeTileConnect: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val diagnosticReport by viewModel.diagnosticReport.collectAsStateWithLifecycle()
    val speedTestResult by viewModel.speedTestResult.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val lanShareStats by viewModel.lanShareStats.collectAsStateWithLifecycle()

    var showVpnDisclosureDialog by remember { mutableStateOf(false) }
    var sessionDismissedQuotaSubIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        if (BuildConfig.ENABLE_GITHUB_UPDATER) {
            delay(3000)
            viewModel.checkForGitHubUpdates(manual = false)
        }
    }

    // Android 13+ Notification permission (for persistent VPN notification)
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Android VpnService permission launcher
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startVpnConnection()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(strings.vpnPermRequired)
            }
        }
    }

    fun launchSystemVpnConnect() {
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            viewModel.startVpnConnection()
        }
    }

    fun requestVpnConnect() {
        if (uiState.selectedServer == null) {
            scope.launch { snackbarHostState.showSnackbar(strings.addServerFirst) }
            return
        }
        // Google Play VpnService Policy: prominent first-time disclosure before VpnService.prepare()
        if (!uiState.persisted.settings.hasAcceptedVpnDisclosure) {
            showVpnDisclosureDialog = true
            return
        }
        launchSystemVpnConnect()
    }

    LaunchedEffect(pendingTileConnect) {
        if (pendingTileConnect) {
            onConsumeTileConnect()
            if (!uiState.vpnStatus.isActiveOrBusy) {
                requestVpnConnect()
            }
        }
    }

    // QR Scanner launcher (ZXing offline portrait scanner)
    val qrScannerLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            viewModel.importFromText(contents)
        }
    }

    fun launchQrScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt(strings.qrPrompt)
            setCameraId(0)
            setBeepEnabled(false)
            setOrientationLocked(true)
            setCaptureActivity(PortraitCaptureActivity::class.java)
        }
        qrScannerLauncher.launch(options)
    }

    fun importFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip
        val text = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
        } else ""
        if (text.isBlank()) {
            scope.launch {
                snackbarHostState.showSnackbar(strings.clipboardEmpty)
            }
        } else {
            viewModel.importFromText(text)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in BottomTab.entries.map { it.route }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    BottomTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        val tabLabel = when (tab) {
                            BottomTab.HOME -> strings.navHome
                            BottomTab.SUBSCRIPTIONS -> strings.navSubscriptions
                            BottomTab.SETTINGS -> strings.navSettings
                        }
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tabLabel) },
                            label = { Text(tabLabel, style = MaterialTheme.typography.labelMedium) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MintEmerald,
                                selectedTextColor = MintEmerald,
                                indicatorColor = MintEmerald.copy(alpha = 0.16f),
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomTab.HOME.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(BottomTab.HOME.route) {
                HomeScreen(
                    uiState = uiState,
                    onConnectClick = { requestVpnConnect() },
                    onDisconnectClick = { viewModel.disconnectVpn() },
                    onOpenSubscriptions = {
                        navController.navigate(BottomTab.SUBSCRIPTIONS.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onImportClipboard = { importFromClipboard() },
                    onScanQr = { launchQrScanner() },
                    onOpenDiagnostics = { navController.navigate(ExtraRoutes.DIAGNOSTICS) },
                    onRefreshSubscription = { subId -> viewModel.refreshSubscription(subId) },
                    onAcceptNewStaticLocation = { viewModel.acceptNewStaticLocation() }
                )
            }

            composable(BottomTab.SUBSCRIPTIONS.route) {
                SubscriptionsScreen(
                    uiState = uiState,
                    onImportClipboard = { importFromClipboard() },
                    onScanQr = { launchQrScanner() },
                    onManualImport = { raw, name -> viewModel.importFromText(raw, name) },
                    onRefreshSubscription = { viewModel.refreshSubscription(it) },
                    onRefreshAll = { viewModel.refreshAllSubscriptions() },
                    onTestAll = { viewModel.testAllServers() },
                    onTestSubscription = { viewModel.testSubscriptionServers(it) },
                    onTestSingle = { viewModel.testSingleServer(it) },
                    onToggleSortByPing = { viewModel.toggleSortByPing() },
                    onToggleOnlyFavorites = { viewModel.toggleOnlyFavorites() },
                    onToggleExpanded = { viewModel.toggleSubscriptionExpanded(it) },
                    onSelectServer = { viewModel.requestSelectServer(it) },
                    onToggleFavorite = { viewModel.toggleServerFavorite(it) },
                    onRenameSubscription = { id, name -> viewModel.renameSubscription(id, name) },
                    onSetStaticIp = { id, enabled -> viewModel.setSubscriptionStaticIp(id, enabled) },
                    onDeleteSubscription = { viewModel.deleteSubscription(it) },
                    onEditServer = { srv -> navController.navigate(ExtraRoutes.configEditor(srv.id)) },
                    onDeleteServer = { viewModel.deleteServer(it) },
                    onCopyToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
            }

            composable(BottomTab.SETTINGS.route) {
                SettingsScreen(
                    settings = uiState.persisted.settings,
                    logs = logs,
                    onUpdateSettings = { viewModel.updateSettings(it) },
                    onOpenLanShare = { navController.navigate(ExtraRoutes.LAN_SHARE) },
                    onOpenDiagnostics = { navController.navigate(ExtraRoutes.DIAGNOSTICS) },
                    onOpenSpeedTest = { navController.navigate(ExtraRoutes.SPEED_TEST) },
                    onOpenApnGuide = { navController.navigate(ExtraRoutes.APN_GUIDE) },
                    onOpenPerAppVpn = { navController.navigate(ExtraRoutes.PER_APP_VPN) },
                    onOpenDirectDomains = { navController.navigate(ExtraRoutes.DIRECT_DOMAINS) },
                    onClearLogs = { viewModel.clearLogs() },
                    onCheckForUpdates = { viewModel.checkForGitHubUpdates(manual = true) },
                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
            }

            composable(ExtraRoutes.LAN_SHARE) {
                LanShareScreen(
                    settings = uiState.persisted.settings,
                    isVpnConnected = uiState.vpnStatus.isConnected,
                    lanStats = lanShareStats,
                    onToggleLanShare = { enabled -> viewModel.setLanProxyShareEnabled(enabled) },
                    onConnectVpn = { requestVpnConnect() },
                    onResetStats = { viewModel.resetLanShareStats() },
                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(ExtraRoutes.DIAGNOSTICS) {
                DiagnosticsScreen(
                    report = diagnosticReport,
                    onBack = { navController.popBackStack() },
                    onRunDiagnostics = { viewModel.runDiagnostics() },
                    onShareReportImage = {
                        scope.launch {
                            val uri = viewModel.createShareableDiagnosticImageUri(context)
                            if (uri == null) {
                                val runFirstMsg = when (strings.language) {
                                    AppLanguage.EN -> "Run diagnostics first to prepare the report."
                                    AppLanguage.RU -> "Сначала запустите диагностику для создания отчёта."
                                    else -> "ابتدا بررسی را اجرا کنید تا گزارش آماده شود."
                                }
                                snackbarHostState.showSnackbar(runFirstMsg)
                            } else {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/png"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "SourcVPN Diagnostics\n${diagnosticReport.subscriptionName} / ${diagnosticReport.serverName}\n${diagnosticReport.overallSummaryFa}"
                                    )
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, strings.diagShareImageBtn))
                            }
                        }
                    },
                    onOpenApnGuide = { navController.navigate(ExtraRoutes.APN_GUIDE) },
                    onOpenSpeedTest = { navController.navigate(ExtraRoutes.SPEED_TEST) }
                )
            }

            composable(ExtraRoutes.SPEED_TEST) {
                SpeedTestScreen(
                    result = speedTestResult,
                    isVpnConnected = uiState.vpnStatus.isConnected,
                    activeServerName = uiState.vpnStatus.activeServerName.ifBlank {
                        uiState.selectedServer?.name ?: ""
                    },
                    onBack = { navController.popBackStack() },
                    onStartTest = { viewModel.startSpeedTest() },
                    onStopTest = { viewModel.stopSpeedTest() }
                )
            }

            composable(ExtraRoutes.APN_GUIDE) {
                ApnGuideScreen(
                    onBack = { navController.popBackStack() },
                    onToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
            }

            composable(ExtraRoutes.PER_APP_VPN) {
                PerAppVpnScreen(
                    settings = uiState.persisted.settings,
                    onUpdateSettings = { viewModel.updateSettings(it) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(ExtraRoutes.DIRECT_DOMAINS) {
                DirectDomainsScreen(
                    settings = uiState.persisted.settings,
                    isVpnConnected = uiState.vpnStatus.isConnected,
                    onUpdateSettings = { viewModel.updateSettings(it) },
                    onReconnectVpn = { viewModel.startVpnConnection() },
                    onToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(ExtraRoutes.CONFIG_EDITOR) { backStackEntry ->
                val serverId = backStackEntry.arguments?.getString("serverId")
                val targetServer = uiState.persisted.servers.firstOrNull { it.id == serverId }
                if (targetServer != null) {
                    ConfigEditorScreen(
                        server = targetServer,
                        onSave = { edited ->
                            viewModel.updateServerConfig(edited)
                            navController.popBackStack()
                        },
                        onBack = { navController.popBackStack() }
                    )
                } else {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                }
            }
        }
    }

    // Google Play VpnService Prominent Disclosure Dialog (shown once before first VpnService.prepare)
    if (showVpnDisclosureDialog) {
        AlertDialog(
            onDismissRequest = { showVpnDisclosureDialog = false },
            title = { Text(strings.vpnDisclosureTitle) },
            text = {
                Text(
                    text = strings.vpnDisclosureBody,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showVpnDisclosureDialog = false
                        viewModel.updateSettings { it.copy(hasAcceptedVpnDisclosure = true) }
                        launchSystemVpnConnect()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MintEmerald, contentColor = Color(0xFF04221B))
                ) {
                    Text(strings.vpnDisclosureAccept)
                }
            },
            dismissButton = {
                TextButton(onClick = { showVpnDisclosureDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    // Static IP Change Confirmation Dialog (Country + City criterion)
    uiState.pendingStaticIpSwitchTarget?.let { target ->
        val pinnedLoc = ExitLocationResolver.formatLocalizedExitLocation(
            countryCode = uiState.vpnStatus.exitCountryCode,
            cityRaw = uiState.vpnStatus.exitCityRaw,
            fallbackDisplayFa = uiState.selectedSubscription?.pinnedLocationLabelFa
                ?: uiState.vpnStatus.exitLocationDisplayFa,
            language = strings.language
        )
        AlertDialog(
            onDismissRequest = { viewModel.dismissStaticIpSwitchDialog() },
            title = { Text(strings.staticSwitchTitle) },
            text = {
                Text(
                    text = buildString {
                        append(strings.staticSwitchBody)
                        if (!pinnedLoc.isNullOrBlank()) {
                            append("\n($pinnedLoc)")
                        }
                        append("\n\n→ ${target.name}")
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmSelectServer(target) },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberWarn, contentColor = Color(0xFF1F1600))
                ) {
                    Text(strings.staticSwitchConfirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissStaticIpSwitchDialog() }) {
                    Text(strings.staticSwitchCancel)
                }
            }
        )
    }

    // Smart Low-Quota / Near-Expiry Reminder Popup (only when <= 15% volume or <= 2 days left)
    val pendingQuotaAlert = remember(
        uiState.persisted.subscriptions,
        uiState.persisted.settings.dismissedQuotaAlertKeys,
        sessionDismissedQuotaSubIds,
        strings.language
    ) {
        SubscriptionQuotaAlert.findPendingAlert(
            subscriptions = uiState.persisted.subscriptions,
            permanentlyDismissedKeys = uiState.persisted.settings.dismissedQuotaAlertKeys,
            sessionDismissedSubIds = sessionDismissedQuotaSubIds,
            language = strings.language
        )
    }

    if (pendingQuotaAlert != null && !showVpnDisclosureDialog && uiState.pendingStaticIpSwitchTarget == null) {
        val subObj = uiState.persisted.subscriptions.firstOrNull { it.id == pendingQuotaAlert.subscriptionId }
        val localizedAlertSubName = if (subObj != null) {
            strings.localizeSubscriptionName(subObj.name, subObj.isStandalone, subObj.isCustomName)
        } else {
            pendingQuotaAlert.subscriptionName
        }
        AlertDialog(
            onDismissRequest = {
                sessionDismissedQuotaSubIds = sessionDismissedQuotaSubIds + pendingQuotaAlert.subscriptionId
            },
            title = { Text(strings.quotaAlertTitle) },
            text = {
                Text(
                    text = buildString {
                        append("«$localizedAlertSubName»:\n")
                        pendingQuotaAlert.reasonsFa.forEach { reason ->
                            append("\n• $reason")
                        }
                        append("\n\n${strings.quotaAlertRenewHint}")
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        sessionDismissedQuotaSubIds = sessionDismissedQuotaSubIds + pendingQuotaAlert.subscriptionId
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberWarn, contentColor = Color(0xFF1F1600))
                ) {
                    Text(strings.quotaAlertRemindLater)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.updateSettings {
                            it.copy(dismissedQuotaAlertKeys = it.dismissedQuotaAlertKeys + pendingQuotaAlert.cycleKey)
                        }
                    }
                ) {
                    Text(strings.quotaAlertNeverAgain)
                }
            }
        )
    }

    // GitHub Release Update Notifier Popup (compiled OFF in Google Play AAB builds!)
    if (BuildConfig.ENABLE_GITHUB_UPDATER &&
        availableUpdate != null &&
        pendingQuotaAlert == null &&
        !showVpnDisclosureDialog &&
        uiState.pendingStaticIpSwitchTarget == null
    ) {
        val upd = availableUpdate!!
        AlertDialog(
            onDismissRequest = { viewModel.dismissUpdateForSession() },
            title = { Text(strings.updatePopupTitle) },
            text = {
                Text(
                    text = "v${upd.latestVersion} (v${BuildConfig.VERSION_NAME})",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dismissUpdateForSession()
                        try {
                            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(upd.releaseUrl))
                            context.startActivity(browserIntent)
                        } catch (_: Throwable) {
                            scope.launch { snackbarHostState.showSnackbar("Browser error") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MintEmerald, contentColor = Color(0xFF04221B))
                ) {
                    Text(strings.updateDownloadBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.ignoreUpdateVersion(upd.latestVersion) }) {
                    Text(strings.updateIgnoreBtn)
                }
            }
        )
    }
}
