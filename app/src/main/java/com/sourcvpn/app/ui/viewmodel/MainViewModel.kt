package com.sourcvpn.app.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sourcvpn.app.BuildConfig
import com.sourcvpn.app.core.AppUpdateInfo
import com.sourcvpn.app.core.DiagnosticsEngine
import com.sourcvpn.app.core.GitHubUpdateChecker
import com.sourcvpn.app.core.ServerTester
import com.sourcvpn.app.core.SpeedTestEngine
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.DiagnosticReport
import com.sourcvpn.app.data.model.LanShareRuntimeStats
import com.sourcvpn.app.data.model.PersistedAppState
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.data.model.SpeedTestPhase
import com.sourcvpn.app.data.model.SpeedTestResult
import com.sourcvpn.app.data.model.SubscriptionGroup
import com.sourcvpn.app.data.model.VpnRuntimeStatus
import com.sourcvpn.app.data.repository.SourcRepository
import com.sourcvpn.app.util.DiagnosticShareCardGenerator
import com.sourcvpn.app.util.JalaliCalendar
import com.sourcvpn.app.vpn.LanShareProxyRelay
import com.sourcvpn.app.vpn.SourcQuickSettingsTileService
import com.sourcvpn.app.vpn.SourcVpnService
import com.sourcvpn.app.vpn.VpnStateHolder
import com.sourcvpn.app.worker.SubscriptionAutoUpdateWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class MainUiState(
    val persisted: PersistedAppState = PersistedAppState(),
    val vpnStatus: VpnRuntimeStatus = VpnRuntimeStatus(),
    val sortByPing: Boolean = false,
    val onlyFavorites: Boolean = false,
    val refreshingSubIds: Set<String> = emptySet(),
    val isImporting: Boolean = false,
    val isTestingAll: Boolean = false,
    val testingProgressText: String = "",
    val testingSubId: String? = null,
    val testingSubProgressText: String = "",
    val testingServerIds: Set<String> = emptySet(),
    val pendingStaticIpSwitchTarget: ServerConfig? = null
) {
    val selectedServer: ServerConfig?
        get() = persisted.servers.firstOrNull { it.id == persisted.selectedServerId }
            ?: persisted.servers.firstOrNull()

    val selectedSubscription: SubscriptionGroup?
        get() {
            val srv = selectedServer ?: return null
            return persisted.subscriptions.firstOrNull { it.id == srv.subscriptionId }
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = SourcRepository.getInstance(application)

    private val _sortByPing = MutableStateFlow(false)
    private val _onlyFavorites = MutableStateFlow(false)
    private val _refreshingSubIds = MutableStateFlow<Set<String>>(emptySet())
    private val _isImporting = MutableStateFlow(false)
    private val _isTestingAll = MutableStateFlow(false)
    private val _testingProgressText = MutableStateFlow("")
    private val _testingSubId = MutableStateFlow<String?>(null)
    private val _testingSubProgressText = MutableStateFlow("")
    private val _testingServerIds = MutableStateFlow<Set<String>>(emptySet())
    private val _pendingStaticIpSwitchTarget = MutableStateFlow<ServerConfig?>(null)

    private val _diagnosticReport = MutableStateFlow(DiagnosticReport())
    val diagnosticReport: StateFlow<DiagnosticReport> = _diagnosticReport.asStateFlow()

    private val _speedTestResult = MutableStateFlow(SpeedTestResult())
    val speedTestResult: StateFlow<SpeedTestResult> = _speedTestResult.asStateFlow()

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    val logs: StateFlow<List<String>> = VpnStateHolder.logs
    val lanShareStats: StateFlow<LanShareRuntimeStats> = VpnStateHolder.lanShareStats

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private var speedTestJob: Job? = null
    private var diagnosticsJob: Job? = null
    private var testAllJob: Job? = null

    val uiState: StateFlow<MainUiState> = combine(
        repo.state,
        VpnStateHolder.status,
        _sortByPing,
        _onlyFavorites,
        _refreshingSubIds,
        _isImporting,
        _isTestingAll,
        _testingProgressText,
        _testingSubId,
        _testingSubProgressText,
        _testingServerIds,
        _pendingStaticIpSwitchTarget
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        MainUiState(
            persisted = arr[0] as PersistedAppState,
            vpnStatus = arr[1] as VpnRuntimeStatus,
            sortByPing = arr[2] as Boolean,
            onlyFavorites = arr[3] as Boolean,
            refreshingSubIds = arr[4] as Set<String>,
            isImporting = arr[5] as Boolean,
            isTestingAll = arr[6] as Boolean,
            testingProgressText = arr[7] as String,
            testingSubId = arr[8] as String?,
            testingSubProgressText = arr[9] as String,
            testingServerIds = arr[10] as Set<String>,
            pendingStaticIpSwitchTarget = arr[11] as ServerConfig?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(persisted = repo.state.value, vpnStatus = VpnStateHolder.status.value)
    )

    private fun emitMessage(msg: String) {
        _snackbarEvents.tryEmit(msg)
    }

    private fun tr(fa: String, en: String, ru: String): String = when (repo.state.value.settings.language) {
        AppLanguage.EN -> en
        AppLanguage.RU -> ru
        AppLanguage.FA -> fa
    }

    fun importFromText(rawText: String, customName: String? = null) {
        if (rawText.isBlank()) {
            emitMessage(tr("متنی برای افزودن وجود ندارد.", "Nothing to import.", "Нет данных для импорта."))
            return
        }
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val res = repo.importFromText(rawText, customName)
                emitMessage(res.messageFa)
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun refreshSubscription(subscriptionId: String) {
        if (_refreshingSubIds.value.contains(subscriptionId)) return
        viewModelScope.launch {
            _refreshingSubIds.value = _refreshingSubIds.value + subscriptionId
            try {
                val res = repo.refreshSubscription(subscriptionId)
                emitMessage(res.messageFa)
            } finally {
                _refreshingSubIds.value = _refreshingSubIds.value - subscriptionId
            }
        }
    }

    fun refreshAllSubscriptions() {
        val subs = repo.state.value.subscriptions.filter { !it.isStandalone && it.url.isNotBlank() }
        if (subs.isEmpty()) {
            emitMessage(tr("اشتراک آنلاینی برای به‌روزرسانی وجود ندارد.", "No online subscriptions to update.", "Нет онлайн-подписок для обновления."))
            return
        }
        viewModelScope.launch {
            val ids = subs.map { it.id }.toSet()
            _refreshingSubIds.value = _refreshingSubIds.value + ids
            try {
                val res = repo.refreshAllSubscriptions()
                emitMessage(res.messageFa)
            } finally {
                _refreshingSubIds.value = _refreshingSubIds.value - ids
            }
        }
    }

    /**
     * Handles selecting a server.
     * Enforces Static IP protection: if switching away from a Static IP subscription's pinned server
     * (either while connected or pinned), asks the user for explicit confirmation first!
     */
    fun requestSelectServer(target: ServerConfig) {
        val currentState = uiState.value
        val currentServer = currentState.selectedServer
        val currentSub = currentState.selectedSubscription

        val switchingAwayFromStaticIp = currentSub != null &&
            currentSub.isStaticIp &&
            currentServer != null &&
            currentServer.id != target.id

        if (switchingAwayFromStaticIp) {
            _pendingStaticIpSwitchTarget.value = target
        } else {
            confirmSelectServer(target)
        }
    }

    fun dismissStaticIpSwitchDialog() {
        _pendingStaticIpSwitchTarget.value = null
    }

    fun confirmSelectServer(target: ServerConfig) {
        _pendingStaticIpSwitchTarget.value = null
        viewModelScope.launch {
            val wasConnected = VpnStateHolder.status.value.isActiveOrBusy
            repo.selectServer(target.id)
            if (wasConnected) {
                SourcVpnService.startConnect(getApplication(), target.id)
                emitMessage(tr("در حال اتصال به «${target.name}»...", "Connecting to \"${target.name}\"...", "Подключение к «${target.name}»..."))
            } else {
                emitMessage(tr("سرور «${target.name}» انتخاب شد.", "Selected server \"${target.name}\".", "Выбран сервер «${target.name}»."))
            }
        }
    }

    fun startVpnConnection() {
        val state = uiState.value
        val selected = state.selectedServer
        if (selected == null) {
            emitMessage(tr("ابتدا یک اشتراک یا کانفیگ در تب «اشتراک‌ها» اضافه کنید.", "Add a subscription or config in Subscriptions first.", "Сначала добавьте подписку или конфиг."))
            return
        }

        // Static IP protection: if selected subscription has a pinned server, always connect to THAT pinned server!
        val sub = state.selectedSubscription
        val targetToConnect = if (sub != null && sub.isStaticIp && sub.pinnedServerId != null) {
            state.persisted.servers.firstOrNull { it.id == sub.pinnedServerId } ?: selected
        } else {
            selected
        }

        SourcVpnService.startConnect(getApplication(), targetToConnect.id)
    }

    fun disconnectVpn() {
        SourcVpnService.stopDisconnect(getApplication())
    }

    fun toggleSortByPing() {
        _sortByPing.value = !_sortByPing.value
    }

    fun toggleOnlyFavorites() {
        _onlyFavorites.value = !_onlyFavorites.value
    }

    fun toggleServerFavorite(serverId: String) {
        viewModelScope.launch {
            repo.toggleServerFavorite(serverId)
        }
    }

    fun toggleSubscriptionExpanded(subscriptionId: String) {
        viewModelScope.launch {
            repo.toggleSubscriptionExpanded(subscriptionId)
        }
    }

    fun renameSubscription(subscriptionId: String, newName: String) {
        viewModelScope.launch {
            repo.renameSubscription(subscriptionId, newName)
            emitMessage(tr("نام اشتراک ذخیره شد.", "Subscription renamed.", "Название подписки сохранено."))
        }
    }

    fun setSubscriptionStaticIp(subscriptionId: String, enabled: Boolean) {
        viewModelScope.launch {
            repo.setSubscriptionStaticIp(subscriptionId, enabled)
            emitMessage(
                if (enabled) tr("حالت حفظ IP ثابت برای این اشتراک فعال شد.", "Static IP lock enabled for this subscription.", "Защита статичного IP включена.")
                else tr("حالت حفظ IP ثابت غیرفعال شد.", "Static IP lock disabled.", "Защита статичного IP отключена.")
            )
        }
    }

    fun deleteSubscription(subscriptionId: String) {
        viewModelScope.launch {
            if (VpnStateHolder.status.value.activeSubscriptionId == subscriptionId) {
                SourcVpnService.stopDisconnect(getApplication())
            }
            repo.deleteSubscription(subscriptionId)
            emitMessage(tr("اشتراک حذف شد.", "Subscription deleted.", "Подписка удалена."))
        }
    }

    fun updateServerConfig(edited: ServerConfig) {
        viewModelScope.launch {
            repo.updateServer(edited)
            val status = VpnStateHolder.status.value
            if (status.isActiveOrBusy && status.activeServerId == edited.id) {
                SourcVpnService.startConnect(getApplication(), edited.id)
                emitMessage(tr("تغییرات ذخیره شد؛ در حال اتصال مجدد به «${edited.name}»...", "Saved; reconnecting to \"${edited.name}\"...", "Сохранено; переподключение к «${edited.name}»..."))
            } else {
                emitMessage(tr("تغییرات کانفیگ «${edited.name}» ذخیره شد.", "Config \"${edited.name}\" saved.", "Конфиг «${edited.name}» сохранён."))
            }
        }
    }

    fun deleteServer(serverId: String) {
        viewModelScope.launch {
            if (VpnStateHolder.status.value.activeServerId == serverId) {
                SourcVpnService.stopDisconnect(getApplication())
            }
            repo.deleteServer(serverId)
            emitMessage(tr("سرور حذف شد.", "Server deleted.", "Сервер удалён."))
        }
    }

    fun testSingleServer(server: ServerConfig) {
        if (_testingServerIds.value.contains(server.id)) return
        viewModelScope.launch {
            _testingServerIds.value = _testingServerIds.value + server.id
            try {
                val ms = ServerTester.testSingleServerRealDelay(server, repo.state.value.settings)
                repo.updateServerPing(server.id, ms)
            } finally {
                _testingServerIds.value = _testingServerIds.value - server.id
            }
        }
    }

    fun testAllServers() {
        if (_isTestingAll.value) {
            testAllJob?.cancel()
            _isTestingAll.value = false
            _testingProgressText.value = ""
            return
        }
        // Cancel any active per-subscription ping cleanly before testing all
        if (_testingSubId.value != null) {
            testAllJob?.cancel()
            _testingSubId.value = null
            _testingSubProgressText.value = ""
        }
        val servers = repo.state.value.servers
        if (servers.isEmpty()) {
            emitMessage(tr("سروری برای تست وجود ندارد.", "No servers to test.", "Нет серверов для проверки."))
            return
        }
        testAllJob = viewModelScope.launch {
            _isTestingAll.value = true
            val lang = repo.state.value.settings.language
            fun fmtNum(n: Int): String = if (lang == AppLanguage.FA) JalaliCalendar.toPersianDigits(n) else n.toString()
            val total = servers.size
            val doneCounter = AtomicInteger(0)
            val pendingBatch = ConcurrentHashMap<String, Int>()
            _testingProgressText.value = "${fmtNum(0)} / ${fmtNum(total)}"
            try {
                val results = ServerTester.testAllServers(
                    servers = servers,
                    settings = repo.state.value.settings,
                    concurrency = 5
                ) { serverId, ping ->
                    val completed = doneCounter.incrementAndGet()
                    pendingBatch[serverId] = ping
                    _testingProgressText.value = "${fmtNum(completed)} / ${fmtNum(total)}"
                    if (completed % 4 == 0 || completed == total) {
                        val flush = HashMap(pendingBatch)
                        flush.keys.forEach { pendingBatch.remove(it) }
                        if (flush.isNotEmpty()) {
                            viewModelScope.launch {
                                repo.updateServerPingsBatch(flush)
                            }
                        }
                    }
                }
                repo.updateServerPingsBatch(results)
                val reachable = results.values.count { it > 0 }
                val doneMsg = when (lang) {
                    AppLanguage.EN -> "Test complete: $reachable of $total servers responded."
                    AppLanguage.RU -> "Тест завершён: ответили $reachable из $total серверов."
                    else -> "تست پایان یافت: ${JalaliCalendar.toPersianDigits(reachable)} از ${JalaliCalendar.toPersianDigits(total)} سرور پاسخ دادند."
                }
                emitMessage(doneMsg)
            } finally {
                _isTestingAll.value = false
                _testingProgressText.value = ""
            }
        }
    }

    fun testSubscriptionServers(subscriptionId: String) {
        if (_testingSubId.value == subscriptionId) {
            testAllJob?.cancel()
            _testingSubId.value = null
            _testingSubProgressText.value = ""
            return
        }
        // Cancel any previous batch ping (global or another subscription) cleanly
        testAllJob?.cancel()
        _isTestingAll.value = false
        _testingProgressText.value = ""
        _testingSubId.value = null
        _testingSubProgressText.value = ""

        val currentState = repo.state.value
        val servers = currentState.servers.filter { it.subscriptionId == subscriptionId }
        if (servers.isEmpty()) {
            emitMessage(
                tr(
                    "سروری در این گروه برای تست وجود ندارد.",
                    "No servers in this group to test.",
                    "В этой группе нет серверов для проверки."
                )
            )
            return
        }
        val subObj = currentState.subscriptions.firstOrNull { it.id == subscriptionId }
        val lang = currentState.settings.language
        val strings = com.sourcvpn.app.ui.i18n.AppStrings.forLanguage(lang)
        val subDisplayName = if (subObj != null) {
            strings.localizeSubscriptionName(subObj.name, subObj.isStandalone, subObj.isCustomName)
        } else {
            ""
        }

        testAllJob = viewModelScope.launch {
            if (subObj != null && !subObj.isExpanded) {
                repo.toggleSubscriptionExpanded(subscriptionId)
            }
            _testingSubId.value = subscriptionId
            fun fmtNum(n: Int): String = if (lang == AppLanguage.FA) JalaliCalendar.toPersianDigits(n) else n.toString()
            val total = servers.size
            val doneCounter = AtomicInteger(0)
            val pendingBatch = ConcurrentHashMap<String, Int>()
            _testingSubProgressText.value = "${fmtNum(0)}/${fmtNum(total)}"
            try {
                val results = ServerTester.testAllServers(
                    servers = servers,
                    settings = repo.state.value.settings,
                    concurrency = 5
                ) { serverId, ping ->
                    val completed = doneCounter.incrementAndGet()
                    pendingBatch[serverId] = ping
                    _testingSubProgressText.value = "${fmtNum(completed)}/${fmtNum(total)}"
                    if (completed % 2 == 0 || completed == total) {
                        val flush = HashMap(pendingBatch)
                        flush.keys.forEach { pendingBatch.remove(it) }
                        if (flush.isNotEmpty()) {
                            viewModelScope.launch {
                                repo.updateServerPingsBatch(flush)
                            }
                        }
                    }
                }
                repo.updateServerPingsBatch(results)
                val reachable = results.values.count { it > 0 }
                val doneMsg = when (lang) {
                    AppLanguage.EN -> "Ping complete ($subDisplayName): $reachable of $total servers responded."
                    AppLanguage.RU -> "Пинг завершён ($subDisplayName): ответили $reachable из $total серверов."
                    else -> "تست پینگ «$subDisplayName» پایان یافت: ${JalaliCalendar.toPersianDigits(reachable)} از ${JalaliCalendar.toPersianDigits(total)} سرور پاسخ دادند."
                }
                emitMessage(doneMsg)
            } finally {
                if (_testingSubId.value == subscriptionId) {
                    _testingSubId.value = null
                    _testingSubProgressText.value = ""
                }
            }
        }
    }

    fun runDiagnostics() {
        diagnosticsJob?.cancel()
        val state = uiState.value
        diagnosticsJob = viewModelScope.launch {
            DiagnosticsEngine.runDiagnostics(
                context = getApplication(),
                server = state.selectedServer,
                subscription = state.selectedSubscription,
                settings = state.persisted.settings
            ) { report ->
                _diagnosticReport.value = report
            }
        }
    }

    suspend fun createShareableDiagnosticImageUri(context: Context): Uri? = withContext(Dispatchers.IO) {
        val report = _diagnosticReport.value
        if (report.steps.isEmpty()) return@withContext null
        DiagnosticShareCardGenerator.generateShareableReportImage(context, report)
    }

    fun startSpeedTest() {
        speedTestJob?.cancel()
        val lang = repo.state.value.settings.language
        speedTestJob = viewModelScope.launch {
            SpeedTestEngine.runSpeedTest(language = lang) { res ->
                _speedTestResult.value = res
            }
        }
    }

    fun stopSpeedTest() {
        SpeedTestEngine.cancelActiveCall()
        speedTestJob?.cancel()
        _speedTestResult.value = _speedTestResult.value.copy(phase = SpeedTestPhase.IDLE, progress = 0f)
    }

    fun acceptNewStaticLocation() {
        val status = VpnStateHolder.status.value
        val subId = status.activeSubscriptionId ?: return
        val newKey = status.exitLocationKey ?: return
        val newLabel = status.exitLocationDisplayFa ?: return
        viewModelScope.launch {
            repo.recordPinnedStaticLocation(subId, newKey, newLabel)
            VpnStateHolder.updateStatus {
                it.copy(
                    staticLocationChanged = false,
                    expectedPinnedLocationFa = newLabel,
                    statusDetailFa = buildString {
                        append("متصل · عبور ترافیک تایید شد")
                        val ping = it.verifiedLatencyMs
                        if (ping != null && ping > 0) append(" (${JalaliCalendar.toPersianDigits(ping)} ms)")
                    }
                )
            }
            emitMessage(tr("موقعیت ثابت جدید ($newLabel) ذخیره شد.", "New static location saved.", "Новая статичная локация сохранена."))
        }
    }

    fun setLanProxyShareEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.updateSettings { it.copy(lanProxyShareEnabled = enabled) }
            val status = VpnStateHolder.status.value
            val lang = repo.state.value.settings.language
            if (status.isActiveOrBusy && !status.activeServerId.isNullOrBlank()) {
                SourcVpnService.startConnect(getApplication(), status.activeServerId)
                val msg = when (lang) {
                    com.sourcvpn.app.data.model.AppLanguage.EN ->
                        if (enabled) "VPN Sharing enabled; reconnecting tunnel on LAN..." else "VPN Sharing disabled; reconnecting locally..."
                    com.sourcvpn.app.data.model.AppLanguage.RU ->
                        if (enabled) "Раздача VPN включена; переподключение в LAN..." else "Раздача VPN отключена; переподключение..."
                    else ->
                        if (enabled) "اشتراک‌گذاری VPN روشن شد؛ در حال اعمال روی اتصال فعال..." else "اشتراک‌گذاری VPN خاموش شد؛ در حال بازگشت به حالت محلی..."
                }
                emitMessage(msg)
            } else {
                val msg = when (lang) {
                    com.sourcvpn.app.data.model.AppLanguage.EN ->
                        if (enabled) "VPN Sharing enabled. Connect VPN to share." else "VPN Sharing disabled."
                    com.sourcvpn.app.data.model.AppLanguage.RU ->
                        if (enabled) "Раздача VPN включена. Подключите VPN." else "Раздача VPN отключена."
                    else ->
                        if (enabled) "اشتراک‌گذاری VPN روشن شد. اکنون VPN را متصل کنید." else "اشتراک‌گذاری VPN خاموش شد."
                }
                emitMessage(msg)
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val prevLang = repo.state.value.settings.language
            repo.updateSettings(transform)
            val newSettings = repo.state.value.settings
            if (newSettings.language != prevLang) {
                SourcQuickSettingsTileService.requestTileRefresh(getApplication())
            }
            SubscriptionAutoUpdateWorker.schedule(
                context = getApplication(),
                enabled = newSettings.autoUpdateEnabled,
                intervalHours = newSettings.autoUpdateIntervalHours
            )
        }
    }

    fun resetLanShareStats() {
        LanShareProxyRelay.resetStats()
    }

    fun clearLogs() {
        VpnStateHolder.clearLogs()
    }

    fun checkForGitHubUpdates(manual: Boolean = false) {
        if (!BuildConfig.ENABLE_GITHUB_UPDATER) return
        viewModelScope.launch {
            if (manual) emitMessage(tr("در حال بررسی نسخه جدید از گیت‌هاب...", "Checking GitHub for updates...", "Проверка обновлений на GitHub..."))
            val info = GitHubUpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)
            if (info != null) {
                val ignored = repo.state.value.settings.ignoredUpdateVersion
                if (manual || !ignored.equals(info.latestVersion, ignoreCase = true)) {
                    _availableUpdate.value = info
                }
            } else if (manual) {
                emitMessage(
                    tr(
                        "شما در حال استفاده از آخرین نسخه SourcVPN (${BuildConfig.VERSION_NAME}) هستید.",
                        "You are already on the latest SourcVPN (v${BuildConfig.VERSION_NAME}).",
                        "У вас установлена последняя версия SourcVPN (v${BuildConfig.VERSION_NAME})."
                    )
                )
            }
        }
    }

    fun dismissUpdateForSession() {
        _availableUpdate.value = null
    }

    fun ignoreUpdateVersion(version: String) {
        _availableUpdate.value = null
        updateSettings { it.copy(ignoredUpdateVersion = version) }
    }
}
