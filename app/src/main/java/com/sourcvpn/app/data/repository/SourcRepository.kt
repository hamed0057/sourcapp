package com.sourcvpn.app.data.repository

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.sourcvpn.app.core.ConfigParser
import com.sourcvpn.app.core.ImportPayload
import com.sourcvpn.app.core.XrayConfigBuilder
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.PersistedAppState
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.data.model.SubscriptionGroup
import com.sourcvpn.app.util.JalaliCalendar
import com.sourcvpn.app.vpn.VpnStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class OperationResult(
    val success: Boolean,
    val messageFa: String,
    val updatedSubscriptionId: String? = null
)

class SourcRepository private constructor(private val appContext: Context) {

    private val stateFile = File(appContext.filesDir, "sourcvpn_state.json")
    private val tempFile = File(appContext.filesDir, "sourcvpn_state.json.tmp")
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()
    private val writeMutex = Mutex()

    private val httpClient: OkHttpClient = buildSubscriptionHttpClient(proxyPort = null)
    private val proxyHttpClient: OkHttpClient = buildSubscriptionHttpClient(proxyPort = XrayConfigBuilder.LOCAL_HTTP_PORT)
    private val internalProxyHttpClient: OkHttpClient = buildSubscriptionHttpClient(proxyPort = XrayConfigBuilder.INTERNAL_HTTP_PORT)

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<PersistedAppState> = _state.asStateFlow()

    private fun loadInitialState(): PersistedAppState {
        return try {
            if (!stateFile.exists()) return PersistedAppState()
            val text = stateFile.readText()
            if (text.isBlank()) return PersistedAppState()
            val parsed = gson.fromJson(text, PersistedAppState::class.java) ?: return PersistedAppState()
            // Guard against Gson populating newly added fields with null on upgrade from older JSON
            @Suppress("USELESS_ELVIS")
            var safeSettings = (parsed.settings ?: AppSettings()).copy(
                selectedAppPackages = parsed.settings?.selectedAppPackages ?: emptySet(),
                disabledDirectPresetIds = parsed.settings?.disabledDirectPresetIds ?: emptySet(),
                customDirectDomains = parsed.settings?.customDirectDomains ?: emptyList(),
                dismissedQuotaAlertKeys = parsed.settings?.dismissedQuotaAlertKeys ?: emptySet(),
                ignoredUpdateVersion = parsed.settings?.ignoredUpdateVersion ?: "",
                language = parsed.settings?.language ?: com.sourcvpn.app.data.model.AppLanguage.FA,
                themeMode = parsed.settings?.themeMode ?: com.sourcvpn.app.data.model.ThemeMode.DARK
            )
            @Suppress("USELESS_ELVIS")
            val safeServers = (parsed.servers ?: emptyList()).map { sanitizeServerForGson(it) }
            @Suppress("USELESS_ELVIS")
            var safeSubs = (parsed.subscriptions ?: emptyList())

            var needsPersist = false
            // One-time v2 migration: turn off previously auto-enabled Static IP & strip domain names from sub titles
            if (parsed.schemaVersion < PersistedAppState.CURRENT_SCHEMA_VERSION) {
                safeSettings = safeSettings.copy(staticIpAutoReconnect = false)
                val usedNames = mutableSetOf<String>()
                safeSubs = safeSubs.map { sub ->
                    val cleanedName = if (!sub.isStandalone && !sub.isCustomName && looksLikeUrlOrDomain(sub.name, sub.url)) {
                        nextCleanSubscriptionName(usedNames)
                    } else {
                        sub.name
                    }
                    usedNames.add(cleanedName)
                    sub.copy(
                        name = cleanedName,
                        isStaticIp = false,
                        pinnedServerId = null,
                        pinnedLocationKey = null,
                        pinnedLocationLabelFa = null
                    )
                }
                needsPersist = true
            }

            val finalState = parsed.copy(
                subscriptions = safeSubs,
                servers = safeServers,
                settings = safeSettings,
                schemaVersion = PersistedAppState.CURRENT_SCHEMA_VERSION
            )
            if (needsPersist) {
                try {
                    val json = gson.toJson(finalState)
                    tempFile.writeText(json)
                    if (!tempFile.renameTo(stateFile)) {
                        stateFile.writeText(json)
                    }
                } catch (_: Exception) {
                }
            }
            finalState
        } catch (_: Exception) {
            PersistedAppState()
        }
    }

