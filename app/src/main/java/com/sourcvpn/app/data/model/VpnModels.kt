package com.sourcvpn.app.data.model

enum class ProtocolType(val displayName: String) {
    VLESS("VLESS"),
    VMESS("VMess"),
    TROJAN("Trojan"),
    SHADOWSOCKS("Shadowsocks"),
    HYSTERIA2("Hysteria2"),
    WIREGUARD("WireGuard"),
    SOCKS("SOCKS5"),
    HTTP("HTTP"),
    CUSTOM_JSON("Xray JSON")
}

data class ServerConfig(
    val id: String,
    val subscriptionId: String,
    val name: String,
    val protocol: ProtocolType,
    val address: String,
    val port: Int,
    val rawUri: String,
    val countryCode: String = "UN",
    val countryNameFa: String = "نامشخص",
    val flagEmoji: String = "🌐",
    val isFavorite: Boolean = false,
    val lastPingMs: Int? = null, // null = untested, -1 = timeout/failed, >0 = ms
    val securitySummary: String = "TCP",
    // Protocol parameters
    val uuid: String = "",
    val alterId: Int = 0,
    val encryption: String = "none",
    val flow: String = "",
    val network: String = "tcp", // tcp, ws, grpc, httpupgrade, xhttp, splithttp, h2, kcp
    val headerType: String = "none",
    val host: String = "",
    val path: String = "",
    val security: String = "none", // none, tls, reality
    val sni: String = "",
    val fingerprint: String = "",
    val alpn: String = "",
    val realityPublicKey: String = "",
    val realityShortId: String = "",
    val realitySpiderX: String = "",
    val serviceName: String = "",
    val grpcMode: String = "gun",
    val xhttpMode: String = "auto",
    val allowInsecure: Boolean = false,
    val shadowsocksMethod: String = "",
    // Extended protocol parameters (SOCKS/HTTP, ECH, XHTTP extra, WireGuard, Hysteria2, Raw Xray JSON)
    val username: String = "",
    val echConfigList: String = "",
    val xhttpExtra: String = "",
    val wireGuardPublicKey: String = "",
    val wireGuardPreSharedKey: String = "",
    val wireGuardLocalAddress: String = "",
    val wireGuardReserved: String = "",
    val wireGuardMtu: Int = 1420,
    val wireGuardKeepAlive: Int = 25,
    val hysteriaObfsType: String = "",
    val hysteriaObfsPassword: String = "",
    val hysteriaPinSha256: String = "",
    val rawOutboundJson: String = "",
    val finalMaskJson: String = "",
    val enableFragmentOverride: Boolean = false
)

