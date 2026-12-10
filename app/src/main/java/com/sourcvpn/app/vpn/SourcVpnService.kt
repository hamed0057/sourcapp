package com.sourcvpn.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.sourcvpn.app.MainActivity
import com.sourcvpn.app.R
import com.sourcvpn.app.core.ExitLocationResolver
import com.sourcvpn.app.core.XrayConfigBuilder
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.data.model.VpnConnectionState
import com.sourcvpn.app.data.repository.SourcRepository
import com.sourcvpn.app.util.JalaliCalendar
import hev.htproxy.TProxyService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class SourcVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val vpnMutex = Mutex()
    private val sessionGeneration = AtomicLong(0L)
    private val isStopping = AtomicBoolean(false)
    private val isScreenInteractive = AtomicBoolean(true)

    private var coreController: CoreController? = null
    private var tunInterface: ParcelFileDescriptor? = null
    private var statsJob: Job? = null
    private var verifyJob: Job? = null
    private var reconnectJob: Job? = null

    private var currentServer: ServerConfig? = null
    private var currentSubscriptionId: String? = null
    private var currentStaticIpLocked: Boolean = false
    private var currentSettings: AppSettings = AppSettings()

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var screenReceiverRegistered = false

    private var lastTxBytes = 0L
    private var lastRxBytes = 0L
    private var lastStatsTimestampMs = 0L
    private var lastNotificationUpdateMs = 0L

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive.set(false)
                    statsJob?.cancel()
                    // Set a calm static notification once so SystemUI isn't woken up during Doze
                    val st = VpnStateHolder.status.value
                    if (st.state == VpnConnectionState.CONNECTED_VERIFIED) {
                        val lang = currentSettings.language
                        val loc = ExitLocationResolver.formatLocalizedExitLocation(
                            st.exitCountryCode,
                            st.exitCityRaw,
                            st.exitLocationDisplayFa,
                            lang
                        ).ifBlank { tr(lang, "عبور ترافیک تایید شد", "Traffic verified", "Трафик подтверждён") }
                        updateNotification(
                            title = "${tr(lang, "متصل", "Connected", "Подключено")} · ${st.activeServerName}",
                            body = loc
                        )
                    }
                }

                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive.set(true)
                    if (!isStopping.get() && coreController != null && tunInterface != null) {
                        startStatsPolling()
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenInteractive.set(pm?.isInteractive != false)
        registerScreenReceiver()
        try {
            Libv2ray.initCoreEnv(filesDir.absolutePath, "")
            VpnStateHolder.appendLog("Xray env initialized: ${Libv2ray.checkVersionX()}")
        } catch (t: Throwable) {
            VpnStateHolder.appendLog("Xray init warning: ${t.message}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            if (coreController == null) {
                stopSelf()
            }
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_DISCONNECT -> {
                VpnStateHolder.appendLog("User requested disconnect.")
                stopVpnSession()
                return START_NOT_STICKY
            }

            ACTION_CONNECT, ACTION_RECONNECT -> {
                val serverId = intent.getStringExtra(EXTRA_SERVER_ID)
                val repo = SourcRepository.getInstance(applicationContext)
                val state = repo.state.value
                val targetServer = state.servers.firstOrNull { it.id == serverId }
                    ?: state.servers.firstOrNull { it.id == state.selectedServerId }
                    ?: state.servers.firstOrNull()

                if (targetServer == null) {
                    VpnStateHolder.setDisconnected("سروری برای اتصال انتخاب نشده است.")
                    SourcQuickSettingsTileService.requestTileRefresh(applicationContext)
                    stopSelf()
                    return START_NOT_STICKY
                }

                val sub = state.subscriptions.firstOrNull { it.id == targetServer.subscriptionId }
                val staticLocked = (sub?.isStaticIp == true) || state.settings.staticIpAutoReconnect
                currentSettings = state.settings
                val lang = state.settings.language

                startForegroundSafe(
                    title = "${tr(lang, "در حال اتصال به", "Connecting to", "Подключение к")} ${targetServer.name}",
                    body = if (staticLocked) {
                        tr(lang, "حالت IP ثابت (کشور و شهر ثابت) فعال است", "Static IP lock active", "Защита статик IP активна")
                    } else {
                        tr(lang, "راه‌اندازی هسته Xray...", "Starting Xray core...", "Запуск ядра Xray...")
                    }
                )

                val gen = sessionGeneration.incrementAndGet()
                serviceScope.launch {
                    startVpnSession(
                        generation = gen,
                        server = targetServer,
                        subscriptionId = sub?.id,
                        staticIpLocked = staticLocked,
                        settings = state.settings
                    )
                }
                return START_REDELIVER_INTENT
            }

            else -> return START_NOT_STICKY
        }
    }

    private suspend fun startVpnSession(
        generation: Long,
        server: ServerConfig,
        subscriptionId: String?,
        staticIpLocked: Boolean,
        settings: AppSettings
    ) {
        vpnMutex.withLock {
            if (generation != sessionGeneration.get()) return
            isStopping.set(false)
            teardownInternalsOnly()

            currentServer = server
            currentSubscriptionId = subscriptionId
            currentStaticIpLocked = staticIpLocked
            currentSettings = settings

            val repo = SourcRepository.getInstance(applicationContext)
            val subSnapshot = subscriptionId?.let { id ->
                repo.state.value.subscriptions.firstOrNull { it.id == id }
            }

            VpnStateHolder.updateStatus {
                it.copy(
                    state = VpnConnectionState.CONNECTING,
                    activeServerId = server.id,
                    activeServerName = server.name,
                    activeSubscriptionId = subscriptionId,
                    isStaticIpLocked = staticIpLocked,
                    verifiedLatencyMs = null,
                    exitLocationDisplayFa = null,
                    exitCountryCode = null,
                    exitCityRaw = null,
                    exitLocationKey = null,
                    expectedPinnedLocationFa = subSnapshot?.pinnedLocationLabelFa,
                    staticLocationChanged = false,
                    downloadSpeedBps = 0L,
                    uploadSpeedBps = 0L,
                    sessionDownloadBytes = 0L,
                    sessionUploadBytes = 0L,
                    connectedSinceMillis = 0L,
                    statusDetailFa = "در حال راه‌اندازی هسته Xray-core...",
                    errorMessageFa = null
                )
            }
            VpnStateHolder.appendLog("Connecting to ${server.name} (${server.protocol.displayName} ${server.address}:${server.port})")
            SourcQuickSettingsTileService.requestTileRefresh(applicationContext)

            try {
                val forceProxyHosts = collectForceProxyHosts(repo)
                val xrayConfigJson = XrayConfigBuilder.buildVpnConfig(server, settings, forceProxyHosts)

                val callback = object : CoreCallbackHandler {
                    override fun startup(): Long {
                        VpnStateHolder.appendLog("Xray-core started successfully.")
                        return 0L
                    }

                    override fun shutdown(): Long {
                        VpnStateHolder.appendLog("Xray-core shut down.")
                        return 0L
                    }

                    override fun onEmitStatus(code: Long, msg: String?): Long {
                        if (!msg.isNullOrBlank()) {
                            VpnStateHolder.appendLog("Core[$code]: $msg")
                        }
                        return 0L
                    }
                }

                val controller = Libv2ray.newCoreController(callback)
                coreController = controller
                VpnStateHolder.activeLocalHttpPort = XrayConfigBuilder.internalHttpPort(settings)
                controller.startLoop(xrayConfigJson, 0)

                if (settings.lanProxyShareEnabled) {
                    LanShareProxyRelay.start(
                        listenHttpPort = XrayConfigBuilder.LOCAL_HTTP_PORT,
                        targetHttpPort = XrayConfigBuilder.INTERNAL_HTTP_PORT,
                        listenSocksPort = XrayConfigBuilder.LOCAL_SOCKS_PORT,
                        targetSocksPort = XrayConfigBuilder.INTERNAL_SOCKS_PORT
                    )
                } else {
                    LanShareProxyRelay.stop()
                }

                val pfd = establishTunInterface(settings)
                    ?: throw IllegalStateException("ساخت رابط VPN توسط سیستم‌عامل اندروید رد شد. لطفاً دسترسی VPN را تایید کنید.")
                tunInterface = pfd

                val tproxyConf = writeHevTunnelConfig(settings)
                val started = TProxyService.TProxyStartService(tproxyConf.absolutePath, pfd.fd)
                if (!started) {
                    throw IllegalStateException("راه‌اندازی تونل ترافیک (tun2socks) با خطا مواجه شد.")
                }
                VpnStateHolder.appendLog("hev-socks5-tunnel started on TUN fd=${pfd.fd}")

                val connectedAt = System.currentTimeMillis()
                lastTxBytes = 0L
                lastRxBytes = 0L
                lastStatsTimestampMs = connectedAt
                lastNotificationUpdateMs = connectedAt

                VpnStateHolder.updateStatus {
                    it.copy(
                        state = VpnConnectionState.VERIFYING_TRAFFIC,
                        connectedSinceMillis = connectedAt,
                        statusDetailFa = "در حال بررسی عبور واقعی ترافیک و موقعیت سرور..."
                    )
                }
                val lang = settings.language
                updateNotification(
                    title = "${tr(lang, "در حال بررسی ترافیک", "Verifying traffic", "Проверка трафика")} · ${server.name}",
                    body = tr(lang, "تایید عبور ترافیک از سرور انتخاب‌شده...", "Verifying encrypted tunnel...", "Проверка туннеля...")
                )

                // Always monitor physical network handoffs (Wi-Fi <-> 4G/5G) so long sessions auto-recover seamlessly
                registerNetworkWatcher(generation)

                if (isScreenInteractive.get()) {
                    startStatsPolling()
                }
                launchTrafficVerification(generation, controller, server, subscriptionId, staticIpLocked, settings)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                VpnStateHolder.appendLog("Connection error: ${t.message}")
                teardownInternalsOnly()
                val friendly = mapFriendlyVpnError(t.message)
                VpnStateHolder.setDisconnected(friendly)
                SourcQuickSettingsTileService.requestTileRefresh(applicationContext)
                withContext(Dispatchers.Main) {
                    stopForegroundCompat()
                    stopSelf()
                }
            }
        }
    }

    private fun establishTunInterface(settings: AppSettings): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("SourcVPN")
            .setMtu(TUN_MTU)
            .addAddress(TUN_IPV4, 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(settings.primaryDns.ifBlank { "1.1.1.1" })
            .addDnsServer(settings.secondaryDns.ifBlank { "8.8.8.8" })

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        // Per-App VPN (Split Tunneling) — SourcVPN itself always bypasses TUN so Xray sockets never loop
        if (settings.perAppVpnEnabled && settings.selectedAppPackages.isNotEmpty()) {
            if (settings.perAppOnlySelectedUseVpn) {
                var addedCount = 0
                for (pkg in settings.selectedAppPackages) {
                    if (pkg == packageName) continue
                    try {
                        builder.addAllowedApplication(pkg)
                        addedCount++
                    } catch (_: Exception) {
                    }
                }
                if (addedCount == 0) {
                    try {
                        builder.addDisallowedApplication(packageName)
                    } catch (_: Exception) {
                    }
                }
            } else {
                try {
                    builder.addDisallowedApplication(packageName)
                } catch (_: Exception) {
                }
                for (pkg in settings.selectedAppPackages) {
                    if (pkg == packageName) continue
                    try {
                        builder.addDisallowedApplication(pkg)
                    } catch (_: Exception) {
                    }
                }
            }
        } else {
            try {
                builder.addDisallowedApplication(packageName)
            } catch (_: Exception) {
            }
        }

        return builder.establish()
    }

    private fun writeHevTunnelConfig(settings: AppSettings): File {
        val confFile = File(filesDir, "hev_socks5_tunnel.yml")
        val socksPort = XrayConfigBuilder.internalSocksPort(settings)
        // Battery-optimized timeouts to release idle sockets quickly and reduce background memory/radio wakeups
        val yaml = """
            tunnel:
              name: tun0
              mtu: $TUN_MTU
              multi-queue: false
              ipv4: $TUN_IPV4
              icmp: 'off'

            socks5:
              port: $socksPort
              address: 127.0.0.1
              udp: 'udp'

            misc:
              task-stack-size: 65536
              connect-timeout: 12000
              tcp-read-write-timeout: 300000
              udp-read-write-timeout: 60000
              log-file: null
              log-level: error
        """.trimIndent()
        confFile.writeText(yaml)
        return confFile
    }

    /**
     * Verifies real traffic passing through the active Xray server AND resolves Country + City
     * (never displaying raw IP). For Static IP subscriptions, compares Country + City against
     * the subscription's pinned Country + City criterion!
     */
    private fun launchTrafficVerification(
        generation: Long,
        controller: CoreController,
        server: ServerConfig,
        subscriptionId: String?,
        staticIpLocked: Boolean,
        settings: AppSettings
    ) {
        verifyJob?.cancel()
        verifyJob = serviceScope.launch {
            delay(300)
            if (generation != sessionGeneration.get() || isStopping.get()) return@launch

            val urls = listOf(
                settings.testUrl.ifBlank { "https://www.gstatic.com/generate_204" },
                "https://cp.cloudflare.com/generate_204"
            ).distinct()

            var delayMs: Int? = null
            for (url in urls) {
                if (generation != sessionGeneration.get() || isStopping.get()) return@launch
                try {
                    val measured = controller.measureDelay(url)
                    if (measured > 0) {
                        delayMs = measured.toInt()
                        break
                    }
                } catch (e: Exception) {
                    VpnStateHolder.appendLog("Delay verify failed for $url: ${e.message}")
                }
            }

            // Resolve Country + City through Xray local proxy (no raw IP stored/shown!)
            val exitLocation = ExitLocationResolver.resolve(viaLocalProxy = true)
            val trafficConfirmed = delayMs != null || exitLocation != null

            if (!isActive || isStopping.get() || generation != sessionGeneration.get()) return@launch

            if (trafficConfirmed) {
                val finalPing = delayMs ?: 0
                val locDisplay = exitLocation?.displayFa
                val locKey = exitLocation?.locationKey
                val repo = SourcRepository.getInstance(applicationContext)
                if (finalPing > 0) {
                    try {
                        repo.updateServerPing(server.id, finalPing)
                    } catch (_: Throwable) {
                    }
                }

                // Evaluate Static IP stability criterion: Country + City must remain constant!
                var staticChanged = false
                var expectedLocLabel: String? = null
                if (staticIpLocked && subscriptionId != null && locKey != null && locDisplay != null) {
                    val sub = repo.state.value.subscriptions.firstOrNull { it.id == subscriptionId }
                    if (sub != null) {
                        val pinnedKey = sub.pinnedLocationKey
                        if (pinnedKey.isNullOrBlank()) {
                            // First verified connection: anchor Country + City for this Static IP subscription
                            repo.recordPinnedStaticLocation(subscriptionId, locKey, locDisplay)
                            expectedLocLabel = locDisplay
                        } else {
                            expectedLocLabel = sub.pinnedLocationLabelFa
                            if (!pinnedKey.equals(locKey, ignoreCase = true)) {
                                staticChanged = true
                                VpnStateHolder.appendLog("Static IP location mismatch! Expected=$pinnedKey, Actual=$locKey")
                            }
                        }
                    }
                }

                VpnStateHolder.appendLog("Traffic verified! Latency=${finalPing}ms, Location=${locDisplay ?: "unknown"}")
                VpnStateHolder.updateStatus {
                    it.copy(
                        state = VpnConnectionState.CONNECTED_VERIFIED,
                        verifiedLatencyMs = if (finalPing > 0) finalPing else it.verifiedLatencyMs,
                        exitLocationDisplayFa = locDisplay,
                        exitCountryCode = exitLocation?.countryCode,
                        exitCityRaw = exitLocation?.cityRaw,
                        exitLocationKey = locKey,
                        expectedPinnedLocationFa = expectedLocLabel ?: it.expectedPinnedLocationFa,
                        staticLocationChanged = staticChanged,
                        statusDetailFa = buildString {
                            if (staticChanged) {
                                append("متصل · هشدار تغییر موقعیت (کشور/شهر)")
                            } else {
                                append("متصل · عبور ترافیک تایید شد")
                                if (finalPing > 0) append(" (${JalaliCalendar.toPersianDigits(finalPing)} ms)")
                            }
                        }
                    )
                }
                val lang = settings.language
                val locLocalized = ExitLocationResolver.formatLocalizedExitLocation(
                    exitLocation?.countryCode,
                    exitLocation?.cityRaw,
                    locDisplay,
                    lang
                ).ifBlank { tr(lang, "عبور ترافیک تایید شد", "Traffic verified", "Трафик подтверждён") }
                updateNotification(
                    title = "${tr(lang, "متصل", "Connected", "Подключено")} · ${server.name}",
                    body = buildString {
                        if (staticIpLocked) append(tr(lang, "موقعیت ثابت · ", "Static IP · ", "Статик IP · "))
                        append(locLocalized)
                    }
                )
                SourcQuickSettingsTileService.requestTileRefresh(applicationContext)
            } else {
                val lang = settings.language
                VpnStateHolder.appendLog("Connected to TUN, but traffic verification failed!")
                VpnStateHolder.updateStatus {
                    it.copy(
                        state = VpnConnectionState.CONNECTED_NO_TRAFFIC,
                        statusDetailFa = "تونل فعال است اما ترافیک از سرور عبور نمی‌کند"
                    )
                }
                updateNotification(
                    title = "${tr(lang, "هشدار بدون ترافیک", "No Traffic Warning", "Нет трафика")} · ${server.name}",
                    body = tr(lang, "ترافیک از سرور عبور نمی‌کند — عیب‌یابی را اجرا کنید", "No tunnel traffic — run Diagnostics", "Трафик не проходит — запустите диагностику")
                )
                SourcQuickSettingsTileService.requestTileRefresh(applicationContext)
            }
        }
    }

    /**
     * Resilient Network Handoff & Long-Session Guardian:
     * Watches physical network availability (Wi-Fi <-> 4G/5G handoffs or temporary mobile dropouts).
     * Safely ignores initial dual-network registration bursts (Wi-Fi + Cellular both up) so it never
     * causes spurious reconnect loops, while cleanly re-anchoring Xray when Wi-Fi drops to Cellular,
     * Cellular upgrades to Wi-Fi, or total connectivity returns after an outage.
     */
    private fun registerNetworkWatcher(expectedGeneration: Long) {
        unregisterNetworkWatcher()
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()

        val registeredAtMs = System.currentTimeMillis()
        val availablePhysicalNets = ConcurrentHashMap<Long, Boolean>()

        fun scheduleReanchor(reason: String) {
            val targetServer = currentServer ?: return
            reconnectJob?.cancel()
            val newGen = sessionGeneration.incrementAndGet()
            reconnectJob = serviceScope.launch {
                delay(1500)
                if (isStopping.get() || newGen != sessionGeneration.get()) return@launch
                VpnStateHolder.appendLog("$reason — re-anchoring session to: ${targetServer.name}")
                startVpnSession(
                    generation = newGen,
                    server = targetServer,
                    subscriptionId = currentSubscriptionId,
                    staticIpLocked = currentStaticIpLocked,
                    settings = currentSettings
                )
            }
        }

        val cb = object : ConnectivityManager.NetworkCallback() {
            @Volatile
            private var hadTotalLoss = false

            override fun onLost(network: Network) {
                if (isStopping.get() || expectedGeneration != sessionGeneration.get()) return
                val wasWifi = availablePhysicalNets.remove(network.networkHandle) ?: return
                try {
                    setUnderlyingNetworks(null)
                } catch (_: Throwable) {
                }

                if (availablePhysicalNets.isEmpty()) {
                    hadTotalLoss = true
                    VpnStateHolder.appendLog("All underlying physical networks lost — awaiting network recovery.")
                    if (currentStaticIpLocked) {
                        VpnStateHolder.updateStatus {
                            it.copy(
                                state = VpnConnectionState.RECONNECTING_STATIC_IP,
                                statusDetailFa = "قطع اینترنت؛ در انتظار اتصال مجدد به همان موقعیت ثابت..."
                            )
                        }
                    } else {
                        VpnStateHolder.updateStatus {
                            it.copy(
                                statusDetailFa = "قطع موقت اینترنت؛ در انتظار بازگشت شبکه..."
                            )
                        }
                    }
                } else if (wasWifi && (System.currentTimeMillis() - registeredAtMs) >= 3000L) {
                    // Wi-Fi dropped while mobile data is already up: old Wi-Fi sockets are dead, re-anchor cleanly
                    scheduleReanchor("Wi-Fi lost, handing off to mobile data")
                }
            }

            override fun onAvailable(network: Network) {
                if (isStopping.get() || expectedGeneration != sessionGeneration.get()) return
                val caps = try {
                    cm.getNetworkCapabilities(network)
                } catch (_: Throwable) {
                    null
                }
                val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                val hadWifiBefore = availablePhysicalNets.values.any { it }
                availablePhysicalNets[network.networkHandle] = isWifi

                try {
                    setUnderlyingNetworks(null)
                } catch (_: Throwable) {
                }

                val settled = (System.currentTimeMillis() - registeredAtMs) >= 3000L
                if (hadTotalLoss) {
                    hadTotalLoss = false
                    scheduleReanchor("Physical network restored")
                } else if (settled && isWifi && !hadWifiBefore) {
                    scheduleReanchor("Switched from mobile data to Wi-Fi")
                }
            }
        }
        try {
            cm.registerNetworkCallback(req, cb)
            networkCallback = cb
        } catch (_: Exception) {
        }
    }

    private fun unregisterNetworkWatcher() {
        val cb = networkCallback ?: return
        networkCallback = null
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.unregisterNetworkCallback(cb)
        } catch (_: Exception) {
        }
    }

    /**
     * Battery-friendly stats polling:
     * - Completely paused when screen is OFF (via ACTION_SCREEN_OFF).
     * - Polls every 2 seconds while screen is ON.
     * - Only updates Android notification when traffic is active & at most every 4 seconds.
     */
    private fun startStatsPolling() {
        statsJob?.cancel()
        val expectedGen = sessionGeneration.get()
        statsJob = serviceScope.launch {
            var tickCount = 0
            while (isActive && !isStopping.get() && isScreenInteractive.get() && expectedGen == sessionGeneration.get()) {
                delay(2000)
                if (!isScreenInteractive.get() || isStopping.get() || expectedGen != sessionGeneration.get()) break
                tickCount++
                try {
                    // Self-healing watchdog: if native tunnel unexpectedly exited mid-session, auto-recover once
                    if (tickCount % 15 == 0 && !TProxyService.TProxyIsRunning() && coreController != null) {
                        val srv = currentServer
                        if (srv != null && !isStopping.get() && expectedGen == sessionGeneration.get()) {
                            VpnStateHolder.appendLog("Watchdog detected inactive tunnel — auto-recovering...")
                            val recoveryGen = sessionGeneration.incrementAndGet()
                            serviceScope.launch {
                                startVpnSession(
                                    generation = recoveryGen,
                                    server = srv,
                                    subscriptionId = currentSubscriptionId,
                                    staticIpLocked = currentStaticIpLocked,
                                    settings = currentSettings
                                )
                            }
                            break
                        }
                    }
                    val stats = TProxyService.TProxyGetStats()
                    if (stats != null && stats.size >= 4) {
                        val now = System.currentTimeMillis()
                        val deltaMs = now - lastStatsTimestampMs
                        val isStaleDelta = deltaMs > 15_000L
                        val elapsedSec = (deltaMs / 1000.0).coerceAtLeast(0.5)
                        val txBytes = stats[1].coerceAtLeast(0L)
                        val rxBytes = stats[3].coerceAtLeast(0L)
                        val upSpeed = if (isStaleDelta) 0L else ((txBytes - lastTxBytes).coerceAtLeast(0L) / elapsedSec).toLong()
                        val downSpeed = if (isStaleDelta) 0L else ((rxBytes - lastRxBytes).coerceAtLeast(0L) / elapsedSec).toLong()
                        lastTxBytes = txBytes
                        lastRxBytes = rxBytes
                        lastStatsTimestampMs = now

                        VpnStateHolder.updateStatus {
                            it.copy(
                                uploadSpeedBps = upSpeed,
                                downloadSpeedBps = downSpeed,
                                sessionUploadBytes = txBytes,
                                sessionDownloadBytes = rxBytes
                            )
                        }

                        val st = VpnStateHolder.status.value
                        val hasTraffic = downSpeed > 512L || upSpeed > 512L
                        if (st.state == VpnConnectionState.CONNECTED_VERIFIED &&
                            hasTraffic &&
                            (now - lastNotificationUpdateMs) >= 4000L
                        ) {
                            lastNotificationUpdateMs = now
                            val lang = currentSettings.language
                            val locStr = ExitLocationResolver.formatLocalizedExitLocation(
                                st.exitCountryCode,
                                st.exitCityRaw,
                                st.exitLocationDisplayFa,
                                lang
                            )
                            val locPrefix = if (locStr.isNotBlank()) "$locStr · " else ""
                            updateNotification(
                                title = "${tr(lang, "متصل", "Connected", "Подключено")} · ${st.activeServerName}",
                                body = "${locPrefix}↓ ${JalaliCalendar.formatSpeed(downSpeed)}  ↑ ${JalaliCalendar.formatSpeed(upSpeed)}"
                            )
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun stopVpnSession() {
        isStopping.set(true)
        sessionGeneration.incrementAndGet()
        serviceScope.launch {
            vpnMutex.withLock {
                teardownInternalsOnly()
                VpnStateHolder.setDisconnected()
                SourcQuickSettingsTileService.requestTileRefresh(applicationContext)
            }
            withContext(Dispatchers.Main) {
                stopForegroundCompat()
                stopSelf()
            }
        }
    }

    private suspend fun teardownInternalsOnly() {
        verifyJob?.cancel()
        statsJob?.cancel()
        reconnectJob?.cancel()
        unregisterNetworkWatcher()
        LanShareProxyRelay.stop()
        VpnStateHolder.activeLocalHttpPort = XrayConfigBuilder.LOCAL_HTTP_PORT

        try {
            if (TProxyService.TProxyIsRunning()) {
                TProxyService.TProxyStopService()
                delay(80)
            }
        } catch (_: Throwable) {
        }

        try {
            coreController?.stopLoop()
        } catch (_: Throwable) {
        }
        coreController = null

        try {
            tunInterface?.close()
        } catch (_: Throwable) {
        }
        tunInterface = null
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenStateReceiver, filter)
            }
            screenReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        screenReceiverRegistered = false
        try {
            unregisterReceiver(screenStateReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep VPN tunnel alive seamlessly even when user swipes the app from Recents
        super.onTaskRemoved(rootIntent)
    }

    override fun onRevoke() {
        VpnStateHolder.appendLog("VPN permission revoked by system.")
        stopVpnSession()
        super.onRevoke()
    }

    override fun onDestroy() {
        isStopping.set(true)
        sessionGeneration.incrementAndGet()
        unregisterScreenReceiver()
        unregisterNetworkWatcher()
        verifyJob?.cancel()
        statsJob?.cancel()
        reconnectJob?.cancel()
        LanShareProxyRelay.stop()
        VpnStateHolder.activeLocalHttpPort = XrayConfigBuilder.LOCAL_HTTP_PORT
        try {
            if (TProxyService.TProxyIsRunning()) TProxyService.TProxyStopService()
        } catch (_: Throwable) {
        }
        try {
            coreController?.stopLoop()
        } catch (_: Throwable) {
        }
        coreController = null
        try {
            tunInterface?.close()
        } catch (_: Throwable) {
        }
        tunInterface = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun collectForceProxyHosts(repo: SourcRepository): List<String> {
        val hosts = linkedSetOf<String>()
        fun extractHost(rawUrl: String) {
            val clean = rawUrl.trim()
            if (clean.isBlank()) return
            val normalized = if (clean.startsWith("http://") || clean.startsWith("https://")) clean else "https://$clean"
            try {
                val h = Uri.parse(normalized).host?.trim()?.lowercase()
                if (!h.isNullOrBlank()) hosts.add(h)
            } catch (_: Exception) {
            }
        }
        repo.state.value.subscriptions.forEach { sub ->
            if (!sub.isStandalone && sub.url.isNotBlank()) {
                extractHost(sub.url)
            }
        }
        return hosts.toList()
    }

    private fun mapFriendlyVpnError(raw: String?): String {
        val m = raw.orEmpty().lowercase()
        return when {
            m.contains("reality") || m.contains("publickey") ->
                "تنظیمات REALITY این کانفیگ ناقص است. اشتراک را به‌روزرسانی کنید."
            m.contains("config error") ->
                "ساختار این کانفیگ با Xray سازگار نیست."
            m.contains("address already in use") ->
                "پورت داخلی اشغال است. یک بار دیگر اتصال را بزنید."
            !raw.isNullOrBlank() -> raw
            else -> "خطا در برقراری اتصال VPN."
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.vpn_notification_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, body: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = Intent(this, SourcVpnService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPending = PendingIntent.getService(
            this,
            101,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val reconnectIntent = Intent(this, SourcVpnService::class.java).apply {
            action = ACTION_RECONNECT
            currentServer?.id?.let { putExtra(EXTRA_SERVER_ID, it) }
        }
        val reconnectPending = PendingIntent.getService(
            this,
            102,
            reconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val lang = currentSettings.language
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vpn_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPending)
            .addAction(0, tr(lang, "قطع اتصال", "Disconnect", "Отключить"), disconnectPending)
            .addAction(0, tr(lang, "اتصال مجدد", "Reconnect", "Переподключить"), reconnectPending)
            .build()
    }

    private fun tr(lang: AppLanguage, fa: String, en: String, ru: String): String = when (lang) {
        AppLanguage.EN -> en
        AppLanguage.RU -> ru
        AppLanguage.FA -> fa
    }

    private fun startForegroundSafe(title: String, body: String) {
        val notification = buildNotification(title, body)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, body: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(title, body))
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    companion object {
        const val ACTION_CONNECT = "com.sourcvpn.app.action.CONNECT"
        const val ACTION_RECONNECT = "com.sourcvpn.app.action.RECONNECT"
        const val ACTION_DISCONNECT = "com.sourcvpn.app.action.DISCONNECT"
        const val EXTRA_SERVER_ID = "extra_server_id"

        private const val CHANNEL_ID = "sourcvpn_status_channel"
        private const val NOTIFICATION_ID = 2026
        private const val TUN_MTU = 1500
        private const val TUN_IPV4 = "10.10.14.1"

        fun startConnect(context: Context, serverId: String) {
            val intent = Intent(context, SourcVpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_SERVER_ID, serverId)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (t: Throwable) {
                VpnStateHolder.appendLog("Unable to start VPN service: ${t.message}")
            }
        }

        fun stopDisconnect(context: Context) {
            val intent = Intent(context, SourcVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            try {
                context.startService(intent)
            } catch (_: Throwable) {
                VpnStateHolder.setDisconnected()
                SourcQuickSettingsTileService.requestTileRefresh(context)
            }
        }
    }
}
