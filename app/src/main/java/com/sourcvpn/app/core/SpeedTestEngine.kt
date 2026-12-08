package com.sourcvpn.app.core

import com.sourcvpn.app.data.model.SpeedTestPhase
import com.sourcvpn.app.data.model.SpeedTestResult
import com.sourcvpn.app.vpn.VpnStateHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/**
 * Real Speed Test Engine connected to Cloudflare Speedtest edge infrastructure
 * (speed.cloudflare.com), automatically routing through the active SourcVPN Xray tunnel
 * when connected, or testing direct internet when disconnected.
 * Supports instant cancellation and displays Country + City (never raw IP).
 */
object SpeedTestEngine {

    private val activeCall = AtomicReference<Call?>(null)

    fun cancelActiveCall() {
        activeCall.getAndSet(null)?.cancel()
    }

    suspend fun runSpeedTest(
        onUpdate: (SpeedTestResult) -> Unit
    ): SpeedTestResult = withContext(Dispatchers.IO) {
        val vpnStatus = VpnStateHolder.status.value
        val viaVpn = vpnStatus.isConnected
        val serverLabel = if (viaVpn) vpnStatus.activeServerName else "اینترنت مستقیم گوشی"

        val client = buildClient(viaVpn)

        var state = SpeedTestResult(
            phase = SpeedTestPhase.PING,
            viaVpn = viaVpn,
            serverLabel = serverLabel,
            progress = 0.05f
        )
        onUpdate(state)

        try {
            // 1. Resolve Country + City (never expose raw IP)
            val exitLocation = ExitLocationResolver.resolve(viaLocalProxy = viaVpn)
            state = state.copy(
                exitLocationDisplayFa = exitLocation?.displayFa.orEmpty()
            )
            onUpdate(state)

            val pings = mutableListOf<Int>()
            for (i in 1..5) {
                if (!currentCoroutineContext().isActive) throw CancellationException()
                val start = System.nanoTime()
                val req = Request.Builder()
                    .url("https://speed.cloudflare.com/__down?bytes=0&r=${System.nanoTime()}")
                    .header("Cache-Control", "no-cache")
                    .build()
                val call = client.newCall(req)
                activeCall.set(call)
                try {
                    call.execute().use { resp ->
                        if (resp.isSuccessful) {
                            val ms = ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
                            pings.add(ms)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    if (!currentCoroutineContext().isActive) throw CancellationException()
                } finally {
                    activeCall.compareAndSet(call, null)
                }

                val bestPing = pings.minOrNull()
                val jitter = computeJitter(pings)
                state = state.copy(
                    pingMs = bestPing,
                    jitterMs = jitter,
                    progress = 0.05f + (i / 5f) * 0.15f
                )
                onUpdate(state)
            }

            if (pings.isEmpty()) {
                val err = state.copy(
                    phase = SpeedTestPhase.ERROR,
                    errorMessageFa = if (viaVpn) {
                        "عدم پاسخ از سرور تست سرعت از طریق VPN. ابتدا بخش «چرا وصل نمی‌شم؟» را بررسی کنید."
                    } else {
                        "اتصال به سرور تست سرعت ناموفق بود. اینترنت گوشی را بررسی کنید."
                    }
                )
                onUpdate(err)
                return@withContext err
            }

            // 2. Download Speed Test (up to 10MB / 8 seconds)
            state = state.copy(
                phase = SpeedTestPhase.DOWNLOAD,
                currentGaugeMbps = 0.0,
                progress = 0.22f
            )
            onUpdate(state)

            val downloadMbps = measureDownloadMbps(client) { liveMbps, frac ->
                state = state.copy(
                    downloadMbps = liveMbps,
                    currentGaugeMbps = liveMbps,
                    progress = 0.22f + frac * 0.43f
                )
                onUpdate(state)
            }

            state = state.copy(
                downloadMbps = downloadMbps,
                currentGaugeMbps = 0.0,
                phase = SpeedTestPhase.UPLOAD,
                progress = 0.66f
            )
            onUpdate(state)

            // 3. Upload Speed Test (3MB streamed payload)
            val uploadMbps = measureUploadMbps(client) { liveMbps, frac ->
                state = state.copy(
                    uploadMbps = liveMbps,
                    currentGaugeMbps = liveMbps,
                    progress = 0.66f + frac * 0.32f
                )
                onUpdate(state)
            }

            val finalResult = state.copy(
                phase = SpeedTestPhase.DONE,
                downloadMbps = downloadMbps,
                uploadMbps = uploadMbps,
                currentGaugeMbps = downloadMbps,
                progress = 1f,
                completedAtMillis = System.currentTimeMillis()
            )
            onUpdate(finalResult)
            finalResult
        } catch (ce: CancellationException) {
            cancelActiveCall()
            throw ce
        } catch (e: Exception) {
            if (!currentCoroutineContext().isActive) throw CancellationException()
            val err = state.copy(
                phase = SpeedTestPhase.ERROR,
                errorMessageFa = "تست سرعت متوقف شد: ${e.localizedMessage ?: "خطای شبکه"}"
            )
            onUpdate(err)
            err
        } finally {
            activeCall.set(null)
            client.connectionPool.evictAll()
        }
    }

    private fun buildClient(viaVpn: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
        if (viaVpn) {
            builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", XrayConfigBuilder.LOCAL_HTTP_PORT)))
        }
        return builder.build()
    }

    private suspend fun measureDownloadMbps(
        client: OkHttpClient,
        onTick: (mbps: Double, fraction: Float) -> Unit
    ): Double {
        val totalTargetBytes = 10_000_000L
        val maxDurationMs = 8_000L
        val req = Request.Builder()
            .url("https://speed.cloudflare.com/__down?bytes=$totalTargetBytes&r=${System.nanoTime()}")
            .header("Cache-Control", "no-cache")
            .build()

        var totalBytes = 0L
        val startNs = System.nanoTime()
        var lastEmitNs = startNs

        val call = client.newCall(req)
        activeCall.set(call)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("کد پاسخ سرور دانلود: ${resp.code}")
                val stream = resp.body?.byteStream() ?: throw IllegalStateException("پاسخ خالی از سرور دانلود")
                val buffer = ByteArray(32 * 1024)
                while (currentCoroutineContext().isActive) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    totalBytes += read
                    val nowNs = System.nanoTime()
                    val elapsedMs = (nowNs - startNs) / 1_000_000.0
                    if ((nowNs - lastEmitNs) > 180_000_000L && elapsedMs > 120.0) {
                        val mbps = (totalBytes * 8.0) / (elapsedMs / 1000.0) / 1_000_000.0
                        val frac = maxOf(
                            (totalBytes.toFloat() / totalTargetBytes.toFloat()),
                            (elapsedMs.toFloat() / maxDurationMs.toFloat())
                        ).coerceIn(0f, 1f)
                        onTick(mbps, frac)
                        lastEmitNs = nowNs
                    }
                    if (elapsedMs >= maxDurationMs) break
                }
            }
        } finally {
            activeCall.compareAndSet(call, null)
        }