    @Suppress("USELESS_ELVIS")
    private fun sanitizeServerForGson(s: ServerConfig): ServerConfig {
        return s.copy(
            uuid = s.uuid ?: "",
            encryption = s.encryption ?: "none",
            flow = s.flow ?: "",
            network = s.network ?: "tcp",
            headerType = s.headerType ?: "none",
            host = s.host ?: "",
            path = s.path ?: "",
            security = s.security ?: "none",
            sni = s.sni ?: "",
            fingerprint = s.fingerprint ?: "",
            alpn = s.alpn ?: "",
            realityPublicKey = s.realityPublicKey ?: "",
            realityShortId = s.realityShortId ?: "",
            realitySpiderX = s.realitySpiderX ?: "",
            serviceName = s.serviceName ?: "",
            grpcMode = s.grpcMode ?: "gun",
            xhttpMode = s.xhttpMode ?: "auto",
            shadowsocksMethod = s.shadowsocksMethod ?: "",
            username = s.username ?: "",
            echConfigList = s.echConfigList ?: "",
            xhttpExtra = s.xhttpExtra ?: "",
            wireGuardPublicKey = s.wireGuardPublicKey ?: "",
            wireGuardPreSharedKey = s.wireGuardPreSharedKey ?: "",
            wireGuardLocalAddress = s.wireGuardLocalAddress ?: "",
            wireGuardReserved = s.wireGuardReserved ?: "",
            wireGuardMtu = if (s.wireGuardMtu > 0) s.wireGuardMtu else 1420,
            wireGuardKeepAlive = if (s.wireGuardKeepAlive >= 0) s.wireGuardKeepAlive else 25,
            hysteriaObfsType = s.hysteriaObfsType ?: "",
            hysteriaObfsPassword = s.hysteriaObfsPassword ?: "",
            hysteriaPinSha256 = s.hysteriaPinSha256 ?: "",
            rawOutboundJson = s.rawOutboundJson ?: "",
            finalMaskJson = s.finalMaskJson ?: ""
        )
    }

    private suspend fun mutateState(transform: (PersistedAppState) -> PersistedAppState) {
        writeMutex.withLock {
            val updated = transform(_state.value)
            _state.value = updated
            withContext(Dispatchers.IO) {
                try {
                    val json = gson.toJson(updated)
                    tempFile.writeText(json)
                    if (!tempFile.renameTo(stateFile)) {
                        stateFile.writeText(json)
                    }
                } catch (_: Exception) {
                }
            }
            com.sourcvpn.app.widget.SourcVpnWidgetProvider.requestWidgetRefresh(appContext)
        }
    }

    /**
     * Imports any clipboard/QR/deep-link payload:
     * - If Subscription URL already exists -> updates the existing subscription (no duplicate!)
     * - If single/multi configs -> adds to Standalone group (deduplicating by server ID)
     */
    suspend fun importFromText(rawText: String, customNameOverride: String? = null): OperationResult {
        return when (val parsed = ConfigParser.parseImportInput(rawText)) {
            is ImportPayload.Invalid -> OperationResult(false, parsed.reasonFa)

            is ImportPayload.SubscriptionLink -> {
                addOrUpdateSubscriptionUrl(
                    rawUrl = parsed.url,
                    customName = customNameOverride?.takeIf { it.isNotBlank() } ?: parsed.suggestedName,
                    renewUrlHint = parsed.renewUrl,
                    staticIpHint = parsed.isStaticIp
                )
            }

            is ImportPayload.DirectConfigs -> {
                importDirectConfigs(parsed.configs)
            }
        }
    }

