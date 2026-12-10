package com.sourcvpn.app.vpn

import com.sourcvpn.app.data.model.LanConnectedClient
import com.sourcvpn.app.data.model.LanShareRuntimeStats
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure-Java metered TCP proxy relay for LAN / Mobile Hotspot VPN Sharing.
 *
 * When LAN Sharing is enabled:
 * - Xray listens internally on 127.0.0.1:10828 (SOCKS5) & 127.0.0.1:10829 (HTTP).
 * - Host phone TUN traffic connects directly to 127.0.0.1:10828 (zero extra hop).
 * - This relay listens on 0.0.0.0:10808 (SOCKS5) & 0.0.0.0:10809 (HTTP) and forwards
 *   bidirectionally to Xray's internal loopback ports while measuring exact per-client
 *   upload/download bytes and live throughput.
 * - Loopback clients (127.0.0.1 / ::1) are forwarded transparently without being
 *   counted as external LAN devices.
 *
 * Requires ZERO extra Android permissions (100% Google Play compliant).
 */
class MeteredProxyRelay(
    private val onStatsUpdate: (LanShareRuntimeStats) -> Unit,
    private val onLog: (String) -> Unit = {}
) {
    private class ClientAccumulator(
        val ip: String,
        val firstSeenMillis: Long
    ) {
        val activeConnections = AtomicInteger(0)
        val downloadBytes = AtomicLong(0L)
        val uploadBytes = AtomicLong(0L)
        val usedHttp = AtomicBoolean(false)
        val usedSocks = AtomicBoolean(false)
        @Volatile var lastActiveMillis: Long = firstSeenMillis
        @Volatile var prevSnapDownBytes: Long = 0L
        @Volatile var prevSnapUpBytes: Long = 0L

        fun protocolLabel(): String {
            val h = usedHttp.get()
            val s = usedSocks.get()
            return when {
                h && s -> "HTTP + SOCKS5"
                s -> "SOCKS5"
                else -> "HTTP"
            }
        }
    }

    private val running = AtomicBoolean(false)
    private val clients = ConcurrentHashMap<String, ClientAccumulator>()
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()

    @Volatile private var httpServerSocket: ServerSocket? = null
    @Volatile private var socksServerSocket: ServerSocket? = null
    @Volatile private var workerExecutor: ExecutorService? = null
    @Volatile private var statsScheduler: ScheduledExecutorService? = null
    @Volatile private var lastSnapshotTimeMs: Long = 0L

    @Volatile var boundHttpPort: Int = -1
        private set
    @Volatile var boundSocksPort: Int = -1
        private set

    fun start(
        listenHttpPort: Int,
        targetHttpPort: Int,
        listenSocksPort: Int,
        targetSocksPort: Int,
        meterLoopbackForTest: Boolean = false
    ): Boolean {
        stop()
        return try {
            val httpSrv = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", listenHttpPort), 64)
            }
            val socksSrv = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", listenSocksPort), 64)
            }

            httpServerSocket = httpSrv
            socksServerSocket = socksSrv
            boundHttpPort = httpSrv.localPort
            boundSocksPort = socksSrv.localPort
            lastSnapshotTimeMs = System.currentTimeMillis()

            val pool = Executors.newCachedThreadPool { r ->
                Thread(r, "sourc-lan-relay").apply { isDaemon = true }
            }
            val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
                Thread(r, "sourc-lan-stats").apply { isDaemon = true }
            }
            workerExecutor = pool
            statsScheduler = scheduler
            running.set(true)

            pool.execute { acceptLoop(httpSrv, targetHttpPort, isSocks = false, meterLoopbackForTest = meterLoopbackForTest) }
            pool.execute { acceptLoop(socksSrv, targetSocksPort, isSocks = true, meterLoopbackForTest = meterLoopbackForTest) }

            scheduler.scheduleWithFixedDelay(
                { publishSnapshot() },
                1000L,
                1000L,
                TimeUnit.MILLISECONDS
            )

            publishSnapshot()
            onLog("LAN Share relay started: HTTP :$boundHttpPort->127.0.0.1:$targetHttpPort, SOCKS5 :$boundSocksPort->127.0.0.1:$targetSocksPort")
            true
        } catch (t: Throwable) {
            onLog("LAN Share relay failed to start: ${t.message}")
            stop()
            false
        }
    }

    fun isRunning(): Boolean = running.get()

    fun resetStats() {
        val it = clients.entries.iterator()
        while (it.hasNext()) {
            val acc = it.next().value
            if (acc.activeConnections.get() > 0) {
                acc.downloadBytes.set(0L)
                acc.uploadBytes.set(0L)
                acc.prevSnapDownBytes = 0L
                acc.prevSnapUpBytes = 0L
            } else {
                it.remove()
            }
        }
        lastSnapshotTimeMs = System.currentTimeMillis()
        publishSnapshot()
    }

    fun stop() {
        val wasRunning = running.getAndSet(false)
        try {
            statsScheduler?.shutdownNow()
        } catch (_: Throwable) {
        }
        statsScheduler = null

        try {
            httpServerSocket?.close()
        } catch (_: Throwable) {
        }
        httpServerSocket = null
        boundHttpPort = -1

        try {
            socksServerSocket?.close()
        } catch (_: Throwable) {
        }
        socksServerSocket = null
        boundSocksPort = -1

        activeSockets.forEach { sock ->
            try {
                sock.close()
            } catch (_: Throwable) {
            }
        }
        activeSockets.clear()
        clients.clear()

        try {
            workerExecutor?.shutdownNow()
        } catch (_: Throwable) {
        }
        workerExecutor = null

        if (wasRunning) {
            onLog("LAN Share relay stopped.")
        }
        onStatsUpdate(LanShareRuntimeStats(isRelayRunning = false))
    }

    private fun acceptLoop(
        serverSocket: ServerSocket,
        targetPort: Int,
        isSocks: Boolean,
        meterLoopbackForTest: Boolean
    ) {
        while (running.get() && !serverSocket.isClosed) {
            val clientSock = try {
                serverSocket.accept()
            } catch (_: IOException) {
                break
            } catch (_: Throwable) {
                break
            }

            val pool = workerExecutor
            if (!running.get() || pool == null || pool.isShutdown) {
                safeClose(clientSock)
                break
            }
            try {
                pool.execute { handleClientConnection(clientSock, targetPort, isSocks, meterLoopbackForTest) }
            } catch (_: Throwable) {
                safeClose(clientSock)
            }
        }
    }

    private fun handleClientConnection(
        clientSock: Socket,
        targetPort: Int,
        isSocks: Boolean,
        meterLoopbackForTest: Boolean
    ) {
        var upstreamSock: Socket? = null
        var acc: ClientAccumulator? = null
        val closedFlag = AtomicBoolean(false)

        fun cleanup() {
            if (!closedFlag.compareAndSet(false, true)) return
            activeSockets.remove(clientSock)
            upstreamSock?.let { activeSockets.remove(it) }
            safeClose(clientSock)
            upstreamSock?.let { safeClose(it) }
            acc?.let {
                it.activeConnections.updateAndGet { c -> (c - 1).coerceAtLeast(0) }
                it.lastActiveMillis = System.currentTimeMillis()
            }
        }

        try {
            clientSock.tcpNoDelay = true
            clientSock.soTimeout = SOCKET_IDLE_TIMEOUT_MS
            activeSockets.add(clientSock)

            val rawIp = normalizeIp(clientSock.inetAddress?.hostAddress.orEmpty())
            val shouldMeter = rawIp.isNotBlank() && (!isLoopbackIp(rawIp) || meterLoopbackForTest)

            val up = Socket().apply {
                tcpNoDelay = true
                connect(InetSocketAddress("127.0.0.1", targetPort), UPSTREAM_CONNECT_TIMEOUT_MS)
                soTimeout = SOCKET_IDLE_TIMEOUT_MS
            }
            upstreamSock = up
            activeSockets.add(up)

            if (shouldMeter) {
                val now = System.currentTimeMillis()
                var isNewClient = false
                val clientAcc = clients.computeIfAbsent(rawIp) {
                    isNewClient = true
                    ClientAccumulator(rawIp, now)
                }
                if (isSocks) clientAcc.usedSocks.set(true) else clientAcc.usedHttp.set(true)
                clientAcc.activeConnections.incrementAndGet()
                clientAcc.lastActiveMillis = now
                acc = clientAcc
                if (isNewClient) {
                    onLog("LAN Share client connected: $rawIp (${if (isSocks) "SOCKS5" else "HTTP"})")
                    publishSnapshot()
                }
            }

            val remaining = AtomicInteger(2)
            val pool = workerExecutor
            if (pool == null || pool.isShutdown) {
                cleanup()
                return
            }

            // Direction 1: Client -> Upstream (Upload from client device)
            pool.execute {
                pipeStream(
                    src = clientSock,
                    dst = up,
                    counter = acc?.uploadBytes,
                    acc = acc,
                    postEofPeerTimeoutMs = 30_000,
                    onDirectionDone = {
                        if (remaining.decrementAndGet() <= 0) cleanup()
                    },
                    onHardError = { cleanup() }
                )
            }

            // Direction 2: Upstream -> Client (Download to client device)
            pipeStream(
                src = up,
                dst = clientSock,
                counter = acc?.downloadBytes,
                acc = acc,
                postEofPeerTimeoutMs = 5_000,
                onDirectionDone = {
                    if (remaining.decrementAndGet() <= 0) cleanup()
                },
                onHardError = { cleanup() }
            )
        } catch (_: Throwable) {
            cleanup()
        }
    }

    private fun pipeStream(
        src: Socket,
        dst: Socket,
        counter: AtomicLong?,
        acc: ClientAccumulator?,
        postEofPeerTimeoutMs: Int,
        onDirectionDone: () -> Unit,
        onHardError: () -> Unit
    ) {
        val buf = ByteArray(PIPE_BUFFER_SIZE)
        try {
            val input = src.getInputStream()
            val output = dst.getOutputStream()
            while (running.get()) {
                val read = input.read(buf)
                if (read == -1) break
                if (read > 0) {
                    output.write(buf, 0, read)
                    output.flush()
                    if (counter != null) {
                        counter.addAndGet(read.toLong())
                        acc?.lastActiveMillis = System.currentTimeMillis()
                    }
                }
            }
            try {
                if (!dst.isClosed && !dst.isOutputShutdown) {
                    dst.shutdownOutput()
                }
                if (!dst.isClosed) {
                    dst.soTimeout = postEofPeerTimeoutMs
                }
            } catch (_: Throwable) {
            }
            onDirectionDone()
        } catch (_: Throwable) {
            onHardError()
        }
    }

    private fun publishSnapshot() {
        val isActive = running.get()
        if (!isActive) {
            onStatsUpdate(LanShareRuntimeStats(isRelayRunning = false))
            return
        }
        val now = System.currentTimeMillis()
        val elapsedSec = ((now - lastSnapshotTimeMs).coerceAtLeast(250L)) / 1000.0
        lastSnapshotTimeMs = now

        var totalDown = 0L
        var totalUp = 0L
        var totalDownBps = 0L
        var totalUpBps = 0L
        var activeClientCount = 0

        val clientSnapshots = clients.values.map { acc ->
            val curDown = acc.downloadBytes.get()
            val curUp = acc.uploadBytes.get()
            val downBps = ((curDown - acc.prevSnapDownBytes).coerceAtLeast(0L) / elapsedSec).toLong()
            val upBps = ((curUp - acc.prevSnapUpBytes).coerceAtLeast(0L) / elapsedSec).toLong()
            acc.prevSnapDownBytes = curDown
            acc.prevSnapUpBytes = curUp

            val openConns = acc.activeConnections.get().coerceAtLeast(0)
            val isNowActive = openConns > 0 || (now - acc.lastActiveMillis) < RECENT_ACTIVITY_WINDOW_MS
            if (isNowActive) activeClientCount++

            totalDown += curDown
            totalUp += curUp
            totalDownBps += downBps
            totalUpBps += upBps

            LanConnectedClient(
                ip = acc.ip,
                protocolLabel = acc.protocolLabel(),
                activeConnections = openConns,
                isActiveNow = isNowActive,
                downloadBytes = curDown,
                uploadBytes = curUp,
                downloadSpeedBps = downBps,
                uploadSpeedBps = upBps,
                firstSeenMillis = acc.firstSeenMillis,
                lastActiveMillis = acc.lastActiveMillis
            )
        }.sortedWith(
            compareByDescending<LanConnectedClient> { it.isActiveNow }
                .thenByDescending { it.lastActiveMillis }
        )

        onStatsUpdate(
            LanShareRuntimeStats(
                isRelayRunning = true,
                activeClientCount = activeClientCount,
                totalDownloadBytes = totalDown,
                totalUploadBytes = totalUp,
                totalDownloadSpeedBps = totalDownBps,
                totalUploadSpeedBps = totalUpBps,
                clients = clientSnapshots
            )
        )
    }

    private fun safeClose(socket: Socket) {
        try {
            socket.close()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val PIPE_BUFFER_SIZE = 16 * 1024
        private const val UPSTREAM_CONNECT_TIMEOUT_MS = 10_000
        private const val SOCKET_IDLE_TIMEOUT_MS = 300_000
        private const val RECENT_ACTIVITY_WINDOW_MS = 15_000L

        internal fun normalizeIp(raw: String): String {
            var clean = raw.trim()
            val zoneIdx = clean.indexOf('%')
            if (zoneIdx >= 0) clean = clean.substring(0, zoneIdx)
            if (clean.startsWith("::ffff:", ignoreCase = true)) {
                clean = clean.substring(7)
            }
            return clean
        }

        internal fun isLoopbackIp(ip: String): Boolean {
            val clean = normalizeIp(ip).lowercase()
            return clean == "127.0.0.1" ||
                clean == "::1" ||
                clean == "0:0:0:0:0:0:0:1" ||
                clean == "localhost"
        }
    }
}

object LanShareProxyRelay {
    private val relay = MeteredProxyRelay(
        onStatsUpdate = { stats -> VpnStateHolder.updateLanShareStats(stats) },
        onLog = { msg -> VpnStateHolder.appendLog(msg) }
    )

    fun start(
        listenHttpPort: Int,
        targetHttpPort: Int,
        listenSocksPort: Int,
        targetSocksPort: Int
    ): Boolean = relay.start(
        listenHttpPort = listenHttpPort,
        targetHttpPort = targetHttpPort,
        listenSocksPort = listenSocksPort,
        targetSocksPort = targetSocksPort
    )

    fun stop() = relay.stop()

    fun resetStats() = relay.resetStats()

    fun isRunning(): Boolean = relay.isRunning()
}
