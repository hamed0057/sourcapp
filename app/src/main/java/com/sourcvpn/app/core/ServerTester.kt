package com.sourcvpn.app.core

import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.ServerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import libv2ray.Libv2ray
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Tests server latency using Xray-core real outbound delay (VLESS/VMess/REALITY end-to-end),
 * with safe TCP fallback when testing raw reachability.
 */
object ServerTester {

    suspend fun testSingleServerRealDelay(
        server: ServerConfig,
        settings: AppSettings
    ): Int = withContext(Dispatchers.IO) {
        val probeUrl = settings.testUrl.ifBlank { "https://www.gstatic.com/generate_204" }
        try {
            val probeJson = XrayConfigBuilder.buildDelayProbeConfig(server, settings)
            val delay = Libv2ray.measureOutboundDelay(probeJson, probeUrl)
            if (delay > 0) return@withContext delay.toInt()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Try Cloudflare 204 fallback before concluding unreachable
            try {
                val probeJson = XrayConfigBuilder.buildDelayProbeConfig(server, settings)
                val delay2 = Libv2ray.measureOutboundDelay(probeJson, "https://cp.cloudflare.com/generate_204")
                if (delay2 > 0) return@withContext delay2.toInt()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
        -1
    }

    suspend fun testTcpPing(address: String, port: Int, timeoutMs: Int = 3500): Int =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), timeoutMs)
                }
                (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            } catch (_: Exception) {
                -1
            }
        }

    suspend fun testAllServers(
        servers: List<ServerConfig>,
        settings: AppSettings,
        concurrency: Int = 5,
        onEachResult: (serverId: String, pingMs: Int) -> Unit
    ): Map<String, Int> = coroutineScope {
        val semaphore = Semaphore(concurrency)
        val pairs = servers.map { srv ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val delay = testSingleServerRealDelay(srv, settings)
                    onEachResult(srv.id, delay)
                    srv.id to delay
                }
            }
        }.awaitAll()
        pairs.toMap()
    }
}