    private suspend fun importDirectConfigs(incoming: List<ServerConfig>): OperationResult {
        var addedCount = 0
        var updatedCount = 0
        var firstServerId: String? = null

        mutateState { current ->
            val subs = current.subscriptions.toMutableList()
            val hasStandalone = subs.any { it.id == ConfigParser.STANDALONE_SUB_ID }
            if (!hasStandalone) {
                subs.add(
                    SubscriptionGroup(
                        id = ConfigParser.STANDALONE_SUB_ID,
                        name = "کانفیگ‌های تکی",
                        isCustomName = true,
                        isStandalone = true,
                        lastUpdatedMillis = System.currentTimeMillis(),
                        isExpanded = true
                    )
                )
            } else {
                val idx = subs.indexOfFirst { it.id == ConfigParser.STANDALONE_SUB_ID }
                if (idx >= 0) {
                    subs[idx] = subs[idx].copy(
                        lastUpdatedMillis = System.currentTimeMillis(),
                        isExpanded = true
                    )
                }
            }

            val servers = current.servers.toMutableList()
            for (cfg in incoming) {
                if (firstServerId == null) firstServerId = cfg.id
                val existingIdx = servers.indexOfFirst { it.id == cfg.id }
                if (existingIdx >= 0) {
                    val prev = servers[existingIdx]
                    servers[existingIdx] = cfg.copy(
                        isFavorite = prev.isFavorite,
                        lastPingMs = prev.lastPingMs
                    )
                    updatedCount++
                } else {
                    servers.add(cfg)
                    addedCount++
                }
            }

            val newSelected = current.selectedServerId ?: firstServerId
            current.copy(
                subscriptions = subs,
                servers = servers,
                selectedServerId = newSelected
            )
        }

        val msg = when {
            addedCount > 0 && updatedCount > 0 ->
                "$addedCount کانفیگ جدید اضافه و $updatedCount کانفیگ به‌روزرسانی شد."
            addedCount > 0 ->
                "$addedCount کانفیگ با موفقیت اضافه شد."
            else ->
                "$updatedCount کانفیگ موجود به‌روزرسانی شد."
        }
        return OperationResult(true, msg, ConfigParser.STANDALONE_SUB_ID)
    }

    /**
     * Fetches a 3x-ui / V2Ray subscription URL.
     * - Duplicate URL detection: if URL already exists, updates that subscription in-place!
     * - Safe failure handling: if network or parsing fails, existing servers & quota are preserved!
     */
    suspend fun addOrUpdateSubscriptionUrl(
        rawUrl: String,
        customName: String? = null,
        renewUrlHint: String? = null,
        staticIpHint: Boolean = false
    ): OperationResult {
        val normalized = ConfigParser.normalizeSubscriptionUrl(rawUrl)
        val existing = _state.value.subscriptions.firstOrNull {
            !it.isStandalone && ConfigParser.normalizeSubscriptionUrl(it.url).equals(normalized, ignoreCase = true)
        }

        if (existing != null) {
            return refreshSubscription(
                subscriptionId = existing.id,
                customNameOverride = customName,
                renewUrlHint = renewUrlHint,
                staticIpHint = staticIpHint,
                wasDuplicateReimport = true
            )
        }

        val newSubId = "sub_${UUID.randomUUID().toString().take(8)}"
        val fetched = fetchSubscriptionRemote(normalized, newSubId)
            ?: return OperationResult(
                false,
                "دریافت اشتراک ناموفق بود. اتصال اینترنت و صحت لینک اشتراک را بررسی کنید."
            )

        if (fetched.errorFa != null) {
            return OperationResult(false, fetched.errorFa)
        }

        val safeHeaderTitle = sanitizeHeaderTitle(fetched.headers.title, normalized)
        val resolvedName = customName?.takeIf { it.isNotBlank() }
            ?: safeHeaderTitle
            ?: nextCleanSubscriptionName(_state.value.subscriptions.map { it.name }.toSet())

        // Static IP stays OFF by default until explicitly enabled by the user
        val isStatic = false
        val firstServerId = fetched.servers.firstOrNull()?.id

        val newGroup = SubscriptionGroup(
            id = newSubId,
            name = resolvedName,
            isCustomName = !customName.isNullOrBlank(),
            url = normalized,
            isStandalone = false,
            uploadBytes = fetched.headers.uploadBytes,
            downloadBytes = fetched.headers.downloadBytes,
            totalBytes = fetched.headers.totalBytes,
            hasQuotaInfo = fetched.headers.hasQuotaInfo,
            expireTimestampSeconds = fetched.headers.expireTimestampSeconds,
            lastUpdatedMillis = System.currentTimeMillis(),
            updateIntervalHours = fetched.headers.updateIntervalHours ?: _state.value.settings.autoUpdateIntervalHours,
            renewUrl = renewUrlHint?.takeIf { it.isNotBlank() } ?: fetched.headers.renewUrl.orEmpty(),
            supportUrl = fetched.headers.supportUrl.orEmpty(),
            isStaticIp = isStatic,
            pinnedServerId = null,
            isExpanded = true,
            lastError = null
        )

        mutateState { current ->
            val nextSelected = current.selectedServerId ?: firstServerId
            current.copy(
                subscriptions = listOf(newGroup) + current.subscriptions,
                servers = current.servers + fetched.servers,
                selectedServerId = nextSelected
            )
        }

        return OperationResult(
            true,
            "اشتراک «$resolvedName» با ${fetched.servers.size} سرور اضافه شد.",
            newSubId
        )
    }