data class SubscriptionGroup(
    val id: String,
    val name: String,
    val isCustomName: Boolean = false,
    val url: String = "",
    val isStandalone: Boolean = false,
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val hasQuotaInfo: Boolean = false,
    val expireTimestampSeconds: Long = 0L,
    val lastUpdatedMillis: Long = 0L,
    val updateIntervalHours: Int = 12,
    val renewUrl: String = "",
    val supportUrl: String = "",
    val isStaticIp: Boolean = false,
    val pinnedServerId: String? = null,
    val pinnedLocationKey: String? = null,      // Normalized "DE|frankfurt" — Static IP criterion (Country + City)
    val pinnedLocationLabelFa: String? = null,  // e.g. "🇩🇪 آلمان · فرانکفورت"
    val isExpanded: Boolean = true,
    val lastError: String? = null
) {
    val usedBytes: Long
        get() = (uploadBytes + downloadBytes).coerceAtLeast(0L)

    val remainingBytes: Long
        get() = if (totalBytes > 0L) (totalBytes - usedBytes).coerceAtLeast(0L) else 0L

    val usageProgress: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val remainingProgress: Float
        get() = if (totalBytes > 0L) (remainingBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 1f
}

enum class ThemeMode(val labelFa: String) {
    DARK("تاریک"),
    LIGHT("روشن"),
    SYSTEM("مطابق سیستم")
}

enum class AppLanguage(val code: String, val nativeName: String) {
    FA("fa", "فارسی"),
    EN("en", "English"),
    RU("ru", "Русский")
}

data class AppSettings(
    val autoUpdateEnabled: Boolean = true,
    val autoUpdateIntervalHours: Int = 12,
    val bypassIranDomains: Boolean = true,
    val bypassLan: Boolean = true,
    val lanProxyShareEnabled: Boolean = false,
    val primaryDns: String = "1.1.1.1",
    val secondaryDns: String = "8.8.8.8",
    val perAppVpnEnabled: Boolean = false,
    val perAppOnlySelectedUseVpn: Boolean = true,
    val selectedAppPackages: Set<String> = emptySet(),
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.FA,
    val enableMux: Boolean = false,
    val enableFragment: Boolean = false,
    val staticIpAutoReconnect: Boolean = false,
    val testUrl: String = "https://www.gstatic.com/generate_204",
    val disabledDirectPresetIds: Set<String> = emptySet(),
    val customDirectDomains: List<String> = emptyList(),
    val hasAcceptedVpnDisclosure: Boolean = false,
    val dismissedQuotaAlertKeys: Set<String> = emptySet(),
    val ignoredUpdateVersion: String = ""
)

enum class VpnConnectionState {
    DISCONNECTED,
    CONNECTING,
    VERIFYING_TRAFFIC,
    CONNECTED_VERIFIED,
    CONNECTED_NO_TRAFFIC,
    RECONNECTING_STATIC_IP,
    ERROR
}

data class VpnRuntimeStatus(
    val state: VpnConnectionState = VpnConnectionState.DISCONNECTED,
    val activeServerId: String? = null,
    val activeServerName: String = "",
    val activeSubscriptionId: String? = null,
    val isStaticIpLocked: Boolean = false,
    val verifiedLatencyMs: Int? = null,
    val exitCountryCode: String? = null,
    val exitCityRaw: String? = null,
    val exitLocationDisplayFa: String? = null,     // e.g. "🇩🇪 آلمان · فرانکفورت" (Country + City ONLY, no raw IP)
    val exitLocationKey: String? = null,           // e.g. "DE|frankfurt"
    val expectedPinnedLocationFa: String? = null,  // Previous pinned Country + City for Static IP check
    val staticLocationChanged: Boolean = false,    // True if Country or City changed on a Static IP subscription
    val downloadSpeedBps: Long = 0L,
    val uploadSpeedBps: Long = 0L,
    val sessionDownloadBytes: Long = 0L,
    val sessionUploadBytes: Long = 0L,
    val connectedSinceMillis: Long = 0L,
    val statusDetailFa: String = "آماده اتصال",
    val errorMessageFa: String? = null
) {
    val isActiveOrBusy: Boolean
        get() = state != VpnConnectionState.DISCONNECTED && state != VpnConnectionState.ERROR

    val isConnected: Boolean
        get() = state == VpnConnectionState.CONNECTED_VERIFIED || state == VpnConnectionState.CONNECTED_NO_TRAFFIC
}

data class LanConnectedClient(
    val ip: String,
    val protocolLabel: String = "HTTP",
    val activeConnections: Int = 0,
    val isActiveNow: Boolean = false,
    val downloadBytes: Long = 0L,
    val uploadBytes: Long = 0L,
    val downloadSpeedBps: Long = 0L,
    val uploadSpeedBps: Long = 0L,
    val firstSeenMillis: Long = 0L,
    val lastActiveMillis: Long = 0L
) {
    val totalBytes: Long
        get() = downloadBytes + uploadBytes
}

data class LanShareRuntimeStats(
    val isRelayRunning: Boolean = false,
    val activeClientCount: Int = 0,
    val totalDownloadBytes: Long = 0L,
    val totalUploadBytes: Long = 0L,
    val totalDownloadSpeedBps: Long = 0L,
    val totalUploadSpeedBps: Long = 0L,
    val clients: List<LanConnectedClient> = emptyList()
)

enum class DiagnosticStatus {
    PENDING,
    RUNNING,
    PASSED,
    WARNING,
    FAILED
}

data class DiagnosticStepResult(
    val id: String,
    val titleFa: String,
    val status: DiagnosticStatus = DiagnosticStatus.PENDING,
    val summaryFa: String = "در صف بررسی...",
    val technicalDetail: String = "",
    val tipFa: String = ""
)

data class DiagnosticReport(
    val isRunning: Boolean = false,
    val completedAtMillis: Long = 0L,
    val steps: List<DiagnosticStepResult> = emptyList(),
    val overallSummaryFa: String = "",
    val recommendedActionFa: String = "",
    val serverName: String = "",
    val subscriptionName: String = "",
    val subscriptionQuotaSummary: String = "",
    val subscriptionExpirySummary: String = "",
    val networkTypeFa: String = "",
    val exitLocationDisplayFa: String = ""
)

enum class SpeedTestPhase(val labelFa: String) {
    IDLE("آماده تست سرعت"),
    PING("در حال اندازه‌گیری پینگ..."),
    DOWNLOAD("در حال تست سرعت دانلود..."),
    UPLOAD("در حال تست سرعت آپلود..."),
    DONE("تست سرعت کامل شد"),
    ERROR("خطا در انجام تست سرعت")
}

data class SpeedTestResult(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val viaVpn: Boolean = false,
    val serverLabel: String = "",
    val pingMs: Int? = null,
    val jitterMs: Int? = null,
    val downloadMbps: Double = 0.0,
    val uploadMbps: Double = 0.0,
    val currentGaugeMbps: Double = 0.0,
    val progress: Float = 0f,
    val exitCountryCode: String? = null,
    val exitCityRaw: String? = null,
    val exitLocationDisplayFa: String = "",
    val qualityRatingKey: String = "", // "", "EXCELLENT", "GOOD", "FAIR", "WEAK"
    val errorMessageFa: String? = null,
    val completedAtMillis: Long = 0L
)

data class PersistedAppState(
    val subscriptions: List<SubscriptionGroup> = emptyList(),
    val servers: List<ServerConfig> = emptyList(),
    val selectedServerId: String? = null,
    val settings: AppSettings = AppSettings(),
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
    }
}