        val totalSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
        val finalMbps = (totalBytes * 8.0) / totalSec / 1_000_000.0
        onTick(finalMbps, 1f)
        return finalMbps
    }

    private suspend fun measureUploadMbps(
        client: OkHttpClient,
        onTick: (mbps: Double, fraction: Float) -> Unit
    ): Double {
        val payloadBytes = 3_000_000
        val startNs = System.nanoTime()
        var bytesWritten = 0L
        val ctx = currentCoroutineContext()

        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = payloadBytes.toLong()
            override fun writeTo(sink: BufferedSink) {
                val chunk = ByteArray(32 * 1024) { 0x5A }
                var remaining = payloadBytes
                var lastEmit = System.nanoTime()
                while (remaining > 0 && ctx.isActive) {
                    val toWrite = minOf(chunk.size, remaining)
                    sink.write(chunk, 0, toWrite)
                    sink.flush()
                    bytesWritten += toWrite
                    remaining -= toWrite
                    val now = System.nanoTime()
                    val elapsedSec = (now - startNs) / 1_000_000_000.0
                    if ((now - lastEmit) > 180_000_000L && elapsedSec > 0.12) {
                        val mbps = (bytesWritten * 8.0) / elapsedSec / 1_000_000.0
                        onTick(mbps, (bytesWritten.toFloat() / payloadBytes.toFloat()).coerceIn(0f, 1f))
                        lastEmit = now
                    }
                }
            }
        }

        val req = Request.Builder()
            .url("https://speed.cloudflare.com/__up")
            .post(body)
            .build()

        val call = client.newCall(req)
        activeCall.set(call)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("کد پاسخ سرور آپلود: ${resp.code}")
                }
            }
        } finally {
            activeCall.compareAndSet(call, null)
        }

        val totalSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
        val finalMbps = (bytesWritten * 8.0) / totalSec / 1_000_000.0
        onTick(finalMbps, 1f)
        return finalMbps
    }

    private fun computeJitter(samples: List<Int>): Int {
        if (samples.size < 2) return 0
        var sum = 0
        for (i in 1 until samples.size) {
            sum += abs(samples[i] - samples[i - 1])
        }
        return sum / (samples.size - 1)
    }
}