    /**
     * Refreshes an existing subscription. On failure, previous configs and quota are NEVER lost!
     */
    suspend fun refreshSubscription(
        subscriptionId: String,
        customNameOverride: String? = null,
        renewUrlHint: String? = null,
        staticIpHint: Boolean = false,
        wasDuplicateReimport: Boolean = false
    ): OperationResult {
        val currentSub = _state.value.subscriptions.firstOrNull { it.id == subscriptionId }
            ?: return OperationResult(false, "اشتراک مورد نظر پیدا نشد.")

        if (currentSub.isStandalone || currentSub.url.isBlank()) {
            return OperationResult(false, "این گروه لینک اشتراک ندارد.")
        }

        val fetched = fetchSubscriptionRemote(currentSub.url, currentSub.id)
        if (fetched == null || fetched.errorFa != null) {
            val errMsg = fetched?.errorFa ?: "به‌روزرسانی ناموفق بود؛ کانفیگ‌های قبلی حفظ شدند."
            mutateState { st ->
                st.copy(
                    subscriptions = st.subscriptions.map {
                        if (it.id == subscriptionId) it.copy(lastError = errMsg) else it
                    }
                )
            }
            return OperationResult(false, "$errMsg (کانفیگ‌های قبلی حفظ شدند)", subscriptionId)
        }

        val previousServersForSub = _state.value.servers.filter { it.subscriptionId == subscriptionId }
        val prevById = previousServersForSub.associateBy { it.id }

        val mergedServers = fetched.servers.map { srv ->
            val old = prevById[srv.id]
            if (old != null) {
                srv.copy(isFavorite = old.isFavorite, lastPingMs = old.lastPingMs)
            } else {
                srv
            }
        }

        val safeHeaderTitle = sanitizeHeaderTitle(fetched.headers.title, currentSub.url)
        val existingNameClean = if (!currentSub.isCustomName && looksLikeUrlOrDomain(currentSub.name, currentSub.url)) {
            null
        } else {
            currentSub.name
        }
        val otherSubNames = _state.value.subscriptions.filter { it.id != subscriptionId }.map { it.name }.toSet()
        val resolvedName = when {
            !customNameOverride.isNullOrBlank() -> customNameOverride
            currentSub.isCustomName -> currentSub.name
            safeHeaderTitle != null -> safeHeaderTitle
            existingNameClean != null -> existingNameClean
            else -> nextCleanSubscriptionName(otherSubNames)
        }

        // Preserve user's explicit Static IP choice only; never auto-enable from headers/hints
        val isStatic = currentSub.isStaticIp
        val nextPinnedId = if (isStatic) {
            val prevPin = currentSub.pinnedServerId
            when {
                prevPin != null && mergedServers.any { it.id == prevPin } -> prevPin
                prevPin == null -> mergedServers.firstOrNull()?.id
                // Static IP protection: do NOT silently jump to another IP if pinned server disappeared!
                else -> prevPin
            }
        } else {
            null
        }

        mutateState { st ->
            val otherServers = st.servers.filterNot { it.subscriptionId == subscriptionId }
            val allServers = otherServers + mergedServers
            val updatedSub = currentSub.copy(
                name = resolvedName,
                isCustomName = currentSub.isCustomName || !customNameOverride.isNullOrBlank(),
                uploadBytes = if (fetched.headers.hasQuotaInfo) fetched.headers.uploadBytes else currentSub.uploadBytes,
                downloadBytes = if (fetched.headers.hasQuotaInfo) fetched.headers.downloadBytes else currentSub.downloadBytes,
                totalBytes = if (fetched.headers.hasQuotaInfo) fetched.headers.totalBytes else currentSub.totalBytes,
                hasQuotaInfo = fetched.headers.hasQuotaInfo || currentSub.hasQuotaInfo,
                expireTimestampSeconds = if (fetched.headers.hasQuotaInfo) fetched.headers.expireTimestampSeconds else currentSub.expireTimestampSeconds,
                lastUpdatedMillis = System.currentTimeMillis(),
                updateIntervalHours = fetched.headers.updateIntervalHours ?: currentSub.updateIntervalHours,
                renewUrl = renewUrlHint?.takeIf { it.isNotBlank() }
                    ?: fetched.headers.renewUrl?.takeIf { it.isNotBlank() }
                    ?: currentSub.renewUrl,
                supportUrl = fetched.headers.supportUrl?.takeIf { it.isNotBlank() } ?: currentSub.supportUrl,
                isStaticIp = isStatic,
                pinnedServerId = nextPinnedId,
                lastError = null
            )

            // Preserve selectedServerId if still present; for non-static sub fallback to first server
            val currentSelected = st.selectedServerId
            val nextSelected = when {
                currentSelected != null && allServers.any { it.id == currentSelected } -> currentSelected
                !isStatic -> mergedServers.firstOrNull()?.id ?: allServers.firstOrNull()?.id
                else -> currentSelected // Static IP: wait for user choice rather than silently switching IP
            }

            st.copy(
                subscriptions = st.subscriptions.map { if (it.id == subscriptionId) updatedSub else it },
                servers = allServers,
                selectedServerId = nextSelected
            )
        }

        val prefix = if (wasDuplicateReimport) "اشتراک تکراری شناسایی شد و به‌روز شد" else "اشتراک «$resolvedName» به‌روزرسانی شد"
        return OperationResult(true, "$prefix (${mergedServers.size} سرور).", subscriptionId)
    }

    suspend fun refreshAllSubscriptions(): OperationResult {
        val remoteSubs = _state.value.subscriptions.filter { !it.isStandalone && it.url.isNotBlank() }
        if (remoteSubs.isEmpty()) {
            return OperationResult(false, "اشتراک آنلاینی برای به‌روزرسانی وجود ندارد.")
        }
        var okCount = 0
        var failCount = 0
        for (sub in remoteSubs) {
            val res = refreshSubscription(sub.id)
            if (res.success) okCount++ else failCount++
        }
        return if (failCount == 0) {
            OperationResult(true, "همه $okCount اشتراک با موفقیت به‌روزرسانی شدند.")
        } else {
            OperationResult(
                okCount > 0,
                "$okCount اشتراک به‌روز شد و $failCount اشتراک خطا داشت (کانفیگ‌های قبلی حفظ شدند)."
            )
        }
    }

    private data class RemoteSubFetch(
        val headers: com.sourcvpn.app.core.ParsedSubscriptionHeaders,
        val servers: List<ServerConfig>,
        val errorFa: String? = null
    )

    private suspend fun fetchSubscriptionRemote(url: String, subId: String): RemoteSubFetch? =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "SourcVPN/1.0 (Android; v2rayNG compatible)")
                    .header("Accept", "*/*")
                    .build()

                val callResponse: Response = if (VpnStateHolder.isLocalProxyReady()) {
                    val activeClient = if (VpnStateHolder.activeLocalHttpPort == XrayConfigBuilder.INTERNAL_HTTP_PORT) {
                        internalProxyHttpClient
                    } else {
                        proxyHttpClient
                    }
                    try {
                        activeClient.newCall(request).execute()
                    } catch (_: IOException) {
                        httpClient.newCall(request).execute()
                    }
                } else {
                    httpClient.newCall(request).execute()
                }
                callResponse.use { response ->
                    if (!response.isSuccessful) {
                        return@withContext RemoteSubFetch(
                            headers = com.sourcvpn.app.core.ParsedSubscriptionHeaders(),
                            servers = emptyList(),
                            errorFa = "پاسخ نامعتبر از سرور اشتراک (کد ${response.code})"
                        )
                    }
                    val body = response.body?.string().orEmpty()
                    val headerMap = linkedMapOf<String, String>()
                    for (i in 0 until response.headers.size) {
                        headerMap[response.headers.name(i)] = response.headers.value(i)
                    }

                    val parsedHeaders = ConfigParser.parseSubscriptionHeaders(headerMap)
                    val servers = ConfigParser.parseSubscriptionBody(body, subId)

                    if (servers.isEmpty()) {
                        return@withContext RemoteSubFetch(
                            headers = parsedHeaders,
                            servers = emptyList(),
                            errorFa = "کانفیگ معتبری در پاسخ لینک اشتراک یافت نشد."
                        )
                    }

                    VpnStateHolder.appendLog("Fetched sub $url: ${servers.size} servers, quota=${parsedHeaders.hasQuotaInfo}")
                    RemoteSubFetch(parsedHeaders, servers, null)
                }
            } catch (e: Exception) {
                VpnStateHolder.appendLog("Sub fetch error ($url): ${e.message}")
                RemoteSubFetch(
                    headers = com.sourcvpn.app.core.ParsedSubscriptionHeaders(),
                    servers = emptyList(),
                    errorFa = "خطا در ارتباط با لینک اشتراک: ${e.localizedMessage ?: "عدم دسترسی"}"
                )
            }
        }

    suspend fun selectServer(serverId: String) {
        mutateState { st ->
            val target = st.servers.firstOrNull { it.id == serverId } ?: return@mutateState st
            // If user explicitly chooses a different server inside a Static IP subscription,
            // update its pinned server and clear the old pinned Country+City so the new server's location becomes the new anchor.
            val updatedSubs = st.subscriptions.map { sub ->
                if (sub.id == target.subscriptionId && sub.isStaticIp) {
                    val serverChanged = sub.pinnedServerId != null && sub.pinnedServerId != serverId
                    sub.copy(
                        pinnedServerId = serverId,
                        pinnedLocationKey = if (serverChanged) null else sub.pinnedLocationKey,
                        pinnedLocationLabelFa = if (serverChanged) null else sub.pinnedLocationLabelFa
                    )
                } else {
                    sub
                }
            }
            st.copy(
                subscriptions = updatedSubs,
                selectedServerId = serverId
            )
        }
    }

    suspend fun recordPinnedStaticLocation(subscriptionId: String, locationKey: String, locationLabelFa: String) {
        mutateState { st ->
            st.copy(
                subscriptions = st.subscriptions.map { sub ->
                    if (sub.id == subscriptionId && sub.isStaticIp) {
                        sub.copy(
                            pinnedLocationKey = locationKey,
                            pinnedLocationLabelFa = locationLabelFa
                        )
                    } else {
                        sub
                    }
                }
            )
        }
    }

    suspend fun toggleServerFavorite(serverId: String) {
        mutateState { st ->
            st.copy(
                servers = st.servers.map {
                    if (it.id == serverId) it.copy(isFavorite = !it.isFavorite) else it
                }
            )
        }
    }

    suspend fun updateServerPing(serverId: String, pingMs: Int) {
        mutateState { st ->
            st.copy(
                servers = st.servers.map {
                    if (it.id == serverId) it.copy(lastPingMs = pingMs) else it
                }
            )
        }
    }

    suspend fun updateServerPingsBatch(results: Map<String, Int>) {
        if (results.isEmpty()) return
        mutateState { st ->
            st.copy(
                servers = st.servers.map { srv ->
                    val ping = results[srv.id]
                    if (ping != null) srv.copy(lastPingMs = ping) else srv
                }
            )
        }
    }

    suspend fun renameSubscription(subscriptionId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        mutateState { st ->
            st.copy(
                subscriptions = st.subscriptions.map {
                    if (it.id == subscriptionId) it.copy(name = clean, isCustomName = true) else it
                }
            )
        }
    }

    suspend fun toggleSubscriptionExpanded(subscriptionId: String) {
        mutateState { st ->
            st.copy(
                subscriptions = st.subscriptions.map {
                    if (it.id == subscriptionId) it.copy(isExpanded = !it.isExpanded) else it
                }
            )
        }
    }

    suspend fun setSubscriptionStaticIp(subscriptionId: String, enabled: Boolean) {
        mutateState { st ->
            val subServers = st.servers.filter { it.subscriptionId == subscriptionId }
            val preferredPin = st.selectedServerId?.takeIf { sel -> subServers.any { it.id == sel } }
                ?: subServers.firstOrNull()?.id
            st.copy(
                subscriptions = st.subscriptions.map {
                    if (it.id == subscriptionId) {
                        it.copy(
                            isStaticIp = enabled,
                            pinnedServerId = if (enabled) (it.pinnedServerId ?: preferredPin) else null,
                            pinnedLocationKey = if (enabled) it.pinnedLocationKey else null,
                            pinnedLocationLabelFa = if (enabled) it.pinnedLocationLabelFa else null
                        )
                    } else {
                        it
                    }
                }
            )
        }
    }

    suspend fun setSubscriptionRenewUrl(subscriptionId: String, url: String) {
        mutateState { st ->
            st.copy(
                subscriptions = st.subscriptions.map {
                    if (it.id == subscriptionId) it.copy(renewUrl = url.trim()) else it
                }
            )
        }
    }

    suspend fun deleteSubscription(subscriptionId: String) {
        mutateState { st ->
            val remainingSubs = st.subscriptions.filterNot { it.id == subscriptionId }
            val remainingServers = st.servers.filterNot { it.subscriptionId == subscriptionId }
            val nextSelected = if (remainingServers.any { it.id == st.selectedServerId }) {
                st.selectedServerId
            } else {
                remainingServers.firstOrNull()?.id
            }
            st.copy(
                subscriptions = remainingSubs,
                servers = remainingServers,
                selectedServerId = nextSelected
            )
        }
    }

    suspend fun updateServer(edited: ServerConfig) {
        val cleanName = edited.name.trim().ifBlank { "${edited.address.trim()}:${edited.port}" }
        val cleanAddr = edited.address.trim()
        val cleanNet = edited.network.trim().lowercase().ifBlank { "tcp" }
        val cleanSec = edited.security.trim().lowercase().ifBlank { "none" }
        val cleanHeader = edited.headerType.trim().lowercase().ifBlank { "none" }
        val country = com.sourcvpn.app.util.CountryDetector.detect(cleanName, cleanAddr)
        val summary = when (edited.protocol) {
            com.sourcvpn.app.data.model.ProtocolType.HYSTERIA2 ->
                if (edited.hysteriaObfsType.equals("salamander", ignoreCase = true)) "QUIC · Salamander" else "QUIC · TLS"
            com.sourcvpn.app.data.model.ProtocolType.WIREGUARD -> "UDP · WG"
            com.sourcvpn.app.data.model.ProtocolType.SOCKS -> "SOCKS5"
            com.sourcvpn.app.data.model.ProtocolType.HTTP -> if (cleanSec == "tls") "HTTPS" else "HTTP"
            com.sourcvpn.app.data.model.ProtocolType.CUSTOM_JSON -> edited.securitySummary.ifBlank { "JSON" }
            else -> ConfigParser.buildSecuritySummary(cleanNet, cleanSec, cleanHeader)
        }
        val preSerialized = edited.copy(
            name = cleanName,
            address = cleanAddr,
            port = edited.port.coerceIn(1, 65535),
            network = cleanNet,
            security = cleanSec,
            headerType = cleanHeader,
            countryCode = country.code,
            countryNameFa = country.nameFa,
            flagEmoji = country.flag,
            securitySummary = summary,
            lastPingMs = null
        )
        val normalized = preSerialized.copy(
            rawUri = com.sourcvpn.app.core.ConfigSerializer.serialize(preSerialized)
        )
        mutateState { st ->
            st.copy(
                servers = st.servers.map { if (it.id == normalized.id) normalized else it }
            )
        }
    }

    suspend fun deleteServer(serverId: String) {
        mutateState { st ->
            val remainingServers = st.servers.filterNot { it.id == serverId }
            val nextSelected = if (st.selectedServerId == serverId) {
                remainingServers.firstOrNull()?.id
            } else {
                st.selectedServerId
            }
            st.copy(
                servers = remainingServers,
                selectedServerId = nextSelected
            )
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        mutateState { st ->
            st.copy(settings = transform(st.settings))
        }
    }

    private fun sanitizeHeaderTitle(rawTitle: String?, subUrl: String): String? {
        val clean = rawTitle?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return if (looksLikeUrlOrDomain(clean, subUrl)) null else clean
    }

    private fun looksLikeUrlOrDomain(text: String, subUrl: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        val lower = trimmed.lowercase()
        if (lower.contains("://") || lower.contains("www.")) return true
        // Never leak the subscription's own domain/host or URL path token in visible subscription titles
        try {
            val parsedUri = Uri.parse(subUrl)
            val host = parsedUri.host?.trim()?.lowercase()?.removePrefix("www.")
            if (!host.isNullOrBlank() && lower.contains(host)) return true
            val lastSeg = parsedUri.lastPathSegment?.trim()?.lowercase()
            if (!lastSeg.isNullOrBlank() && lastSeg.length >= 6 && lower == lastSeg) return true
        } catch (_: Exception) {
        }
        // Reject raw domain names, IPv4 literals, or raw hex/UUID tokens
        val domainRegex = Regex("""(?i)(?:^|[\s/])(?:[a-z0-9-]+\.)+[a-z]{2,12}(?::\d{1,5})?(?:$|[\s/])""")
        val ipRegex = Regex("""(?:\d{1,3}\.){3}\d{1,3}""")
        val rawTokenRegex = Regex("""^[0-9a-f_-]{10,}$""")
        return domainRegex.containsMatchIn(lower) || ipRegex.containsMatchIn(lower) || rawTokenRegex.matches(lower)
    }

    private fun nextCleanSubscriptionName(existingNames: Set<String>): String {
        if ("اشتراک من" !in existingNames) return "اشتراک من"
        var index = 2
        while (true) {
            val candidate = "اشتراک ${JalaliCalendar.toPersianDigits(index)}"
            if (candidate !in existingNames) return candidate
            index++
        }
    }

    /**
     * Builds an OkHttpClient tolerant of self-signed 3x-ui panel TLS certs if needed while keeping fast timeouts.
     */
    private fun buildSubscriptionHttpClient(proxyPort: Int?): OkHttpClient {
        val localProxy = if (proxyPort != null) {
            Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", proxyPort))
        } else {
            null
        }
        return try {
            val trustAllCerts = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            })
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, trustAllCerts, SecureRandom())
            OkHttpClient.Builder().apply {
                sslSocketFactory(sslContext.socketFactory, trustAllCerts[0] as X509TrustManager)
                hostnameVerifier { _, _ -> true }
                connectTimeout(12, TimeUnit.SECONDS)
                readTimeout(15, TimeUnit.SECONDS)
                followRedirects(true)
                followSslRedirects(true)
                if (localProxy != null) proxy(localProxy)
            }.build()
        } catch (_: Exception) {
            OkHttpClient.Builder().apply {
                connectTimeout(12, TimeUnit.SECONDS)
                readTimeout(15, TimeUnit.SECONDS)
                if (localProxy != null) proxy(localProxy)
            }.build()
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: SourcRepository? = null

        fun getInstance(context: Context): SourcRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SourcRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
